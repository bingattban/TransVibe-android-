package com.transvibe.app.models

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.CoroutineContext

/** Exact upstream Moonshine v1 English INT8 distribution. Weights remain external. */
object MoonshineEnglishAssets {
    const val ARCHIVE_NAME = "sherpa-onnx-moonshine-tiny-en-int8.tar.bz2"
    const val DIRECTORY_NAME = "sherpa-onnx-moonshine-tiny-en-int8"
    const val DOWNLOAD_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/" + ARCHIVE_NAME
    const val ARCHIVE_SIZE_BYTES = 107_600_538L
    val REQUIRED = listOf("preprocess.onnx", "encode.int8.onnx", "uncached_decode.int8.onnx",
        "cached_decode.int8.onnx", "tokens.txt")

    fun resolve(root: File): Result<File> = runCatching {
        val archive = File(root, ARCHIVE_NAME)
        require(archive.isFile && archive.length() == ARCHIVE_SIZE_BYTES) { "Missing original Moonshine archive" }
        val assets = File(root, DIRECTORY_NAME)
        require(assets.isDirectory && REQUIRED.all { name ->
            File(assets, name).let { it.isFile && it.length() > 0 }
        }) { "Missing or empty Moonshine English INT8 asset" }
        assets
    }

    fun installArchive(archive: File, root: File, cancellation: CoroutineContext): Result<Unit> {
        return try {
            require(archive.length() == ARCHIVE_SIZE_BYTES) { "Incorrect Moonshine English archive size" }
            // Keep original bytes for export/re-import; do not convert to a renamed ZIP.
            archive.inputStream().use { input ->
                TarBz2SecurityValidator.extractSafely(input, root, maxExpandedBytes = 350_000_000L) {
                    cancellation.ensureActive()
                }.getOrThrow()
            }
            cancellation.ensureActive()
            val original = File(root, ARCHIVE_NAME)
            require(archive.renameTo(original)) { "Cannot retain original model archive" }
            resolve(root).getOrThrow()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
