package com.watchfield.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.wear.compose.material3.Text
import com.watchfield.protocol.Curse
import com.watchfield.protocol.Team
import com.watchfield.wear.state.ApocalypsePickerTarget
import com.watchfield.wear.state.BuyOfferModalState
import com.watchfield.wear.state.ExchangeFocus
import com.watchfield.wear.state.ExchangeModalState
import com.watchfield.wear.state.WatchFieldUiState
import com.watchfield.wear.state.WatchFieldViewModel

@Composable
fun ExchangeModal(
    modal: ExchangeModalState,
    viewModel: WatchFieldViewModel,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        AquaSwirlBackdrop(screenAssetPath = "images/screens/room.webp")

        // Classic yellow circular Exchange arena
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp)
                .clip(CircleShape)
                .background(WatchFieldColors.Cream, CircleShape)
                .border(3.dp, WatchFieldColors.OliveGold, CircleShape),
        ) {
            val rimLabel = when {
                modal.isAdjusting && modal.focus == ExchangeFocus.MP -> "Scroll MP"
                modal.isAdjusting && modal.focus == ExchangeFocus.CP -> "Scroll $"
                else -> "Exchange"
            }
            CurvedRimText(
                spans = listOf(
                    CurvedTextSpan(
                        rimLabel,
                        WatchFieldColors.BrandJadeDeep,
                    ),
                ),
                isTop = true,
                radiusFraction = 0.85f,
                textSizeSp = 9f,
            )

            // Far Left (9 o'clock): Big Cancel button
            val cancelFocused = !modal.isAdjusting && modal.focus == ExchangeFocus.CANCEL
            val cancelShape = RoundedCornerShape(14.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 10.dp)
                    .size(width = 34.dp, height = 48.dp)
                    .clip(cancelShape)
                    .background(WatchFieldColors.ForgiveBrick, cancelShape)
                    .border(
                        width = if (cancelFocused) 3.dp else 1.75.dp,
                        color = if (cancelFocused) WatchFieldColors.FocusGold else WatchFieldColors.RoseLight,
                        shape = cancelShape,
                    )
                    .clickable { viewModel.cancelExchange() }
                    .semantics { contentDescription = "Cancel" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "✕",
                    color = WatchFieldColors.RosePale,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            // Far Right (3 o'clock): Big OK button
            val okFocused = !modal.isAdjusting && modal.focus == ExchangeFocus.CONFIRM
            val okShape = RoundedCornerShape(14.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 10.dp)
                    .size(width = 34.dp, height = 48.dp)
                    .clip(okShape)
                    .background(WatchFieldColors.BrandJade, okShape)
                    .border(
                        width = if (okFocused) 3.dp else 1.75.dp,
                        color = if (okFocused) WatchFieldColors.FocusGold else WatchFieldColors.Mint,
                        shape = okShape,
                    )
                    .clickable { viewModel.confirmExchange() }
                    .semantics { contentDescription = "OK" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "OK",
                    color = WatchFieldColors.MintPale,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            // Center Column (Top to Bottom): HP, MP (+/-), $ (+/-)
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ExchangeStatSquare(
                    label = "HP",
                    value = modal.draftHp,
                    labelColor = WatchFieldColors.FireRed,
                    bgColor = Color(0xFFFFF2F2),
                    borderColor = Color(0xFFEE6666),
                    focused = false,
                    adjusting = false,
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExchangeStepperButton(
                        symbol = "−",
                        borderColor = Color(0xFF7788EE),
                        onClick = { viewModel.adjustExchangeStat(ExchangeFocus.MP, -1) },
                    )
                    ExchangeStatSquare(
                        label = "MP",
                        value = modal.draftMp,
                        labelColor = WatchFieldColors.MpText,
                        bgColor = Color(0xFFF0F3FF),
                        borderColor = Color(0xFF7788EE),
                        focused = modal.focus == ExchangeFocus.MP,
                        adjusting = modal.isAdjusting && modal.focus == ExchangeFocus.MP,
                        semanticsLabel = "MP",
                        onClick = { viewModel.selectExchangeStat(ExchangeFocus.MP) },
                    )
                    ExchangeStepperButton(
                        symbol = "+",
                        borderColor = Color(0xFF7788EE),
                        onClick = { viewModel.adjustExchangeStat(ExchangeFocus.MP, +1) },
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExchangeStepperButton(
                        symbol = "−",
                        borderColor = WatchFieldColors.OliveGold,
                        onClick = { viewModel.adjustExchangeStat(ExchangeFocus.CP, -1) },
                    )
                    ExchangeStatSquare(
                        label = "\$",
                        value = modal.draftCp,
                        labelColor = WatchFieldColors.GoldText,
                        bgColor = Color(0xFFFFFBE0),
                        borderColor = WatchFieldColors.OliveGold,
                        focused = modal.focus == ExchangeFocus.CP,
                        adjusting = modal.isAdjusting && modal.focus == ExchangeFocus.CP,
                        semanticsLabel = "Money",
                        onClick = { viewModel.selectExchangeStat(ExchangeFocus.CP) },
                    )
                    ExchangeStepperButton(
                        symbol = "+",
                        borderColor = WatchFieldColors.OliveGold,
                        onClick = { viewModel.adjustExchangeStat(ExchangeFocus.CP, +1) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ExchangeStatSquare(
    label: String,
    value: Int,
    labelColor: Color,
    bgColor: Color,
    borderColor: Color,
    focused: Boolean,
    adjusting: Boolean,
    semanticsLabel: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(8.dp)
    val effectiveBorder = when {
        adjusting -> WatchFieldColors.BrandJade
        focused -> WatchFieldColors.FocusGold
        else -> borderColor
    }
    val borderWidth = when {
        adjusting -> 3.dp
        focused -> 2.5.dp
        else -> 1.5.dp
    }
    Box(
        modifier = Modifier
            .size(width = 46.dp, height = 38.dp)
            .scale(if (adjusting) 1.05f else 1f)
            .clip(shape)
            .background(bgColor, shape)
            .border(borderWidth, effectiveBorder, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .then(if (semanticsLabel != null) Modifier.semantics { contentDescription = semanticsLabel } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (adjusting) "±$label" else label,
                color = if (adjusting) WatchFieldColors.BrandJade else labelColor,
                fontSize = 7.5.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                text = value.toString(),
                color = WatchFieldColors.Ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
private fun ExchangeStepperButton(
    symbol: String,
    borderColor: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(7.dp)
    Box(
        modifier = Modifier
            .size(width = 22.dp, height = 28.dp)
            .clip(shape)
            .background(Color.White, shape)
            .border(1.25.dp, borderColor, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            color = WatchFieldColors.Ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}

@Composable
fun BuyOfferModal(
    modal: BuyOfferModalState,
    viewModel: WatchFieldViewModel,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        AquaSwirlBackdrop(screenAssetPath = "images/screens/room.webp")

        val canAfford = modal.myCp >= modal.offeredItem.price

        CurvedRimText(
            spans = listOf(CurvedTextSpan("Wallet: \$${modal.myCp}", WatchFieldColors.BrandJadeDeep)),
            isTop = false,
            radiusFraction = 0.90f,
            textSizeSp = 8.5f,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically),
        ) {
            val pillShape = RoundedCornerShape(999.dp)
            Box(
                modifier = Modifier
                    .size(width = 144.dp, height = 36.dp)
                    .clip(pillShape)
                    .background(WatchFieldColors.Rose, pillShape)
                    .border(
                        width = if (modal.focusBuy && canAfford) 3.dp else 1.75.dp,
                        color = if (modal.focusBuy && canAfford) WatchFieldColors.FocusGold else WatchFieldColors.Cream,
                        shape = pillShape,
                    )
                    .alpha(if (!canAfford) 0.38f else if (modal.focusBuy) 1f else 0.78f)
                    .then(
                        if (canAfford) {
                            Modifier.clickable {
                                viewModel.injectTestState { it.copy(buyOfferModal = modal.copy(focusBuy = true)) }
                                viewModel.handleClick()
                            }
                        } else Modifier,
                    )
                    .semantics { contentDescription = "Buy" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Buy",
                    color = WatchFieldColors.Cream,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            OriginalSpeechBubble(def = modal.offeredItem, width = 172.dp, height = 46.dp)

            Box(
                modifier = Modifier
                    .size(width = 144.dp, height = 36.dp)
                    .clip(pillShape)
                    .background(WatchFieldColors.Rose, pillShape)
                    .border(
                        width = if (!modal.focusBuy || !canAfford) 3.dp else 1.75.dp,
                        color = if (!modal.focusBuy || !canAfford) WatchFieldColors.FocusGold else WatchFieldColors.Cream,
                        shape = pillShape,
                    )
                    .alpha(if (!modal.focusBuy || !canAfford) 1f else 0.78f)
                    .clickable {
                        viewModel.injectTestState { it.copy(buyOfferModal = modal.copy(focusBuy = false)) }
                        viewModel.handleClick()
                    }
                    .semantics { contentDescription = "Do NOT Buy" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Do NOT Buy",
                    color = WatchFieldColors.Cream,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

@Composable
fun BattleLogOverlay(
    state: WatchFieldUiState,
    viewModel: WatchFieldViewModel,
) {
    val entries = state.battleLog.asReversed()
    val start = state.battleLogScrollIndex.coerceIn(0, (entries.size - 1).coerceAtLeast(0))
    val visible = entries.drop(start).take(5)

    Box(modifier = Modifier.fillMaxSize()) {
        AquaSwirlBackdrop(screenAssetPath = "images/screens/room.webp")

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 24.dp, vertical = 18.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(WatchFieldColors.MintLight.copy(alpha = 0.94f))
                .border(2.dp, WatchFieldColors.Mint, RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = "Oracle Log",
                color = WatchFieldColors.BrandJadeDeep,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            if (visible.isEmpty()) {
                Text("—", color = WatchFieldColors.TextGray, fontSize = 9.sp)
            } else {
                visible.forEach { entry ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(5.dp))
                            .background(WatchFieldColors.MintPale)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = entry.text,
                            color = WatchFieldColors.Ink,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            OriginalCommandPanel(
                text = "OK",
                textColor = WatchFieldColors.MintPale,
                bgColor = WatchFieldColors.BrandJade,
                borderColor = WatchFieldColors.Mint,
                focused = true,
                height = 22.dp,
                fontSizeSp = 10f,
                onClick = { viewModel.handleClick() },
            )
        }
    }
}

@Composable
fun LeaveConfirmOverlay(
    stayFocused: Boolean,
    viewModel: WatchFieldViewModel,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        AquaSwirlBackdrop(screenAssetPath = "images/screens/room.webp")

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val topHalfShape = RoundedCornerShape(
                topStart = 100.dp,
                topEnd = 100.dp,
                bottomStart = 12.dp,
                bottomEnd = 12.dp,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(topHalfShape)
                    .background(WatchFieldColors.BrandJade, topHalfShape)
                    .border(
                        width = if (stayFocused) 3.dp else 2.dp,
                        color = if (stayFocused) WatchFieldColors.FocusGold else WatchFieldColors.MintPale,
                        shape = topHalfShape,
                    )
                    .alpha(if (stayFocused) 1f else 0.76f)
                    .clickable {
                        viewModel.injectTestState { it.copy(leaveConfirmStayFocused = true) }
                        viewModel.handleClick()
                    }
                    .padding(top = 8.dp)
                    .semantics { contentDescription = "Stay" },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Stay",
                        color = WatchFieldColors.MintPale,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = "Resume Battle",
                        color = WatchFieldColors.MintLight,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(WatchFieldColors.RoseWhisper)
                    .border(1.5.dp, WatchFieldColors.RoyalRose, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "Abandon the Battle",
                    color = WatchFieldColors.ForgiveBrick,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                )
            }

            val bottomHalfShape = RoundedCornerShape(
                topStart = 12.dp,
                topEnd = 12.dp,
                bottomStart = 100.dp,
                bottomEnd = 100.dp,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(bottomHalfShape)
                    .background(WatchFieldColors.ForgiveBrick, bottomHalfShape)
                    .border(
                        width = if (!stayFocused) 3.dp else 2.dp,
                        color = if (!stayFocused) WatchFieldColors.FocusGold else WatchFieldColors.RoseLight,
                        shape = bottomHalfShape,
                    )
                    .alpha(if (!stayFocused) 1f else 0.76f)
                    .clickable {
                        viewModel.injectTestState { it.copy(leaveConfirmStayFocused = false) }
                        viewModel.handleClick()
                    }
                    .padding(bottom = 8.dp)
                    .semantics { contentDescription = "Leave" },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Leave",
                        color = WatchFieldColors.RoseWhisper,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = "Forfeit Match",
                        color = WatchFieldColors.RosePale,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
fun NameEditModal(
    state: WatchFieldUiState,
    viewModel: WatchFieldViewModel,
) {
    val inputFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(state.nameEditorKeyboardTick) {
        if (state.nameEditorKeyboardTick > 0) {
            runCatching { inputFocusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AquaSwirlBackdrop(screenAssetPath = "images/screens/room.webp")

        CurvedRimText(
            spans = listOf(CurvedTextSpan("Prophet Name", WatchFieldColors.BrandJadeDeep)),
            isTop = true,
            radiusFraction = 0.875f,
            textSizeSp = 9.5f,
        )

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 24.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(WatchFieldColors.Cream.copy(alpha = 0.96f), RoundedCornerShape(16.dp))
                .border(2.5.dp, WatchFieldColors.OliveGold, RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val fieldFocused = state.nameEditorFocusIndex == 0
            val fieldShape = RoundedCornerShape(8.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(fieldShape)
                    .background(Color.White, fieldShape)
                    .border(
                        width = if (fieldFocused) 2.dp else 1.25.dp,
                        color = if (fieldFocused) WatchFieldColors.FocusGold else WatchFieldColors.Mint,
                        shape = fieldShape,
                    )
                    .clickable {
                        viewModel.injectTestState {
                            it.copy(
                                nameEditorFocusIndex = 0,
                                nameEditorKeyboardTick = it.nameEditorKeyboardTick + 1,
                            )
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = state.nameEditorDraft,
                    onValueChange = { viewModel.updateNameEditorDraft(it) },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = WatchFieldColors.Ink,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    cursorBrush = SolidColor(WatchFieldColors.BrandJade),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            keyboardController?.hide()
                            viewModel.saveNameEditor()
                        },
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(inputFocusRequester)
                        .semantics { contentDescription = "Name input" },
                )
                if (state.nameEditorDraft.isNotEmpty()) {
                    Text(
                        text = "✕",
                        color = WatchFieldColors.TextGray,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { viewModel.updateNameEditorDraft("") }
                            .padding(start = 6.dp),
                    )
                }
            }

            Text(
                text = "${state.nameEditorDraft.length}/16",
                color = WatchFieldColors.TextGray,
                fontSize = 7.5.sp,
                fontWeight = FontWeight.Bold,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OriginalCommandPanel(
                    text = "Save",
                    textColor = WatchFieldColors.MintPale,
                    bgColor = WatchFieldColors.BrandJade,
                    borderColor = WatchFieldColors.Mint,
                    focused = state.nameEditorFocusIndex == 1,
                    height = 24.dp,
                    fontSizeSp = 10f,
                    onClick = {
                        keyboardController?.hide()
                        viewModel.saveNameEditor()
                    },
                )
                OriginalCommandPanel(
                    text = "Cancel",
                    textColor = WatchFieldColors.RoseWhisper,
                    bgColor = WatchFieldColors.ForgiveBrick,
                    borderColor = WatchFieldColors.RoseLight,
                    focused = state.nameEditorFocusIndex == 2,
                    height = 24.dp,
                    fontSizeSp = 10f,
                    onClick = {
                        keyboardController?.hide()
                        viewModel.closeNameEditor()
                    },
                )
            }
        }
    }
}

/**
 * Concept 2D — High-Contrast AMOLED Capsule Choose-Target Screen:
 * Vignetted room backdrop, white/cream God Field capsule pills with real Guardian & Curse icons,
 * and a curved 3 o'clock Back pill.
 */
@Composable
fun TargetPickerModal(
    state: WatchFieldUiState,
    viewModel: WatchFieldViewModel,
) {
    val players = state.targetPickerPlayers
    val me = state.myPlayer
    val focusIdx = state.targetPickerFocusIndex.coerceIn(0, (players.size - 1).coerceAtLeast(0))
    val activeTargetId = state.explicitTargetPlayerId ?: state.selectedTargetPlayerId ?: state.opponent?.id
    val viewerFogged = me != null && !me.dead && Curse.FOG in me.curses && state.gameState?.isOver != true

    Box(modifier = Modifier.fillMaxSize()) {
        AquaSwirlBackdrop(screenAssetPath = "images/screens/room.webp")

        // Subtle AMOLED vignette so bright white/cream capsules pop cleanly
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.08f),
                            0.62f to Color.Black.copy(alpha = 0.18f),
                            1.0f to Color.Black.copy(alpha = 0.44f),
                        ),
                    ),
                ),
        )

        CurvedRimText(
            spans = listOf(CurvedTextSpan("Choose Target", Color.White)),
            isTop = true,
            radiusFraction = 0.88f,
            textSizeSp = 9.5f,
        )

        if (players.isNotEmpty()) {
            val count = minOf(5, players.size)
            val startOff = -(count / 2)
            val visibleSlots = (0 until count).map { i ->
                val off = startOff + i
                val idx = ((focusIdx + off) % players.size + players.size) % players.size
                off to players[idx]
            }.distinctBy { it.second.id }

            visibleSlots.sortedByDescending { kotlin.math.abs(it.first) }.forEach { (off, player) ->
                val isCenter = off == 0
                val isSelf = me != null && player.id == me.id
                val isAlly = !isSelf && player.isAllyOf(me)
                val isTarget = player.id == activeTargetId
                val obscureStats = viewerFogged && !isSelf && !isAlly && !player.dead
                val absOff = kotlin.math.abs(off)
                val pillW = when (absOff) {
                    0 -> 142.dp
                    1 -> 122.dp
                    else -> 100.dp
                }
                val pillH = when (absOff) {
                    0 -> 38.dp
                    1 -> 24.dp
                    else -> 19.dp
                }
                val iconSlotSize = if (isCenter) 11.dp else 9.dp
                val xShift = (-8 - absOff * absOff * 3).dp
                val yOff = when (off) {
                    -2 -> (-62).dp
                    -1 -> (-36).dp
                    0 -> 0.dp
                    1 -> 36.dp
                    else -> 62.dp
                }
                val pillAlpha = when {
                    player.dead -> 0.46f
                    isCenter -> 1f
                    absOff == 1 -> 0.90f
                    else -> 0.65f
                }
                val teamBd = if (player.team != Team.SOLO) WatchFieldColors.teamBorderColor(player.team) else WatchFieldColors.Mint
                val borderCol = when {
                    isCenter -> WatchFieldColors.FocusGold
                    isSelf || isAlly || isTarget -> WatchFieldColors.BrandJade
                    else -> teamBd
                }
                val borderW = if (isCenter) 2.5.dp else if (isTarget || isSelf || isAlly) 2.dp else 1.25.dp
                val pillBg = when {
                    player.dead -> Brush.verticalGradient(listOf(Color(0xFFE5E8EC), Color(0xFFCFD5DC)))
                    player.team != Team.SOLO -> Brush.verticalGradient(listOf(Color.White, WatchFieldColors.teamBgColor(player.team)))
                    isSelf -> Brush.verticalGradient(listOf(Color.White, WatchFieldColors.MintPale))
                    isCenter -> Brush.verticalGradient(listOf(Color.White, WatchFieldColors.Cream))
                    else -> Brush.verticalGradient(listOf(Color.White, Color(0xFFF1F5F9)))
                }

                val displayName = when {
                    isSelf && isCenter -> "${player.name} (You)"
                    isSelf -> "You"
                    else -> player.name
                }
                val shape = RoundedCornerShape(999.dp)
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(x = xShift, y = yOff)
                        .alpha(pillAlpha)
                        .zIndex(if (isCenter) 20f else (10 - absOff).toFloat()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Left solid red dot beside the active target pill
                    Box(
                        modifier = Modifier.size(iconSlotSize),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isTarget) {
                            Box(
                                modifier = Modifier
                                    .size(if (isCenter) 10.dp else 8.dp)
                                    .clip(CircleShape)
                                    .background(WatchFieldColors.FireRed, CircleShape)
                                    .semantics { contentDescription = "Target" },
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .size(width = pillW, height = pillH)
                            .clip(shape)
                            .background(pillBg, shape)
                            .border(borderW, borderCol, shape)
                            .clickable {
                                if (!player.dead) {
                                    viewModel.selectTarget(player.id)
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .semantics { contentDescription = displayName },
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                if (!obscureStats) {
                                    GuardianMedallion(
                                        guardian = player.guardian,
                                        size = if (isCenter) 14.dp else 10.dp,
                                    )
                                }
                                if (player.team != Team.SOLO) {
                                    TeamShapeIcon(team = player.team, size = if (isCenter) 10.dp else 8.dp)
                                }
                                Text(
                                    text = displayName,
                                    color = if (player.dead) WatchFieldColors.TextGray else WatchFieldColors.BrandJadeDeep,
                                    fontSize = if (isCenter) 9.5.sp else 7.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (obscureStats) "HP ?" else "HP ${player.hp}",
                                    color = WatchFieldColors.FireRed,
                                    fontSize = if (isCenter) 8.5.sp else 7.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Text(
                                    text = when {
                                        obscureStats && isCenter -> "MP ?"
                                        obscureStats -> "?"
                                        isCenter -> "MP ${player.mp}"
                                        else -> "${player.mp}"
                                    },
                                    color = WatchFieldColors.MpText,
                                    fontSize = if (isCenter) 8.sp else 7.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Text(
                                    text = if (obscureStats) "\$?" else "\$${player.cp}",
                                    color = WatchFieldColors.GoldText,
                                    fontSize = if (isCenter) 8.sp else 7.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                        }

                        if (isCenter) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp, start = 18.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (obscureStats) {
                                    Text(
                                        text = "Obscured by Fog",
                                        color = WatchFieldColors.TextGray,
                                        fontSize = 7.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                } else if (player.curses.isNotEmpty()) {
                                    CurseIconStrip(curses = player.curses)
                                } else {
                                    Text(
                                        text = if (player.dead) "Ascended" else "No curses",
                                        color = WatchFieldColors.TextGray,
                                        fontSize = 7.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        CurvedRightRimPill(
            label = "Back ›",
            fillColor = WatchFieldColors.ForgiveBrick,
            borderColor = WatchFieldColors.RoseWhisper,
            textColor = Color.White,
            halfSweepDeg = 18f,
            onClick = { viewModel.closeTargetPicker() },
            modifier = Modifier.zIndex(32f),
        )
    }
}

@Composable
fun RoomPasswordModal(
    state: WatchFieldUiState,
    viewModel: WatchFieldViewModel,
) {
    val inputFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(state.roomPasswordKeyboardTick) {
        if (state.roomPasswordKeyboardTick > 0) {
            runCatching { inputFocusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AquaSwirlBackdrop(screenAssetPath = "images/screens/menu.webp")

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            val pillShape = RoundedCornerShape(999.dp)
            Box(
                modifier = Modifier
                    .size(width = 138.dp, height = 34.dp)
                    .clip(pillShape)
                    .background(WatchFieldColors.ForgiveBrick, pillShape)
                    .border(
                        width = if (state.roomPasswordFocusIndex == 2) 3.dp else 1.75.dp,
                        color = if (state.roomPasswordFocusIndex == 2) WatchFieldColors.FocusGold else WatchFieldColors.RoseLight,
                        shape = pillShape,
                    )
                    .clickable {
                        keyboardController?.hide()
                        viewModel.closeRoomPasswordModal()
                    }
                    .semantics { contentDescription = "Cancel" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Cancel",
                    color = WatchFieldColors.RoseWhisper,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            // Middle Panel: Room Password input
            Column(
                modifier = Modifier
                    .width(168.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(WatchFieldColors.BrandJade, RoundedCornerShape(12.dp))
                    .border(1.5.dp, WatchFieldColors.MintLight, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Room Password",
                        color = WatchFieldColors.MintLight,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = "${state.roomPasswordDraft.length}/20",
                        color = WatchFieldColors.MintPale,
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                val inputFocused = state.roomPasswordFocusIndex == 0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(WatchFieldColors.Cream, RoundedCornerShape(9.dp))
                        .border(
                            width = if (inputFocused) 2.25.dp else 1.25.dp,
                            color = if (inputFocused) WatchFieldColors.FocusGold else WatchFieldColors.MintBorder,
                            shape = RoundedCornerShape(9.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicTextField(
                        value = state.roomPasswordDraft,
                        onValueChange = { viewModel.updateRoomPasswordDraft(it) },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = WatchFieldColors.Ink,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                        ),
                        cursorBrush = SolidColor(WatchFieldColors.BrandJade),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                keyboardController?.hide()
                                viewModel.submitRoomPassword()
                            },
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(inputFocusRequester)
                            .semantics { contentDescription = "Room password input" },
                    )
                    if (state.roomPasswordDraft.isNotEmpty()) {
                        Text(
                            text = "✕",
                            color = WatchFieldColors.TextGray,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable { viewModel.updateRoomPasswordDraft("") }
                                .padding(start = 4.dp),
                        )
                    }
                }

                state.errorBanner?.let { err ->
                    Text(
                        text = err,
                        color = WatchFieldColors.RoseLight,
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(width = 138.dp, height = 34.dp)
                    .clip(pillShape)
                    .background(WatchFieldColors.BrandJade, pillShape)
                    .border(
                        width = if (state.roomPasswordFocusIndex == 1) 3.dp else 1.75.dp,
                        color = if (state.roomPasswordFocusIndex == 1) WatchFieldColors.FocusGold else WatchFieldColors.MintLight,
                        shape = pillShape,
                    )
                    .clickable {
                        keyboardController?.hide()
                        viewModel.submitRoomPassword()
                    }
                    .semantics { contentDescription = "Chant" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Chant",
                    color = WatchFieldColors.MintLight,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

@Composable
fun TrainingSetupModal(
    state: WatchFieldUiState,
    viewModel: WatchFieldViewModel,
) {
    val botsFocused = true
    val botLabel = "${state.trainingBotCount} ${if (state.trainingBotCount == 1) "Bot" else "Bots"}"
    val gfLabel = state.trainingTiebreakGF?.let { "G.F.$it" } ?: "None"

    Box(modifier = Modifier.fillMaxSize()) {
        AquaSwirlBackdrop(screenAssetPath = "images/screens/room.webp")

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            val pillShape = RoundedCornerShape(999.dp)
            Box(
                modifier = Modifier
                    .size(width = 138.dp, height = 34.dp)
                    .clip(pillShape)
                    .background(WatchFieldColors.ForgiveBrick, pillShape)
                    .border(
                        width = 1.75.dp,
                        color = WatchFieldColors.RoseLight,
                        shape = pillShape,
                    )
                    .clickable { viewModel.closeTrainingSetup() }
                    .semantics { contentDescription = "Cancel" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Cancel",
                    color = WatchFieldColors.RoseWhisper,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            // Middle: Apocalypse Select Button (168.dp = exact width of Bots row) above Bot Amount Row
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                val apocShape = RoundedCornerShape(12.dp)
                Row(
                    modifier = Modifier
                        .size(width = 168.dp, height = 26.dp)
                        .clip(apocShape)
                        .background(WatchFieldColors.Lavender, apocShape)
                        .border(
                            width = 1.5.dp,
                            color = WatchFieldColors.BrandBlue,
                            shape = apocShape,
                        )
                        .clickable { viewModel.openApocalypsePicker(ApocalypsePickerTarget.TRAINING) }
                        .padding(horizontal = 10.dp)
                        .semantics { contentDescription = "Apocalypse" },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Apocalypse",
                        color = WatchFieldColors.BrandBlue,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White)
                            .border(1.dp, WatchFieldColors.BrandBlue, RoundedCornerShape(999.dp))
                            .padding(horizontal = 7.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = gfLabel,
                            color = if (state.trainingTiebreakGF != null) Color(0xFFCC6644) else WatchFieldColors.BrandJadeDeep,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    val btnShape = RoundedCornerShape(11.dp)
                    Box(
                        modifier = Modifier
                            .size(width = 38.dp, height = 35.dp)
                            .clip(btnShape)
                            .background(Color.White, btnShape)
                            .border(1.5.dp, WatchFieldColors.BrandBlue, btnShape)
                            .clickable { viewModel.adjustTrainingBotCount(-1) }
                            .semantics { contentDescription = "Decrease bots" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "−",
                            color = WatchFieldColors.BrandBlue,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(width = 78.dp, height = 35.dp)
                            .clip(btnShape)
                            .background(Color.White, btnShape)
                            .border(
                                width = if (botsFocused) 2.5.dp else 1.5.dp,
                                color = if (botsFocused) WatchFieldColors.FocusGold else WatchFieldColors.BrandBlue,
                                shape = btnShape,
                            )
                            .clickable { viewModel.cycleTrainingBotCount() }
                            .semantics { contentDescription = "Bot count" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = botLabel,
                            color = WatchFieldColors.BrandBlue,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(width = 38.dp, height = 35.dp)
                            .clip(btnShape)
                            .background(Color.White, btnShape)
                            .border(1.5.dp, WatchFieldColors.BrandBlue, btnShape)
                            .clickable { viewModel.adjustTrainingBotCount(+1) }
                            .semantics { contentDescription = "Increase bots" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "+",
                            color = WatchFieldColors.BrandBlue,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(width = 138.dp, height = 34.dp)
                    .clip(pillShape)
                    .background(WatchFieldColors.BrandBlue, pillShape)
                    .border(
                        width = 1.75.dp,
                        color = WatchFieldColors.Lavender,
                        shape = pillShape,
                    )
                    .clickable { viewModel.startCustomTraining() }
                    .semantics { contentDescription = "Start Battle" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Start Battle",
                    color = WatchFieldColors.Lavender,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

@Composable
fun ApocalypsePickerModal(
    state: WatchFieldUiState,
    viewModel: WatchFieldViewModel,
) {
    val currentGf = when (state.apocalypsePickerTarget) {
        ApocalypsePickerTarget.TRAINING -> state.trainingTiebreakGF
        ApocalypsePickerTarget.LOBBY -> state.roomState?.tiebreakGF
        null -> null
    }
    val options = viewModel.apocalypseOptions
    val rows = options.chunked(2)

    Box(modifier = Modifier.fillMaxSize()) {
        AquaSwirlBackdrop(screenAssetPath = "images/screens/room.webp")

        CurvedRimText(
            spans = listOf(CurvedTextSpan("Apocalypse", WatchFieldColors.BrandJadeDeep)),
            isTop = true,
            radiusFraction = 0.875f,
            textSizeSp = 9.5f,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 20.dp, bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(WatchFieldColors.BrandJade, RoundedCornerShape(16.dp))
                    .border(2.dp, WatchFieldColors.MintLight, RoundedCornerShape(16.dp))
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                rows.forEachIndexed { rIdx, pair ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        pair.forEachIndexed { cIdx, gf ->
                            val idx = rIdx * 2 + cIdx
                            val focused = state.apocalypsePickerFocusIndex == idx
                            val selected = currentGf == gf
                            val tileShape = RoundedCornerShape(9.dp)
                            val bg = if (gf == null) WatchFieldColors.BrandJadeDeep else WatchFieldColors.MintLight
                            val bd = when {
                                focused -> WatchFieldColors.FocusGold
                                selected -> WatchFieldColors.MintBright
                                gf == null -> WatchFieldColors.MintLight
                                else -> WatchFieldColors.MintBorder
                            }
                            Box(
                                modifier = Modifier
                                    .size(width = 62.dp, height = 25.dp)
                                    .scale(if (focused) 1.05f else 1f)
                                    .clip(tileShape)
                                    .background(bg, tileShape)
                                    .border(if (focused) 2.5.dp else if (selected) 2.dp else 1.25.dp, bd, tileShape)
                                    .clickable { viewModel.selectApocalypseOption(gf) }
                                    .semantics { contentDescription = gf?.let { "G.F.$it" } ?: "None" },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (gf == null) {
                                    Text(
                                        text = "None",
                                        color = WatchFieldColors.MintLight,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "G.F.",
                                            color = Color(0xFFCC6644),
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                        )
                                        Text(
                                            text = gf.toString(),
                                            color = Color(0xFFDD7799),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val cancelShape = RoundedCornerShape(999.dp)
            Box(
                modifier = Modifier
                    .size(width = 116.dp, height = 32.dp)
                    .clip(cancelShape)
                    .background(WatchFieldColors.ForgiveBrick, cancelShape)
                    .border(1.75.dp, WatchFieldColors.RoseLight, cancelShape)
                    .clickable { viewModel.closeApocalypsePicker() }
                    .semantics { contentDescription = "Cancel" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Cancel",
                    color = WatchFieldColors.RoseWhisper,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}
