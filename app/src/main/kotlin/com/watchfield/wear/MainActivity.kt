package com.watchfield.wear

import android.os.Bundle
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.viewmodel.compose.viewModel
import com.watchfield.wear.input.WatchInputBus
import com.watchfield.wear.state.WatchFieldViewModel
import com.watchfield.wear.ui.WatchFieldApp
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: WatchFieldViewModel = viewModel()
            WatchFieldApp(
                viewModel = vm,
                onKeepScreenOnChanged = { keepOn ->
                    if (keepOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                },
            )
        }
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_SCROLL && ev.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
            val axis = ev.getAxisValue(MotionEvent.AXIS_SCROLL)
            if (axis != 0f) {
                // Clockwise bezel notch yields negative AXIS_SCROLL -> +1 step (next)
                val magnitude = abs(axis).roundToInt().coerceAtLeast(1)
                val steps = if (axis < 0f) magnitude else -magnitude
                Log.d("WatchFieldRotary", "Bezel AXIS_SCROLL=$axis -> steps=$steps")
                WatchInputBus.emitRotaryStep(steps)
                return true
            }
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_STEM_1,
            KeyEvent.KEYCODE_STEM_2,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER -> {
                WatchInputBus.emitClick()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }
}
