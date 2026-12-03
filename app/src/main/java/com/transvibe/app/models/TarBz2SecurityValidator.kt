package com.transvibe.app.models

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException

/** Extract only ordinary files/directories into a fresh private staging directory.
 * No model data is included in the application. */
object TarBz2SecurityValidator {
    private const val MAX_ENTRIES = 128
    private const val MAX_EXPANDED_BYTES = 1_500_000_000L
    private const val MAX_PATH_LENGTH = 512

    fun extractSafely(
        source: InputStream,
        targetRoot: File,
        maxExpandedBytes: Long = MAX_EXPANDED_BYTES,
        checkCancelled: () -> Unit = {}
    ): Result<List<File>> {
        var ownsStaging = false
        return try {
            require(maxExpandedBytes in 1..MAX_EXPANDED_BYTES)
            require(targetRoot.isDirectory && targetRoot.list()?.isEmpty() == true) {
                "TAR extraction requires an empty private staging directory"
            }
            val root = targetRoot.canonicalFile
            ownsStaging = true
            val names = mutableSetOf<String>()
            val files = mutableListOf<File>()
            var count = 0
            var totalFileBytes = 0L
            BZip2CompressorInputStream(source.buffered(), false).use { bz ->
                // Bound all expanded bytes, including TAR headers and metadata.
                val bounded = object : FilterInputStream(bz) {
                    private var countBytes = 0L
                    private fun account(n: Long) {
                        if (n > 0) {
                            checkCancelled()
                            countBytes += n
                            if (countBytes > maxExpandedBytes) throw IOException("TAR expanded byte limit exceeded")
                        }
                    }
                    override fun read(): Int = super.read().also { if (it >= 0) account(1) }
                    override fun read(b: ByteArray, off: Int, len: Int): Int =
                        super.read(b, off, len).also { account(it.toLong()) }
                    override fun skip(n: Long): Long {
                        val bytes = ByteArray(8192)
                        var remaining = n
                        while (remaining > 0) {
                            val read = read(bytes, 0, minOf(remaining, bytes.size.toLong()).toInt())
                            if (read < 0) break
                            remaining -= read
                        }
                        return n - remaining
                    }
                }
                TarArchiveInputStream(bounded).use { tar ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        checkCancelled()
                        val entry = tar.nextTarEntry ?: break
                        require(++count <= MAX_ENTRIES) { "TAR entry limit exceeded" }
                        require(entry.isCheckSumOK && !entry.isSparse && !entry.isSymbolicLink &&
                            !entry.isLink && (entry.isDirectory || entry.isFile) &&
                            tar.canReadEntryData(entry)) { "Unsupported or unsafe TAR entry" }
                        val name = entry.name.removeSuffix("/")
                        val parts = name.split('/')
                        require(name.isNotEmpty() && name.length <= MAX_PATH_LENGTH &&
                            !name.contains('\\') && !name.contains(':') &&
                            parts.all { it.isNotEmpty() && it != "." && it != ".." &&
                                !it.startsWith('.') && it.none { ch -> ch.isISOControl() } }) {
                            "Unsafe TAR entry path"
                        }
                        require(names.add(name)) { "Duplicate TAR entry" }
                        val dest = File(root, name).canonicalFile
                        require(dest.path.startsWith(root.path + File.separator)) { "TAR path escapes staging" }
                        if (entry.isDirectory) {
                            require(entry.size == 0L && (dest.isDirectory || dest.mkdirs())) {
                                "Invalid TAR directory"
                            }
                        } else {
                            require(entry.size >= 0 && entry.size <= maxExpandedBytes - totalFileBytes) {
                                "TAR payload exceeds limit"
                            }
                            require(dest.parentFile?.let { it.isDirectory || it.mkdirs() } == true &&
                                dest.createNewFile()) { "TAR file collision" }
                            var remaining = entry.size
                            dest.outputStream().buffered().use { output ->
                                while (remaining > 0) {
                                    checkCancelled()
                                    val n = tar.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
                                    if (n <= 0) throw IOException("Truncated TAR entry")
                                    output.write(buffer, 0, n)
                                    remaining -= n
                                    totalFileBytes += n
                                }
                            }
                            files.add(dest)
                        }
                    }
                    // Finish decompression so BZip2 integrity checks are not bypassed.
                    while (true) {
                        checkCancelled()
                        val n = bounded.read(buffer)
                        if (n < 0) break
                        require((0 until n).all { buffer[it] == 0.toByte() }) { "Unexpected data after TAR end" }
                    }
                }
            }
            require(files.isNotEmpty()) { "Empty TAR archive" }
            Result.success(files)
        } catch (cancelled: CancellationException) {
            if (ownsStaging) targetRoot.listFiles()?.forEach { it.deleteRecursively() }
            throw cancelled
        } catch (e: Exception) {
            if (ownsStaging) targetRoot.listFiles()?.forEach { it.deleteRecursively() }
            Result.failure(e)
        }
    }
}
