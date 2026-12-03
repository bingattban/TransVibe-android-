package com.transvibe.app

import com.transvibe.app.models.TarBz2SecurityValidator
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.tar.TarConstants
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CancellationException

class TarBz2SecurityValidatorTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun archive(vararg names: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        BZip2CompressorOutputStream(bytes).use { bz ->
            TarArchiveOutputStream(bz).use { tar ->
                for (name in names) {
                    val payload = "sample fixture".toByteArray()
                    val entry = TarArchiveEntry(name)
                    entry.size = payload.size.toLong()
                    tar.putArchiveEntry(entry)
                    tar.write(payload)
                    tar.closeArchiveEntry()
                }
            }
        }
        return bytes.toByteArray()
    }

    @Test fun nestedFilesExtractWithoutModels() {
        val root = tmp.newFolder()
        val input = archive("moonshine/tokens.txt", "moonshine/encode.int8.onnx")
        val result = TarBz2SecurityValidator.extractSafely(input.inputStream(), root)
        assertEquals(2, result.getOrThrow().size)
        assertEquals("sample fixture", File(root, "moonshine/tokens.txt").readText())
    }

    @Test fun rejectsTraversalDuplicateAndTruncatedData() {
        val malicious = listOf(
            archive("ok.txt", "../escape.txt"),
            archive("same.txt", "same.txt"),
            archive("ok.txt", ".ready"),
            archive("ok.txt").let { it.copyOf(it.size / 2) },
            archive()
        )
        for (data in malicious) {
            val root = tmp.newFolder()
            assertTrue(TarBz2SecurityValidator.extractSafely(data.inputStream(), root).isFailure)
            assertTrue(root.listFiles()!!.isEmpty())
            assertFalse(File(root.parentFile, "escape.txt").exists())
        }
    }

    @Test fun rejectsLinksAndExpansionLimit() {
        val bytes = ByteArrayOutputStream()
        BZip2CompressorOutputStream(bytes).use { bz ->
            TarArchiveOutputStream(bz).use { tar ->
                val entry = TarArchiveEntry("link", TarConstants.LF_SYMLINK)
                entry.linkName = "../escape"
                tar.putArchiveEntry(entry)
                tar.closeArchiveEntry()
            }
        }
        val root = tmp.newFolder()
        assertTrue(TarBz2SecurityValidator.extractSafely(bytes.toByteArray().inputStream(), root).isFailure)
        assertTrue(TarBz2SecurityValidator.extractSafely(archive("a").inputStream(), root, 100).isFailure)
        assertTrue(root.listFiles()!!.isEmpty())
    }

    @Test fun cancellationPropagatesAndNonemptyRootRemainsUntouched() {
        val root = tmp.newFolder()
        val input = archive("a")
        try {
            TarBz2SecurityValidator.extractSafely(input.inputStream(), root) {
                throw CancellationException("cancel")
            }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            assertTrue(root.listFiles()!!.isEmpty())
        }
        val existing = File(root, "existing").apply { writeText("keep") }
        assertTrue(TarBz2SecurityValidator.extractSafely(input.inputStream(), root).isFailure)
        assertEquals("keep", existing.readText())
    }

    @Test fun entryLimitIsEnforced() {
        val root = tmp.newFolder()
        val input = archive(*(0..128).map { "entry$it" }.toTypedArray())
        assertTrue(TarBz2SecurityValidator.extractSafely(input.inputStream(), root).isFailure)
        assertTrue(root.listFiles()!!.isEmpty())
    }
}
