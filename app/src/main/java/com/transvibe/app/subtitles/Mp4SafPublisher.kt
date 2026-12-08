package com.transvibe.app.subtitles

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal object Mp4SafPublisher {
    suspend fun publish(resolver: ContentResolver, source: Uri, destination: Uri, cache: File) =
        withContext(Dispatchers.IO) {
            require(destination.scheme == ContentResolver.SCHEME_CONTENT) { "MP4_SAF_REQUIRED" }
            val sourceIdentity = resolver.canonicalize(source) ?: source
            val targetIdentity = resolver.canonicalize(destination) ?: destination
            require(source != destination && sourceIdentity != targetIdentity) {
                "MP4_SOURCE_DESTINATION_CONFLICT"
            }
            val expected = cache.length()
            check(cache.isFile && expected > 0L) { "MP4_EMPTY_OUTPUT" }
            // No truncating mode. Reject nonempty or unmeasurable destinations before writing.
            val descriptor = checkNotNull(resolver.openFileDescriptor(destination, "rw")) {
                "MP4_DESTINATION_UNAVAILABLE"
            }
            descriptor.use { fd ->
                Mp4PublicationPolicy.requireNewDestination(
                    sourceIdentity.toString(), targetIdentity.toString(), fd.statSize)
                var copied = 0L
                // Duplicate the descriptor for the stream so fd remains usable for verification.
                ParcelFileDescriptor.AutoCloseOutputStream(ParcelFileDescriptor.dup(fd.fileDescriptor)).use { output ->
                    cache.inputStream().buffered().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            copied += count
                        }
                        output.flush()
                    }
                }
                ensureActive()
                Mp4PublicationPolicy.requireComplete(expected, copied, fd.statSize)
            }
        }
}
