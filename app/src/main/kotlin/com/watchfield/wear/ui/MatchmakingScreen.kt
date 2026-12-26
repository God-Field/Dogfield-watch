package com.watchfield.wear.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import com.watchfield.protocol.GameMode
import com.watchfield.wear.state.WatchFieldUiState
import com.watchfield.wear.state.WatchFieldViewModel

@Composable
fun MatchmakingScreen(
    state: WatchFieldUiState,
    viewModel: WatchFieldViewModel,
) {
    val iconBmp = rememberAssetBitmap("images/icon.webp")
    val (modeTitle, rimColor, accentColor) = when (state.activeMode) {
        GameMode.TRAINING -> Triple("Training", WatchFieldColors.BrandBlue, WatchFieldColors.BrandBlue)
        GameMode.PRIVATE -> Triple("Hidden Melee", WatchFieldColors.BrandJadeDeep, WatchFieldColors.BrandJade)
        GameMode.DUEL, null -> Triple("Royal Duel", WatchFieldColors.RoyalRoseDeep, WatchFieldColors.RoyalRose)
    }
    val transition = rememberInfiniteTransition(label = "duelPulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse",
    )

    Box(modifier = Modifier.fillMaxSize()) {
        AquaSwirlBackdrop(screenAssetPath = "images/screens/menu.webp")

        Canvas(modifier = Modifier.fillMaxSize()) {
            val r1 = size.minDimension * (0.18f + 0.28f * pulse)
            val r2 = size.minDimension * (0.18f + 0.28f * ((pulse + 0.5f) % 1f))
            drawCircle(
                color = accentColor.copy(alpha = (1f - pulse) * 0.55f),
                radius = r1,
                style = Stroke(width = 3f),
            )
            drawCircle(
                color = WatchFieldColors.BrandJade.copy(alpha = (1f - ((pulse + 0.5f) % 1f)) * 0.45f),
                radius = r2,
                style = Stroke(width = 2.5f),
            )
        }

        CurvedRimText(
            spans = listOf(CurvedTextSpan(modeTitle, rimColor)),
            isTop = true,
            radiusFraction = 0.86f,
            textSizeSp = 10f,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color.White, CircleShape)
                    .border(2.5.dp, accentColor, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (iconBmp != null) {
                    Image(
                        bitmap = iconBmp,
                        contentDescription = "God Field",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = state.statusBanner ?: "Searching opponent...",
                color = WatchFieldColors.BrandJadeDeep,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(modifier = Modifier.height(10.dp))
            val cancelShape = RoundedCornerShape(999.dp)
            Box(
                modifier = Modifier
                    .size(width = 104.dp, height = 30.dp)
                    .clip(cancelShape)
                    .background(WatchFieldColors.ForgiveBrick, cancelShape)
                    .border(2.5.dp, WatchFieldColors.FocusGold, cancelShape)
                    .clickable { viewModel.leaveCurrentRoom() }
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
