package com.watchfield.wear.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.wear.compose.material3.Text
import com.watchfield.protocol.ServerKind
import com.watchfield.wear.state.WatchFieldUiState
import com.watchfield.wear.state.WatchFieldViewModel
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

private data class HomeModeCardSpec(
    val index: Int,
    val title: String,
    val subtitle: String,
    val count: Int,
    val bgColor: Color,
    val fgColor: Color,
)

@Composable
fun HomeScreen(
    state: WatchFieldUiState,
    viewModel: WatchFieldViewModel,
) {
    val logoBmp = rememberAssetBitmap("images/logo.webp")
    val serverText = if (state.selectedProfile.kind == ServerKind.GODFIELD_NET) "godfield.net" else "Custom"

    val modes = listOf(
        HomeModeCardSpec(
            index = 0,
            title = "Royal Duel",
            subtitle = "Solo 2 players",
            count = state.userCounts.duel,
            bgColor = WatchFieldColors.RoseWhisper,
            fgColor = WatchFieldColors.RoyalRose,
        ),
        HomeModeCardSpec(
            index = 1,
            title = "Hidden Melee",
            subtitle = "vs Friends",
            count = state.userCounts.privateCount,
            bgColor = WatchFieldColors.BrandJade,
            fgColor = WatchFieldColors.MintLight,
        ),
        HomeModeCardSpec(
            index = 2,
            title = "Training",
            subtitle = "vs Computers",
            count = state.userCounts.training,
            bgColor = WatchFieldColors.Lavender,
            fgColor = WatchFieldColors.BrandBlue,
        ),
    )

    val animatedStep by animateFloatAsState(
        targetValue = state.homeCarouselStep.toFloat(),
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "homeCarousel",
    )

    Box(modifier = Modifier.fillMaxSize()) {
        AquaSwirlBackdrop(screenAssetPath = "images/screens/home.webp")

        CurvedRimText(
            spans = listOf(CurvedTextSpan(serverText, WatchFieldColors.BrandJadeDeep)),
            isTop = true,
            radiusFraction = 0.875f,
            textSizeSp = 8.5f,
        )
        CurvedRimText(
            spans = listOf(CurvedTextSpan("${state.prophetName} · ★ ${state.duelRating}", WatchFieldColors.BrandJadeDeep)),
            isTop = false,
            radiusFraction = 0.875f,
            textSizeSp = 8.5f,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 20.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (logoBmp != null) {
                Image(
                    bitmap = logoBmp,
                    contentDescription = "God Field",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(width = 98.dp, height = 25.dp),
                )
            } else {
                Text(
                    text = "God Field",
                    color = WatchFieldColors.BrandJadeDeep,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Smoothly animated horizontal Mode Carousel (wheel scrolls ONLY through the 3 modes)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(78.dp),
                contentAlignment = Alignment.Center,
            ) {
                val slots = if (abs(animatedStep - state.homeCarouselStep) < 0.01f) {
                    (state.homeCarouselStep - 1)..(state.homeCarouselStep + 1)
                } else {
                    (floor(animatedStep).toInt() - 1)..(ceil(animatedStep).toInt() + 1)
                }
                slots.sortedByDescending { abs(it - animatedStep) }.forEach { slotStep ->
                    val rel = slotStep - animatedStep
                    val absRel = abs(rel)
                    val modeIdx = ((slotStep % 3) + 3) % 3
                    val spec = modes[modeIdx]
                    val isCenter = slotStep == state.homeCarouselStep
                    val cardShape = RoundedCornerShape(20.dp)
                    val borderColor = if (isCenter) WatchFieldColors.FocusGold else spec.fgColor
                    val borderWidth = if (isCenter) 2.75.dp else 1.75.dp
                    val cardScale = 1f - 0.14f * absRel.coerceAtMost(1f)
                    val cardAlpha = (1f - 0.58f * absRel.coerceAtMost(1f)).coerceAtLeast(0f)

                    Column(
                        modifier = Modifier
                            .offset(x = (rel * 124f).dp)
                            .size(width = 126.dp, height = 74.dp)
                            .scale(cardScale)
                            .alpha(cardAlpha)
                            .zIndex(10f - absRel)
                            .clip(cardShape)
                            .background(spec.bgColor, cardShape)
                            .border(borderWidth, borderColor, cardShape)
                            .clickable {
                                val delta = slotStep - state.homeCarouselStep
                                if (delta != 0) {
                                    viewModel.stepHomeMode(delta)
                                } else {
                                    when (modeIdx) {
                                        0 -> viewModel.startRoyalDuel()
                                        1 -> viewModel.openRoomPasswordModal()
                                        else -> viewModel.openTrainingSetup()
                                    }
                                }
                            }
                            .padding(horizontal = 6.dp, vertical = 5.dp)
                            .semantics { contentDescription = spec.title },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = spec.title,
                            color = spec.fgColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(16.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(spec.fgColor)
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            Text(
                                text = "${spec.count} prophets",
                                color = spec.bgColor,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                            )
                        }

                        Text(
                            text = spec.subtitle,
                            color = spec.fgColor,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }

            state.errorBanner?.let { err ->
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = err,
                    color = WatchFieldColors.ForgiveBrick,
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(7.dp))

            // Quick 1v1 vs 1 Bot + Settings Row (direct tap only, not selected by wheel)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val quickShape = RoundedCornerShape(999.dp)
                Box(
                    modifier = Modifier
                        .height(22.dp)
                        .clip(quickShape)
                        .background(WatchFieldColors.Lavender, quickShape)
                        .border(1.25.dp, WatchFieldColors.BrandBlue, quickShape)
                        .clickable { viewModel.startBotDuel() }
                        .padding(horizontal = 9.dp)
                        .semantics { contentDescription = "Quick 1v1" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Quick 1v1",
                        color = WatchFieldColors.BrandBlue,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                }

                val settingsShape = RoundedCornerShape(999.dp)
                Row(
                    modifier = Modifier
                        .height(22.dp)
                        .clip(settingsShape)
                        .background(Color.White.copy(alpha = 0.88f), settingsShape)
                        .border(1.25.dp, WatchFieldColors.BrandJade, settingsShape)
                        .clickable { viewModel.openSettings() }
                        .padding(horizontal = 9.dp)
                        .semantics { contentDescription = "Settings" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    GearIcon(tint = WatchFieldColors.BrandJade, modifier = Modifier.size(9.dp))
                    Text(
                        text = "Settings",
                        color = WatchFieldColors.BrandJade,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
    }
}
