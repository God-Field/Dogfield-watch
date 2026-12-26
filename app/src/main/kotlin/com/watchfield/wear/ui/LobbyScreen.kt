package com.watchfield.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import com.watchfield.protocol.Team
import com.watchfield.wear.state.ApocalypsePickerTarget
import com.watchfield.wear.state.WatchFieldUiState
import com.watchfield.wear.state.WatchFieldViewModel

@Composable
fun LobbyScreen(
    state: WatchFieldUiState,
    viewModel: WatchFieldViewModel,
) {
    val room = state.roomState
    val users = room?.users.orEmpty()
    val entries = room?.entries.orEmpty()
    val isOwner = state.isRoomOwner
    val ownerId = users.firstOrNull()?.userId
    val isLocked = room?.isLocked == true
    val tiebreakGf = room?.tiebreakGF
    val myTeam = state.myLobbyTeam
    val canShuffle = viewModel.canShuffleLobbyTeams(state)
    val canStart = viewModel.canStartLobbyGame(state)

    Box(modifier = Modifier.fillMaxSize()) {
        AquaSwirlBackdrop(screenAssetPath = "images/screens/room.webp")

        CurvedRimText(
            spans = listOf(CurvedTextSpan("Hidden Melee", WatchFieldColors.BrandJadeDeep)),
            isTop = true,
            radiusFraction = 0.875f,
            textSizeSp = 8.5f,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 22.dp, bottom = 14.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // 1. Top: Solo / Team Entry Selector Bar (indices 0..4)
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Team.entries.forEachIndexed { idx, team ->
                    val canSelect = viewModel.canSelectLobbyTeam(state, team)
                    val selected = myTeam == team
                    val focused = state.lobbyFocusIndex == idx
                    val borderColor = when {
                        focused -> WatchFieldColors.FocusGold
                        selected -> WatchFieldColors.BrandJade
                        else -> WatchFieldColors.teamBorderColor(team)
                    }
                    val borderW = when {
                        focused -> 2.5.dp
                        selected -> 2.dp
                        else -> 1.25.dp
                    }
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .scale(if (focused) 1.08f else 1f)
                            .alpha(if (canSelect) 1f else 0.32f)
                            .clip(CircleShape)
                            .background(WatchFieldColors.teamBgColor(team), CircleShape)
                            .border(borderW, borderColor, CircleShape)
                            .clickable(enabled = canSelect) { viewModel.toggleLobbyTeam(team) }
                            .semantics {
                                contentDescription = if (team == Team.SOLO) "Solo" else "Team ${team.wireKey}"
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        TeamShapeIcon(team = team, size = 10.dp)
                    }
                }
            }

            // 2. Middle: Entered Players Roster (up to 9 players, compact 1-col or 2-col grid)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(76.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (entries.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(WatchFieldColors.Cream.copy(alpha = 0.88f))
                                .border(1.25.dp, WatchFieldColors.MintBorder, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "Pick Solo or Team",
                                color = WatchFieldColors.BrandJadeDeep,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            if (users.isNotEmpty()) {
                                val names = users.joinToString(", ") { it.displayName }
                                Text(
                                    text = "In room: $names",
                                    color = WatchFieldColors.TextGray,
                                    fontSize = 7.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else if (entries.size <= 4) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.5.dp),
                        ) {
                            entries.forEach { entry ->
                                val userName = users.firstOrNull { it.userId == entry.userId }?.displayName ?: "Prophet"
                                val isHost = entry.userId == ownerId
                                LobbyEntryCapsule(
                                    name = userName,
                                    team = entry.team,
                                    isMe = entry.userId == state.myUserId,
                                    isHost = isHost,
                                    widthDp = 136,
                                    heightDp = 15,
                                )
                            }
                        }
                    } else {
                        val rows = entries.chunked(2)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            rows.forEach { pair ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    pair.forEach { entry ->
                                        val userName = users.firstOrNull { it.userId == entry.userId }?.displayName ?: "Prophet"
                                        val isHost = entry.userId == ownerId
                                        LobbyEntryCapsule(
                                            name = userName,
                                            team = entry.team,
                                            isMe = entry.userId == state.myUserId,
                                            isHost = isHost,
                                            widthDp = 76,
                                            heightDp = 13,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (users.size > entries.size && entries.isNotEmpty()) {
                    Text(
                        text = "${users.size - entries.size} waiting",
                        color = WatchFieldColors.BrandJadeDeep,
                        fontSize = 7.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // 3. Bottom: Apocalypse/Shuffle/Lock + Start Battle / Waiting for host
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val gfText = if (tiebreakGf != null) "G.F.$tiebreakGf" else "G.F.None"
                    val gfFocused = isOwner && state.lobbyFocusIndex == 5
                    LobbyMiniPill(
                        text = gfText,
                        textColor = if (tiebreakGf != null) Color(0xFFCC6644) else WatchFieldColors.BrandJadeDeep,
                        bgColor = WatchFieldColors.MintLight,
                        borderColor = if (gfFocused) WatchFieldColors.FocusGold else WatchFieldColors.BrandJade,
                        focused = gfFocused,
                        enabled = isOwner,
                        onClick = { viewModel.openApocalypsePicker(ApocalypsePickerTarget.LOBBY) },
                    )

                    if (isOwner && canShuffle) {
                        val shFocused = state.lobbyFocusIndex == 6
                        LobbyMiniPill(
                            text = "Shuffle",
                            textColor = WatchFieldColors.MintLight,
                            bgColor = WatchFieldColors.BrandJade,
                            borderColor = if (shFocused) WatchFieldColors.FocusGold else WatchFieldColors.MintLight,
                            focused = shFocused,
                            enabled = true,
                            onClick = { viewModel.shuffleLobbyTeams() },
                        )
                    }

                    if (isOwner) {
                        val lockFocused = state.lobbyFocusIndex == 7
                        val lockShape = RoundedCornerShape(999.dp)
                        Box(
                            modifier = Modifier
                                .height(20.dp)
                                .clip(lockShape)
                                .background(if (isLocked) WatchFieldColors.ForgiveBrick else WatchFieldColors.MintPale, lockShape)
                                .border(
                                    width = if (lockFocused) 2.25.dp else 1.25.dp,
                                    color = if (lockFocused) WatchFieldColors.FocusGold else if (isLocked) WatchFieldColors.RoseLight else WatchFieldColors.MintBorder,
                                    shape = lockShape,
                                )
                                .clickable { viewModel.toggleLobbyLock() }
                                .padding(horizontal = 8.dp)
                                .semantics { contentDescription = if (isLocked) "Locked" else "Open" },
                            contentAlignment = Alignment.Center,
                        ) {
                            PadlockIcon(
                                locked = isLocked,
                                tint = if (isLocked) WatchFieldColors.RoseWhisper else WatchFieldColors.BrandJadeDeep,
                                size = 11.dp,
                            )
                        }
                    }
                }

                if (isOwner) {
                    val startFocused = canStart && state.lobbyFocusIndex == 8
                    val startShape = RoundedCornerShape(999.dp)
                    Box(
                        modifier = Modifier
                            .size(width = 104.dp, height = 24.dp)
                            .alpha(if (canStart) 1f else 0.50f)
                            .clip(startShape)
                            .background(if (canStart) WatchFieldColors.BrandJade else WatchFieldColors.NeutralPill, startShape)
                            .border(
                                width = if (startFocused) 2.5.dp else 1.5.dp,
                                color = if (startFocused) WatchFieldColors.FocusGold else if (canStart) WatchFieldColors.MintPale else WatchFieldColors.GrayBorder,
                                shape = startShape,
                            )
                            .clickable(enabled = canStart) { viewModel.startLobbyBattle() }
                            .semantics { contentDescription = "Start Battle" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Start Battle",
                            color = if (canStart) WatchFieldColors.MintLight else WatchFieldColors.TextGray,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(WatchFieldColors.MintLight.copy(alpha = 0.88f))
                            .border(1.25.dp, WatchFieldColors.MintBorder, RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Waiting for host...",
                            color = WatchFieldColors.BrandJadeDeep,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }

                state.errorBanner?.let { err ->
                    Text(
                        text = err,
                        color = WatchFieldColors.ForgiveBrick,
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun LobbyEntryCapsule(
    name: String,
    team: Team,
    isMe: Boolean,
    isHost: Boolean,
    widthDp: Int,
    heightDp: Int,
) {
    val shape = RoundedCornerShape(999.dp)
    val bg = WatchFieldColors.teamBgColor(team)
    val bd = if (isMe) WatchFieldColors.BrandJade else WatchFieldColors.teamBorderColor(team)
    Row(
        modifier = Modifier
            .size(width = widthDp.dp, height = heightDp.dp)
            .clip(shape)
            .background(bg, shape)
            .border(if (isMe) 1.5.dp else 1.dp, bd, shape)
            .padding(horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        TeamShapeIcon(team = team, size = (heightDp - 5).dp)
        Text(
            text = if (isHost) "★$name" else name,
            color = if (isMe) WatchFieldColors.BrandBlue else WatchFieldColors.BrandJadeDeep,
            fontSize = if (widthDp >= 100) 8.sp else 7.5.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LobbyMiniPill(
    text: String,
    textColor: Color,
    bgColor: Color,
    borderColor: Color,
    focused: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .height(20.dp)
            .clip(shape)
            .background(bgColor, shape)
            .border(if (focused) 2.25.dp else 1.25.dp, borderColor, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 7.dp)
            .semantics { contentDescription = text },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 8.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}
