package com.scrollmeter.app.tracking

data class Foreground(val packageId: String, val windowId: Int)

class ForegroundTracker {
    var current: Foreground? = null
        private set
    private var hasWindow = false
    private var lastWindowTime = 0L

    fun window(packageId: String, windowId: Int, time: Long) {
        if (time < lastWindowTime) return
        lastWindowTime = time
        hasWindow = true
        current = SupportedApps.byPackage[packageId]?.let { Foreground(packageId, windowId) }
    }

    fun scroll(packageId: String, windowId: Int, time: Long): Boolean {
        if (time < lastWindowTime) return false
        if (!hasWindow && packageId in SupportedApps.byPackage) window(packageId, windowId, time)
        return current == Foreground(packageId, windowId)
    }

    fun reset(blockScrollRecovery: Boolean) {
        current = null
        hasWindow = blockScrollRecovery
        lastWindowTime = 0L
    }
}
