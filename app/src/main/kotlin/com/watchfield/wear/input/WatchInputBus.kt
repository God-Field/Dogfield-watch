package com.watchfield.wear.input

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed interface WatchInputEvent {
    data object Click : WatchInputEvent
    data object Back : WatchInputEvent
    data class RotaryStep(val delta: Int) : WatchInputEvent
}

object WatchInputBus {
    private val _events = MutableSharedFlow<WatchInputEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<WatchInputEvent> = _events.asSharedFlow()

    fun emitClick() {
        _events.tryEmit(WatchInputEvent.Click)
    }

    fun emitBack() {
        _events.tryEmit(WatchInputEvent.Back)
    }

    fun emitRotaryStep(delta: Int) {
        if (delta != 0) {
            _events.tryEmit(WatchInputEvent.RotaryStep(delta))
        }
    }
}
