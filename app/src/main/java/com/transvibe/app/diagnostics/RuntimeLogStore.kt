package com.transvibe.app.diagnostics

import java.io.File
import java.io.IOException

internal enum class RuntimeEvent {
    APP_START, PROCESS_START, PROCESS_END, PROCESS_FAILURE, RESOURCES,
    ASR_INPUT, ASR_RESULT, ASR_SUMMARY, VAD_SUMMARY, TRANSLATION_FAILURE,
    TRANSLATION_SUMMARY, MOONSHINE_RETRY, MOONSHINE_FAILURE, ASR_LANGUAGE_RETRY, VAD_MODE,
    STAGE_SUMMARY, JOB_CONFIG, VAD_WINDOW, TRANSLATION_STEP, RANGE_COMMITTED
}

/** Bounded private storage for audited structured events only. */
internal class RuntimeLogStore(
    private val directory: File,
    private val maxFileBytes: Int = 1024 * 1024,
    private val clock: () -> Long = System::currentTimeMillis
) {
    init { require(maxFileBytes >= 1024) }
    private val current = File(directory, "current.txt")
    private val previous = File(directory, "previous.txt")
    private val detailFlag = File(directory, "detailed.enabled")
    private val rotationFlag = File(directory, "history.truncated")
    private val fieldsPattern = Regex("[A-Za-z][A-Za-z0-9_]*=[A-Za-z0-9_.+-]{1,96}( [A-Za-z][A-Za-z0-9_]*=[A-Za-z0-9_.+-]{1,96})*")

    private fun prepare() {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Diagnostic directory unavailable")
    }

    @Synchronized
    fun detailed(): Boolean = detailFlag.isFile

    @Synchronized
    fun setDetailed(enabled: Boolean) {
        prepare()
        if (enabled) detailFlag.writeText("1")
        else if (detailFlag.exists() && !detailFlag.delete()) throw IOException("Cannot change diagnostic setting")
    }

    @Synchronized
    fun append(event: RuntimeEvent, fields: String = "", detailedOnly: Boolean = false) {
        if (detailedOnly && !detailed()) return
        require(fields.length <= 4096 && (fields.isEmpty() || fieldsPattern.matches(fields)))
        val line = "${clock()} ${event.name}" + (if (fields.isEmpty()) "" else " $fields") + "\n"
        val bytes = line.toByteArray(Charsets.UTF_8)
        require(bytes.size <= maxFileBytes)
        prepare()
        if (current.length() + bytes.size > maxFileBytes) {
            if (previous.exists()) {
                rotationFlag.writeText("1")
                if (!previous.delete()) throw IOException("Cannot rotate diagnostics")
            }
            if (!current.renameTo(previous)) throw IOException("Cannot rotate diagnostics")
        }
        current.appendBytes(bytes)
    }

    @Synchronized
    fun historyTruncated(): Boolean = rotationFlag.isFile

    @Synchronized
    fun snapshot(): String = buildString {
        for (file in listOf(previous, current)) {
            if (file.isFile) java.io.RandomAccessFile(file, "r").use { reader ->
                val size = minOf(reader.length(), maxFileBytes.toLong()).toInt()
                reader.seek(reader.length() - size)
                val bytes = ByteArray(size)
                reader.readFully(bytes)
                append(bytes.toString(Charsets.UTF_8))
            }
        }
    }

    @Synchronized
    fun clear() {
        for (file in listOf(previous, current, rotationFlag)) {
            if (file.exists() && !file.delete()) throw IOException("Cannot clear diagnostics")
        }
    }
}
