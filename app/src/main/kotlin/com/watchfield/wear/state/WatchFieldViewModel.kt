package com.watchfield.wear.state

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.watchfield.protocol.BattleEvent
import com.watchfield.protocol.BattleRules
import com.watchfield.protocol.Category
import com.watchfield.protocol.CommandMode
import com.watchfield.protocol.CommandPayload
import com.watchfield.protocol.CommandSelectionContext
import com.watchfield.protocol.Curse
import com.watchfield.protocol.GameConstants
import com.watchfield.protocol.GameMode
import com.watchfield.protocol.GameState
import com.watchfield.protocol.GodFieldClient
import com.watchfield.protocol.Guardian
import com.watchfield.protocol.IncomingAttackContext
import com.watchfield.protocol.ItemCatalog
import com.watchfield.protocol.ItemDefinition
import com.watchfield.protocol.ItemElement
import com.watchfield.protocol.ItemSlot
import com.watchfield.protocol.PlayerStatus
import com.watchfield.protocol.RoomState
import com.watchfield.protocol.ServerAdapterRegistry
import com.watchfield.protocol.ServerKind
import com.watchfield.protocol.ServerProfile
import com.watchfield.protocol.Team
import com.watchfield.protocol.TurnPhase
import com.watchfield.wear.audio.WatchSoundPlayer
import com.watchfield.wear.input.WatchInputEvent
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class WatchFieldViewModel(application: Application) : AndroidViewModel(application) {
    val catalog: ItemCatalog = ItemCatalog.default
    private val registry = ServerAdapterRegistry()
    private val prefs = application.getSharedPreferences("watchfield_prefs", Context.MODE_PRIVATE)
    private val soundPlayer = WatchSoundPlayer(application)

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<WatchFieldUiState> = _uiState.asStateFlow()

    private var client: GodFieldClient? = null
    private var roomWatchJob: Job? = null
    private var keepAliveJob: Job? = null
    private var playbackJob: Job? = null
    private val pendingSnapshots = ArrayDeque<RoomState>()
    private var activePlaybackRoom: RoomState? = null
    private var playbackStepCounter = 0
    private var lastCommittedUpdateCount: Int? = null
    private var lastEnqueuedUpdateCount: Int? = null
    private var logCounter = 0

    internal data class PlaybackFrame(
        val playback: BattlePlaybackState,
        val displayMe: PlayerStatus?,
        val displayOpp: PlayerStatus?,
        val displayPlayers: List<PlayerStatus>? = null,
        val soundName: String? = null,
        val focusHandIndex: Int? = null,
    )

    init {
        refreshUserCounts()
    }

    private fun loadInitialState(): WatchFieldUiState {
        val useCustom = prefs.getBoolean("use_custom_server", false)
        val customUrl = prefs.getString("custom_server_url", "http://10.0.2.2:8787")
            ?: "http://10.0.2.2:8787"
        val name = prefs.getString("prophet_name", "WatchProphet") ?: "WatchProphet"
        val savedRoomPassword = prefs.getString("room_password", "") ?: ""
        val savedBotCount = prefs.getInt("training_bot_count", 1).coerceIn(1, 8)
        val savedTiebreakRaw = prefs.getInt("training_tiebreak_gf", 100)
        val savedTiebreak: Int? = if (savedTiebreakRaw < 0) null else savedTiebreakRaw
        val haptics = prefs.getBoolean("haptics_enabled", true)
        val sfx = prefs.getBoolean("sfx_enabled", true)
        val sensitivity = prefs.getFloat("bezel_sensitivity_px", 48f)
        val profile = if (useCustom) {
            ServerProfile.customDogfield(customUrl, "Custom Dogfield")
        } else {
            ServerProfile.GODFIELD_NET
        }
        return WatchFieldUiState(
            prophetName = name,
            roomPasswordDraft = savedRoomPassword,
            trainingBotCount = savedBotCount,
            trainingTiebreakGF = savedTiebreak,
            selectedProfile = profile,
            customServerUrl = customUrl,
            hapticsEnabled = haptics,
            sfxEnabled = sfx,
            bezelSensitivityPx = sensitivity,
        )
    }

    private fun ensureClient(): GodFieldClient {
        val desired = _uiState.value.selectedProfile
        val existing = client
        if (existing != null && existing.profile == desired) return existing
        existing?.close()
        return GodFieldClient(registry.createTransport(desired)).also { client = it }
    }

    fun refreshUserCounts() {
        viewModelScope.launch {
            runCatching {
                val c = ensureClient()
                c.connect()
                val counts = c.fetchUserCounts()
                val rating = runCatching { GameConstants.BASE_RATING + c.getDuelRecord().rating }
                    .getOrDefault(GameConstants.BASE_RATING)
                counts to rating
            }.onSuccess { (counts, rating) ->
                _uiState.update {
                    it.copy(
                        userCounts = counts,
                        duelRating = rating,
                        isConnected = true,
                        errorBanner = null,
                    )
                }
            }.onFailure {
                _uiState.update { it.copy(isConnected = false) }
            }
        }
    }

    fun onInputEvent(event: WatchInputEvent) {
        when (event) {
            is WatchInputEvent.RotaryStep -> handleRotary(event.delta)
            WatchInputEvent.Click -> handleClick()
            WatchInputEvent.Back -> handleBack()
        }
    }

    fun handleRotary(delta: Int) {
        if (delta == 0) return
        val s = _uiState.value

        // Modal priority stack
        if (s.showNameEditor) {
            val next = ((s.nameEditorFocusIndex + delta) % 3 + 3) % 3
            _uiState.update { it.copy(nameEditorFocusIndex = next) }
            return
        }
        if (s.showRoomPasswordModal) {
            val next = ((s.roomPasswordFocusIndex + delta) % 3 + 3) % 3
            _uiState.update { it.copy(roomPasswordFocusIndex = next) }
            return
        }
        if (s.apocalypsePickerTarget != null) {
            val next = ((s.apocalypsePickerFocusIndex + delta) % 6 + 6) % 6
            _uiState.update { it.copy(apocalypsePickerFocusIndex = next) }
            return
        }
        if (s.showTrainingSetup) {
            adjustTrainingBotCount(delta)
            return
        }
        if (s.showTargetPicker) {
            val players = s.targetPickerPlayers
            if (players.isNotEmpty()) {
                val next = ((s.targetPickerFocusIndex + delta) % players.size + players.size) % players.size
                _uiState.update { it.copy(targetPickerFocusIndex = next) }
            }
            return
        }
        if (s.buyOfferModal != null) {
            _uiState.update { state ->
                val modal = state.buyOfferModal ?: return@update state
                val canAfford = modal.myCp >= modal.offeredItem.price
                state.copy(buyOfferModal = modal.copy(focusBuy = if (canAfford) !modal.focusBuy else false))
            }
            return
        }
        if (s.exchangeModal != null) {
            rotateExchange(s.exchangeModal, delta)
            return
        }
        if (s.showLeaveConfirm) {
            _uiState.update { it.copy(leaveConfirmStayFocused = !it.leaveConfirmStayFocused) }
            return
        }
        if (s.showBattleLog) {
            val maxIdx = (s.battleLog.size - 1).coerceAtLeast(0)
            _uiState.update {
                it.copy(battleLogScrollIndex = (it.battleLogScrollIndex + delta).coerceIn(0, maxIdx))
            }
            return
        }

        when (s.screen) {
            WatchScreen.HOME -> {
                val nextStep = s.homeCarouselStep + delta
                val nextMode = ((nextStep % 3) + 3) % 3
                _uiState.update {
                    it.copy(
                        homeCarouselStep = nextStep,
                        homeFocusIndex = nextMode,
                    )
                }
            }
            WatchScreen.MATCHMAKING -> Unit
            WatchScreen.LOBBY -> {
                val valid = focusableLobbyIndices(s)
                if (valid.isNotEmpty()) {
                    val currentPos = valid.indexOf(s.lobbyFocusIndex).takeIf { it >= 0 } ?: 0
                    val nextPos = ((currentPos + delta) % valid.size + valid.size) % valid.size
                    _uiState.update { it.copy(lobbyFocusIndex = valid[nextPos]) }
                }
            }
            WatchScreen.SETTINGS -> _uiState.update {
                it.copy(settingsFocusIndex = (it.settingsFocusIndex + delta).coerceIn(0, 5))
            }
            WatchScreen.BATTLE -> {
                val valid = focusableBattleIndices(s)
                if (valid.isNotEmpty()) {
                    val currentPos = valid.indexOf(s.handFocusIndex).takeIf { it >= 0 }
                        ?: valid.indexOfFirst { it >= s.handFocusIndex }.takeIf { it >= 0 }
                        ?: valid.lastIndex
                    val nextPos = ((currentPos + delta) % valid.size + valid.size) % valid.size
                    _uiState.update {
                        it.copy(handFocusIndex = valid[nextPos])
                    }
                }
            }
        }
    }

    fun handleClick() {
        val s = _uiState.value

        if (s.showNameEditor) {
            when (s.nameEditorFocusIndex) {
                0 -> {
                    playSfx("click")
                    _uiState.update { it.copy(nameEditorKeyboardTick = it.nameEditorKeyboardTick + 1) }
                }
                1 -> {
                    playSfx("click")
                    saveNameEditor()
                }
                else -> {
                    playSfx("cancel-item")
                    closeNameEditor()
                }
            }
            return
        }
        if (s.showRoomPasswordModal) {
            when (s.roomPasswordFocusIndex) {
                0 -> {
                    playSfx("click")
                    _uiState.update { it.copy(roomPasswordKeyboardTick = it.roomPasswordKeyboardTick + 1) }
                }
                1 -> {
                    playSfx("click")
                    submitRoomPassword()
                }
                else -> {
                    playSfx("cancel-item")
                    closeRoomPasswordModal()
                }
            }
            return
        }
        if (s.apocalypsePickerTarget != null) {
            selectApocalypseOption(apocalypseOptions[s.apocalypsePickerFocusIndex.coerceIn(0, apocalypseOptions.lastIndex)])
            return
        }
        if (s.showTrainingSetup) {
            playSfx("click")
            startCustomTraining()
            return
        }
        if (s.showTargetPicker) {
            val target = s.targetPickerPlayers.getOrNull(s.targetPickerFocusIndex)
            if (target != null && !target.dead) {
                selectTarget(target.id)
            } else {
                playSfx("alert")
            }
            return
        }
        if (s.buyOfferModal != null) {
            submitBuyOffer(s.buyOfferModal.focusBuy)
            return
        }
        if (s.exchangeModal != null) {
            clickExchange(s.exchangeModal)
            return
        }
        if (s.showLeaveConfirm) {
            if (s.leaveConfirmStayFocused) {
                _uiState.update { it.copy(showLeaveConfirm = false) }
            } else {
                leaveCurrentRoom()
            }
            return
        }
        if (s.showBattleLog) {
            _uiState.update { it.copy(showBattleLog = false) }
            return
        }

        when (s.screen) {
            WatchScreen.HOME -> {
                playSfx("click")
                when (s.homeModeIndex) {
                    0 -> startRoyalDuel()
                    1 -> openRoomPasswordModal()
                    else -> openTrainingSetup()
                }
            }
            WatchScreen.MATCHMAKING -> {
                playSfx("click")
                leaveCurrentRoom()
            }
            WatchScreen.LOBBY -> {
                clickLobbyItem(s)
            }
            WatchScreen.SETTINGS -> {
                playSfx("click")
                clickSettings(s.settingsFocusIndex)
            }
            WatchScreen.BATTLE -> {
                if (skipPlayback()) return
                clickBattleItem(s)
            }
        }
    }

    fun handleBack(): Boolean {
        val s = _uiState.value
        if (s.showNameEditor) {
            playSfx("cancel-item")
            closeNameEditor()
            return true
        }
        if (s.showRoomPasswordModal) {
            playSfx("cancel-item")
            closeRoomPasswordModal()
            return true
        }
        if (s.apocalypsePickerTarget != null) {
            playSfx("cancel-item")
            closeApocalypsePicker()
            return true
        }
        if (s.showTrainingSetup) {
            playSfx("cancel-item")
            closeTrainingSetup()
            return true
        }
        if (s.showTargetPicker) {
            playSfx("cancel-item")
            closeTargetPicker()
            return true
        }
        if (s.buyOfferModal != null) {
            submitBuyOffer(false)
            return true
        }
        if (s.exchangeModal != null) {
            val em = s.exchangeModal
            if (em.isAdjusting) {
                _uiState.update { it.copy(exchangeModal = em.copy(isAdjusting = false)) }
            } else {
                _uiState.update { it.copy(exchangeModal = null) }
            }
            return true
        }
        if (s.showLeaveConfirm) {
            _uiState.update { it.copy(showLeaveConfirm = false) }
            return true
        }
        if (s.showBattleLog) {
            _uiState.update { it.copy(showBattleLog = false) }
            return true
        }

        return when (s.screen) {
            WatchScreen.HOME -> false
            WatchScreen.SETTINGS -> {
                _uiState.update { it.copy(screen = WatchScreen.HOME, errorBanner = null) }
                true
            }
            WatchScreen.MATCHMAKING, WatchScreen.LOBBY -> {
                leaveCurrentRoom()
                true
            }
            WatchScreen.BATTLE -> {
                if (s.stagedSlotIds.isNotEmpty()) {
                    playSfx("cancel-item")
                    _uiState.update { it.copy(stagedSlotIds = it.stagedSlotIds.dropLast(1), errorBanner = null) }
                    true
                } else if (s.gameState?.isOver == true) {
                    playSfx("click")
                    leaveCurrentRoom()
                    true
                } else {
                    playSfx("click")
                    _uiState.update { it.copy(showLeaveConfirm = true, leaveConfirmStayFocused = true) }
                    true
                }
            }
        }
    }

    fun startRoyalDuel() {
        _uiState.update {
            it.copy(
                screen = WatchScreen.MATCHMAKING,
                activeMode = GameMode.DUEL,
                isBusy = true,
                errorBanner = null,
                statusBanner = "Searching opponent...",
            )
        }
        viewModelScope.launch {
            runCatching {
                val c = ensureClient()
                c.connect()
                c.joinDuelQueue(_uiState.value.prophetName)
            }.onSuccess { session ->
                startWatchingRoom(session.mode, session.roomId)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        screen = WatchScreen.HOME,
                        isBusy = false,
                        statusBanner = null,
                        errorBanner = err.message ?: "Duel connection failed",
                    )
                }
            }
        }
    }

    fun stepHomeMode(delta: Int) {
        if (delta == 0) return
        playSfx("click")
        _uiState.update {
            val nextStep = it.homeCarouselStep + delta
            val nextMode = ((nextStep % 3) + 3) % 3
            it.copy(homeCarouselStep = nextStep, homeFocusIndex = nextMode)
        }
    }

    fun openTrainingSetup() {
        playSfx("click")
        _uiState.update {
            it.copy(
                homeFocusIndex = 2,
                showTrainingSetup = true,
                trainingSetupFocusIndex = 1,
                errorBanner = null,
            )
        }
    }

    fun closeTrainingSetup() {
        _uiState.update { it.copy(showTrainingSetup = false, errorBanner = null) }
    }

    fun adjustTrainingBotCount(delta: Int) {
        val next = (_uiState.value.trainingBotCount + delta).coerceIn(1, 8)
        if (next != _uiState.value.trainingBotCount) {
            playSfx("click")
            prefs.edit().putInt("training_bot_count", next).apply()
            _uiState.update { it.copy(trainingBotCount = next) }
        }
    }

    fun cycleTrainingBotCount() {
        val next = (_uiState.value.trainingBotCount % 8) + 1
        playSfx("click")
        prefs.edit().putInt("training_bot_count", next).apply()
        _uiState.update { it.copy(trainingBotCount = next) }
    }

    val apocalypseOptions: List<Int?> = listOf(1, 50, 75, 100, 150, null)

    fun openApocalypsePicker(target: ApocalypsePickerTarget) {
        val currentGf = when (target) {
            ApocalypsePickerTarget.TRAINING -> _uiState.value.trainingTiebreakGF
            ApocalypsePickerTarget.LOBBY -> {
                if (!_uiState.value.isRoomOwner) return
                _uiState.value.roomState?.tiebreakGF
            }
        }
        val idx = apocalypseOptions.indexOf(currentGf).takeIf { it >= 0 } ?: 3
        playSfx("click")
        _uiState.update {
            it.copy(
                apocalypsePickerTarget = target,
                apocalypsePickerFocusIndex = idx,
            )
        }
    }

    fun closeApocalypsePicker() {
        _uiState.update { it.copy(apocalypsePickerTarget = null) }
    }

    fun selectApocalypseOption(gf: Int?) {
        val target = _uiState.value.apocalypsePickerTarget ?: return
        _uiState.update { it.copy(apocalypsePickerTarget = null) }
        when (target) {
            ApocalypsePickerTarget.TRAINING -> setTrainingTiebreak(gf)
            ApocalypsePickerTarget.LOBBY -> setLobbyTiebreak(gf)
        }
    }

    fun setTrainingTiebreak(gf: Int?) {
        playSfx("increase")
        prefs.edit().putInt("training_tiebreak_gf", gf ?: -1).apply()
        _uiState.update { it.copy(trainingTiebreakGF = gf) }
    }

    fun cycleTrainingTiebreak() {
        val order = listOf(100, 150, null, 1, 50, 75)
        val cur = _uiState.value.trainingTiebreakGF
        val idx = order.indexOf(cur)
        val next = order[(idx + 1) % order.size]
        setTrainingTiebreak(next)
    }

    fun startCustomTraining() {
        val s = _uiState.value
        val bots = s.trainingBotCount.coerceIn(1, 8)
        val gf = s.trainingTiebreakGF
        _uiState.update {
            it.copy(
                showTrainingSetup = false,
                screen = WatchScreen.MATCHMAKING,
                activeMode = GameMode.TRAINING,
                isBusy = true,
                errorBanner = null,
                statusBanner = "Starting ${bots + 1}P Training...",
            )
        }
        viewModelScope.launch {
            runCatching {
                val c = ensureClient()
                c.connect()
                c.startTraining(
                    userName = _uiState.value.prophetName,
                    playerCount = bots + 1,
                    tiebreakGF = gf,
                )
            }.onSuccess { session ->
                startWatchingRoom(session.mode, session.roomId)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        screen = WatchScreen.HOME,
                        isBusy = false,
                        statusBanner = null,
                        errorBanner = err.message ?: "Training failed",
                    )
                }
            }
        }
    }

    fun startBotDuel() {
        _uiState.update {
            it.copy(
                screen = WatchScreen.MATCHMAKING,
                activeMode = GameMode.TRAINING,
                isBusy = true,
                errorBanner = null,
                statusBanner = "Starting Bot 1v1...",
            )
        }
        viewModelScope.launch {
            runCatching {
                val c = ensureClient()
                c.connect()
                c.startTraining(
                    userName = _uiState.value.prophetName,
                    playerCount = 2,
                    tiebreakGF = 100,
                )
            }.onSuccess { session ->
                startWatchingRoom(session.mode, session.roomId)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        screen = WatchScreen.HOME,
                        isBusy = false,
                        statusBanner = null,
                        errorBanner = err.message ?: "Bot 1v1 failed",
                    )
                }
            }
        }
    }

    fun openRoomPasswordModal() {
        val saved = prefs.getString("room_password", "") ?: ""
        playSfx("click")
        _uiState.update {
            it.copy(
                homeFocusIndex = 1,
                showRoomPasswordModal = true,
                roomPasswordDraft = saved,
                roomPasswordFocusIndex = 0,
                errorBanner = null,
            )
        }
    }

    fun closeRoomPasswordModal() {
        _uiState.update { it.copy(showRoomPasswordModal = false, errorBanner = null) }
    }

    fun updateRoomPasswordDraft(draft: String) {
        val sanitized = draft.replace("\n", "").replace("\r", "").take(20)
        _uiState.update { it.copy(roomPasswordDraft = sanitized, errorBanner = null) }
    }

    fun submitRoomPassword() {
        val cleaned = _uiState.value.roomPasswordDraft.trim().take(20)
        if (cleaned.isEmpty()) {
            playSfx("alert")
            _uiState.update { it.copy(errorBanner = "Enter a room password") }
            return
        }
        prefs.edit().putString("room_password", cleaned).apply()
        _uiState.update { it.copy(showRoomPasswordModal = false, roomPasswordDraft = cleaned, errorBanner = null) }
        joinHiddenMelee(cleaned)
    }

    fun joinHiddenMelee(password: String) {
        _uiState.update {
            it.copy(
                screen = WatchScreen.LOBBY,
                activeMode = GameMode.PRIVATE,
                isBusy = true,
                activeRoomPassword = password,
                errorBanner = null,
                statusBanner = "Joining Hidden Melee...",
            )
        }
        viewModelScope.launch {
            runCatching {
                val c = ensureClient()
                c.connect()
                c.createOrJoinPrivateRoom(_uiState.value.prophetName, password)
            }.onSuccess { session ->
                startWatchingRoom(session.mode, session.roomId)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        screen = WatchScreen.HOME,
                        isBusy = false,
                        statusBanner = null,
                        errorBanner = err.message ?: "Could not join room",
                    )
                }
            }
        }
    }

    fun canSelectLobbyTeam(s: WatchFieldUiState, team: Team): Boolean {
        val entries = s.roomState?.entries.orEmpty()
        if (entries.isEmpty()) return true
        val soloMode = entries.first().team == Team.SOLO
        val alreadyEntered = entries.any { it.userId == s.myUserId }
        return (team == Team.SOLO) == soloMode && (alreadyEntered || entries.size < 9)
    }

    fun canShuffleLobbyTeams(s: WatchFieldUiState): Boolean =
        s.isRoomOwner && (s.roomState?.entries?.size ?: 0) >= 3

    fun canStartLobbyGame(s: WatchFieldUiState): Boolean {
        if (!s.isRoomOwner) return false
        val entries = s.roomState?.entries.orEmpty()
        if (entries.size < 2) return false
        val teams = entries.map { it.team }.toSet()
        val allSolo = teams.size == 1 && Team.SOLO in teams
        val validTeams = Team.SOLO !in teams && teams.size >= 2 && teams.size < entries.size
        return allSolo || validTeams
    }

    fun focusableLobbyIndices(s: WatchFieldUiState): List<Int> = buildList {
        Team.entries.forEachIndexed { idx, team ->
            if (canSelectLobbyTeam(s, team)) add(idx)
        }
        if (s.isRoomOwner) add(5) // Apocalypse GF
        if (canShuffleLobbyTeams(s)) add(6) // Shuffle Teams
        if (s.isRoomOwner) add(7) // Lock Room
        if (canStartLobbyGame(s)) add(8) // Start Battle
    }

    private fun clickLobbyItem(s: WatchFieldUiState) {
        when (s.lobbyFocusIndex) {
            in 0..4 -> toggleLobbyTeam(Team.entries[s.lobbyFocusIndex])
            5 -> openApocalypsePicker(ApocalypsePickerTarget.LOBBY)
            6 -> shuffleLobbyTeams()
            7 -> toggleLobbyLock()
            8 -> startLobbyBattle()
        }
    }

    fun toggleLobbyTeam(team: Team) {
        val s = _uiState.value
        if (!canSelectLobbyTeam(s, team)) {
            playSfx("alert")
            return
        }
        val activeClient = client ?: return
        val mode = s.activeMode ?: return
        val roomId = s.activeRoomId ?: return
        playSfx("click")
        viewModelScope.launch {
            runCatching {
                if (s.myLobbyTeam == team) activeClient.cancelEntry() else activeClient.makeEntry(team)
                activeClient.fetchRoom(mode, roomId)
            }.onSuccess { fresh ->
                enqueueRoomSnapshot(fresh)
            }.onFailure { err ->
                playSfx("alert")
                _uiState.update { it.copy(errorBanner = err.message ?: "Entry failed") }
            }
        }
    }

    fun setLobbyTiebreak(gf: Int?) {
        val s = _uiState.value
        if (!s.isRoomOwner) return
        val activeClient = client ?: return
        val mode = s.activeMode ?: return
        val roomId = s.activeRoomId ?: return
        playSfx("increase")
        viewModelScope.launch {
            runCatching {
                activeClient.setTiebreak(gf)
                activeClient.fetchRoom(mode, roomId)
            }.onSuccess { fresh ->
                enqueueRoomSnapshot(fresh)
            }.onFailure { err ->
                playSfx("alert")
                _uiState.update { it.copy(errorBanner = err.message ?: "Tiebreak failed") }
            }
        }
    }

    fun cycleLobbyTiebreak() {
        val s = _uiState.value
        if (!s.isRoomOwner) return
        val order = listOf(100, 150, null, 1, 50, 75)
        val cur = s.roomState?.tiebreakGF
        val idx = order.indexOf(cur)
        val next = order[(idx + 1) % order.size]
        setLobbyTiebreak(next)
    }

    fun shuffleLobbyTeams() {
        val s = _uiState.value
        if (!canShuffleLobbyTeams(s)) return
        val activeClient = client ?: return
        val mode = s.activeMode ?: return
        val roomId = s.activeRoomId ?: return
        playSfx("click")
        viewModelScope.launch {
            runCatching {
                activeClient.shuffleTeams()
                activeClient.fetchRoom(mode, roomId)
            }.onSuccess { fresh ->
                enqueueRoomSnapshot(fresh)
            }.onFailure { err ->
                playSfx("alert")
                _uiState.update { it.copy(errorBanner = err.message ?: "Shuffle failed") }
            }
        }
    }

    fun toggleLobbyLock() {
        val s = _uiState.value
        if (!s.isRoomOwner) return
        val activeClient = client ?: return
        val mode = s.activeMode ?: return
        val roomId = s.activeRoomId ?: return
        val nextLocked = !(s.roomState?.isLocked == true)
        playSfx("click")
        viewModelScope.launch {
            runCatching {
                activeClient.setRoomLocked(nextLocked)
                activeClient.fetchRoom(mode, roomId)
            }.onSuccess { fresh ->
                enqueueRoomSnapshot(fresh)
            }.onFailure { err ->
                playSfx("alert")
                _uiState.update { it.copy(errorBanner = err.message ?: "Lock toggle failed") }
            }
        }
    }

    fun startLobbyBattle() {
        val s = _uiState.value
        if (!canStartLobbyGame(s)) return
        val activeClient = client ?: return
        val mode = s.activeMode ?: return
        val roomId = s.activeRoomId ?: return
        playSfx("click")
        viewModelScope.launch {
            runCatching {
                activeClient.startGame()
                activeClient.fetchRoom(mode, roomId)
            }.onSuccess { fresh ->
                enqueueRoomSnapshot(fresh)
            }.onFailure { err ->
                playSfx("alert")
                _uiState.update { it.copy(errorBanner = err.message ?: "Start failed") }
            }
        }
    }

    fun finishPrivateBattle() {
        val s = _uiState.value
        if (s.activeMode != GameMode.PRIVATE || !s.isRoomOwner) return
        val activeClient = client ?: return
        val roomId = s.activeRoomId ?: return
        playSfx("click")
        viewModelScope.launch {
            runCatching {
                activeClient.resetGame()
                activeClient.fetchRoom(GameMode.PRIVATE, roomId)
            }.onSuccess { fresh ->
                enqueueRoomSnapshot(fresh)
            }.onFailure { err ->
                playSfx("alert")
                _uiState.update { it.copy(errorBanner = err.message ?: "Reset failed") }
            }
        }
    }

    fun openTargetPicker() {
        val s = _uiState.value
        val players = s.targetPickerPlayers
        if (players.isEmpty()) return
        val activeId = s.explicitTargetPlayerId ?: s.selectedTargetPlayerId ?: s.opponent?.id ?: s.myPlayer?.id
        val idx = players.indexOfFirst { it.id == activeId }.takeIf { it >= 0 }
            ?: players.indexOfFirst { !it.dead }.takeIf { it >= 0 }
            ?: 0
        playSfx("click")
        _uiState.update { it.copy(showTargetPicker = true, targetPickerFocusIndex = idx) }
    }

    fun closeTargetPicker() {
        _uiState.update { it.copy(showTargetPicker = false) }
    }

    fun selectTarget(playerId: Int) {
        val s = _uiState.value
        val target = s.targetPickerPlayers.firstOrNull { it.id == playerId } ?: return
        if (target.dead) {
            playSfx("alert")
            return
        }
        playSfx("select-item")
        val isSelf = s.myPlayer?.id == target.id
        _uiState.update {
            it.copy(
                explicitTargetPlayerId = target.id,
                selectedTargetPlayerId = if (!isSelf) target.id else it.selectedTargetPlayerId,
                opponent = if (!isSelf) target else it.opponent,
                showTargetPicker = false,
            )
        }
    }

    fun selectMeleeTarget(playerId: Int) = selectTarget(playerId)

    fun openSettings() {
        _uiState.update {
            it.copy(screen = WatchScreen.SETTINGS, settingsFocusIndex = 0, errorBanner = null)
        }
    }

    fun leaveCurrentRoom() {
        roomWatchJob?.cancel()
        roomWatchJob = null
        keepAliveJob?.cancel()
        keepAliveJob = null
        playbackJob?.cancel()
        playbackJob = null
        pendingSnapshots.clear()
        activePlaybackRoom = null
        lastCommittedUpdateCount = null
        lastEnqueuedUpdateCount = null
        viewModelScope.launch {
            runCatching { client?.leaveRoom() }
            _uiState.update {
                it.copy(
                    screen = WatchScreen.HOME,
                    homeFocusIndex = 0,
                    activeMode = null,
                    activeRoomId = null,
                    activeRoomPassword = "",
                    roomState = null,
                    gameState = null,
                    myPlayer = null,
                    opponent = null,
                    turnStartedAtMs = 0L,
                    turnDurationMs = 0L,
                    stagedSlotIds = emptyList(),
                    isSubmittingCommand = false,
                    playback = null,
                    showRoomPasswordModal = false,
                    apocalypsePickerTarget = null,
                    showTrainingSetup = false,
                    lobbyFocusIndex = 0,
                    selectedTargetPlayerId = null,
                    explicitTargetPlayerId = null,
                    showTargetPicker = false,
                    buyOfferModal = null,
                    exchangeModal = null,
                    showLeaveConfirm = false,
                    showBattleLog = false,
                    isBusy = false,
                    statusBanner = null,
                    errorBanner = null,
                )
            }
        }
    }

    private fun startWatchingRoom(mode: GameMode, roomId: String) {
        roomWatchJob?.cancel()
        keepAliveJob?.cancel()
        keepAliveJob = null
        playbackJob?.cancel()
        playbackJob = null
        pendingSnapshots.clear()
        activePlaybackRoom = null
        lastCommittedUpdateCount = null
        lastEnqueuedUpdateCount = null
        val uid = client?.userId
        _uiState.update {
            it.copy(
                screen = if (mode == GameMode.PRIVATE) WatchScreen.LOBBY else WatchScreen.MATCHMAKING,
                activeMode = mode,
                activeRoomId = roomId,
                myUserId = uid,
                lobbyFocusIndex = 0,
                isSubmittingCommand = false,
                playback = null,
                selectedTargetPlayerId = null,
                explicitTargetPlayerId = null,
                showTargetPicker = false,
                isBusy = false,
                statusBanner = if (mode == GameMode.PRIVATE) "Hidden Melee" else "Searching opponent...",
            )
        }
        if (mode == GameMode.PRIVATE) {
            keepAliveJob = viewModelScope.launch {
                while (true) {
                    delay(45_000L)
                    client?.keepAlive()
                }
            }
        }
        roomWatchJob = viewModelScope.launch {
            client?.watchRoom(mode, roomId)
                ?.catch { err ->
                    _uiState.update { it.copy(errorBanner = err.message ?: "Connection interrupted") }
                }
                ?.collect { room ->
                    enqueueRoomSnapshot(room)
                }
        }
    }

    private fun applyLobbySnapshot(room: RoomState) {
        val current = _uiState.value
        val prevRoom = current.roomState
        val uid = current.myUserId
        if (current.activeMode == GameMode.PRIVATE &&
            uid != null &&
            prevRoom != null &&
            prevRoom.users.any { it.userId == uid } &&
            room.users.none { it.userId == uid }
        ) {
            leaveCurrentRoom()
            _uiState.update { it.copy(errorBanner = "Removed from room", apocalypsePickerTarget = null) }
            return
        }

        if (current.activeMode == GameMode.PRIVATE && prevRoom != null && prevRoom.game == null) {
            when {
                room.teamsShuffled == true -> playSfx("shuffle-teams")
                room.tiebreakGF != prevRoom.tiebreakGF -> playSfx("increase")
                room.entries.size < prevRoom.entries.size -> playSfx("cancel-entry")
                room.entries.size > prevRoom.entries.size || room.entries != prevRoom.entries -> playSfx("make-entry")
            }
        }

        _uiState.update { s ->
            val nextBase = s.copy(
                roomState = room,
                gameState = null,
                myPlayer = null,
                opponent = null,
                selectedTargetPlayerId = null,
                explicitTargetPlayerId = null,
                showTargetPicker = false,
                buyOfferModal = null,
                exchangeModal = null,
                showLeaveConfirm = false,
                isSubmittingCommand = false,
                playback = null,
                isBusy = false,
                screen = if (s.activeMode == GameMode.PRIVATE) WatchScreen.LOBBY else WatchScreen.MATCHMAKING,
            )
            val valid = focusableLobbyIndices(nextBase)
            val snappedFocus = when {
                valid.isEmpty() -> 0
                nextBase.lobbyFocusIndex in valid -> nextBase.lobbyFocusIndex
                else -> valid.first()
            }
            nextBase.copy(lobbyFocusIndex = snappedFocus)
        }
    }

    private fun enqueueRoomSnapshot(room: RoomState) {
        val game = room.game
        if (game == null) {
            playbackJob?.cancel()
            playbackJob = null
            pendingSnapshots.clear()
            activePlaybackRoom = null
            lastCommittedUpdateCount = null
            lastEnqueuedUpdateCount = null
            applyLobbySnapshot(room)
            return
        }
        val prevEnqueued = lastEnqueuedUpdateCount
        if (prevEnqueued != null && game.updateCount <= prevEnqueued && !(game.isOver && _uiState.value.gameState?.isOver != true)) {
            return
        }
        lastEnqueuedUpdateCount = game.updateCount
        val committedCount = lastCommittedUpdateCount
        val isGameStart = committedCount == null && game.events.any { it.action == "startGame" }
        val shouldAnimate = (isGameStart || (committedCount != null && game.updateCount > committedCount)) &&
            game.events.isNotEmpty()
        if (!shouldAnimate && playbackJob?.isActive != true) {
            commitRoomSnapshot(room)
            return
        }
        pendingSnapshots.addLast(room)
        if (playbackJob?.isActive != true) {
            drainPlaybackQueue()
        }
    }

    private fun drainPlaybackQueue() {
        playbackJob?.cancel()
        playbackJob = viewModelScope.launch {
            while (pendingSnapshots.isNotEmpty()) {
                val nextRoom = pendingSnapshots.removeFirst()
                activePlaybackRoom = nextRoom
                val snapshotBefore = _uiState.value
                val frames = buildPlaybackSteps(
                    room = nextRoom,
                    prevMe = snapshotBefore.myPlayer,
                    prevOpp = snapshotBefore.opponent,
                    prevGame = snapshotBefore.gameState,
                )
                for (frame in frames) {
                    _uiState.update {
                        it.copy(
                            screen = WatchScreen.BATTLE,
                            gameState = frame.displayPlayers?.let { pts ->
                                (it.gameState ?: nextRoom.game)?.copy(players = pts)
                            } ?: it.gameState ?: nextRoom.game,
                            myPlayer = frame.displayMe ?: it.myPlayer,
                            opponent = frame.displayOpp ?: it.opponent,
                            handFocusIndex = frame.focusHandIndex ?: it.handFocusIndex,
                            stagedSlotIds = emptyList(),
                            isSubmittingCommand = false,
                            playback = frame.playback,
                        )
                    }
                    frame.soundName?.let(::playSfx)
                    val speedScale = if (pendingSnapshots.size >= 3 || frames.size >= 10) 0.78f else 1f
                    val minDelay = if (frame.playback.durationMs < 650L) frame.playback.durationMs else 650L
                    delay((frame.playback.durationMs * speedScale).toLong().coerceAtLeast(minDelay))
                }
                activePlaybackRoom = null
                commitRoomSnapshot(
                    room = nextRoom,
                    suppressEventSfx = frames.isNotEmpty(),
                    clearPlayback = pendingSnapshots.isEmpty(),
                )
            }
            _uiState.update { if (it.playback != null) it.copy(playback = null) else it }
            playbackJob = null
        }
    }

    fun skipPlayback(): Boolean {
        val hadActive = playbackJob?.isActive == true || _uiState.value.playback != null || activePlaybackRoom != null
        if (!hadActive) return false
        playbackJob?.cancel()
        playbackJob = null
        var latest: RoomState? = activePlaybackRoom
        activePlaybackRoom = null
        while (pendingSnapshots.isNotEmpty()) {
            val r = pendingSnapshots.removeFirst()
            if (latest != null) {
                val g = r.game
                if (g != null && g.events.isNotEmpty() && g.updateCount != latest.game?.updateCount) {
                    val merged = g.events.map { formatEvent(it, g) }
                    if (merged.isNotEmpty()) {
                        _uiState.update {
                            it.copy(battleLog = (it.battleLog + merged.map { text -> BattleLogEntry(++logCounter, text) }).takeLast(40))
                        }
                    }
                }
            }
            latest = r
        }
        if (latest != null) {
            commitRoomSnapshot(latest, suppressEventSfx = true)
        } else {
            _uiState.update { it.copy(playback = null) }
        }
        return true
    }

    private fun resolveLocalPlayer(players: List<PlayerStatus>, uid: String?): PlayerStatus? {
        if (uid != null) return players.firstOrNull { it.userId == uid }
        return if (players.all { it.userId == null }) players.firstOrNull() else null
    }

    private fun sanitizePlayersForViewer(players: List<PlayerStatus>, myPlayerId: Int?): List<PlayerStatus> =
        players.map { p ->
            if (p.id != myPlayerId && p.items.isNotEmpty()) p.copy(items = emptyList()) else p
        }

    internal fun buildPlaybackSteps(
        room: RoomState,
        prevMe: PlayerStatus?,
        prevOpp: PlayerStatus?,
        prevGame: GameState?,
    ): List<PlaybackFrame> {
        val nextGame = room.game ?: return emptyList()
        if (nextGame.events.isEmpty()) return emptyList()

        val uid = _uiState.value.myUserId
        val nextMe = resolveLocalPlayer(nextGame.players, uid)
        val nextOpp = nextGame.players.firstOrNull { it.id != nextMe?.id && !it.dead }
            ?: nextGame.players.firstOrNull { it.id != nextMe?.id }
        val myId = nextMe?.id ?: prevMe?.id ?: 0
        val oppId = nextOpp?.id ?: prevOpp?.id ?: 0

        val hasStartGame = nextGame.events.any { it.action == "startGame" }
        val livePlayers = linkedMapOf<Int, PlayerStatus>()
        val seedPlayers = sanitizePlayersForViewer(prevGame?.players ?: nextGame.players, myId)
        for (p in seedPlayers) {
            livePlayers[p.id] = when {
                hasStartGame && prevGame == null -> p.copy(
                    items = emptyList(),
                    hp = GameConstants.STARTING_HP,
                    mp = GameConstants.STARTING_MP,
                    cp = GameConstants.STARTING_CP,
                    curses = emptySet(),
                    guardian = null,
                    dead = false,
                )
                prevGame == null && p.id == myId && prevMe != null -> prevMe
                prevGame == null && p.id == oppId && prevOpp != null -> prevOpp.copy(items = emptyList())
                else -> p
            }
        }
        var displayMe = livePlayers[myId] ?: prevMe ?: nextMe
        var displayOpp = livePlayers[oppId] ?: prevOpp?.copy(items = emptyList()) ?: nextOpp?.copy(items = emptyList())

        var attackerId = prevGame?.attack?.playerId
            ?: prevGame?.attackTurnPlayerId
            ?: nextGame.attackTurnPlayerId
        var targetId = prevGame?.attack?.targetPlayerId ?: 0
        var curAttackDefs = prevGame?.attack?.itemModelIds?.mapNotNull { catalog.byId(it) }.orEmpty()
        var curDefenseDefs = emptyList<ItemDefinition>()
        var curAttackLabel: String? = null
        var curAttackEl: ItemElement? = BattleRules.getAttackElement(curAttackDefs)
        var curDefenseLabel: String? = null
        var curDefenseEl: ItemElement? = null
        var curDefenseResponse: String? = null
        var attackCardsHidden = false
        var hiddenCardCount = 0
        var apocShown = prevGame?.let { g -> val tb = g.tiebreakGF; tb != null && g.gf >= tb } == true

        fun playerName(id: Int): String =
            livePlayers[id]?.name
                ?: nextGame.players.firstOrNull { it.id == id }?.name
                ?: if (id == myId) displayMe?.name ?: "You" else displayOpp?.name ?: "Rival"

        fun resolveAffectedId(eventPlayerId: Int): Int = when {
            eventPlayerId > 0 -> eventPlayerId
            targetId > 0 -> targetId
            else -> attackerId
        }

        fun applyPlayerDelta(affectedId: Int, transform: (PlayerStatus) -> PlayerStatus) {
            livePlayers[affectedId]?.let { cur ->
                val updated = transform(cur)
                livePlayers[affectedId] = updated
                if (affectedId == myId) displayMe = updated
                else if (affectedId == oppId) displayOpp = updated
            } ?: run {
                if (affectedId == myId) displayMe = displayMe?.let(transform)
                else if (affectedId == oppId) displayOpp = displayOpp?.let(transform)
            }
        }

        fun applyAllPlayersDelta(transform: (PlayerStatus) -> PlayerStatus) {
            for (pid in livePlayers.keys.toList()) {
                val cur = livePlayers[pid] ?: continue
                if (!cur.dead) {
                    livePlayers[pid] = transform(cur)
                }
            }
            livePlayers[myId]?.let { displayMe = it }
            livePlayers[oppId]?.let { displayOpp = it }
        }

        fun formatAtkPanel(defs: List<ItemDefinition>, atkOverride: Int = 0, hitOverride: Int = 0): String {
            val eff = BattleRules.effectiveAttackItems(defs)
            if (eff.isEmpty()) return "Pray"
            val atk = BattleRules.calculateAttackDamage(eff, atkOverride)
            val hr = if (hitOverride > 0) hitOverride else eff.first().hitRate
            if (atk > 0 || atkOverride > 0) return if (hr in 1..99) "$hr%ATK$atk" else "ATK$atk"
            return eff.first().name
        }

        fun makeFrame(
            popupTitle: String? = null,
            popupSubtitle: String? = null,
            popupTone: PlaybackBannerTone = PlaybackBannerTone.NEUTRAL,
            popupCurse: Curse? = null,
            popupGuardian: Guardian? = null,
            deltaTargetId: Int = 0,
            deltaText: String? = null,
            deltaKind: PlaybackDeltaKind? = null,
            durationMs: Long = 1150L,
            soundName: String? = null,
            focusHandIndex: Int? = null,
        ): PlaybackFrame {
            val isEnemyDelta = deltaTargetId != 0 && deltaTargetId != myId
            val isMyDelta = deltaTargetId != 0 && deltaTargetId == myId
            val thirdParty = attackerId != 0 && attackerId != myId &&
                targetId != 0 && targetId != myId && targetId != attackerId
            val defenderPlayer = if (thirdParty) livePlayers[targetId] else null
            val activeOpp = when {
                attackerId != 0 && attackerId != myId -> livePlayers[attackerId]
                targetId != 0 && targetId != myId -> livePlayers[targetId]
                else -> null
            } ?: livePlayers[oppId] ?: displayOpp
            val step = BattlePlaybackState(
                stepId = ++playbackStepCounter,
                attackerIsEnemy = attackerId != 0 && attackerId != myId,
                targetIsEnemy = when {
                    targetId == 0 || targetId == attackerId -> null
                    targetId == myId -> false
                    else -> true
                },
                attackDefs = curAttackDefs,
                defenseDefs = curDefenseDefs,
                attackLabel = curAttackLabel,
                attackElement = curAttackEl,
                defenseLabel = curDefenseLabel,
                defenseElement = curDefenseEl,
                defenseResponse = curDefenseResponse,
                popupTitle = popupTitle,
                popupSubtitle = popupSubtitle,
                popupTone = popupTone,
                popupCurse = popupCurse,
                popupGuardian = popupGuardian,
                enemyDeltaText = if (isEnemyDelta) deltaText else null,
                enemyDeltaKind = if (isEnemyDelta) deltaKind else null,
                myDeltaText = if (isMyDelta) deltaText else null,
                myDeltaKind = if (isMyDelta) deltaKind else null,
                isThirdPartyClash = thirdParty,
                thirdPartyDefender = defenderPlayer?.copy(items = emptyList()),
                thirdPartyDefenderName = defenderPlayer?.name,
                thirdPartyDefenderHp = defenderPlayer?.hp,
                thirdPartyDefenderGuardian = defenderPlayer?.guardian,
                thirdPartyDefenderCurses = defenderPlayer?.curses.orEmpty(),
                hideEnemyAttackCards = attackCardsHidden,
                hiddenEnemyCardCount = if (attackCardsHidden) hiddenCardCount else 0,
                durationMs = durationMs,
            )
            return PlaybackFrame(
                playback = step,
                displayMe = livePlayers[myId] ?: displayMe,
                displayOpp = activeOpp?.copy(items = emptyList()),
                displayPlayers = sanitizePlayersForViewer(livePlayers.values.sortedBy { it.id }, myId),
                soundName = soundName,
                focusHandIndex = focusHandIndex,
            )
        }

        val frames = mutableListOf<PlaybackFrame>()
        val hasMajorEvents = nextGame.events.any { it.action != "gift" && it.action != "advanceGF" }

        for (event in nextGame.events) {
            when (event.action) {
                "startGame" -> {
                    attackCardsHidden = false
                    hiddenCardCount = 0
                    curAttackDefs = emptyList()
                    curDefenseDefs = emptyList()
                    curAttackLabel = null
                    curAttackEl = null
                    curDefenseLabel = null
                    curDefenseEl = null
                    curDefenseResponse = null
                    frames += makeFrame(
                        popupTitle = "Let the Battle Begin!",
                        popupTone = PlaybackBannerTone.NEUTRAL,
                        durationMs = 1100L,
                        soundName = "start-game",
                    )
                }
                "gift" -> {
                    if (hasStartGame) {
                        val dealtItem = event.item
                        if (event.playerId == myId && dealtItem != null) {
                            applyPlayerDelta(myId) { meNow ->
                                meNow.copy(items = meNow.items + dealtItem)
                            }
                            frames += makeFrame(
                                durationMs = 260L,
                                soundName = "gift",
                                focusHandIndex = ((livePlayers[myId]?.items?.lastIndex) ?: 0).coerceAtLeast(0),
                            )
                        }
                    } else if (!hasMajorEvents && frames.isEmpty()) {
                        frames += makeFrame(durationMs = 650L, soundName = "gift")
                    }
                }
                "advanceGF" -> {
                    attackCardsHidden = false
                    hiddenCardCount = 0
                    curAttackDefs = emptyList()
                    curDefenseDefs = emptyList()
                    curAttackLabel = null
                    curAttackEl = null
                    curDefenseLabel = null
                    curDefenseEl = null
                    curDefenseResponse = null
                    targetId = 0
                    if (event.playerId > 0) attackerId = event.playerId
                    val isNowApoc = nextGame.tiebreakGF?.let { nextGame.gf >= it } == true
                    if (!apocShown && isNowApoc) {
                        apocShown = true
                        frames += makeFrame(
                            popupTitle = "- Apocalypse -",
                            popupSubtitle = "Devils are Coming",
                            popupTone = PlaybackBannerTone.DIE,
                            durationMs = 1750L,
                            soundName = "tiebreak",
                        )
                    }
                }
                "useDevilItem" -> {
                    attackCardsHidden = false
                    hiddenCardCount = 0
                    val def = event.item?.let { catalog.byId(it.effectiveModelId()) }
                    if (event.playerId > 0) attackerId = event.playerId
                    curAttackDefs = listOfNotNull(def)
                    curDefenseDefs = emptyList()
                    curDefenseLabel = null
                    curDefenseEl = null
                    curDefenseResponse = null
                    curAttackLabel = def?.name ?: "Devil"
                    curAttackEl = def?.element
                    val devilSound = when {
                        def?.ability == "dealDamage" && def.abilityValue >= 30 -> "devil-to-deal-damage-3"
                        def?.ability == "dealDamage" && def.abilityValue >= 20 -> "devil-to-deal-damage-2"
                        def?.ability == "dealDamage" -> "devil-to-deal-damage-1"
                        def?.ability == "removeSomething" -> "devil-to-remove-something"
                        else -> "devil-to-boost-something"
                    }
                    frames += makeFrame(
                        popupTitle = def?.name,
                        popupTone = PlaybackBannerTone.DARK_DAMAGE,
                        durationMs = 1350L,
                        soundName = devilSound,
                    )
                }
                "attackByGuardian" -> {
                    attackCardsHidden = false
                    hiddenCardCount = 0
                    val atk = event.attack
                    if (atk != null) {
                        attackerId = atk.playerId
                        targetId = atk.targetPlayerId
                        curAttackDefs = BattleRules.effectiveAttackItems(atk.itemModelIds.mapNotNull { catalog.byId(it) })
                        curDefenseDefs = emptyList()
                        curDefenseLabel = null
                        curDefenseEl = null
                        curDefenseResponse = null
                        curAttackLabel = formatAtkPanel(curAttackDefs, atk.attack, atk.hitRate)
                        curAttackEl = BattleRules.getAttackElement(curAttackDefs)
                        frames += makeFrame(
                            popupGuardian = atk.guardian,
                            durationMs = 1300L,
                            soundName = "attack-by-guardian",
                        )
                    }
                }
                "attackDyingly" -> {
                    attackCardsHidden = false
                    hiddenCardCount = 0
                    val atk = event.attack
                    if (atk != null) {
                        attackerId = atk.playerId
                        targetId = atk.targetPlayerId
                        curAttackDefs = atk.itemModelIds.mapNotNull { catalog.byId(it) }
                        curDefenseDefs = emptyList()
                        curDefenseLabel = null
                        curDefenseEl = null
                        curDefenseResponse = null
                        curAttackLabel = formatAtkPanel(curAttackDefs, atk.attack, atk.hitRate)
                        curAttackEl = BattleRules.getAttackElement(curAttackDefs)
                        frames += makeFrame(
                            popupTitle = curAttackDefs.firstOrNull()?.name ?: "Ascension Bow",
                            popupTone = PlaybackBannerTone.DARK_DAMAGE,
                            durationMs = 1300L,
                            soundName = "attack-dyingly",
                        )
                    }
                }
                "useAttackItems" -> {
                    val rawDefs = event.items.mapNotNull { catalog.byId(it.modelId) ?: catalog.byId(it.effectiveModelId()) }
                    val defs = BattleRules.effectiveAttackItems(rawDefs)
                    val viewerHasFog = livePlayers[myId]?.let { !it.dead && Curse.FOG in it.curses } == true
                    val attackerPlayer = livePlayers[attackerId]
                    val attackerIsEnemy = attackerId != 0 && attackerId != myId && !(attackerPlayer?.isAllyOf(livePlayers[myId]) == true)
                    val firstDef = rawDefs.firstOrNull()
                    val shouldHide = viewerHasFog && attackerIsEnemy && firstDef != null &&
                        firstDef.category != Category.MIRACLES &&
                        firstDef.ability in setOf(
                            "exchange", "boostHP", "boostMP", "boostCP",
                            "removeMildCurses", "removeAllCurses", "setGuardian",
                        )
                    if (shouldHide) {
                        attackCardsHidden = true
                        hiddenCardCount = event.items.size.coerceAtLeast(1)
                        curAttackDefs = emptyList()
                        curDefenseDefs = emptyList()
                        curDefenseLabel = null
                        curDefenseEl = null
                        curDefenseResponse = null
                        curAttackEl = null
                        curAttackLabel = null
                        frames += makeFrame(
                            durationMs = 1100L,
                            soundName = "select-item",
                        )
                    } else {
                        attackCardsHidden = false
                        hiddenCardCount = 0
                        curAttackDefs = defs
                        curDefenseDefs = emptyList()
                        curDefenseLabel = null
                        curDefenseEl = null
                        curDefenseResponse = null
                        curAttackEl = BattleRules.getAttackElement(defs)
                        curAttackLabel = formatAtkPanel(defs)
                        frames += makeFrame(
                            durationMs = 1200L,
                            soundName = if (defs.isEmpty()) "use-no-items" else "select-item",
                        )
                    }
                }
                "phenomenon" -> {
                    attackCardsHidden = false
                    hiddenCardCount = 0
                    val def = catalog.byId(event.itemModelId)
                    if (def != null) {
                        curAttackDefs = listOf(def)
                        curAttackEl = BattleRules.getAttackElement(curAttackDefs)
                        curAttackLabel = formatAtkPanel(curAttackDefs)
                    }
                    curDefenseDefs = emptyList()
                    curDefenseLabel = null
                    curDefenseEl = null
                    curDefenseResponse = null
                    frames += makeFrame(
                        popupTitle = def?.name ?: "Phenomenon!",
                        popupTone = PlaybackBannerTone.CURSE,
                        durationMs = 1350L,
                        soundName = "phenomenon",
                    )
                }
                "setTargetPlayer" -> {
                    attackCardsHidden = false
                    hiddenCardCount = 0
                    if (event.playerId > 0) targetId = event.playerId
                }
                "useDefenseItems" -> {
                    val defs = event.items.mapNotNull { catalog.byId(it.modelId) ?: catalog.byId(it.effectiveModelId()) }
                    if (defs.isEmpty() && curAttackDefs.isEmpty()) {
                        // Ignore empty defense events when no attack is on the board
                    } else {
                        curDefenseDefs = defs
                        val effEl = if (defs.firstOrNull()?.ability == "filterAtkElement") null else curAttackEl
                        val incCat = curAttackDefs.firstOrNull()?.let {
                            if (it.ability == "categoryWeapons") Category.WEAPONS else it.category
                        }
                        val response = if (incCat != null) {
                            defs.firstOrNull { it.ability != "filterAtkElement" }
                                ?.getWeaponResponseAction(incCat, effEl)
                        } else null
                        curDefenseResponse = response ?: if (defs.isEmpty()) "forgive" else null
                        curDefenseEl = if (defs.isEmpty()) null else BattleRules.getSharedElement(defs)
                        curDefenseLabel = when {
                            response == "reflect" -> "Reflect"
                            response == "block" -> "Block"
                            response == "bounce" -> "Bounce"
                            defs.isEmpty() -> "Forgive"
                            else -> "DEF${defs.sumOf { it.defense }}"
                        }
                        frames += makeFrame(
                            durationMs = 1200L,
                            soundName = if (defs.isEmpty()) "use-no-items" else "select-item",
                        )
                    }
                }
                "nextAttack" -> {
                    attackCardsHidden = false
                    hiddenCardCount = 0
                    val atk = event.attack
                    if (atk != null) {
                        attackerId = atk.playerId
                        targetId = atk.targetPlayerId
                        curAttackDefs = BattleRules.effectiveAttackItems(atk.itemModelIds.mapNotNull { catalog.byId(it) })
                        curDefenseDefs = emptyList()
                        curDefenseLabel = null
                        curDefenseEl = null
                        curDefenseResponse = null
                        curAttackEl = BattleRules.getAttackElement(curAttackDefs)
                        curAttackLabel = formatAtkPanel(curAttackDefs, atk.attack, atk.hitRate)
                        frames += makeFrame(durationMs = 1000L, soundName = "target-player")
                    }
                }
                "hit" -> {
                    if (event.playerId > 0) targetId = event.playerId
                    frames += makeFrame("Hit!", null, PlaybackBannerTone.HIT, durationMs = 950L, soundName = "hit")
                }
                "miss" -> {
                    if (event.playerId > 0) targetId = event.playerId
                    frames += makeFrame("Miss!", null, PlaybackBannerTone.MISS, durationMs = 1100L, soundName = "miss")
                }
                "danger" -> frames += makeFrame("Danger!", null, PlaybackBannerTone.DARK_DAMAGE, durationMs = 950L, soundName = "attract-danger")
                "attractDanger" -> {
                    if (event.playerId > 0) targetId = event.playerId
                    frames += makeFrame("Dangerous Pestle", playerName(resolveAffectedId(event.playerId)), PlaybackBannerTone.DARK_DAMAGE, durationMs = 1300L, soundName = "attract-danger")
                }
                "block" -> frames += makeFrame("Blocked!", null, PlaybackBannerTone.BLOCK, durationMs = 1150L, soundName = "block")
                "reflect" -> {
                    frames += makeFrame("Reflected!", null, PlaybackBannerTone.REFLECT, durationMs = 1250L, soundName = "reflect")
                    val oldAtk = attackerId
                    attackerId = if (targetId > 0) targetId else if (oldAtk == myId) oppId else myId
                    targetId = oldAtk
                    curDefenseDefs = emptyList()
                    curDefenseLabel = null
                    curDefenseEl = null
                    curDefenseResponse = null
                }
                "bounce" -> {
                    frames += makeFrame("Bounced!", null, PlaybackBannerTone.BOUNCE, durationMs = 1250L, soundName = "bounce")
                    val oldTarget = if (targetId > 0) targetId else if (attackerId == myId) oppId else myId
                    attackerId = oldTarget
                    targetId = if (event.playerId > 0) event.playerId else if (oldTarget == myId) oppId else myId
                    curDefenseDefs = emptyList()
                    curDefenseLabel = null
                    curDefenseEl = null
                    curDefenseResponse = null
                }
                "safe" -> if (!attackCardsHidden) {
                    frames += makeFrame("Safe", null, PlaybackBannerTone.SAFE, durationMs = 1050L, soundName = "safe")
                }
                "canNotBuy" -> {
                    val itemDef = event.item?.let { catalog.byId(it.effectiveModelId()) }
                    if (itemDef != null) {
                        curDefenseDefs = listOf(itemDef)
                        curDefenseResponse = "trade"
                        curDefenseEl = null
                        curDefenseLabel = "${itemDef.name} \$${itemDef.price}"
                    }
                    frames += makeFrame("Poor", null, PlaybackBannerTone.POOR, durationMs = 1150L, soundName = "poor")
                }
                "pray" -> frames += makeFrame("Prayed", null, PlaybackBannerTone.SAFE, durationMs = 1100L, soundName = "pray")
                "dealDamage", "dealDarkDamage", "damage" -> {
                    val victimId = resolveAffectedId(event.playerId)
                    val dmg = event.damage
                    applyPlayerDelta(victimId) { it.copy(hp = (it.hp - dmg).coerceAtLeast(0)) }
                    val isDark = event.action == "dealDarkDamage"
                    frames += makeFrame(
                        popupTitle = "$dmg damage",
                        popupSubtitle = playerName(victimId),
                        popupTone = if (isDark) PlaybackBannerTone.DARK_DAMAGE else PlaybackBannerTone.DAMAGE,
                        deltaTargetId = victimId,
                        deltaText = "-$dmg",
                        deltaKind = com.watchfield.wear.state.PlaybackDeltaKind.DAMAGE,
                        durationMs = 1450L,
                        soundName = if (isDark) "deal-dark-damage" else "deal-damage",
                    )
                }
                "boostHP" -> {
                    val pid = resolveAffectedId(event.playerId)
                    applyPlayerDelta(pid) { it.copy(hp = (it.hp + event.hp).coerceIn(0, GameConstants.MAX_STAT)) }
                    if (!attackCardsHidden) {
                        frames += makeFrame(
                            popupTitle = "+${event.hp} HP",
                            popupSubtitle = playerName(pid),
                            popupTone = PlaybackBannerTone.HEAL_HP,
                            deltaTargetId = pid,
                            deltaText = "+${event.hp}",
                            deltaKind = com.watchfield.wear.state.PlaybackDeltaKind.HEAL_HP,
                            durationMs = 1150L,
                            soundName = "boost-hp",
                        )
                    }
                }
                "setHPOfEverybody" -> {
                    applyAllPlayersDelta { it.copy(hp = event.hp) }
                    frames += makeFrame(
                        popupTitle = "All HP ${event.hp}",
                        popupTone = PlaybackBannerTone.HEAL_HP,
                        durationMs = 1150L,
                        soundName = "boost-hp",
                    )
                }
                "boostMP" -> {
                    val pid = resolveAffectedId(event.playerId)
                    applyPlayerDelta(pid) { it.copy(mp = (it.mp + event.mp).coerceIn(0, GameConstants.MAX_STAT)) }
                    if (!attackCardsHidden) {
                        frames += makeFrame(
                            popupTitle = "+${event.mp} MP",
                            popupSubtitle = playerName(pid),
                            popupTone = PlaybackBannerTone.HEAL_MP,
                            deltaTargetId = pid,
                            deltaText = "+${event.mp}MP",
                            deltaKind = com.watchfield.wear.state.PlaybackDeltaKind.HEAL_MP,
                            durationMs = 1150L,
                            soundName = "boost-mp",
                        )
                    }
                }
                "boostCP", "takeCP" -> {
                    val pid = resolveAffectedId(event.playerId)
                    applyPlayerDelta(pid) { it.copy(cp = (it.cp + event.cp).coerceIn(0, GameConstants.MAX_STAT)) }
                    if (!attackCardsHidden) {
                        frames += makeFrame(
                            popupTitle = if (event.action == "takeCP") "Levy \$${event.cp}" else "+\$${event.cp}",
                            popupSubtitle = playerName(pid),
                            popupTone = PlaybackBannerTone.GAIN_CP,
                            deltaTargetId = pid,
                            deltaText = "+\$${event.cp}",
                            deltaKind = com.watchfield.wear.state.PlaybackDeltaKind.GAIN_CP,
                            durationMs = 1150L,
                            soundName = if (event.action == "takeCP") "move-cp" else "boost-cp",
                        )
                    }
                }
                "boostCPOfEverybody" -> {
                    applyAllPlayersDelta { it.copy(cp = (it.cp + event.cp).coerceIn(0, GameConstants.MAX_STAT)) }
                    frames += makeFrame(
                        popupTitle = "All +\$${event.cp}",
                        popupTone = PlaybackBannerTone.GAIN_CP,
                        durationMs = 1150L,
                        soundName = "boost-cp",
                    )
                }
                "collectCPOfEverybody" -> {
                    val total = livePlayers.values.sumOf { it.cp }
                    val recipientId = event.playerId
                    applyAllPlayersDelta {
                        it.copy(cp = if (it.id == recipientId) total.coerceIn(0, GameConstants.MAX_STAT) else 0)
                    }
                    frames += makeFrame(
                        popupTitle = "Gold Mountain",
                        popupSubtitle = "${playerName(recipientId)} \$$total",
                        popupTone = PlaybackBannerTone.GAIN_CP,
                        durationMs = 1300L,
                        soundName = "boost-cp",
                    )
                }
                "addItem" -> {
                    val gained = event.item?.let { catalog.byId(it.effectiveModelId()) }
                    if (gained != null) {
                        frames += makeFrame(
                            popupTitle = gained.name,
                            popupTone = PlaybackBannerTone.SAFE,
                            durationMs = 900L,
                            soundName = "add-item",
                        )
                    }
                }
                "exchange" -> {
                    val pid = resolveAffectedId(event.playerId)
                    applyPlayerDelta(pid) { it.copy(hp = event.hp, mp = event.mp, cp = event.cp) }
                    if (!attackCardsHidden) {
                        frames += makeFrame(
                            popupTitle = "Exchange",
                            popupSubtitle = "HP ${event.hp} · MP ${event.mp} · \$${event.cp}",
                            popupTone = PlaybackBannerTone.GAIN_CP,
                            durationMs = 1250L,
                            soundName = "exchange",
                        )
                    }
                }
                "buy" -> {
                    val offered = event.item?.let { catalog.byId(it.effectiveModelId()) }
                    if (curAttackLabel == null && curAttackDefs.isNotEmpty()) {
                        curAttackLabel = formatAtkPanel(curAttackDefs)
                    }
                    curDefenseDefs = listOfNotNull(offered)
                    curDefenseResponse = "trade"
                    curDefenseEl = null
                    curDefenseLabel = offered?.let { "${it.name} \$${it.price}" }
                    frames += makeFrame(
                        popupTitle = "Offer",
                        popupTone = PlaybackBannerTone.GAIN_CP,
                        durationMs = 1200L,
                        soundName = "select-item",
                    )
                }
                "setBought" -> {
                    val itemDef = event.item?.let { catalog.byId(it.effectiveModelId()) }
                        ?: prevGame?.attack?.buyingItemModelId?.takeIf { it > 0 }?.let { catalog.byId(it) }
                    if (curAttackLabel == null && curAttackDefs.isNotEmpty()) {
                        curAttackLabel = formatAtkPanel(curAttackDefs)
                    }
                    curDefenseDefs = listOfNotNull(itemDef)
                    curDefenseResponse = "trade"
                    curDefenseEl = null
                    curDefenseLabel = itemDef?.let { "${it.name} \$${it.price}" }
                    if (event.bought && itemDef != null) {
                        val sellerId = when {
                            targetId > 0 && targetId != attackerId -> targetId
                            attackerId == myId -> oppId
                            else -> myId
                        }
                        applyPlayerDelta(attackerId) { it.copy(cp = (it.cp - itemDef.price).coerceAtLeast(0)) }
                        applyPlayerDelta(sellerId) { it.copy(cp = (it.cp + itemDef.price).coerceIn(0, GameConstants.MAX_STAT)) }
                        frames += makeFrame(
                            popupTitle = "Bought!",
                            popupTone = PlaybackBannerTone.GAIN_CP,
                            deltaTargetId = sellerId,
                            deltaText = "+\$${itemDef.price}",
                            deltaKind = com.watchfield.wear.state.PlaybackDeltaKind.GAIN_CP,
                            durationMs = 1400L,
                            soundName = "buy",
                        )
                    } else {
                        frames += makeFrame(
                            popupTitle = "Do NOT Buy",
                            popupTone = PlaybackBannerTone.NEUTRAL,
                            durationMs = 1150L,
                            soundName = "click",
                        )
                    }
                }
                "sell" -> {
                    val soldDef = event.item?.let { catalog.byId(it.effectiveModelId()) }
                    if (soldDef != null) {
                        curAttackDefs = listOf(soldDef)
                        curAttackEl = soldDef.element
                        curAttackLabel = "${soldDef.name} \$${soldDef.price}"
                        curDefenseDefs = emptyList()
                        curDefenseLabel = null
                        curDefenseEl = null
                        curDefenseResponse = null
                        val buyerId = when {
                            targetId > 0 && targetId != attackerId -> targetId
                            attackerId == myId -> oppId
                            else -> myId
                        }
                        applyPlayerDelta(attackerId) { it.copy(cp = (it.cp + soldDef.price).coerceIn(0, GameConstants.MAX_STAT)) }
                        applyPlayerDelta(buyerId) { it.copy(cp = (it.cp - soldDef.price).coerceAtLeast(0)) }
                        frames += makeFrame(
                            popupTitle = "Sold!",
                            popupTone = PlaybackBannerTone.GAIN_CP,
                            deltaTargetId = attackerId,
                            deltaText = "+\$${soldDef.price}",
                            deltaKind = com.watchfield.wear.state.PlaybackDeltaKind.GAIN_CP,
                            durationMs = 1350L,
                            soundName = "buy",
                        )
                    }
                }
                "addCurse", "setCurseOfEverybody", "disease", "upgradeDisease", "upgradeHeaven" -> {
                    val pid = resolveAffectedId(event.playerId)
                    val c = event.curse
                    if (event.action == "setCurseOfEverybody" && c != null) {
                        applyAllPlayersDelta { it.copy(curses = it.curses + c) }
                    } else if (c != null) {
                        applyPlayerDelta(pid) { it.copy(curses = it.curses + c) }
                    }
                    val snd = when (event.action) {
                        "disease" -> "disease"
                        "upgradeDisease" -> "upgrade-disease"
                        "upgradeHeaven" -> "upgrade-heaven"
                        else -> "add-curse"
                    }
                    frames += makeFrame(
                        popupTitle = c?.wireKey?.replaceFirstChar(Char::uppercase) ?: "Curse!",
                        popupSubtitle = if (event.action == "setCurseOfEverybody") "Everybody" else playerName(pid),
                        popupTone = PlaybackBannerTone.CURSE,
                        popupCurse = c,
                        durationMs = 1250L,
                        soundName = snd,
                    )
                }
                "removeCurses" -> {
                    val pid = resolveAffectedId(event.playerId)
                    applyPlayerDelta(pid) { it.copy(curses = emptySet()) }
                    if (!attackCardsHidden) {
                        frames += makeFrame(
                            popupTitle = "Curses Erased",
                            popupSubtitle = playerName(pid),
                            popupTone = PlaybackBannerTone.SAFE,
                            durationMs = 1150L,
                            soundName = "remove-curses",
                        )
                    }
                }
                "setGuardian", "setGuardianOfEverybody" -> {
                    val pid = resolveAffectedId(event.playerId)
                    val g = event.guardian ?: event.guardians.firstOrNull()
                    if (event.action == "setGuardianOfEverybody" && event.guardians.isNotEmpty()) {
                        val aliveIds = nextGame.players.filter { !it.dead }.map { it.id }
                        aliveIds.forEachIndexed { idx, aliveId ->
                            val assigned = event.guardians.getOrNull(idx) ?: g
                            if (assigned != null) {
                                applyPlayerDelta(aliveId) { it.copy(guardian = assigned) }
                            }
                        }
                    } else if (g != null) {
                        applyPlayerDelta(pid) { it.copy(guardian = g) }
                    }
                    if (!attackCardsHidden || event.action == "setGuardianOfEverybody") {
                        frames += makeFrame(
                            popupTitle = g?.wireKey?.replaceFirstChar(Char::uppercase) ?: "Guardian",
                            popupSubtitle = if (event.action == "setGuardianOfEverybody") "Everybody" else playerName(pid),
                            popupTone = PlaybackBannerTone.SAFE,
                            popupGuardian = g,
                            durationMs = 1300L,
                            soundName = "set-guardian",
                        )
                    }
                }
                "removeGuardian" -> {
                    val pid = resolveAffectedId(event.playerId)
                    applyPlayerDelta(pid) { it.copy(guardian = null) }
                    frames += makeFrame(
                        popupTitle = "Guardian Gone",
                        popupSubtitle = playerName(pid),
                        popupTone = PlaybackBannerTone.NEUTRAL,
                        durationMs = 1100L,
                        soundName = "remove-guardian",
                    )
                }
                "revive" -> {
                    val pid = resolveAffectedId(event.playerId)
                    applyPlayerDelta(pid) { it.copy(hp = if (event.hp > 0) event.hp else it.hp, dead = false) }
                    frames += makeFrame(
                        popupTitle = "Revived!",
                        popupSubtitle = playerName(pid),
                        popupTone = PlaybackBannerTone.HEAL_HP,
                        durationMs = 1400L,
                        soundName = "revive",
                    )
                }
                "die" -> {
                    val pid = resolveAffectedId(event.playerId)
                    applyPlayerDelta(pid) { it.copy(hp = 0, dead = true) }
                    frames += makeFrame(
                        popupTitle = "Ascension",
                        popupSubtitle = playerName(pid),
                        popupTone = PlaybackBannerTone.DIE,
                        durationMs = 1800L,
                        soundName = "die",
                    )
                }
                "discard", "sacrifice", "removeItems", "removeUsedMiracles", "removeSomething", "redraw", "confuseEverybody" -> {
                    val label = when (event.action) {
                        "discard" -> "Discarded"
                        "sacrifice" -> "Sacrificed"
                        "redraw" -> "Redraw!"
                        "confuseEverybody" -> "Crazy!"
                        else -> "Removed!"
                    }
                    val snd = when (event.action) {
                        "sacrifice" -> "sacrifice"
                        "redraw" -> "redraw"
                        "confuseEverybody" -> "confusion"
                        else -> "remove-items"
                    }
                    frames += makeFrame(
                        popupTitle = label,
                        popupTone = PlaybackBannerTone.NEUTRAL,
                        durationMs = 1150L,
                        soundName = snd,
                    )
                }
            }
        }
        return frames
    }

    internal fun applyRoomSnapshot(room: RoomState) {
        commitRoomSnapshot(room, suppressEventSfx = false)
    }

    private fun commitRoomSnapshot(
        room: RoomState,
        suppressEventSfx: Boolean = false,
        clearPlayback: Boolean = true,
    ) {
        val current = _uiState.value
        val uid = current.myUserId
        val game = room.game
        if (game == null) {
            lastCommittedUpdateCount = null
            applyLobbySnapshot(room)
            return
        }
        lastCommittedUpdateCount = game.updateCount

        val me = resolveLocalPlayer(game.players, uid)
        val sanitizedGame = game.copy(players = sanitizePlayersForViewer(game.players, me?.id))
        val opp = resolveFocusedOpponent(sanitizedGame.players, me?.id ?: 0, current.selectedTargetPlayerId, sanitizedGame)
        val persistedTargetId = current.selectedTargetPlayerId?.takeIf { tid ->
            sanitizedGame.players.any { it.id == tid && !it.dead && it.id != me?.id && !it.isAllyOf(me) }
        } ?: opp?.id
        val phase = when {
            sanitizedGame.isOver -> TurnPhase.GAME_OVER
            me != null -> BattleRules.turnPhaseFor(sanitizedGame, me.id)
            else -> TurnPhase.WAITING_FOR_OPPONENT
        }

        val newEvents = sanitizedGame.events.map { formatEvent(it, sanitizedGame) }
        val mergedLogs = if (newEvents.isNotEmpty() && sanitizedGame.updateCount != current.gameState?.updateCount) {
            (current.battleLog + newEvents.map { BattleLogEntry(++logCounter, it) }).takeLast(40)
        } else {
            current.battleLog
        }

        val buyModal = if (phase == TurnPhase.MY_BUY_OFFER && me != null) {
            val modelId = sanitizedGame.attack?.buyingItemModelId ?: 0
            catalog.byId(modelId)?.let { offered ->
                BuyOfferModalState(offeredItem = offered, myCp = me.cp, focusBuy = me.cp >= offered.price)
            }
        } else null

        val turnChanged = phase != current.turnPhase || sanitizedGame.updateCount != current.gameState?.updateCount
        val nextDurationMs = when {
            phase == TurnPhase.GAME_OVER -> 0L
            current.activeMode == GameMode.DUEL -> 15_000L
            current.activeMode == GameMode.PRIVATE -> 60_000L
            else -> 0L
        }

        _uiState.update {
            val nextExplicitTarget = if (turnChanged || it.isSubmittingCommand) {
                null
            } else {
                it.explicitTargetPlayerId?.takeIf { tid ->
                    sanitizedGame.players.any { p -> p.id == tid && !p.dead }
                }
            }
            val next = it.copy(
                screen = WatchScreen.BATTLE,
                roomState = room,
                gameState = sanitizedGame,
                myPlayer = me,
                opponent = opp,
                selectedTargetPlayerId = persistedTargetId,
                explicitTargetPlayerId = nextExplicitTarget,
                turnPhase = phase,
                isSubmittingCommand = false,
                apocalypsePickerTarget = null,
                showTrainingSetup = false,
                playback = if (clearPlayback) null else it.playback,
                turnDurationMs = nextDurationMs,
                turnStartedAtMs = when {
                    nextDurationMs <= 0L -> 0L
                    turnChanged || it.turnStartedAtMs <= 0L -> System.currentTimeMillis()
                    else -> it.turnStartedAtMs
                },
                stagedSlotIds = if (turnChanged || it.isSubmittingCommand) emptyList() else it.stagedSlotIds,
                battleLog = mergedLogs,
                latestEventBanner = newEvents.lastOrNull() ?: it.latestEventBanner,
                buyOfferModal = buyModal,
            )
            next.copy(handFocusIndex = snapBattleFocus(next, preferFirstPlayable = turnChanged))
        }

        val enteredBattle = current.screen != WatchScreen.BATTLE
        val enteredApocalypse = !current.isApocalypse && _uiState.value.isApocalypse
        val wonGame = _uiState.value.gameOverOutcome() == GameOverOutcome.VICTORY
        if (!suppressEventSfx) {
            if (enteredBattle) {
                playSfx("start-game")
            } else if (enteredApocalypse) {
                playSfx("tiebreak")
            } else if (turnChanged && phase == TurnPhase.GAME_OVER) {
                playSfx(if (wonGame) "win-game" else "draw-game")
            } else if (turnChanged && (phase == TurnPhase.MY_ATTACK_TURN || phase == TurnPhase.MY_DEFENSE_TURN)) {
                playSfx("start-turn")
            }
            if (game.updateCount != current.gameState?.updateCount && game.events.isNotEmpty()) {
                game.events.mapNotNull(::eventSoundName).distinct().take(2).forEach(::playSfx)
            }
        } else if (turnChanged && phase == TurnPhase.GAME_OVER) {
            playSfx(if (wonGame) "win-game" else "draw-game")
        } else if (turnChanged && (phase == TurnPhase.MY_ATTACK_TURN || phase == TurnPhase.MY_DEFENSE_TURN)) {
            playSfx("start-turn")
        }
    }

    fun injectTestState(transform: (WatchFieldUiState) -> WatchFieldUiState) {
        _uiState.update(transform)
    }

    fun cycleServerProfile() {
        val s = _uiState.value
        val next = when {
            s.selectedProfile.kind == ServerKind.GODFIELD_NET ->
                ServerProfile.customDogfield("http://10.0.2.2:8787", "Emulator Dogfield")
            s.selectedProfile.baseUrl == "http://10.0.2.2:8787" ->
                ServerProfile.customDogfield("http://127.0.0.1:8787", "Localhost Dogfield")
            else -> ServerProfile.GODFIELD_NET
        }
        selectServerProfile(next)
    }

    fun selectServerProfile(profile: ServerProfile) {
        val isCustom = profile.kind == ServerKind.CUSTOM_DOGFIELD
        prefs.edit()
            .putBoolean("use_custom_server", isCustom)
            .apply {
                if (isCustom) putString("custom_server_url", profile.baseUrl)
            }
            .apply()
        _uiState.update {
            it.copy(
                selectedProfile = profile,
                customServerUrl = if (isCustom) profile.baseUrl else it.customServerUrl,
                statusBanner = "Server: ${profile.displayName}",
            )
        }
        refreshUserCounts()
    }

    fun toggleHaptics() {
        val next = !_uiState.value.hapticsEnabled
        prefs.edit().putBoolean("haptics_enabled", next).apply()
        _uiState.update { it.copy(hapticsEnabled = next) }
    }

    fun toggleSfx() {
        val next = !_uiState.value.sfxEnabled
        prefs.edit().putBoolean("sfx_enabled", next).apply()
        _uiState.update { it.copy(sfxEnabled = next) }
    }

    fun cycleBezelSensitivity() {
        val current = _uiState.value.bezelSensitivityPx
        val next = when {
            current <= 42f -> 48f
            current >= 60f -> 40f
            else -> 64f
        }
        prefs.edit().putFloat("bezel_sensitivity_px", next).apply()
        _uiState.update { it.copy(bezelSensitivityPx = next) }
    }

    fun updateProphetName(name: String) {
        val cleaned = name.trim().take(16).ifEmpty { "WatchProphet" }
        prefs.edit().putString("prophet_name", cleaned).apply()
        _uiState.update { it.copy(prophetName = cleaned) }
    }

    fun openNameEditor() {
        _uiState.update {
            it.copy(
                showNameEditor = true,
                nameEditorDraft = it.prophetName,
                nameEditorFocusIndex = 0,
            )
        }
    }

    fun updateNameEditorDraft(draft: String) {
        val sanitized = draft.replace("\n", "").replace("\r", "").take(16)
        _uiState.update { it.copy(nameEditorDraft = sanitized) }
    }

    fun saveNameEditor() {
        updateProphetName(_uiState.value.nameEditorDraft)
        _uiState.update { it.copy(showNameEditor = false) }
    }

    fun closeNameEditor() {
        _uiState.update { it.copy(showNameEditor = false) }
    }

    private fun clickSettings(index: Int) {
        when (index) {
            0 -> openNameEditor()
            1 -> cycleServerProfile()
            2 -> toggleHaptics()
            3 -> toggleSfx()
            4 -> cycleBezelSensitivity()
            5 -> _uiState.update { it.copy(screen = WatchScreen.HOME, homeFocusIndex = 0, errorBanner = null) }
        }
    }

    fun effectiveBattleHand(s: WatchFieldUiState): List<ItemSlot> {
        val real = s.myPlayer?.items.orEmpty()
        if (s.turnPhase != TurnPhase.MY_ATTACK_TURN) return real
        val hasDiscardable = real.any { slot ->
            val def = catalog.byId(slot.effectiveModelId())
            def != null && def.category != Category.WEAPONS && def.ability !in setOf("revive", "attractDanger")
        }
        if (!hasDiscardable || real.any { it.id == 0 }) return real
        val virtualModelId = if (s.isApocalypse) 2 else 1 // 1 = Discard, 2 = Sacrifice
        return real + ItemSlot(id = 0, modelId = virtualModelId)
    }

    fun canPray(s: WatchFieldUiState): Boolean {
        if (s.turnPhase != TurnPhase.MY_ATTACK_TURN) return false
        val hand = s.myPlayer?.items ?: return false
        return hand.none { catalog.byId(it.effectiveModelId())?.category == Category.WEAPONS }
    }

    fun hasPassAction(s: WatchFieldUiState): Boolean = canPray(s)

    fun passActionIndex(s: WatchFieldUiState): Int = effectiveBattleHand(s).size

    fun battleFocusItemCount(s: WatchFieldUiState): Int {
        val handSize = effectiveBattleHand(s).size
        return handSize + (if (hasPassAction(s)) 1 else 0)
    }

    fun isSlotPlayable(s: WatchFieldUiState, slot: ItemSlot): Boolean {
        val me = s.myPlayer ?: return false
        val hand = effectiveBattleHand(s)
        val def = catalog.byId(slot.effectiveModelId()) ?: return false
        val ctx = selectionContextFor(s) ?: return false
        if (slot.id in s.stagedSlotIds) return true
        val stagedDefs = s.stagedSlotIds.mapNotNull { id ->
            hand.firstOrNull { it.id == id }?.let { catalog.byId(it.effectiveModelId()) }
        }
        if (!BattleRules.canApplyCommand(stagedDefs, def, ctx.copy(candidateUsedOverlay = slot.used))) {
            return false
        }
        val hasCutCost = hand.any {
            it.id !in s.stagedSlotIds && it.id != slot.id && catalog.byId(it.effectiveModelId())?.ability == "cutCost"
        }
        if (!hasCutCost && BattleRules.calculateMpCost(stagedDefs + def) > me.mp) {
            return false
        }
        return true
    }

    fun focusableBattleIndices(s: WatchFieldUiState): List<Int> {
        val hand = effectiveBattleHand(s)
        val indices = mutableListOf<Int>()
        hand.forEachIndexed { idx, slot ->
            if (s.turnPhase == TurnPhase.WAITING_FOR_OPPONENT || isSlotPlayable(s, slot)) {
                indices.add(idx)
            }
        }
        if (hasPassAction(s)) {
            indices.add(passActionIndex(s))
        }
        return indices
    }

    private fun snapBattleFocus(
        s: WatchFieldUiState,
        preferHandIndex: Int? = null,
        preferFirstPlayable: Boolean = false,
    ): Int {
        val valid = focusableBattleIndices(s)
        if (valid.isEmpty()) return 0
        if (preferHandIndex != null && preferHandIndex in valid) {
            return preferHandIndex
        }
        if (preferFirstPlayable) {
            val hand = effectiveBattleHand(s)
            val firstPlayable = hand.indexOfFirst { isSlotPlayable(s, it) }
            if (firstPlayable >= 0 && firstPlayable in valid) {
                return firstPlayable
            }
        }
        if (s.handFocusIndex in valid) return s.handFocusIndex
        val hand = effectiveBattleHand(s)
        val firstPlayable = hand.indexOfFirst { isSlotPlayable(s, it) }
        if (firstPlayable >= 0 && firstPlayable in valid) {
            return firstPlayable
        }
        return valid.first()
    }

    fun selectionContextFor(s: WatchFieldUiState): CommandSelectionContext? {
        val me = s.myPlayer ?: return null
        val game = s.gameState ?: return null
        return when (s.turnPhase) {
            TurnPhase.MY_ATTACK_TURN -> CommandSelectionContext(mode = CommandMode.NORMAL)
            TurnPhase.MY_DEFENSE_TURN -> {
                val incoming = game.attack ?: return null
                val defs = incoming.itemModelIds.mapNotNull { catalog.byId(it) }
                CommandSelectionContext(
                    mode = CommandMode.DEFENSE,
                    hasFlashCurse = Curse.FLASH in me.curses,
                    incomingAttack = IncomingAttackContext(
                        items = defs,
                        hasAttackValue = BattleRules.hasAttackValue(defs, incoming.attack),
                    ),
                )
            }
            else -> null
        }
    }

    fun onBattleTopHalfTap() {
        val s = _uiState.value
        if (s.screen != WatchScreen.BATTLE || s.isSubmittingCommand) return
        if (skipPlayback()) return
        if (s.turnPhase == TurnPhase.GAME_OVER) {
            if (s.activeMode == GameMode.PRIVATE) {
                if (s.isRoomOwner) finishPrivateBattle()
            } else {
                leaveCurrentRoom()
            }
            return
        }
        if (s.stagedSlotIds.isNotEmpty()) {
            submitStagedCommand(s)
        } else if (s.turnPhase == TurnPhase.MY_DEFENSE_TURN) {
            playSfx("command")
            dispatchCommand(CommandPayload(itemIds = emptyList()), s.gameState?.updateCount)
        } else if (canPray(s)) {
            playSfx("command")
            dispatchCommand(CommandPayload(itemIds = emptyList()), s.gameState?.updateCount)
        }
    }

    fun onBattleBottomHalfTap() {
        val s = _uiState.value
        if (s.screen != WatchScreen.BATTLE || s.isSubmittingCommand) return
        if (skipPlayback()) return
        val hand = effectiveBattleHand(s)
        if (hand.isEmpty()) return
        val handIdx = if (s.handFocusIndex in hand.indices) {
            s.handFocusIndex
        } else {
            hand.indexOfFirst { isSlotPlayable(s, it) }.takeIf { it >= 0 } ?: 0
        }
        toggleCardSelection(s, handIdx)
    }

    fun onBattleCardTap(handIdx: Int) {
        val s = _uiState.value
        if (s.screen != WatchScreen.BATTLE || s.isSubmittingCommand) return
        val hand = effectiveBattleHand(s)
        if (handIdx !in hand.indices) return
        if (s.turnPhase == TurnPhase.WAITING_FOR_OPPONENT) {
            _uiState.update { it.copy(handFocusIndex = handIdx) }
            return
        }
        toggleCardSelection(s, handIdx)
    }

    private fun revalidateAfterDeselect(s: WatchFieldUiState, hand: List<ItemSlot>, removedId: Int): List<Int> {
        if (s.turnPhase != TurnPhase.MY_DEFENSE_TURN && s.stagedSlotIds.firstOrNull() == removedId) {
            return emptyList()
        }
        val ctx = selectionContextFor(s) ?: return emptyList()
        val retainedIds = mutableListOf<Int>()
        val retainedDefs = mutableListOf<ItemDefinition>()
        for (id in s.stagedSlotIds) {
            if (id == removedId) continue
            val slot = hand.firstOrNull { it.id == id } ?: continue
            val def = catalog.byId(slot.effectiveModelId()) ?: continue
            if (BattleRules.canApplyCommand(retainedDefs, def, ctx.copy(candidateUsedOverlay = slot.used))) {
                retainedIds += id
                retainedDefs += def
            }
        }
        return retainedIds
    }

    private fun toggleCardSelection(s: WatchFieldUiState, handIdx: Int) {
        if (s.isSubmittingCommand) return
        val me = s.myPlayer ?: return
        val hand = effectiveBattleHand(s)
        if (handIdx !in hand.indices) return
        val slot = hand[handIdx]
        val def = catalog.byId(slot.effectiveModelId()) ?: return
        if (!isSlotPlayable(s, slot)) return

        if (s.turnPhase == TurnPhase.MY_ATTACK_TURN && def.ability == "exchange" && s.stagedSlotIds.isEmpty()) {
            _uiState.update {
                it.copy(
                    exchangeModal = ExchangeModalState(
                        exchangeSlotId = slot.id,
                        baseHp = me.hp,
                        baseMp = me.mp,
                        baseCp = me.cp,
                        draftHp = me.hp,
                        draftMp = me.mp,
                        draftCp = me.cp,
                    ),
                )
            }
            return
        }

        val updatedIds = if (slot.id in s.stagedSlotIds) {
            playSfx("cancel-item")
            revalidateAfterDeselect(s, hand, slot.id)
        } else {
            playSfx("select-item")
            s.stagedSlotIds + slot.id
        }
        _uiState.update { state ->
            val next = state.copy(stagedSlotIds = updatedIds, errorBanner = null)
            next.copy(handFocusIndex = snapBattleFocus(next, preferHandIndex = handIdx))
        }
    }

    private fun clickBattleItem(s: WatchFieldUiState) {
        if (s.isSubmittingCommand) return
        if (s.turnPhase == TurnPhase.GAME_OVER) {
            if (s.activeMode == GameMode.PRIVATE) {
                if (s.isRoomOwner) finishPrivateBattle()
            } else {
                leaveCurrentRoom()
            }
            return
        }
        val me = s.myPlayer ?: return
        val hand = effectiveBattleHand(s)
        val focus = s.handFocusIndex

        val handIdx = focus
        if (handIdx in hand.indices) {
            val slot = hand[handIdx]
            val def = catalog.byId(slot.effectiveModelId()) ?: return
            if (!isSlotPlayable(s, slot)) return

            if (s.turnPhase == TurnPhase.MY_ATTACK_TURN && def.ability == "exchange" && s.stagedSlotIds.isEmpty()) {
                _uiState.update {
                    it.copy(
                        exchangeModal = ExchangeModalState(
                            exchangeSlotId = slot.id,
                            baseHp = me.hp,
                            baseMp = me.mp,
                            baseCp = me.cp,
                            draftHp = me.hp,
                            draftMp = me.mp,
                            draftCp = me.cp,
                        ),
                    )
                }
                return
            }

            if (slot.id in s.stagedSlotIds) {
                submitStagedCommand(s)
                return
            }

            val updatedIds = s.stagedSlotIds + slot.id
            playSfx("select-item")
            _uiState.update { state ->
                val next = state.copy(stagedSlotIds = updatedIds, errorBanner = null)
                next.copy(handFocusIndex = snapBattleFocus(next, preferHandIndex = handIdx))
            }
            return
        }

        if (hasPassAction(s) && focus == passActionIndex(s)) {
            val hasWeapons = me.items.any { catalog.byId(it.effectiveModelId())?.category == Category.WEAPONS }
            val alert = BattleRules.validateItemAction(
                models = emptyList(),
                availableMp = me.mp,
                mode = if (s.turnPhase == TurnPhase.MY_DEFENSE_TURN) CommandMode.DEFENSE else CommandMode.NORMAL,
                hasWeaponsInHand = hasWeapons,
            )
            if (alert != null) {
                playSfx("alert")
                _uiState.update { it.copy(errorBanner = alertMessage(alert)) }
                return
            }
            playSfx("command")
            dispatchCommand(CommandPayload(itemIds = emptyList()), s.gameState?.updateCount)
        }
    }

    private fun alertMessage(code: String): String = when (code) {
        "pray" -> "Can not pray because having weapons"
        "discard" -> "Select artifacts to discard"
        "sacrifice" -> "Select artifacts to sacrifice"
        "sell" -> "Select artifacts to sell"
        "miracles" -> "Not enough MP"
        else -> "Invalid action ($code)"
    }

    fun effectiveStagedTarget(s: WatchFieldUiState): PlayerStatus? {
        if (s.turnPhase != TurnPhase.MY_ATTACK_TURN) return null
        val me = s.myPlayer ?: return null
        val hand = effectiveBattleHand(s)
        val models = s.stagedSlotIds.mapNotNull { id ->
            hand.firstOrNull { it.id == id }?.let { catalog.byId(it.effectiveModelId()) }
        }
        val first = models.firstOrNull() ?: return null
        if (models.any { it.ability == "attackEveryEnemy" } ||
            first.ability in setOf("exchange", "discard", "sacrifice", "callPhenomenon", "danger", "attackSomebody") ||
            first.hitRate > 0
        ) {
            return null
        }
        val explicit = s.explicitTargetPlayerId?.let { tid ->
            s.gameState?.players?.firstOrNull { it.id == tid && !it.dead }
        }
        if (explicit != null) return explicit

        val isDirect = first.isDirectTargetCommand() || first.ability == "atkBy2xMP"
        if (!isDirect) return me

        return s.selectedTargetPlayerId
            ?.let { tid -> s.gameState?.players?.firstOrNull { it.id == tid && !it.dead && it.id != me.id && !it.isAllyOf(me) } }
            ?: s.opponent?.takeIf { !it.dead && it.id != me.id && !it.isAllyOf(me) }
            ?: s.gameState?.players?.firstOrNull { !it.dead && it.id != me.id && !it.isAllyOf(me) }
    }

    private fun submitStagedCommand(s: WatchFieldUiState) {
        val me = s.myPlayer ?: return
        val hand = effectiveBattleHand(s)
        val models = s.stagedSlotIds.mapNotNull { id ->
            hand.firstOrNull { it.id == id }?.let { catalog.byId(it.effectiveModelId()) }
        }
        val mode = if (s.turnPhase == TurnPhase.MY_DEFENSE_TURN) CommandMode.DEFENSE else CommandMode.NORMAL
        val alert = BattleRules.validateItemAction(models, me.mp, mode, hasWeaponsInHand = false)
        if (alert != null) {
            playSfx("alert")
            _uiState.update { it.copy(errorBanner = alertMessage(alert)) }
            return
        }
        playSfx("command")
        val chosen = if (mode == CommandMode.NORMAL) effectiveStagedTarget(s) else null
        val targetId = if (chosen == null || chosen.id == me.id) null else chosen.id
        dispatchCommand(CommandPayload(itemIds = s.stagedSlotIds, targetPlayerId = targetId), s.gameState?.updateCount)
    }

    private fun resolveFocusedOpponent(
        players: List<PlayerStatus>,
        myId: Int,
        preferredTargetId: Int?,
        game: GameState,
    ): PlayerStatus? {
        val me = players.firstOrNull { it.id == myId }
        val incoming = game.attack
        if (incoming != null && incoming.targetPlayerId == myId && incoming.playerId != myId) {
            players.firstOrNull { it.id == incoming.playerId }?.let { return it }
        }
        if (preferredTargetId != null) {
            players.firstOrNull { it.id == preferredTargetId && !it.dead && it.id != myId && !it.isAllyOf(me) }?.let { return it }
        }
        return players.firstOrNull { it.id != myId && !it.dead && !it.isAllyOf(me) }
            ?: players.firstOrNull { it.id != myId && !it.dead }
            ?: players.firstOrNull { it.id != myId }
    }

    fun onTurnTimerExpired() {
        val s = _uiState.value
        val mode = s.activeMode ?: return
        if (s.screen != WatchScreen.BATTLE || (mode != GameMode.DUEL && mode != GameMode.PRIVATE)) return
        val activeClient = client ?: return
        val roomId = s.activeRoomId ?: return
        viewModelScope.launch {
            if (s.turnPhase == TurnPhase.WAITING_FOR_OPPONENT) {
                activeClient.kickTimedOutPlayer()
            }
            runCatching { activeClient.fetchRoom(mode, roomId) }
                .onSuccess { fresh -> enqueueRoomSnapshot(fresh) }
        }
    }

    fun selectExchangeStat(target: ExchangeFocus) {
        if (target != ExchangeFocus.MP && target != ExchangeFocus.CP) return
        val em = _uiState.value.exchangeModal ?: return
        playSfx("click")
        _uiState.update { it.copy(exchangeModal = em.copy(focus = target, isAdjusting = true)) }
    }

    fun confirmExchange() {
        val em = _uiState.value.exchangeModal ?: return
        val payload = CommandPayload(
            itemIds = listOf(em.exchangeSlotId),
            mp = em.draftMp,
            cp = em.draftCp,
        )
        playSfx("command")
        _uiState.update { it.copy(exchangeModal = null) }
        dispatchCommand(payload, _uiState.value.gameState?.updateCount)
    }

    fun cancelExchange() {
        if (_uiState.value.exchangeModal == null) return
        playSfx("cancel-item")
        _uiState.update { it.copy(exchangeModal = null) }
    }

    fun adjustExchangeStat(target: ExchangeFocus, delta: Int) {
        val em = _uiState.value.exchangeModal ?: return
        val updated = when (target) {
            ExchangeFocus.MP -> {
                val t = BattleRules.transferStat(em.draftHp, em.draftMp, delta)
                em.copy(draftHp = t.hp, draftMp = t.target, focus = ExchangeFocus.MP, isAdjusting = true)
            }
            ExchangeFocus.CP -> {
                val t = BattleRules.transferStat(em.draftHp, em.draftCp, delta)
                em.copy(draftHp = t.hp, draftCp = t.target, focus = ExchangeFocus.CP, isAdjusting = true)
            }
            else -> em
        }
        if (updated != em) {
            playSfx("click")
            _uiState.update { it.copy(exchangeModal = updated) }
        }
    }

    private fun rotateExchange(em: ExchangeModalState, delta: Int) {
        if (!em.isAdjusting) {
            val order = ExchangeFocus.entries
            val next = order[((em.focus.ordinal + delta) % order.size + order.size) % order.size]
            _uiState.update { it.copy(exchangeModal = em.copy(focus = next)) }
            return
        }
        val updated = when (em.focus) {
            ExchangeFocus.MP -> {
                val t = BattleRules.transferStat(em.draftHp, em.draftMp, delta)
                em.copy(draftHp = t.hp, draftMp = t.target)
            }
            ExchangeFocus.CP -> {
                val t = BattleRules.transferStat(em.draftHp, em.draftCp, delta)
                em.copy(draftHp = t.hp, draftCp = t.target)
            }
            else -> em
        }
        if (updated != em) {
            playSfx("click")
            _uiState.update { it.copy(exchangeModal = updated) }
        }
    }

    private fun clickExchange(em: ExchangeModalState) {
        if (em.isAdjusting) {
            _uiState.update { it.copy(exchangeModal = em.copy(isAdjusting = false)) }
            return
        }
        when (em.focus) {
            ExchangeFocus.MP, ExchangeFocus.CP ->
                _uiState.update { it.copy(exchangeModal = em.copy(isAdjusting = true)) }
            ExchangeFocus.CONFIRM -> confirmExchange()
            ExchangeFocus.CANCEL -> cancelExchange()
        }
    }

    private fun submitBuyOffer(bought: Boolean) {
        val effectiveBought = bought && (_uiState.value.buyOfferModal?.let { it.myCp >= it.offeredItem.price } ?: true)
        playSfx("command")
        _uiState.update { it.copy(buyOfferModal = null) }
        dispatchCommand(CommandPayload(bought = effectiveBought), _uiState.value.gameState?.updateCount)
    }

    fun playTimerAlarm() {
        playSfx("time-gauge-alarm")
    }

    private fun playSfx(name: String) {
        if (_uiState.value.sfxEnabled) {
            soundPlayer.play(name)
        }
    }

    private fun eventSoundName(event: BattleEvent): String? = when (event.action) {
        "gift" -> "gift"
        "dealDamage", "damage" -> "deal-damage"
        "dealDarkDamage" -> "deal-dark-damage"
        "hit" -> "hit"
        "miss" -> "miss"
        "block" -> "block"
        "reflect" -> "reflect"
        "bounce" -> "bounce"
        "safe" -> "safe"
        "canNotBuy" -> "poor"
        "pray" -> "pray"
        "exchange" -> "exchange"
        "buy" -> "select-item"
        "setBought" -> if (event.bought) "buy" else "click"
        "sell" -> "buy"
        "boostHP", "setHPOfEverybody" -> "boost-hp"
        "boostMP" -> "boost-mp"
        "boostCP", "boostCPOfEverybody", "collectCPOfEverybody", "takeCP" -> "boost-cp"
        "addCurse", "setCurseOfEverybody" -> "add-curse"
        "disease" -> "disease"
        "upgradeDisease" -> "upgrade-disease"
        "upgradeHeaven" -> "upgrade-heaven"
        "removeCurses" -> "remove-curses"
        "setGuardian", "setGuardianOfEverybody" -> "set-guardian"
        "removeGuardian" -> "remove-guardian"
        "phenomenon" -> "phenomenon"
        "addItem" -> "add-item"
        "sacrifice" -> "sacrifice"
        "removeItems", "removeUsedMiracles", "removeSomething" -> "remove-items"
        "redraw" -> "redraw"
        "revive" -> "revive"
        "confuseEverybody" -> "confusion"
        "die" -> "die"
        "attackByGuardian" -> "attack-by-guardian"
        "attractDanger" -> "attract-danger"
        else -> null
    }

    private fun dispatchCommand(payload: CommandPayload, updateCount: Int?) {
        if (_uiState.value.isSubmittingCommand) return
        val activeClient = client
        val mode = _uiState.value.activeMode
        val roomId = _uiState.value.activeRoomId
        if (activeClient == null) {
            _uiState.update { it.copy(stagedSlotIds = emptyList(), errorBanner = null) }
            return
        }
        _uiState.update { it.copy(isSubmittingCommand = true, errorBanner = null) }
        viewModelScope.launch {
            try {
                runCatching {
                    activeClient.submitCommand(payload, updateCount)
                }.onSuccess {
                    if (mode != null && roomId != null) {
                        runCatching { activeClient.fetchRoom(mode, roomId) }
                            .onSuccess { fresh -> enqueueRoomSnapshot(fresh) }
                    }
                }.onFailure { err ->
                    playSfx("alert")
                    _uiState.update { it.copy(errorBanner = err.message ?: "Command failed", isSubmittingCommand = false) }
                    if (mode != null && roomId != null) {
                        runCatching { activeClient.fetchRoom(mode, roomId) }
                            .onSuccess { fresh ->
                                enqueueRoomSnapshot(fresh)
                                _uiState.update { it.copy(errorBanner = null) }
                            }
                    }
                }
            } finally {
                _uiState.update { if (it.isSubmittingCommand) it.copy(isSubmittingCommand = false) else it }
            }
        }
    }

    private fun formatEvent(event: BattleEvent, game: GameState): String {
        val actor = game.players.firstOrNull { it.id == event.playerId }?.name ?: "P${event.playerId}"
        return when (event.action) {
            "dealDamage", "dealDarkDamage", "damage" -> "$actor took ${event.damage} dmg"
            "hit" -> "Hit!"
            "miss" -> "Miss!"
            "block" -> "$actor blocked!"
            "reflect" -> "$actor reflected!"
            "bounce" -> "$actor bounced!"
            "safe" -> "$actor is safe"
            "canNotBuy" -> "$actor couldn't buy"
            "pray" -> "$actor prayed"
            "exchange" -> "$actor exchanged"
            "die" -> "$actor ascended!"
            "revive" -> "$actor revived!"
            "phenomenon" -> "Phenomenon!"
            "removeCurses" -> "$actor erased curses"
            "setGuardian", "setGuardianOfEverybody" -> "$actor summoned guardian"
            "addCurse", "setCurseOfEverybody" ->
                "$actor caught ${event.curse?.wireKey?.replaceFirstChar(Char::uppercase) ?: "curse"}"
            "boostHP", "hp" -> "$actor HP+${event.hp}"
            "boostMP", "mp" -> "$actor MP+${event.mp}"
            "boostCP", "cp" -> "$actor \$+${event.cp}"
            "buy" -> "Offer: ${event.item?.let { catalog.byId(it.effectiveModelId())?.name } ?: "artifact"}"
            "setBought" -> {
                val itemName = event.item?.let { catalog.byId(it.effectiveModelId())?.name }
                if (event.bought) {
                    if (itemName != null) "$actor bought $itemName" else "$actor bought item"
                } else {
                    if (itemName != null) "$actor declined $itemName" else "$actor declined"
                }
            }
            else -> "$actor: ${event.action}"
        }
    }

    override fun onCleared() {
        roomWatchJob?.cancel()
        keepAliveJob?.cancel()
        playbackJob?.cancel()
        pendingSnapshots.clear()
        client?.close()
        soundPlayer.release()
        super.onCleared()
    }
}
