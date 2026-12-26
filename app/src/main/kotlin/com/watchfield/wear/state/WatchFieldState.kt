package com.watchfield.wear.state

import com.watchfield.protocol.Curse
import com.watchfield.protocol.GameMode
import com.watchfield.protocol.GameState
import com.watchfield.protocol.Guardian
import com.watchfield.protocol.ItemDefinition
import com.watchfield.protocol.ItemElement
import com.watchfield.protocol.PlayerStatus
import com.watchfield.protocol.RoomState
import com.watchfield.protocol.ServerProfile
import com.watchfield.protocol.Team
import com.watchfield.protocol.TurnPhase
import com.watchfield.protocol.UserCounts

enum class WatchScreen {
    HOME,
    MATCHMAKING,
    LOBBY,
    BATTLE,
    SETTINGS,
}

enum class ExchangeFocus { MP, CP, CONFIRM, CANCEL }

enum class ApocalypsePickerTarget {
    TRAINING,
    LOBBY,
}

enum class GameOverOutcome {
    VICTORY,
    DEFEAT,
    DRAW,
}

data class ExchangeModalState(
    val exchangeSlotId: Int,
    val baseHp: Int,
    val baseMp: Int,
    val baseCp: Int,
    val draftHp: Int,
    val draftMp: Int,
    val draftCp: Int,
    val focus: ExchangeFocus = ExchangeFocus.MP,
    val isAdjusting: Boolean = false,
)

data class BuyOfferModalState(
    val offeredItem: ItemDefinition,
    val myCp: Int,
    val focusBuy: Boolean = true,
)

data class BattleLogEntry(
    val id: Int,
    val text: String,
)

enum class PlaybackBannerTone {
    NEUTRAL,
    HIT,
    MISS,
    DAMAGE,
    DARK_DAMAGE,
    HEAL_HP,
    HEAL_MP,
    GAIN_CP,
    BLOCK,
    REFLECT,
    BOUNCE,
    SAFE,
    POOR,
    CURSE,
    DIE,
}

enum class PlaybackDeltaKind {
    DAMAGE,
    HEAL_HP,
    HEAL_MP,
    GAIN_CP,
}

data class BattlePlaybackState(
    val stepId: Int,
    val attackerIsEnemy: Boolean = false,
    val targetIsEnemy: Boolean? = null,
    val attackDefs: List<ItemDefinition> = emptyList(),
    val defenseDefs: List<ItemDefinition> = emptyList(),
    val attackLabel: String? = null,
    val attackElement: ItemElement? = null,
    val defenseLabel: String? = null,
    val defenseElement: ItemElement? = null,
    val defenseResponse: String? = null,
    val popupTitle: String? = null,
    val popupSubtitle: String? = null,
    val popupTone: PlaybackBannerTone = PlaybackBannerTone.NEUTRAL,
    val popupCurse: Curse? = null,
    val popupGuardian: Guardian? = null,
    val enemyDeltaText: String? = null,
    val enemyDeltaKind: PlaybackDeltaKind? = null,
    val myDeltaText: String? = null,
    val myDeltaKind: PlaybackDeltaKind? = null,
    val isThirdPartyClash: Boolean = false,
    val thirdPartyDefender: PlayerStatus? = null,
    val thirdPartyDefenderName: String? = null,
    val thirdPartyDefenderHp: Int? = null,
    val thirdPartyDefenderGuardian: Guardian? = null,
    val thirdPartyDefenderCurses: Set<Curse> = emptySet(),
    val hideEnemyAttackCards: Boolean = false,
    val hiddenEnemyCardCount: Int = 0,
    val durationMs: Long = 1150L,
)

data class WatchFieldUiState(
    val screen: WatchScreen = WatchScreen.HOME,
    val prophetName: String = "WatchProphet",
    val duelRating: Int = 1500,
    val isConnected: Boolean = false,
    val selectedProfile: ServerProfile = ServerProfile.GODFIELD_NET,
    val customServerUrl: String = "http://10.0.2.2:8787",
    val userCounts: UserCounts = UserCounts(),
    val isBusy: Boolean = false,
    val statusBanner: String? = null,
    val errorBanner: String? = null,

    // Preferences
    val hapticsEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val bezelSensitivityPx: Float = 48f, // 40f Crisp, 48f Standard, 64f Relaxed

    // Home / Settings focus indices
    val homeFocusIndex: Int = 0, // 0 = Royal Duel, 1 = Hidden Melee, 2 = Training (mode-only wheel)
    val homeCarouselStep: Int = 0, // continuous step for smooth wrap-around carousel animation
    val settingsFocusIndex: Int = 0, // 0 = Name, 1 = Server, 2 = Haptics, 3 = SFX, 4 = Bezel, 5 = Back
    val showNameEditor: Boolean = false,
    val nameEditorDraft: String = "",
    val nameEditorFocusIndex: Int = 0, // 0 = Input, 1 = Save, 2 = Cancel
    val nameEditorKeyboardTick: Int = 0,
    val isSubmittingCommand: Boolean = false,

    // Hidden Melee (Private Room) password & lobby
    val showRoomPasswordModal: Boolean = false,
    val roomPasswordDraft: String = "",
    val roomPasswordFocusIndex: Int = 0, // 0 = Input, 1 = Chant, 2 = Cancel
    val roomPasswordKeyboardTick: Int = 0,
    val activeRoomPassword: String = "",
    val lobbyFocusIndex: Int = 0,

    // Active room & game
    val activeMode: GameMode? = null,
    val activeRoomId: String? = null,
    val myUserId: String? = null,
    val roomState: RoomState? = null,
    val gameState: GameState? = null,
    val myPlayer: PlayerStatus? = null,
    val opponent: PlayerStatus? = null,
    val turnPhase: TurnPhase = TurnPhase.WAITING_FOR_OPPONENT,
    val turnStartedAtMs: Long = 0L,
    val turnDurationMs: Long = 0L,

    // Battle hand & staged combo
    val handFocusIndex: Int = 0,
    val stagedSlotIds: List<Int> = emptyList(),
    val battleLog: List<BattleLogEntry> = emptyList(),
    val latestEventBanner: String? = null,
    val playback: BattlePlaybackState? = null,

    // Modals (priority: NameEditor > RoomPassword > ApocalypsePicker > TrainingSetup > TargetPicker > BuyOffer > Exchange > LeaveConfirm > BattleLog)
    val apocalypsePickerTarget: ApocalypsePickerTarget? = null,
    val apocalypsePickerFocusIndex: Int = 3, // 0 = 1, 1 = 50, 2 = 75, 3 = 100, 4 = 150, 5 = None
    val showTrainingSetup: Boolean = false,
    val trainingBotCount: Int = 1, // 1..8 bots (playerCount = trainingBotCount + 1)
    val trainingTiebreakGF: Int? = 100,
    val trainingSetupFocusIndex: Int = 1, // 0 = Apocalypse, 1 = Bots (wheel-locked), 2 = Start Battle, 3 = Cancel
    val selectedTargetPlayerId: Int? = null,
    val explicitTargetPlayerId: Int? = null,
    val showTargetPicker: Boolean = false,
    val targetPickerFocusIndex: Int = 0,
    val buyOfferModal: BuyOfferModalState? = null,
    val exchangeModal: ExchangeModalState? = null,
    val showLeaveConfirm: Boolean = false,
    val leaveConfirmStayFocused: Boolean = true,
    val showBattleLog: Boolean = false,
    val battleLogScrollIndex: Int = 0,
) {
    val isMelee: Boolean
        get() = (gameState?.players?.size ?: 0) > 2

    val meleeRivals: List<PlayerStatus>
        get() = gameState?.players.orEmpty().filter { it.id != myPlayer?.id }

    val targetPickerPlayers: List<PlayerStatus>
        get() {
            val all = gameState?.players.orEmpty()
            val me = myPlayer ?: return all
            return listOf(me) + all.filter { it.id != me.id }
        }

    val bezelSensitivityLabel: String
        get() = when {
            bezelSensitivityPx <= 42f -> "Crisp"
            bezelSensitivityPx >= 60f -> "Relaxed"
            else -> "Standard"
        }

    val isApocalypse: Boolean
        get() {
            val g = gameState ?: return false
            val tb = g.tiebreakGF ?: return false
            return g.gf >= tb
        }

    val homeModeIndex: Int
        get() = ((homeCarouselStep % 3) + 3) % 3

    val isRoomOwner: Boolean
        get() = myUserId != null && roomState?.users?.firstOrNull()?.userId == myUserId

    val myLobbyTeam: Team?
        get() = roomState?.entries?.firstOrNull { it.userId == myUserId }?.team

    fun gameOverOutcome(): GameOverOutcome {
        val survivors = gameState?.players?.filter { !it.dead }.orEmpty()
        if (survivors.isEmpty()) return GameOverOutcome.DRAW
        val me = myPlayer ?: return GameOverOutcome.VICTORY
        return if (survivors.any { it.id == me.id || it.isAllyOf(me) }) {
            GameOverOutcome.VICTORY
        } else {
            GameOverOutcome.DEFEAT
        }
    }
}
