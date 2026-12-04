"""Provision the exact official Android Sherpa runtime before compiling APKs."""
import hashlib
import io
import os
from pathlib import Path
import struct
import tempfile
import urllib.request
import zipfile

VERSION = "1.13.5"
NAME = f"sherpa-onnx-{VERSION}.aar"
URL = f"https://github.com/k2-fsa/sherpa-onnx/releases/download/v{VERSION}/{NAME}"
SHA256 = "6419cd8bc983e0c4fab06067f0fe0313fdc0f7103818ac1e7a08d50787b7a82b"
SIZE = 49095090
CLASSES = {
    "OfflineRecognizer", "OfflineRecognizerConfig", "OfflineModelConfig",
    "OfflineMoonshineModelConfig", "OfflineStream", "OfflineSenseVoiceModelConfig",
    "Vad", "VadModelConfig", "SileroVadModelConfig", "SpeechSegment",
}
NATIVE = {"libonnxruntime.so", "libsherpa-onnx-jni.so"}
ROOT = Path(__file__).resolve().parents[1]


def require(condition, message):
    if not condition:
        raise ValueError(message)


def validate_elf(data):
    require(len(data) >= 64 and data[:7] == b"\x7fELF\x02\x01\x01",
            "Expected little-endian ELF64")
    require(struct.unpack_from("<HH", data, 16) == (3, 183),
            "Expected AArch64 shared object")
    offset = struct.unpack_from("<Q", data, 32)[0]
    entsize, count = struct.unpack_from("<HH", data, 54)
    require(entsize >= 56 and count > 0 and offset + entsize * count <= len(data),
            "Invalid program header table")
    loads = 0
    for index in range(count):
        fields = struct.unpack_from("<IIQQQQQQ", data, offset + index * entsize)
        kind, _, file_offset, vaddr, _, file_size, mem_size, alignment = fields
        if kind != 1:
            continue
        loads += 1
        require(alignment >= 16384 and alignment & (alignment - 1) == 0
                and file_offset % 16384 == vaddr % 16384,
                "Native PT_LOAD is not 16 KiB compatible")
        require(file_size <= mem_size and file_offset + file_size <= len(data),
                "Truncated native segment")
    require(loads > 0, "No loadable segments")


def verify(path):
    require(path.stat().st_size == SIZE, "Unexpected official AAR size")
    with path.open("rb") as stream:
        require(hashlib.file_digest(stream, "sha256").hexdigest() == SHA256,
                "Official Sherpa SHA-256 mismatch")
    with zipfile.ZipFile(path) as aar:
        names = aar.namelist()
        require(len(names) == len(set(names)), "Duplicate AAR entries")
        require("AndroidManifest.xml" in names and "classes.jar" in names,
                "Incomplete AAR")
        with zipfile.ZipFile(io.BytesIO(aar.read("classes.jar"))) as jar:
            entries = set(jar.namelist())
            require(all("com/k2fsa/sherpa/onnx/" + c + ".class" in entries
                        for c in CLASSES), "Missing Sherpa ASR/VAD API classes")
        prefix = "jni/arm64-v8a/"
        libs = {name for name in names if name.startswith(prefix) and name.endswith(".so")}
        require({prefix + name for name in NATIVE} <= libs,
                "Missing ARM64 ONNX Runtime or Sherpa JNI")
        for name in sorted(libs):
            validate_elf(aar.read(name))
    return path


def provision():
    libs = ROOT / "app" / "libs"
    libs.mkdir(parents=True, exist_ok=True)
    dest = libs / NAME
    require(not any(p != dest for p in libs.glob("sherpa-onnx-*.aar")),
            "Remove conflicting Sherpa AAR before provisioning")
    if dest.exists():
        return verify(dest)
    fd, temporary = tempfile.mkstemp(prefix=".sherpa-", suffix=".tmp", dir=libs)
    path = Path(temporary)
    try:
        with os.fdopen(fd, "wb") as output:
            request = urllib.request.Request(URL, headers={"User-Agent": "TransVibe-CI"})
            with urllib.request.urlopen(request, timeout=60) as response:
                require(response.geturl().startswith("https://"), "HTTPS required")
                total = 0
                while True:
                    chunk = response.read(1024 * 1024)
                    if not chunk:
                        break
                    total += len(chunk)
                    require(total <= SIZE, "Oversized AAR download")
                    output.write(chunk)
        verify(path)
        os.replace(path, dest)
        return dest
    finally:
        path.unlink(missing_ok=True)


if __name__ == "__main__":
    import argparse

    parser = argparse.ArgumentParser()
    parser.add_argument("--verify-only", action="store_true",
                        help="Require the checked-in AAR; never download it")
    args = parser.parse_args()
    if args.verify_only:
        dest = ROOT / "app" / "libs" / NAME
        require(dest.is_file(), "Checked-in Sherpa AAR is missing")
        require(list(dest.parent.glob("sherpa-onnx-*.aar")) == [dest],
                "Conflicting Sherpa AAR")
        print("Verified checked-in Sherpa ARM64 runtime:", verify(dest))
    else:
        print("Verified official Sherpa ARM64 runtime:", provision())
