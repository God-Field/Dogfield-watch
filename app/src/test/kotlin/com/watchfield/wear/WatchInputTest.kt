package com.watchfield.wear

import android.view.KeyEvent
import com.watchfield.wear.input.RotaryDetentAccumulator
import com.watchfield.wear.input.WatchInputBus
import com.watchfield.wear.input.WatchInputEvent
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w214dp-h214dp-round-327dpi")
class WatchInputTest {
    @Test
    fun `rotary detent accumulator converts 48px notches cleanly`() {
        var now = 1000L
        val acc = RotaryDetentAccumulator(thresholdPx = 48f, idleResetMs = 250L) { now }
        assertEquals(0, acc.onDelta(20f))
        assertEquals(1, acc.onDelta(30f)) // 50f -> 1 step, 2f residual
        assertEquals(-1, acc.onDelta(-52f)) // -50f -> -1 step
        now += 400L // idle reset clears residual
        assertEquals(0, acc.onDelta(47f))
        assertEquals(1, acc.onDelta(2f))
    }

    @Test
    fun `MainActivity maps STEM_1 and DPAD_CENTER to Click`() = runBlocking {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val firstClick = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(2_000) { WatchInputBus.events.first { it == WatchInputEvent.Click } }
        }
        assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_STEM_1, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_STEM_1)))
        assertEquals(WatchInputEvent.Click, firstClick.await())

        val secondClick = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(2_000) { WatchInputBus.events.first { it == WatchInputEvent.Click } }
        }
        assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)))
        assertEquals(WatchInputEvent.Click, secondClick.await())
    }
}
