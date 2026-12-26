package com.watchfield.wear.input

/**
 * Converts continuous Compose rotary scroll pixels into discrete bezel detents.
 * Calibrated for Samsung Galaxy Watch 8 Classic rotating bezel (~48px per physical notch).
 */
class RotaryDetentAccumulator(
    private val thresholdPx: Float = 48f,
    private val idleResetMs: Long = 250L,
    private val timeProviderMs: () -> Long = { System.currentTimeMillis() },
) {
    private var accumulated = 0f
    private var lastEventMs = 0L

    fun onDelta(deltaPixels: Float): Int {
        if (deltaPixels == 0f) return 0
        val now = timeProviderMs()
        if (lastEventMs != 0L && now - lastEventMs > idleResetMs) {
            accumulated = 0f
        }
        lastEventMs = now
        accumulated += deltaPixels
        val steps = (accumulated / thresholdPx).toInt()
        if (steps != 0) {
            accumulated -= steps * thresholdPx
        }
        return steps
    }

    fun reset() {
        accumulated = 0f
        lastEventMs = 0L
    }
}
