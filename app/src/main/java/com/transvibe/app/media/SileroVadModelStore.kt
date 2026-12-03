package com.transvibe.app.media

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Auxiliary model, deliberately separate from the eight selectable ASR models. */
class SileroVadModelStore(private val context: Context) {
    companion object {
        const val NAME = "silero_vad.onnx"
        const val SIZE = 643_854L
        const val SHA256 = "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6"
        const val DOWNLOAD_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/" + NAME

        internal fun verifyFile(file: File, expectedSize: Long = SIZE, expectedSha: String = SHA256): Boolean {
            if (!file.isFile || file.length() != expectedSize) return false
            val sha = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    sha.update(buffer, 0, n)
                }
            }
            return sha.digest().joinToString("") { "%02x".format(it) }.equals(expectedSha, ignoreCase = true)
        }
    }

    val modelFile = File(context.filesDir, "aux_models/vad/$NAME")
    private val transferLock = Mutex()
    fun isVerified(): Boolean = runCatching { verifyFile(modelFile) }.getOrDefault(false)

    suspend fun install(uri: Uri?, onProgress: (Long) -> Unit, smokeTest: (File) -> Unit): Result<Unit> =
        withContext(Dispatchers.IO) {
            transferLock.withLock {
                val dir = checkNotNull(modelFile.parentFile)
                if (!dir.isDirectory && !dir.mkdirs()) return@withLock Result.failure(IllegalStateException("Cannot create VAD directory"))
                val staged = File.createTempFile("silero-", ".part", dir)
                try {
                    val coroutine = currentCoroutineContext()
                    val copy: (InputStream) -> Unit = { input ->
                        staged.outputStream().use { output ->
                            val buffer = ByteArray(32 * 1024)
                            var total = 0L
                            while (true) {
                                coroutine.ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                total += read
                                require(total <= SIZE) { "Silero model exceeds expected size" }
                                output.write(buffer, 0, read)
                                onProgress(total)
                            }
                        }
                    }
                    if (uri == null) {
                        download(copy)
                    } else {
                        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                        require(name == NAME) { "Select the original $NAME file" }
                        checkNotNull(context.contentResolver.openInputStream(uri)) { "Cannot open Silero file" }.use(copy)
                    }
                    require(verifyFile(staged)) { "Silero model size or SHA-256 mismatch" }
                    coroutine.ensureActive()
                    smokeTest(staged)
                    coroutine.ensureActive()
                    Files.move(staged.toPath(), modelFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                    Result.success(Unit)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Result.failure(error)
                } catch (error: LinkageError) {
                    Result.failure(error)
                } finally {
                    staged.delete()
                }
            }
        }

    private fun download(copy: (InputStream) -> Unit) {
        var url = URL(DOWNLOAD_URL)
        repeat(6) {
            require(url.protocol == "https" && url.userInfo == null && (
                url.host == "github.com" || url.host == "release-assets.githubusercontent.com" ||
                    url.host == "objects.githubusercontent.com"
                )) { "Untrusted Silero download redirect" }
            val conn = url.openConnection() as HttpsURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                when (val status = conn.responseCode) {
                    200 -> {
                        val length = conn.contentLengthLong
                        require(length < 0 || length == SIZE) { "Unexpected Silero download length" }
                        conn.inputStream.use(copy)
                        return
                    }
                    301, 302, 303, 307, 308 -> {
                        url = URL(url, checkNotNull(conn.getHeaderField("Location")))
                    }
                    else -> error("Silero download HTTP $status")
                }
            } finally {
                conn.disconnect()
            }
        }
        error("Too many Silero download redirects")
    }
}
