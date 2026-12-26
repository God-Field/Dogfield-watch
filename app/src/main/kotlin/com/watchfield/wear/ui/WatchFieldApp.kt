package com.watchfield.wear.ui

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalView
import androidx.wear.compose.material3.AppScaffold
import com.watchfield.wear.input.RotaryDetentAccumulator
import com.watchfield.wear.input.WatchInputBus
import com.watchfield.wear.input.WatchInputEvent
import com.watchfield.wear.state.WatchFieldUiState
import com.watchfield.wear.state.WatchFieldViewModel
import com.watchfield.wear.state.WatchScreen

@Composable
fun WatchFieldApp(
    viewModel: WatchFieldViewModel,
    onKeepScreenOnChanged: (Boolean) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsState()
    val focusRequester = remember { FocusRequester() }
    val accumulator = remember(state.bezelSensitivityPx) {
        RotaryDetentAccumulator(thresholdPx = state.bezelSensitivityPx)
    }
    val view = LocalView.current

    LaunchedEffect(state.screen) {
        onKeepScreenOnChanged(
            state.screen == WatchScreen.BATTLE ||
                state.screen == WatchScreen.MATCHMAKING ||
                state.screen == WatchScreen.LOBBY,
        )
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(
        state.showNameEditor,
        state.showRoomPasswordModal,
        state.apocalypsePickerTarget,
        state.showTrainingSetup,
        state.showTargetPicker,
        state.buyOfferModal != null,
        state.exchangeModal != null,
        state.showLeaveConfirm,
        state.showBattleLog,
    ) {
        if (!state.showNameEditor && !state.showRoomPasswordModal) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    LaunchedEffect(Unit) {
        WatchInputBus.events.collect { event ->
            if (event is WatchInputEvent.RotaryStep && viewModel.uiState.value.hapticsEnabled) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            viewModel.onInputEvent(event)
        }
    }

    BackHandler(
        enabled = state.screen != WatchScreen.HOME ||
            state.showNameEditor ||
            state.showRoomPasswordModal ||
            state.apocalypsePickerTarget != null ||
            state.showTrainingSetup ||
            state.showTargetPicker ||
            state.showBattleLog ||
            state.showLeaveConfirm,
    ) {
        viewModel.handleBack()
    }

    AppScaffold(timeText = {}) {
        WatchFieldContent(
            state = state,
            viewModel = viewModel,
            modifier = Modifier
                .fillMaxSize()
                .background(WatchFieldColors.Abyss)
                .onRotaryScrollEvent { event ->
                    val steps = accumulator.onDelta(event.verticalScrollPixels)
                    if (steps != 0) {
                        if (state.hapticsEnabled) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        viewModel.handleRotary(steps)
                    }
                    true
                }
                .focusRequester(focusRequester)
                .focusable(),
        )
    }
}

@Composable
fun WatchFieldContent(
    state: WatchFieldUiState,
    viewModel: WatchFieldViewModel,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.background(WatchFieldColors.Abyss)) {
        when (state.screen) {
            WatchScreen.HOME -> HomeScreen(state = state, viewModel = viewModel)
            WatchScreen.MATCHMAKING -> MatchmakingScreen(state = state, viewModel = viewModel)
            WatchScreen.LOBBY -> LobbyScreen(state = state, viewModel = viewModel)
            WatchScreen.BATTLE -> BattleScreen(state = state, viewModel = viewModel)
            WatchScreen.SETTINGS -> SettingsScreen(state = state, viewModel = viewModel)
        }

        // Priority-ordered modals
        when {
            state.showNameEditor -> NameEditModal(state = state, viewModel = viewModel)
            state.showRoomPasswordModal -> RoomPasswordModal(state = state, viewModel = viewModel)
            state.apocalypsePickerTarget != null -> ApocalypsePickerModal(state = state, viewModel = viewModel)
            state.showTrainingSetup -> TrainingSetupModal(state = state, viewModel = viewModel)
            state.showTargetPicker -> TargetPickerModal(state = state, viewModel = viewModel)
            state.buyOfferModal != null -> BuyOfferModal(modal = state.buyOfferModal, viewModel = viewModel)
            state.exchangeModal != null -> ExchangeModal(modal = state.exchangeModal, viewModel = viewModel)
            state.showLeaveConfirm -> LeaveConfirmOverlay(stayFocused = state.leaveConfirmStayFocused, viewModel = viewModel)
            state.showBattleLog -> BattleLogOverlay(state = state, viewModel = viewModel)
        }
    }
}
