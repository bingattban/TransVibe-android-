package com.transvibe.app.platform

import android.app.ActivityManager
import android.content.Context
import com.transvibe.app.processing.ProcessingResourceSnapshot

/** Device snapshots are numeric only. Unsupported readings use conservative defaults. */
class ProcessingResourceMonitor(private val context: Context, private val thermal: ThermalMonitor) {
    fun thermalStatus(): Int = runCatching { thermal.currentThermalStatus() }.getOrDefault(0)

    fun snapshot(): ProcessingResourceSnapshot {
        val info = runCatching {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
        }.getOrNull()
        return ProcessingResourceSnapshot(
            availableProcessors = Runtime.getRuntime().availableProcessors(),
            availableRamMb = info?.availMem?.div(1024L * 1024L),
            lowMemory = info?.lowMemory ?: false,
            thermalStatus = thermalStatus()
        )
    }
}
