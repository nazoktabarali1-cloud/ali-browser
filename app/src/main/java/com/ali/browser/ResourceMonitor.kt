package com.ali.browser

import android.app.ActivityManager
import android.content.Context
import android.net.TrafficStats
import android.os.Process

data class ResourceSnapshot(
    val appHeapUsedMb: Float,
    val appHeapMaxMb: Float,
    val deviceAvailRamMb: Long,
    val deviceTotalRamMb: Long,
    val rxTotalBytes: Long,
    val txTotalBytes: Long,
    val rxSpeedBytesPerSec: Long,
    val txSpeedBytesPerSec: Long
)

object ResourceMonitor {
    private var lastRxBytes: Long = -1L
    private var lastTxBytes: Long = -1L
    private var lastTimestampMs: Long = 0L

    fun sample(context: Context): ResourceSnapshot {
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024f * 1024f)
        val maxMb = rt.maxMemory() / (1024f * 1024f)

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val uid = Process.myUid()
        val rawRx = TrafficStats.getUidRxBytes(uid)
        val rawTx = TrafficStats.getUidTxBytes(uid)
        val rx = if (rawRx == TrafficStats.UNSUPPORTED.toLong()) 0L else rawRx
        val tx = if (rawTx == TrafficStats.UNSUPPORTED.toLong()) 0L else rawTx

        val now = System.currentTimeMillis()
        var rxSpeed = 0L
        var txSpeed = 0L
        if (lastRxBytes >= 0L && lastTxBytes >= 0L && now > lastTimestampMs) {
            val dtSec = (now - lastTimestampMs) / 1000.0
            if (dtSec > 0.1) {
                rxSpeed = ((rx - lastRxBytes).coerceAtLeast(0L) / dtSec).toLong()
                txSpeed = ((tx - lastTxBytes).coerceAtLeast(0L) / dtSec).toLong()
            }
        }
        lastRxBytes = rx
        lastTxBytes = tx
        lastTimestampMs = now

        return ResourceSnapshot(
            appHeapUsedMb = usedMb,
            appHeapMaxMb = maxMb,
            deviceAvailRamMb = memInfo.availMem / (1024L * 1024L),
            deviceTotalRamMb = memInfo.totalMem / (1024L * 1024L),
            rxTotalBytes = rx,
            txTotalBytes = tx,
            rxSpeedBytesPerSec = rxSpeed,
            txSpeedBytesPerSec = txSpeed
        )
    }

    fun requestMemoryCleanup(tabManager: TabManager): Int {
        var sleptCount = 0
        val activeId = tabManager.activeTabId.value
        val secondaryId = if (tabManager.splitScreenEnabled.value) tabManager.secondaryTabId.value else null
        tabManager.tabs.forEach { t ->
            if (!t.isSleeping && !t.isPinned && t.id != activeId && t.id != secondaryId) {
                tabManager.toggleSleep(t.id)
                sleptCount++
            }
        }
        System.gc()
        return sleptCount
    }
}
