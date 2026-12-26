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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import com.watchfield.protocol.ServerKind
import com.watchfield.wear.state.WatchFieldUiState
import com.watchfield.wear.state.WatchFieldViewModel

@Composable
fun SettingsScreen(
    state: WatchFieldUiState,
    viewModel: WatchFieldViewModel,
) {
    val serverLabel = when {
        state.selectedProfile.kind == ServerKind.GODFIELD_NET -> "godfield.net"
        state.selectedProfile.baseUrl.contains("10.0.2.2") -> "10.0.2.2:8787"
        else -> "127.0.0.1:8787"
    }
    val rows = listOf(
        Triple("Name", state.prophetName, WatchFieldColors.RoyalRoseDeep),
        Triple("Server", serverLabel, WatchFieldColors.BrandJade),
        Triple("Haptics", if (state.hapticsEnabled) "ON" else "OFF", if (state.hapticsEnabled) WatchFieldColors.BrandJade else WatchFieldColors.ForgiveBrick),
        Triple("SFX", if (state.sfxEnabled) "ON" else "OFF", if (state.sfxEnabled) WatchFieldColors.BrandJade else WatchFieldColors.ForgiveBrick),
        Triple("Bezel", state.bezelSensitivityLabel, WatchFieldColors.GoldText),
        Triple("Back", "Home", WatchFieldColors.RoyalRoseDeep),
    )

    Box(modifier = Modifier.fillMaxSize()) {
        AquaSwirlBackdrop(screenAssetPath = "images/screens/home.webp")

        CurvedRimText(
            spans = listOf(CurvedTextSpan("Settings", WatchFieldColors.BrandJadeDeep)),
            isTop = true,
            radiusFraction = 0.875f,
            textSizeSp = 9.5f,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            rows.forEachIndexed { idx, (label, value, valueColor) ->
                val focused = state.settingsFocusIndex == idx
                val isBack = idx == rows.lastIndex
                val widthFrac = if (idx == 0 || isBack) 0.84f else 0.96f
                val shape = RoundedCornerShape(9.dp)
                val bg = if (isBack) WatchFieldColors.RoseWhisper else Color.White.copy(alpha = 0.90f)
                val border = when {
                    focused -> WatchFieldColors.FocusGold
                    isBack -> WatchFieldColors.RoyalRose
                    else -> WatchFieldColors.Mint
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth(widthFrac)
                        .clip(shape)
                        .background(bg, shape)
                        .border(if (focused) 2.dp else 1.25.dp, border, shape)
                        .clickable {
                            viewModel.injectTestState { it.copy(settingsFocusIndex = idx) }
                            viewModel.handleClick()
                        }
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label,
                        color = if (isBack) WatchFieldColors.RoyalRoseDeep else WatchFieldColors.Ink,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                    Text(
                        text = value,
                        color = valueColor,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (idx < rows.lastIndex) {
                    Spacer(modifier = Modifier.height(3.dp))
                }
            }
        }
    }
}
