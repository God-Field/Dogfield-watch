package com.watchfield.wear.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.wear.compose.material3.Text
import com.watchfield.protocol.BattleRules
import com.watchfield.protocol.Category
import com.watchfield.protocol.Curse
import com.watchfield.protocol.GameMode
import com.watchfield.protocol.ItemDefinition
import com.watchfield.protocol.ItemSlot
import com.watchfield.protocol.TurnPhase
import com.watchfield.wear.state.WatchFieldUiState
import com.watchfield.wear.state.WatchFieldViewModel
import kotlinx.coroutines.delay

@Composable
fun BattleScreen(
    state: WatchFieldUiState,
    viewModel: WatchFieldViewModel,
) {
    val me = state.myPlayer
    val opp = state.opponent
    val hand = viewModel.effectiveBattleHand(state)
    val hasPass = viewModel.hasPassAction(state)
    val passIdx = viewModel.passActionIndex(state)
    val apocalypse = state.isApocalypse

    val stagedDefs = state.stagedSlotIds.mapNotNull { id ->
        hand.firstOrNull { it.id == id }?.let { viewModel.catalog.byId(it.effectiveModelId()) }
    }
    val incoming = state.gameState?.attack
    val incomingDefs = incoming?.itemModelIds?.mapNotNull { viewModel.catalog.byId(it) }.orEmpty()
    val incomingCategory = incomingDefs.firstOrNull()?.let {
        if (it.ability == "categoryWeapons") Category.WEAPONS else it.category
    }
    val effectiveIncomingElement = if (stagedDefs.firstOrNull()?.ability == "filterAtkElement") {
        null
    } else {
        BattleRules.getAttackElement(incomingDefs)
    }
    val isSellMode = stagedDefs.firstOrNull()?.ability == "sell"
    val isCutCostActive = stagedDefs.lastOrNull()?.category == Category.MIRACLES &&
        stagedDefs.firstOrNull()?.ability !in BattleRules.removalActions
    val stagedHasAttackValue = BattleRules.hasAttackValue(stagedDefs)
    val focusedHandIndex = when {
        hand.isEmpty() -> -1
        state.handFocusIndex in hand.indices -> state.handFocusIndex
        else -> hand.indexOfFirst { viewModel.isSlotPlayable(state, it) }
            .takeIf { it >= 0 }
            ?: state.handFocusIndex.coerceIn(0, hand.lastIndex)
    }
    val focusedDef = if (focusedHandIndex in hand.indices) {
        viewModel.catalog.byId(hand[focusedHandIndex].effectiveModelId())
    } else null
    val focusedDisguised = focusedHandIndex in hand.indices && hand[focusedHandIndex].fakeModelId > 0

    var timerFraction by remember(state.turnStartedAtMs, state.turnDurationMs, state.turnPhase) {
        mutableStateOf(
            if (state.turnDurationMs > 0L && state.turnStartedAtMs > 0L && state.turnPhase != TurnPhase.GAME_OVER) {
                ((state.turnStartedAtMs + state.turnDurationMs - System.currentTimeMillis()).toFloat() / state.turnDurationMs.toFloat())
                    .coerceIn(0f, 1f)
            } else null,
        )
    }
    LaunchedEffect(state.turnStartedAtMs, state.turnDurationMs, state.turnPhase) {
        if (state.turnDurationMs <= 0L || state.turnStartedAtMs <= 0L || state.turnPhase == TurnPhase.GAME_OVER) {
            timerFraction = null
            return@LaunchedEffect
        }
        var alarmPlayed = false
        while (true) {
            val rem = ((state.turnStartedAtMs + state.turnDurationMs - System.currentTimeMillis()).toFloat() / state.turnDurationMs.toFloat())
                .coerceIn(0f, 1f)
            timerFraction = rem
            if (!alarmPlayed && rem <= 0.34f && (state.turnPhase == TurnPhase.MY_ATTACK_TURN || state.turnPhase == TurnPhase.MY_DEFENSE_TURN)) {
                alarmPlayed = true
                viewModel.playTimerAlarm()
            }
            if (rem <= 0f) {
                delay(if (state.turnPhase == TurnPhase.WAITING_FOR_OPPONENT) 3_000L else 500L)
                viewModel.onTurnTimerExpired()
                break
            }
            delay(50L)
        }
    }
    val timerColor = when {
        timerFraction != null && timerFraction!! <= 0.34f -> WatchFieldColors.FireRed
        state.turnPhase == TurnPhase.WAITING_FOR_OPPONENT -> WatchFieldColors.HotPink
        else -> WatchFieldColors.BrandJade
    }

    Box(modifier = Modifier.fillMaxSize()) {

        // Daylight Aqua Swirl backdrop (tiebreak.webp at Apocalypse) + live countdown rim timer
        AquaSwirlBackdrop(
            screenAssetPath = if (apocalypse) "images/screens/tiebreak.webp" else "images/screens/room.webp",
            apocalypse = apocalypse,
            timerFraction = timerFraction,
            timerColor = timerColor,
        )
        if (me != null && Curse.FOG in me.curses) {
            val fogBmp = rememberAssetBitmap("images/screens/fog.webp")
            if (fogBmp != null) {
                Image(
                    bitmap = fogBmp,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().alpha(0.18f),
                )
            }
        }

        // Split-screen touch layer: Top arena (including South Lane) plays/forgives, Bottom strip chooses focused card
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.63f)
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                    ) { viewModel.onBattleTopHalfTap() }
                    .semantics { contentDescription = "Play selected cards" },
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.37f)
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                    ) { viewModel.onBattleBottomHalfTap() }
                    .semantics { contentDescription = "Choose card" },
            )
        }

        val activePlayback = state.playback
        val enemyActive = (activePlayback != null && activePlayback.attackerIsEnemy) ||
            (activePlayback == null && state.turnPhase == TurnPhase.WAITING_FOR_OPPONENT)
        val playerActive = (activePlayback != null && !activePlayback.attackerIsEnemy) ||
            (activePlayback == null && (state.turnPhase == TurnPhase.MY_ATTACK_TURN || state.turnPhase == TurnPhase.MY_DEFENSE_TURN))

        // Symmetric Top (Opponent) & Bottom (Player or 3rd-party Defender) Curved Stat HUDs
        val viewerFogged = me != null && !me.dead && Curse.FOG in me.curses && state.gameState?.isOver != true
        if (opp != null) {
            val oppObscured = viewerFogged && !opp.dead && opp.id != me?.id && !opp.isAllyOf(me)
            SymmetricPlayerRimHud(
                name = opp.name,
                hp = opp.hp,
                mp = opp.mp,
                cp = opp.cp,
                isEnemy = true,
                isTop = true,
                isActiveTurn = enemyActive,
                apocalypse = apocalypse,
                obscured = oppObscured,
                modifier = Modifier.zIndex(30f),
            )
        }
        val bottomIsThirdParty = activePlayback?.isThirdPartyClash == true && activePlayback.thirdPartyDefender != null
        val bottomHudPlayer = when {
            bottomIsThirdParty -> activePlayback!!.thirdPartyDefender
            me != null -> me
            else -> state.gameState?.players?.firstOrNull { it.id != opp?.id }
        }
        if (bottomHudPlayer != null) {
            val bottomObscured = viewerFogged && bottomHudPlayer.id != me?.id && !bottomHudPlayer.isAllyOf(me) && !bottomHudPlayer.dead
            SymmetricPlayerRimHud(
                name = bottomHudPlayer.name,
                hp = bottomHudPlayer.hp,
                mp = bottomHudPlayer.mp,
                cp = bottomHudPlayer.cp,
                isEnemy = bottomIsThirdParty || me == null,
                isTop = false,
                isActiveTurn = if (bottomIsThirdParty) true else playerActive,
                apocalypse = apocalypse,
                obscured = bottomObscured,
                modifier = Modifier.zIndex(30f),
            )
        }

        // Opponent curses / guardian icons curved cleanly along top arc
        val hideOppStatus = viewerFogged && opp != null && !opp.dead && opp.id != me?.id && !opp.isAllyOf(me)
        if (!hideOppStatus && opp != null && (opp.curses.isNotEmpty() || opp.guardian != null)) {
            CurvedTopStatusArc(
                guardian = opp.guardian,
                curses = opp.curses,
                modifier = Modifier.zIndex(25f),
            )
        }

        // Player's own Guardian & Curses curved cleanly along 9 o'clock left rim
        // (During a 3rd-party clash, temporarily show the defender's guardian & curses here)
        val thirdPartyDefender = activePlayback?.thirdPartyDefender
        val hideThirdPartyStatus = viewerFogged && activePlayback?.isThirdPartyClash == true &&
            thirdPartyDefender != null && !thirdPartyDefender.dead && !thirdPartyDefender.isAllyOf(me)
        val leftGuardian = when {
            hideThirdPartyStatus -> null
            activePlayback?.isThirdPartyClash == true -> activePlayback.thirdPartyDefenderGuardian
            else -> me?.guardian
        }
        val leftCurses = when {
            hideThirdPartyStatus -> emptySet()
            activePlayback?.isThirdPartyClash == true -> activePlayback.thirdPartyDefenderCurses
            else -> me?.curses.orEmpty()
        }
        if (leftGuardian != null || leftCurses.isNotEmpty()) {
            CurvedLeftStatusArc(
                guardian = leftGuardian,
                curses = leftCurses,
                modifier = Modifier.zIndex(25f),
            )
        }

        // Always-available Curved 3 o'clock Target Picker pill (1v1 & Melee, includes Self + Allies + Enemies)
        val playerCount = state.gameState?.players?.size ?: 0
        if (playerCount >= 2) {
            val aliveCount = state.gameState?.players?.count { !it.dead } ?: 0
            val pillLabel = if (state.explicitTargetPlayerId != null && state.explicitTargetPlayerId == me?.id) {
                "‹ You"
            } else {
                "‹ $aliveCount/$playerCount"
            }
            val pillBorder = when {
                state.explicitTargetPlayerId != null -> WatchFieldColors.FireRed
                state.stagedSlotIds.isNotEmpty() -> WatchFieldColors.FocusGold
                else -> WatchFieldColors.BrandJade
            }
            CurvedRightRimPill(
                label = pillLabel,
                fillColor = Color.White,
                borderColor = pillBorder,
                textColor = WatchFieldColors.RoyalRoseDeep,
                onClick = { viewModel.openTargetPicker() },
                modifier = Modifier.zIndex(32f),
            )
        }

        // CENTER STAGE: Mirror-Court Playback Clash OR Interactive Turn Stage
        if (activePlayback != null) {
            PlaybackClashStage(
                playback = activePlayback,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 41.dp),
            )
        } else {
            CenterBattleStage(
                state = state,
                stagedDefs = stagedDefs,
                focusedDef = focusedDef,
                focusedDisguised = focusedDisguised,
                canPray = viewModel.canPray(state),
                passFocused = hasPass && state.handFocusIndex == passIdx,
                passIdx = passIdx,
                viewModel = viewModel,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 41.dp),
            )
        }

        state.errorBanner?.let { err ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 127.dp)
                    .zIndex(28f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(WatchFieldColors.ForgiveBrick.copy(alpha = 0.92f))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
                Text(
                    text = err,
                    color = WatchFieldColors.RoseWhisper,
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }

        // FLAT HORIZONTAL INVENTORY STRIP (tucks & fades cleanly behind curved bottom player pill)
        if (hand.isNotEmpty()) {
            val isDefending = state.turnPhase == TurnPhase.MY_DEFENSE_TURN
            val visibleSlots = buildPolarHandWindow(hand, focusedHandIndex)
            val offsetsX = mapOf(-2 to (-62).dp, -1 to (-34).dp, 0 to 0.dp, 1 to 34.dp, 2 to 62.dp)
            val edgeFade = mapOf(-2 to 0.42f, -1 to 0.88f, 0 to 1f, 1 to 0.88f, 2 to 0.42f)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(10f)
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Transparent,
                                    0.15f to Color.Black,
                                    0.85f to Color.Black,
                                    1.0f to Color.Transparent,
                                ),
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                // Focused gold bar above the center card
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 137.dp)
                        .size(width = 12.dp, height = 2.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(WatchFieldColors.FocusGold)
                        .alpha(if (activePlayback != null) 0.45f else 1f),
                )

                visibleSlots.sortedByDescending { kotlin.math.abs(it.offset) }.forEach { entry ->
                    val slot = entry.slot
                    val def = viewModel.catalog.byId(slot.effectiveModelId())
                    val itemIdx = entry.realIndex
                    val focused = state.handFocusIndex == itemIdx
                    val selected = slot.id in state.stagedSlotIds
                    val eligible = if (state.turnPhase == TurnPhase.WAITING_FOR_OPPONENT) {
                        true
                    } else {
                        viewModel.isSlotPlayable(state, slot)
                    }

                    val dx by animateDpAsState(
                        targetValue = offsetsX[entry.offset] ?: 0.dp,
                        animationSpec = tween(130),
                        label = "stripX",
                    )
                    val targetSize = when (kotlin.math.abs(entry.offset)) {
                        0 -> 36.dp
                        1 -> 29.dp
                        else -> 24.dp
                    }
                    val cardSize by animateDpAsState(
                        targetValue = targetSize,
                        animationSpec = tween(130),
                        label = "stripSize",
                    )
                    val liftY by animateDpAsState(
                        targetValue = if (selected) (-4).dp else 0.dp,
                        animationSpec = tween(130),
                        label = "stripLift",
                    )
                    val baseY = 159.dp - cardSize / 2f + liftY
                    val stripAlpha = (edgeFade[entry.offset] ?: 0.4f) * (if (activePlayback != null) 0.55f else 1f)

                    InventoryCardTile(
                        def = def,
                        selected = selected,
                        eligible = eligible,
                        badgeContext = CardBadgeContext(
                            isDefending = isDefending,
                            isPlayable = eligible || selected,
                            isSellMode = isSellMode,
                            isCutCostActive = isCutCostActive && !selected,
                            incomingCategory = incomingCategory,
                            incomingElement = effectiveIncomingElement,
                            hasAttackValue = stagedHasAttackValue,
                        ),
                        used = slot.used,
                        disguised = slot.fakeModelId > 0,
                        size = cardSize,
                        onClick = { viewModel.onBattleCardTap(entry.realIndex) },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset(x = dx, y = baseY)
                            .alpha(stripAlpha)
                            .zIndex(if (focused) 24f else if (selected) 18f else (10 - kotlin.math.abs(entry.offset)).toFloat()),
                    )
                }
            }
        }
    }
}

private data class PolarHandEntry(
    val slot: ItemSlot,
    val realIndex: Int,
    val offset: Int,
)

private fun buildPolarHandWindow(hand: List<ItemSlot>, focusIdx: Int): List<PolarHandEntry> {
    if (hand.isEmpty()) return emptyList()
    val safeFocus = focusIdx.coerceIn(0, hand.lastIndex)
    val count = minOf(5, hand.size)
    val startOffset = -(count / 2)
    return (0 until count).map { i ->
        val off = startOffset + i
        val realIdx = ((safeFocus + off) % hand.size + hand.size) % hand.size
        PolarHandEntry(hand[realIdx], realIdx, off)
    }.distinctBy { it.realIndex }
}

@Composable
private fun CenterBattleStage(
    state: WatchFieldUiState,
    stagedDefs: List<ItemDefinition>,
    focusedDef: ItemDefinition?,
    focusedDisguised: Boolean,
    canPray: Boolean,
    passFocused: Boolean,
    passIdx: Int,
    viewModel: WatchFieldViewModel,
    modifier: Modifier = Modifier,
) {
    val game = state.gameState
    val incoming = game?.attack
    val incomingDefs = incoming?.itemModelIds?.mapNotNull { viewModel.catalog.byId(it) }.orEmpty()

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        when (state.turnPhase) {
            TurnPhase.GAME_OVER -> {
                val outcome = state.gameOverOutcome()
                val (outcomeText, outcomeBg) = when (outcome) {
                    com.watchfield.wear.state.GameOverOutcome.VICTORY -> {
                        val label = if (state.myPlayer == null) {
                            val survivors = state.gameState?.players?.filter { !it.dead }.orEmpty()
                            if (survivors.size == 1) "${survivors.first().name} Wins" else "Victory"
                        } else {
                            "Victory"
                        }
                        label to WatchFieldColors.HotPink
                    }
                    com.watchfield.wear.state.GameOverOutcome.DEFEAT -> "Defeat" to WatchFieldColors.ForgiveBrick
                    com.watchfield.wear.state.GameOverOutcome.DRAW -> "Nobody Left" to WatchFieldColors.Periwinkle
                }
                if (state.activeMode == GameMode.PRIVATE) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        OriginalCommandPanel(
                            text = outcomeText,
                            textColor = WatchFieldColors.RoseWhisper,
                            bgColor = outcomeBg,
                            borderColor = WatchFieldColors.FocusIvory,
                            height = 26.dp,
                            fontSizeSp = 12f,
                            onClick = null,
                        )
                        if (state.isRoomOwner) {
                            OriginalCommandPanel(
                                text = "Finish Battle",
                                textColor = WatchFieldColors.MintPale,
                                bgColor = WatchFieldColors.BrandJade,
                                borderColor = WatchFieldColors.MintLight,
                                focused = true,
                                height = 24.dp,
                                fontSizeSp = 10f,
                                onClick = { viewModel.finishPrivateBattle() },
                            )
                        } else {
                            Text(
                                text = "Waiting for host...",
                                color = WatchFieldColors.BrandJadeDeep,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                } else {
                    OriginalCommandPanel(
                        text = outcomeText,
                        textColor = WatchFieldColors.RoseWhisper,
                        bgColor = outcomeBg,
                        borderColor = WatchFieldColors.FocusIvory,
                        height = 30.dp,
                        fontSizeSp = 13f,
                        onClick = { viewModel.leaveCurrentRoom() },
                    )
                }
            }

            TurnPhase.MY_DEFENSE_TURN -> {
                val effIncomingDefs = BattleRules.effectiveAttackItems(incomingDefs)
                val incAtk = BattleRules.calculateAttackDamage(effIncomingDefs, incoming?.attack ?: 0)
                val incHitRate = if ((incoming?.hitRate ?: 0) > 0) incoming!!.hitRate else (effIncomingDefs.firstOrNull()?.hitRate ?: 0)
                val incEl = BattleRules.getAttackElement(effIncomingDefs)
                val incColor = WatchFieldColors.elementColor(incEl)
                val hasAtkVal = BattleRules.hasAttackValue(effIncomingDefs, incoming?.attack ?: 0)
                val incAtkLabel = when {
                    hasAtkVal && incHitRate in 1..99 -> "${incHitRate}%ATK$incAtk"
                    hasAtkVal -> "ATK$incAtk"
                    else -> effIncomingDefs.firstOrNull()?.name ?: "Action"
                }
                val incCat = effIncomingDefs.firstOrNull()?.let {
                    if (it.ability == "categoryWeapons") Category.WEAPONS else it.category
                }
                val effIncEl = if (stagedDefs.firstOrNull()?.ability == "filterAtkElement") null else incEl

                // North Lane (34.dp): Curved enemy incoming deck + ATKxx
                Box(modifier = Modifier.height(34.dp), contentAlignment = Alignment.Center) {
                    CurvedEnemyCardTray(
                        defs = effIncomingDefs,
                        guardian = incoming?.guardian,
                        panelText = incAtkLabel,
                        panelTextColor = incColor,
                        panelBgColor = WatchFieldColors.Cream,
                        panelBorderColor = incColor,
                        panelElement = incEl,
                        badgeContext = CardBadgeContext(isDefending = false, isPlayable = true),
                    )
                }

                // Equator Lane (26.dp): Downward Arrow
                Box(modifier = Modifier.height(26.dp), contentAlignment = Alignment.Center) {
                    PinkTargetArrow(pointDown = true)
                }

                // South Lane (28.dp): Borderless your defense deck + DEFxx / Reflect / Forgive
                val response = if (incCat != null && stagedDefs.isNotEmpty()) {
                    stagedDefs.firstOrNull { it.ability != "filterAtkElement" }
                        ?.getWeaponResponseAction(incCat, effIncEl)
                } else null
                val defTotal = stagedDefs.sumOf { it.defense }
                val defEl = BattleRules.getSharedElement(stagedDefs)
                val (panelText, panelFg, panelBg, panelBd, panelEl) = when {
                    response == "reflect" -> Quint("Reflect", WatchFieldColors.MagentaPale, WatchFieldColors.ReflectMagenta, WatchFieldColors.RoseLight, null)
                    response == "block" -> Quint("Block", WatchFieldColors.MintLight, WatchFieldColors.BlockGreen, WatchFieldColors.MintPale, null)
                    response == "bounce" -> Quint("Bounce", WatchFieldColors.Cream, WatchFieldColors.BounceGold, WatchFieldColors.AmberPale, null)
                    stagedDefs.isNotEmpty() -> {
                        val elCol = WatchFieldColors.elementColor(defEl)
                        Quint("DEF$defTotal", elCol, WatchFieldColors.MintPale, elCol, defEl)
                    }
                    else -> Quint("Forgive", WatchFieldColors.RosePale, WatchFieldColors.ForgiveBrick, WatchFieldColors.RoseLight, null)
                }

                Box(modifier = Modifier.height(28.dp), contentAlignment = Alignment.Center) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (stagedDefs.isNotEmpty()) {
                            DynamicShingledCardDeck(
                                defs = stagedDefs,
                                maxSpanDp = 104.dp,
                                cardSize = 26.dp,
                                badgeContext = CardBadgeContext(
                                    isDefending = true,
                                    isPlayable = true,
                                    incomingCategory = incCat,
                                    incomingElement = effIncEl,
                                ),
                            )
                        }
                        val isForgive = stagedDefs.isEmpty()
                        OriginalCommandPanel(
                            text = panelText,
                            textColor = panelFg,
                            bgColor = panelBg,
                            borderColor = panelBd,
                            element = panelEl,
                            focused = false,
                            height = if (isForgive) 28.dp else 21.dp,
                            fontSizeSp = if (isForgive) 12f else 9f,
                            onClick = null,
                            modifier = if (isForgive) Modifier.widthIn(min = 104.dp) else Modifier,
                        )
                    }
                }
            }

            TurnPhase.MY_ATTACK_TURN -> {
                if (stagedDefs.isNotEmpty()) {
                    val overrideAtk = if (stagedDefs.first().ability == "atkBy2xMP") {
                        val remMp = ((state.myPlayer?.mp ?: 0) - BattleRules.calculateMpCost(stagedDefs)).coerceAtLeast(0)
                        remMp * 2
                    } else 0
                    val totalAtk = BattleRules.calculateAttackDamage(stagedDefs, overrideAtk)
                    val hitRate = stagedDefs.firstOrNull()?.hitRate ?: 0
                    val el = BattleRules.getAttackElement(stagedDefs)
                    val elCol = WatchFieldColors.elementColor(el)
                    val atkLabel = if (hitRate in 1..99) "${hitRate}%ATK$totalAtk" else "ATK$totalAtk"
                    val panelLabel = when {
                        totalAtk > 0 -> atkLabel
                        stagedDefs.first().ability == "exchange" -> "Exchange"
                        else -> stagedDefs.first().name
                    }

                    // North Lane (34.dp): Open enemy space
                    Spacer(modifier = Modifier.height(34.dp))

                    // Equator Lane (26.dp): Target direction arrow + target pill
                    val chosenTarget = viewModel.effectiveStagedTarget(state)
                    val targetingSelf = chosenTarget != null && chosenTarget.id == state.myPlayer?.id
                    Box(modifier = Modifier.height(26.dp), contentAlignment = Alignment.Center) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            PinkTargetArrow(
                                pointDown = targetingSelf,
                                pointUp = !targetingSelf,
                            )
                            if (targetingSelf) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(WatchFieldColors.MintPale)
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = "You",
                                        color = WatchFieldColors.BrandJadeDeep,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                            } else if (chosenTarget != null && (state.explicitTargetPlayerId != null || chosenTarget.id != state.opponent?.id)) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(WatchFieldColors.Cream)
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = "→ ${chosenTarget.name.take(8)}",
                                        color = WatchFieldColors.RoyalRoseDeep,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                            }
                        }
                    }

                    // South Lane (28.dp): Borderless your staged attack deck + ATKxx panel
                    Box(modifier = Modifier.height(28.dp), contentAlignment = Alignment.Center) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            DynamicShingledCardDeck(
                                defs = stagedDefs,
                                maxSpanDp = 104.dp,
                                cardSize = 26.dp,
                                badgeContext = CardBadgeContext(
                                    isDefending = false,
                                    isPlayable = true,
                                    isSellMode = stagedDefs.first().ability == "sell",
                                    hasAttackValue = BattleRules.hasAttackValue(stagedDefs),
                                ),
                            )
                            OriginalCommandPanel(
                                text = panelLabel,
                                textColor = elCol,
                                bgColor = WatchFieldColors.MintPale,
                                borderColor = elCol,
                                element = el,
                                focused = false,
                                height = 21.dp,
                                fontSizeSp = 9f,
                                onClick = null,
                            )
                        }
                    }
                } else if (!state.isSubmittingCommand) {
                    Spacer(modifier = Modifier.height(10.dp))
                    if (focusedDef != null) {
                        OriginalSpeechBubble(def = focusedDef, disguised = focusedDisguised, width = 148.dp, height = 44.dp)
                    }
                    if (canPray) {
                        OriginalCommandPanel(
                            text = "Pray",
                            textColor = WatchFieldColors.CyanPale,
                            bgColor = WatchFieldColors.PrayTeal,
                            borderColor = WatchFieldColors.MintBright,
                            focused = passFocused,
                            height = 24.dp,
                            fontSizeSp = 11f,
                            onClick = {
                                viewModel.injectTestState { it.copy(handFocusIndex = passIdx) }
                                viewModel.handleClick()
                            },
                        )
                    }
                }
            }

            else -> {
                if (state.isSubmittingCommand) {
                    // Keep stage clean while waiting for server playback snapshot
                } else if (incomingDefs.isNotEmpty()) {
                    val isEnemyAttack = incoming?.playerId != state.myPlayer?.id
                    if (!isEnemyAttack) {
                        Spacer(modifier = Modifier.height(34.dp))
                        Box(modifier = Modifier.height(26.dp), contentAlignment = Alignment.Center) {
                            PinkTargetArrow(pointDown = false, pointUp = true)
                        }
                        Box(modifier = Modifier.height(28.dp), contentAlignment = Alignment.Center) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                GuardianMedallion(guardian = incoming?.guardian, size = 15.dp)
                                DynamicShingledCardDeck(
                                    defs = BattleRules.effectiveAttackItems(incomingDefs),
                                    maxSpanDp = 124.dp,
                                    cardSize = 26.dp,
                                    badgeContext = CardBadgeContext(isDefending = false, isPlayable = true),
                                )
                            }
                        }
                    } else {
                        Box(modifier = Modifier.height(34.dp), contentAlignment = Alignment.Center) {
                            CurvedEnemyCardTray(
                                defs = BattleRules.effectiveAttackItems(incomingDefs),
                                guardian = incoming?.guardian,
                                badgeContext = CardBadgeContext(isDefending = false, isPlayable = true),
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(10.dp))
                    if (focusedDef != null) {
                        OriginalSpeechBubble(def = focusedDef, disguised = focusedDisguised, width = 148.dp, height = 44.dp)
                    }
                }
            }
        }
    }
}

private data class Quint<A, B, C, D, E>(
    val a: A,
    val b: B,
    val c: C,
    val d: D,
    val e: E,
)
