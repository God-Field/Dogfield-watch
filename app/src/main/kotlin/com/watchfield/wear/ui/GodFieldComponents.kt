package com.watchfield.wear.ui

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.wear.compose.material3.Text
import com.watchfield.protocol.Category
import com.watchfield.protocol.Curse
import com.watchfield.protocol.Guardian
import com.watchfield.protocol.ItemDefinition
import com.watchfield.protocol.ItemElement
import com.watchfield.protocol.ItemSlot
import com.watchfield.protocol.Team
import com.watchfield.wear.state.BattlePlaybackState
import com.watchfield.wear.state.PlaybackBannerTone
import com.watchfield.wear.state.PlaybackDeltaKind
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Daylight Aqua Swirl backdrop matching original God Field (room.webp / home.webp / tiebreak.webp)
 * with a clean circular rim ring and an optional real countdown turn timer arc (NO stat progress bars).
 */
@Composable
fun AquaSwirlBackdrop(
    screenAssetPath: String = "images/screens/room.webp",
    apocalypse: Boolean = false,
    timerFraction: Float? = null,
    timerColor: Color = WatchFieldColors.BrandJade,
    modifier: Modifier = Modifier,
) {
    val bmp = rememberAssetBitmap(screenAssetPath)
    Box(modifier = modifier.fillMaxSize().background(WatchFieldColors.AquaBg)) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Soft radial wash preserving bright daylight readability
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            val edgeTint = if (apocalypse) {
                Color(0xFF6B1424).copy(alpha = 0.48f)
            } else {
                Color(0xFF00785A).copy(alpha = 0.28f)
            }
            val centerTint = if (apocalypse) {
                Color(0xFFFFD8DE).copy(alpha = 0.14f)
            } else {
                Color.White.copy(alpha = 0.18f)
            }
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to centerTint,
                        0.55f to centerTint.copy(alpha = 0.08f),
                        1.0f to edgeTint,
                    ),
                    center = center,
                    radius = radius,
                ),
            )
            // Subtle circular rim ring
            val ringR = radius - 3.dp.toPx()
            drawCircle(
                color = if (apocalypse) WatchFieldColors.ApocalypseRed.copy(alpha = 0.72f)
                else WatchFieldColors.Mint.copy(alpha = 0.75f),
                radius = ringR,
                center = center,
                style = Stroke(width = 2.dp.toPx()),
            )
            // Live countdown turn timer arc (starts at 12 o'clock and sweeps clockwise)
            if (timerFraction != null && timerFraction > 0f) {
                val clamped = timerFraction.coerceIn(0f, 1f)
                val arcRectTopLeft = Offset(center.x - ringR, center.y - ringR)
                val arcSize = androidx.compose.ui.geometry.Size(ringR * 2f, ringR * 2f)
                drawArc(
                    color = timerColor.copy(alpha = 0.90f),
                    startAngle = -90f,
                    sweepAngle = 360f * clamped,
                    useCenter = false,
                    topLeft = arcRectTopLeft,
                    size = arcSize,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
    }
}

data class CurvedTextSpan(
    val text: String,
    val color: Color,
)

/**
 * Draws upright, multi-colored curved text along either the top arc (12 o'clock)
 * or bottom arc (6 o'clock) at identical radial distance from the watch rim.
 */
@Composable
fun CurvedRimText(
    spans: List<CurvedTextSpan>,
    isTop: Boolean,
    radiusFraction: Float = 0.875f,
    textSizeSp: Float = 10.5f,
    pillFill: Color? = null,
    pillBorder: Color? = null,
    pillThicknessDp: Float = 15.5f,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = (size.minDimension / 2f) * radiusFraction
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        val sweepDeg = 148f
        val androidPath = android.graphics.Path().apply {
            if (isTop) {
                // Clockwise left-to-right across 12 o'clock (270 deg)
                addArc(oval, 270f - sweepDeg / 2f, sweepDeg)
            } else {
                // Counter-clockwise left-to-right across 6 o'clock (90 deg) -> upright!
                addArc(oval, 90f + sweepDeg / 2f, -sweepDeg)
            }
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = textSizeSp.sp.toPx()
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isSubpixelText = true
        }
        val totalWidth = spans.sumOf { paint.measureText(it.text).toDouble() }.toFloat()

        if (pillFill != null) {
            val pillSweep = ((totalWidth / r) * (180f / PI.toFloat()) + 12f).coerceIn(36f, sweepDeg)
            val centerAngle = if (isTop) 270f else 90f
            val arcTopLeft = Offset(cx - r, cy - r)
            val arcSize = androidx.compose.ui.geometry.Size(r * 2f, r * 2f)
            val fillStrokePx = pillThicknessDp.dp.toPx()
            if (pillBorder != null) {
                drawArc(
                    color = pillBorder,
                    startAngle = centerAngle - pillSweep / 2f,
                    sweepAngle = pillSweep,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = fillStrokePx + 2.2.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            drawArc(
                color = pillFill,
                startAngle = centerAngle - pillSweep / 2f,
                sweepAngle = pillSweep,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = fillStrokePx, cap = StrokeCap.Round),
            )
        }

        val arcLength = (PI.toFloat() * 2f * r) * (sweepDeg / 360f)
        var cursor = ((arcLength - totalWidth) / 2f).coerceAtLeast(0f)
        val fm = paint.fontMetrics
        val vOffset = -(fm.ascent + fm.descent) / 2f

        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            spans.forEach { span ->
                paint.color = span.color.toArgb()
                nc.drawTextOnPath(span.text, androidPath, cursor, vOffset, paint)
                cursor += paint.measureText(span.text)
            }
        }
    }
}

/**
 * Symmetric top (Opponent) or bottom (Player) curved stat HUD with exact en.json tokens
 * inside a classic #EEEEEE gray curved pill:
 * Name · HP xx  MP xx  $xx
 */
@Composable
fun SymmetricPlayerRimHud(
    name: String,
    hp: Int,
    mp: Int,
    cp: Int,
    isEnemy: Boolean,
    isTop: Boolean = isEnemy,
    isActiveTurn: Boolean = false,
    apocalypse: Boolean = false,
    obscured: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val shortName = if (name.length > 10) name.take(9) + "…" else name
    val nameColor = if (isEnemy) WatchFieldColors.EnemyName else WatchFieldColors.PlayerName
    val hpColor = WatchFieldColors.FireRed
    val mpColor = WatchFieldColors.MpText
    val cpColor = WatchFieldColors.GoldText

    val animHp by animateIntAsState(targetValue = hp, animationSpec = tween(260), label = "hudHp")
    val animMp by animateIntAsState(targetValue = mp, animationSpec = tween(260), label = "hudMp")
    val animCp by animateIntAsState(targetValue = cp, animationSpec = tween(260), label = "hudCp")

    var prevHp by remember { mutableIntStateOf(hp) }
    var prevCp by remember { mutableIntStateOf(cp) }
    var flashColor by remember { mutableStateOf<Color?>(null) }

    LaunchedEffect(hp, cp) {
        val nextFlash = when {
            hp < prevHp -> Color(0xFFFFD6D6)
            hp > prevHp -> WatchFieldColors.MintPale
            cp > prevCp -> WatchFieldColors.YellowPale
            else -> null
        }
        prevHp = hp
        prevCp = cp
        if (nextFlash != null) {
            flashColor = nextFlash
            delay(320L)
            flashColor = null
        }
    }

    val basePill = WatchFieldColors.NeutralPill.copy(alpha = if (apocalypse) 0.96f else 0.94f)
    val pillFill by animateColorAsState(
        targetValue = flashColor ?: basePill,
        animationSpec = tween(200),
        label = "hudPillFlash",
    )
    val borderCol = when {
        isActiveTurn && isEnemy -> WatchFieldColors.HotPink
        isActiveTurn && !isEnemy -> WatchFieldColors.BrandJade
        else -> WatchFieldColors.GrayBorder
    }

    val hpDisplay = if (obscured) "?" else animHp.toString()
    val mpDisplay = if (obscured) "?" else animMp.toString()
    val cpDisplay = if (obscured) "?" else animCp.toString()

    CurvedRimText(
        spans = listOf(
            CurvedTextSpan("$shortName · ", nameColor),
            CurvedTextSpan("HP $hpDisplay  ", hpColor),
            CurvedTextSpan("MP $mpDisplay  ", mpColor),
            CurvedTextSpan("\$$cpDisplay", cpColor),
        ),
        isTop = isTop,
        radiusFraction = 0.882f,
        textSizeSp = 8.6f,
        pillFill = pillFill,
        pillBorder = borderCol,
        pillThicknessDp = 13.5f,
        modifier = modifier.semantics {
            contentDescription = "$shortName HP $hpDisplay MP $mpDisplay \$$cpDisplay"
        },
    )
}

@Composable
fun FloatingStatDeltaBadge(
    text: String,
    kind: PlaybackDeltaKind,
    modifier: Modifier = Modifier,
) {
    val (bg, fg, bd) = when (kind) {
        PlaybackDeltaKind.DAMAGE -> Triple(WatchFieldColors.FireRed, Color.White, WatchFieldColors.RoseWhisper)
        PlaybackDeltaKind.HEAL_HP -> Triple(WatchFieldColors.BlockGreen, WatchFieldColors.MintLight, WatchFieldColors.MintPale)
        PlaybackDeltaKind.HEAL_MP -> Triple(WatchFieldColors.Periwinkle, WatchFieldColors.Lavender, Color.White)
        PlaybackDeltaKind.GAIN_CP -> Triple(WatchFieldColors.YellowPale, WatchFieldColors.GoldText, WatchFieldColors.OliveGold)
    }
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg, shape)
            .border(1.25.dp, bd, shape)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

data class CardBadgeContext(
    val isDefending: Boolean = false,
    val isPlayable: Boolean = true,
    val isSellMode: Boolean = false,
    val isCutCostActive: Boolean = false,
    val incomingCategory: Category? = null,
    val incomingElement: ItemElement? = null,
    val hasAttackValue: Boolean = false,
)

data class CardBadgeVisual(
    val text: String,
    val textColor: Color,
    val bgColor: Color,
)

private fun formatAttackBadgeText(attack: Int, hitRate: Int, isPlusAttack: Boolean): String {
    val atkStr = if (isPlusAttack) "+ATK$attack" else "ATK$attack"
    return if (hitRate in 1..99) "$hitRate%$atkStr" else atkStr
}

/**
 * Exact Dogfield item-commands.ts badge resolution:
 * - Sell mode: $price
 * - Cut cost active: w/o Cost
 * - Defending + playable: Reflect/Block/Bounce, or DEFxx for dual ATK+DEF weapons/miracles
 * - Attacking + playable: ATKxx for dual armor/sundries when attack has value
 * - Default fallback: ATK/hitRate for weapons/miracles/devils/guardians/phenomena, DEF for armor.
 */
fun formatHandCardBadgeVisual(def: ItemDefinition?, ctx: CardBadgeContext = CardBadgeContext()): CardBadgeVisual? {
    if (def == null) return null
    val fg = WatchFieldColors.itemCommandColor(def)
    if (ctx.isSellMode && ctx.isPlayable && def.price > 0) {
        return CardBadgeVisual("\$${def.price}", WatchFieldColors.TextGray, WatchFieldColors.YellowPale)
    }
    if (ctx.isCutCostActive && ctx.isPlayable && def.ability == "cutCost") {
        return CardBadgeVisual("w/o Cost", WatchFieldColors.Lavender, WatchFieldColors.Periwinkle)
    }
    if (ctx.isPlayable) {
        if (ctx.isDefending) {
            val response = ctx.incomingCategory?.let { cat ->
                def.getWeaponResponseAction(cat, ctx.incomingElement)
            }
            when (response) {
                "reflect" -> return CardBadgeVisual("Reflect", WatchFieldColors.MagentaPale, WatchFieldColors.ReflectMagenta)
                "block" -> return CardBadgeVisual("Block", WatchFieldColors.MintLight, WatchFieldColors.BlockGreen)
                "bounce" -> return CardBadgeVisual("Bounce", WatchFieldColors.Cream, WatchFieldColors.BounceGold)
            }
            if ((def.category == Category.WEAPONS || def.category == Category.MIRACLES) && def.defense > 0) {
                return CardBadgeVisual("DEF${def.defense}", fg, WatchFieldColors.MintPale)
            }
        } else {
            if ((def.category == Category.ARMOR || def.category == Category.SUNDRIES) && def.attack > 0 && ctx.hasAttackValue) {
                val atkText = if (def.isPlusAttack) "+ATK${def.attack}" else "ATK${def.attack}"
                return CardBadgeVisual(atkText, fg, WatchFieldColors.MintPale)
            }
        }
    }
    return when {
        def.category in setOf(Category.WEAPONS, Category.MIRACLES, Category.DEVILS, Category.GUARDIANS, Category.PHENOMENA) && def.attack > 0 ->
            CardBadgeVisual(formatAttackBadgeText(def.attack, def.hitRate, def.isPlusAttack), fg, WatchFieldColors.MintPale)
        def.category == Category.ARMOR && def.defense > 0 ->
            CardBadgeVisual("DEF${def.defense}", fg, WatchFieldColors.MintPale)
        else -> null
    }
}

fun formatHandCardBadge(def: ItemDefinition?, isDefending: Boolean = false): String? =
    formatHandCardBadgeVisual(def, CardBadgeContext(isDefending = isDefending, isPlayable = true))?.text

/**
 * Authentic Dogfield SpeechBubble stat summary (item-details.ts + en.json).
 */
fun formatOriginalCardStat(def: ItemDefinition): String {
    val parts = mutableListOf<String>()
    if (def.attack > 0) {
        parts.add(formatAttackBadgeText(def.attack, def.hitRate, def.isPlusAttack))
    }
    if (def.defense > 0) {
        parts.add("DEF${def.defense}")
    }
    val abilityText = when (def.ability) {
        "" -> null
        "exchange" -> "(1HP=1MP=\$1)"
        "sell" -> "Sell an artifact"
        "buy" -> "Buy an artifact"
        "discard" -> "Discard artifacts"
        "sacrifice" -> "Sacrifice artifacts"
        "addItem" -> "Drop an artifact"
        "setElement" -> "Set ${def.element?.wireKey ?: ""} element"
        "doubleAtk" -> "Double the ATK"
        "attackTwice" -> "Attack twice"
        "attackEveryEnemy" -> "Attack all enemies"
        "attackSomebody" -> "Attack somebody"
        "danger" -> "Attack somebody"
        "attractDanger" -> "99 dmg Dangerous Pestle"
        "attackDyingly" -> "75%ATK30 at Ascension"
        "counterAtk" -> "Counter ATK"
        "counter2xAtk" -> "Counter 2×ATK"
        "counterBoost2xMP" -> "Counter MP+2×dmg"
        "counterTakeCP" -> "Counter Levy"
        "counterCurse" -> "Counter ${def.curse?.wireKey ?: "curse"}"
        "atkBy2xMP" -> "Consume all MP"
        "absorbHP" -> "Absorb HP"
        "dealSameDamage" -> "Get same damage"
        "reflectAnything" -> "Reflect anything"
        "reflectWeapon" -> "Reflect a NE weapon"
        "reflectMiracle" -> "Reflect a miracle"
        "blockWeapon" -> "Block a NE weapon"
        "blockMiracle" -> "Block a miracle"
        "bounceWeapon" -> "Bounce a NE weapon"
        "bounceMiracle" -> "Bounce a miracle"
        "boostHP" -> "HP+${def.abilityValue}"
        "boostHPOrDealDamage" -> "HP+${def.abilityValue} / ${def.abilityValue} dmg"
        "dealDamage" -> "${def.abilityValue} damage"
        "revive" -> "HP+${def.abilityValue} at 0HP"
        "setHPOfEverybody" -> "All HP=${def.abilityValue}"
        "boostMP" -> "MP+${def.abilityValue}"
        "boostMPAndAddCurse" -> "MP+${def.abilityValue} & ${def.curse?.wireKey ?: ""}"
        "boostCP" -> "\$+${def.abilityValue}"
        "boostCPToEnemy" -> "\$+${def.abilityValue} to enemy"
        "boostCPOfEverybody" -> "\$+${def.abilityValue} to all"
        "collectCPOfEverybody" -> "Collect all \$"
        "takeCP" -> "Levy \$${def.abilityValue}"
        "boostSomething" -> "+${def.abilityValue} HP/MP/\$"
        "addCurse" -> def.curse?.wireKey?.replaceFirstChar(Char::uppercase) ?: "Curse"
        "addCurseOnDamage" -> "${def.curse?.wireKey?.replaceFirstChar(Char::uppercase) ?: "Curse"} on dmg"
        "selfCurse" -> "Catch ${def.curse?.wireKey ?: "curse"}"
        "selfCurseAndRedraw" -> "Catch ${def.curse?.wireKey ?: "curse"} & Redraw"
        "setCurseOfEverybody" -> "All ${def.curse?.wireKey ?: "curse"}"
        "removeMildCurses" -> "Erase mild curses"
        "removeAllCurses" -> "Erase all curses"
        "setGuardian" -> "Summon a guardian"
        "setGuardianOfEverybody" -> "Guardians to all"
        "confuseEverybody" -> "Confuse all (3T)"
        "removeItems" -> "Sweep 3 artifacts"
        "removeUsedMiracles" -> "Wash 2 miracles"
        "removeSomething" -> "Steal 2 items"
        "shuffleItemsOfEverybody" -> "Shuffle all items"
        "callPhenomenon" -> "Cause phenomenon"
        "filterAtkElement" -> "Filter element"
        "cutCost" -> "w/o Cost"
        else -> def.ability
    }
    if (abilityText != null && (parts.isEmpty() || def.ability !in setOf("doubleAtk", "setElement"))) {
        parts.add(abilityText)
    } else if (abilityText != null && parts.isNotEmpty()) {
        parts.add(abilityText)
    }
    return parts.distinct().joinToString(" · ").ifEmpty { def.category.wireKey }
}

/**
 * Authentic original God Field hand tile (item-commands.ts):
 * Crisp sprite on white mat + optional bottom #DDFFCC stat ribbon + gold/mint glow on focus/selection.
 */
@Composable
fun OriginalHandCardTile(
    def: ItemDefinition?,
    focused: Boolean,
    selected: Boolean,
    eligible: Boolean,
    isDefending: Boolean = false,
    width: Dp = 36.dp,
    height: Dp = 42.dp,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val bmp = rememberAssetBitmap(def?.assetPath)
    val elementBmp = def?.element?.let { rememberAssetBitmap("images/elements/${it.wireKey}.webp") }
    val badge = formatHandCardBadge(def, isDefending)
    val isReflect = badge == "Reflect"
    val ribbonBg = when {
        isReflect -> WatchFieldColors.ReflectMagenta
        def?.category == Category.TRADE -> WatchFieldColors.Cream
        else -> WatchFieldColors.MintPale
    }
    val ribbonFg = when {
        isReflect -> WatchFieldColors.MagentaPale
        else -> WatchFieldColors.elementColor(def?.element)
    }
    val borderColor = when {
        selected -> WatchFieldColors.FocusGold
        focused -> WatchFieldColors.BrandJade
        else -> WatchFieldColors.Mint
    }
    val borderWidth = if (selected || focused) 2.dp else 1.25.dp
    val shape = RoundedCornerShape(5.dp)

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .clip(shape)
            .background(ribbonBg, shape)
            .border(borderWidth, borderColor, shape)
            .alpha(if (eligible || focused || selected) 1f else 0.36f)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics { contentDescription = def?.name ?: "Card" },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = def?.name,
                        filterQuality = FilterQuality.None,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(2.dp),
                    )
                } else {
                    Text(
                        text = def?.name?.take(3) ?: "?",
                        color = WatchFieldColors.Ink,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (elementBmp != null) {
                    Image(
                        bitmap = elementBmp,
                        contentDescription = def.element?.wireKey,
                        filterQuality = FilterQuality.None,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(1.dp)
                            .size(9.dp),
                    )
                }
            }
            if (badge != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(11.dp)
                        .background(ribbonBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = badge,
                        color = ribbonFg,
                        fontSize = 7.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/**
 * Borderless square inventory card tile:
 * Card sprite fills the square edge-to-edge with no border; stat/action text overlays the bottom
 * of the image when needed, and unplayable cards dim out.
 */
@Composable
fun InventoryCardTile(
    def: ItemDefinition?,
    selected: Boolean,
    eligible: Boolean,
    badgeContext: CardBadgeContext = CardBadgeContext(),
    used: Boolean = false,
    disguised: Boolean = false,
    size: Dp = 32.dp,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val bmp = rememberAssetBitmap(def?.assetPath)
    val fakeBmp = if (disguised) rememberAssetBitmap("images/items/fake.webp") else null
    val elementBmp = def?.element?.let { rememberAssetBitmap("images/elements/${it.wireKey}.webp") }
    val badge = formatHandCardBadgeVisual(def, badgeContext.copy(isPlayable = eligible || selected))
    val shape = RoundedCornerShape(4.dp)

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Color.White, shape)
            .alpha(if (eligible || selected) 1f else 0.30f)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics { contentDescription = def?.name ?: "Card" },
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = def?.name,
                filterQuality = FilterQuality.None,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = def?.name?.take(3) ?: "?",
                color = WatchFieldColors.Ink,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        if (fakeBmp != null) {
            Image(
                bitmap = fakeBmp,
                contentDescription = "Disguised",
                filterQuality = FilterQuality.None,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(0.58f),
            )
        }
        if (elementBmp != null) {
            Image(
                bitmap = elementBmp,
                contentDescription = def.element?.wireKey,
                filterQuality = FilterQuality.None,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(1.dp)
                    .size(9.dp),
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(1.5.dp)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(WatchFieldColors.FocusGold, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "✓",
                    color = WatchFieldColors.Ink,
                    fontSize = 6.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        } else if (used) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(1.5.dp)
                    .size(8.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(WatchFieldColors.Mint, RoundedCornerShape(2.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "★",
                    color = WatchFieldColors.MintPale,
                    fontSize = 5.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        if (badge != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(badge.bgColor.copy(alpha = 0.92f))
                    .padding(vertical = 0.5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = badge.text,
                    color = badge.textColor,
                    fontSize = if (size >= 34.dp) 7.5.sp else 6.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * Authentic original Dogfield SpeechBubble (item-details.ts):
 * #55BB99 mint card + square sprite bay + split #DDFFCC title & stat body + $price or Cost MP badge.
 */
@Composable
fun OriginalSpeechBubble(
    def: ItemDefinition,
    disguised: Boolean = false,
    width: Dp = 148.dp,
    height: Dp = 44.dp,
    modifier: Modifier = Modifier,
) {
    val bmp = rememberAssetBitmap(def.assetPath)
    val fakeBmp = if (disguised) rememberAssetBitmap("images/items/fake.webp") else null
    val elementBmp = def.element?.let { rememberAssetBitmap("images/elements/${it.wireKey}.webp") }
    val itemColor = WatchFieldColors.itemCommandColor(def)
    val outerShape = RoundedCornerShape(6.dp)
    val sprSize = height - 6.dp

    Row(
        modifier = modifier
            .size(width = width, height = height)
            .clip(outerShape)
            .background(WatchFieldColors.Mint, outerShape)
            .border(1.dp, WatchFieldColors.MintBorder, outerShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(sprSize)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = def.name,
                    filterQuality = FilterQuality.None,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(2.dp),
                )
            }
            if (fakeBmp != null) {
                Image(
                    bitmap = fakeBmp,
                    contentDescription = "Disguised",
                    filterQuality = FilterQuality.None,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(2.dp).alpha(0.58f),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(1.5.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .clip(RoundedCornerShape(topEnd = 4.dp, topStart = 1.dp, bottomEnd = 1.dp, bottomStart = 1.dp))
                    .background(WatchFieldColors.MintPale)
                    .border(0.75.dp, WatchFieldColors.Mint, RoundedCornerShape(topEnd = 4.dp))
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = def.name,
                    color = itemColor,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(bottomEnd = 4.dp, topStart = 1.dp, topEnd = 1.dp, bottomStart = 1.dp))
                    .background(WatchFieldColors.MintPale)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (elementBmp != null) {
                        Image(
                            bitmap = elementBmp,
                            contentDescription = def.element?.wireKey,
                            filterQuality = FilterQuality.None,
                            modifier = Modifier.size(9.dp),
                        )
                    }
                    Text(
                        text = formatOriginalCardStat(def),
                        color = itemColor,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (def.cost > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(WatchFieldColors.Periwinkle)
                            .padding(horizontal = 3.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = "${def.cost}MP",
                            color = WatchFieldColors.Lavender,
                            fontSize = 6.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                        )
                    }
                } else if (def.price > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(WatchFieldColors.YellowPale)
                            .border(0.75.dp, WatchFieldColors.Khaki, RoundedCornerShape(3.dp))
                            .padding(horizontal = 3.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = "\$${def.price}",
                            color = WatchFieldColors.TextGray,
                            fontSize = 7.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Authentic original Dogfield AttackPreviewPanel / ForgiveCommandPanel (action-panels.ts).
 */
@Composable
fun OriginalCommandPanel(
    text: String,
    textColor: Color,
    bgColor: Color,
    borderColor: Color,
    element: ItemElement? = null,
    focused: Boolean = false,
    height: Dp = 23.dp,
    fontSizeSp: Float = 10.sp.value,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val elementBmp = element?.let { rememberAssetBitmap("images/elements/${it.wireKey}.webp") }
    val shape = RoundedCornerShape(6.dp)
    val effectiveBorder = if (focused) WatchFieldColors.FocusGold else borderColor
    val effectiveWidth = if (focused) 2.5.dp else 2.dp

    Row(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(bgColor, shape)
            .border(effectiveWidth, effectiveBorder, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 9.dp)
            .semantics { contentDescription = text },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
    ) {
        if (elementBmp != null) {
            Image(
                bitmap = elementBmp,
                contentDescription = element.wireKey,
                filterQuality = FilterQuality.None,
                modifier = Modifier.size(11.dp),
            )
        }
        Text(
            text = text,
            color = textColor,
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * R1-A Dynamic Horizontal Shingled Card Deck:
 * Cleanly fits 1 to 8+ played cards inside maxSpanDp by compressing step spacing dynamically.
 */
@Composable
fun DynamicShingledCardDeck(
    defs: List<ItemDefinition>,
    maxSpanDp: Dp = 138.dp,
    cardSize: Dp = 28.dp,
    badgeContext: CardBadgeContext = CardBadgeContext(),
    modifier: Modifier = Modifier,
) {
    if (defs.isEmpty()) return
    val n = defs.size
    val stepDp = if (n == 1) 0.dp else {
        val raw = (maxSpanDp - cardSize) / (n - 1)
        min(raw.value, (cardSize + 3.dp).value).dp
    }
    val totalWidth = cardSize + stepDp * (n - 1)
    Box(
        modifier = modifier.size(width = totalWidth, height = cardSize),
    ) {
        defs.forEachIndexed { idx, def ->
            InventoryCardTile(
                def = def,
                selected = false,
                eligible = true,
                badgeContext = badgeContext,
                size = cardSize,
                modifier = Modifier
                    .offset(x = stepDp * idx, y = 0.dp)
                    .zIndex(idx.toFloat()),
            )
        }
    }
}

/**
 * Classic hot-pink God Field target arrow pointing down (or right).
 */
@Composable
fun PinkTargetArrow(
    pointDown: Boolean = true,
    pointUp: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val angle = when {
        pointUp -> -90f
        pointDown -> 90f
        else -> 0f
    }
    Canvas(
        modifier = modifier
            .size(width = 16.dp, height = 11.dp)
            .rotate(angle),
    ) {
        val w = size.width
        val h = size.height
        val arrow = Path().apply {
            moveTo(0f, h * 0.28f)
            lineTo(w * 0.56f, h * 0.28f)
            lineTo(w * 0.48f, 0f)
            lineTo(w, h * 0.5f)
            lineTo(w * 0.48f, h)
            lineTo(w * 0.56f, h * 0.72f)
            lineTo(0f, h * 0.72f)
            close()
        }
        drawPath(
            path = arrow,
            brush = Brush.horizontalGradient(listOf(WatchFieldColors.RoseLight, WatchFieldColors.ReflectMagenta)),
        )
    }
}

/**
 * Fixed Mirror-Court Playback Stage:
 * - North Lane (32.dp): ALWAYS Enemy's cards
 * - Equator Lane (26.dp): ALWAYS Directional Arrow + Non-Overlapping Verdict Pill
 * - South Lane (32.dp): ALWAYS Your cards
 */
@Composable
fun PlaybackClashStage(
    playback: BattlePlaybackState,
    modifier: Modifier = Modifier,
) {
    val enemySlide = remember(playback.stepId) { Animatable(if (playback.attackerIsEnemy) -10f else 0f) }
    val mySlide = remember(playback.stepId) { Animatable(if (!playback.attackerIsEnemy) 10f else 0f) }
    val popupScale = remember(playback.stepId) { Animatable(0.76f) }

    LaunchedEffect(playback.stepId) {
        coroutineScope {
            launch { enemySlide.animateTo(0f, animationSpec = tween(260, easing = FastOutSlowInEasing)) }
            launch { mySlide.animateTo(0f, animationSpec = tween(260, easing = FastOutSlowInEasing)) }
            if (playback.popupTitle != null) {
                launch {
                    popupScale.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
            }
        }
    }

    val showAttackTray = playback.hideEnemyAttackCards || playback.attackDefs.isNotEmpty() || playback.attackLabel != null
    val showDefenseTray = playback.defenseDefs.isNotEmpty() || playback.defenseLabel != null

    @Composable
    fun AttackTray(curved: Boolean = false) {
        if (playback.hideEnemyAttackCards && curved) {
            CurvedEnemyCardTray(
                defs = emptyList(),
                hiddenCount = playback.hiddenEnemyCardCount.coerceAtLeast(1),
            )
            return
        }
        val atkElColor = WatchFieldColors.elementColor(playback.attackElement)
        val guardian = if (playback.popupGuardian != null && playback.popupTitle == null) playback.popupGuardian else null
        if (curved) {
            CurvedEnemyCardTray(
                defs = playback.attackDefs,
                guardian = guardian,
                panelText = playback.attackLabel,
                panelTextColor = if (playback.attackLabel == "Pray") WatchFieldColors.CyanPale else atkElColor,
                panelBgColor = if (playback.attackLabel == "Pray") WatchFieldColors.PrayTeal else WatchFieldColors.Cream,
                panelBorderColor = if (playback.attackLabel == "Pray") WatchFieldColors.MintBright else atkElColor,
                panelElement = playback.attackElement,
                badgeContext = CardBadgeContext(isDefending = false, isPlayable = true),
            )
            return
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (guardian != null) {
                GuardianMedallion(guardian = guardian, size = 15.dp)
            }
            if (playback.attackDefs.isNotEmpty()) {
                DynamicShingledCardDeck(
                    defs = playback.attackDefs,
                    maxSpanDp = 104.dp,
                    cardSize = 26.dp,
                    badgeContext = CardBadgeContext(isDefending = false, isPlayable = true),
                )
            }
            playback.attackLabel?.let { lbl ->
                val isPray = lbl == "Pray"
                OriginalCommandPanel(
                    text = lbl,
                    textColor = if (isPray) WatchFieldColors.CyanPale else atkElColor,
                    bgColor = if (isPray) WatchFieldColors.PrayTeal else WatchFieldColors.Cream,
                    borderColor = if (isPray) WatchFieldColors.MintBright else atkElColor,
                    element = playback.attackElement,
                    height = 21.dp,
                    fontSizeSp = 9f,
                )
            }
        }
    }

    @Composable
    fun DefenseTray(curved: Boolean = false) {
        val resp = playback.defenseResponse
        val defElColor = WatchFieldColors.elementColor(playback.defenseElement)
        val (panelFg, panelBg, panelBd, panelEl) = when (resp) {
            "reflect" -> listOf(WatchFieldColors.MagentaPale, WatchFieldColors.ReflectMagenta, WatchFieldColors.RoseLight, null)
            "block" -> listOf(WatchFieldColors.MintLight, WatchFieldColors.BlockGreen, WatchFieldColors.MintPale, null)
            "bounce" -> listOf(WatchFieldColors.Cream, WatchFieldColors.BounceGold, WatchFieldColors.AmberPale, null)
            "forgive" -> listOf(WatchFieldColors.RosePale, WatchFieldColors.ForgiveBrick, WatchFieldColors.RoseLight, null)
            "trade" -> listOf(WatchFieldColors.GoldText, WatchFieldColors.YellowPale, WatchFieldColors.OliveGold, null)
            else -> listOf(defElColor, WatchFieldColors.MintPale, defElColor, playback.defenseElement)
        }
        val badgeCtx = CardBadgeContext(isDefending = resp != "trade", isPlayable = true)
        if (curved) {
            CurvedEnemyCardTray(
                defs = playback.defenseDefs,
                guardian = null,
                panelText = playback.defenseLabel,
                panelTextColor = panelFg as Color,
                panelBgColor = panelBg as Color,
                panelBorderColor = panelBd as Color,
                panelElement = panelEl as ItemElement?,
                badgeContext = badgeCtx,
                maxPanelWidth = if (resp == "trade") 118.dp else null,
            )
            return
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (playback.defenseDefs.isNotEmpty()) {
                DynamicShingledCardDeck(
                    defs = playback.defenseDefs,
                    maxSpanDp = 104.dp,
                    cardSize = 26.dp,
                    badgeContext = badgeCtx,
                )
            }
            playback.defenseLabel?.let { lbl ->
                OriginalCommandPanel(
                    text = lbl,
                    textColor = panelFg as Color,
                    bgColor = panelBg as Color,
                    borderColor = panelBd as Color,
                    element = panelEl as ItemElement?,
                    height = 21.dp,
                    fontSizeSp = 9f,
                    modifier = if (resp == "trade") Modifier.widthIn(max = 118.dp) else Modifier,
                )
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        // 1. NORTH LANE (fixed 34.dp) — ALWAYS Enemy's curved cards
        Box(
            modifier = Modifier.height(34.dp).offset(y = enemySlide.value.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (playback.attackerIsEnemy && showAttackTray) {
                AttackTray(curved = true)
            } else if (!playback.attackerIsEnemy && showDefenseTray) {
                DefenseTray(curved = true)
            }
        }

        // 2. EQUATOR LANE (fixed 26.dp) — ALWAYS Arrow + Non-Overlapping Outcome Verdict
        Box(
            modifier = Modifier.height(26.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (playback.targetIsEnemy != null && (showAttackTray || showDefenseTray)) {
                    val arrowDown = playback.isThirdPartyClash || !playback.targetIsEnemy
                    PinkTargetArrow(
                        pointDown = arrowDown,
                        pointUp = !arrowDown,
                    )
                }
                if (playback.popupTitle != null) {
                    val (bg, bd, fg) = when (playback.popupTone) {
                        PlaybackBannerTone.HIT -> Triple(WatchFieldColors.RoseLight, WatchFieldColors.ForgiveBrick, Color(0xFFAA0000))
                        PlaybackBannerTone.MISS -> Triple(Color(0xFFFFFFDD), WatchFieldColors.TextGray, WatchFieldColors.TextGray)
                        PlaybackBannerTone.DAMAGE -> Triple(Color(0xFF3E3E3E), WatchFieldColors.NeutralPill, Color(0xFFFF6B6B))
                        PlaybackBannerTone.DARK_DAMAGE -> Triple(WatchFieldColors.DarkPurple, WatchFieldColors.MagentaPale, WatchFieldColors.MagentaPale)
                        PlaybackBannerTone.HEAL_HP -> Triple(WatchFieldColors.BlockGreen, WatchFieldColors.MintLight, WatchFieldColors.MintLight)
                        PlaybackBannerTone.HEAL_MP -> Triple(WatchFieldColors.Periwinkle, WatchFieldColors.Lavender, WatchFieldColors.Lavender)
                        PlaybackBannerTone.GAIN_CP -> Triple(WatchFieldColors.YellowPale, WatchFieldColors.Khaki, WatchFieldColors.TextGray)
                        PlaybackBannerTone.BLOCK -> Triple(WatchFieldColors.BlockGreen, WatchFieldColors.MintLight, WatchFieldColors.MintLight)
                        PlaybackBannerTone.REFLECT -> Triple(WatchFieldColors.ReflectMagenta, WatchFieldColors.MagentaPale, WatchFieldColors.MagentaPale)
                        PlaybackBannerTone.BOUNCE -> Triple(WatchFieldColors.BounceGold, WatchFieldColors.Cream, WatchFieldColors.Cream)
                        PlaybackBannerTone.SAFE -> Triple(WatchFieldColors.MintLight, WatchFieldColors.BlockGreen, WatchFieldColors.BlockGreen)
                        PlaybackBannerTone.POOR -> Triple(WatchFieldColors.Cream, WatchFieldColors.Rose, WatchFieldColors.Rose)
                        PlaybackBannerTone.CURSE -> {
                            val cc = playback.popupCurse?.let { WatchFieldColors.curseColor(it) } ?: WatchFieldColors.DarkPurple
                            Triple(cc, WatchFieldColors.Cream, WatchFieldColors.Cream)
                        }
                        PlaybackBannerTone.DIE -> Triple(WatchFieldColors.ApocalypseDeep, WatchFieldColors.RoseLight, WatchFieldColors.RoseWhisper)
                        PlaybackBannerTone.NEUTRAL -> Triple(WatchFieldColors.BrandJade, WatchFieldColors.MintPale, WatchFieldColors.MintLight)
                    }
                    val shape = RoundedCornerShape(9.dp)
                    Row(
                        modifier = Modifier
                            .scale(popupScale.value)
                            .clip(shape)
                            .background(bg.copy(alpha = 0.96f), shape)
                            .border(1.75.dp, bd, shape)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        playback.popupCurse?.let { curse ->
                            val bmp = rememberAssetBitmap("images/curses/small/${curse.wireKey}.webp")
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = curse.wireKey,
                                    filterQuality = FilterQuality.None,
                                    modifier = Modifier.size(width = 14.dp, height = 10.dp),
                                )
                            }
                        }
                        playback.popupGuardian?.let { guardian ->
                            GuardianMedallion(guardian = guardian, size = 14.dp)
                        }
                        Text(
                            text = playback.popupTitle,
                            color = fg,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // 3. SOUTH LANE (fixed 28.dp) — ALWAYS Your cards (or 3rd-party Defender cards; stats are in bottom rim HUD)
        Box(
            modifier = Modifier.height(28.dp).offset(y = mySlide.value.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (playback.isThirdPartyClash) {
                if (showDefenseTray) {
                    DefenseTray()
                }
            } else if (!playback.attackerIsEnemy && showAttackTray) {
                AttackTray()
            } else if (playback.attackerIsEnemy && showDefenseTray) {
                DefenseTray()
            }
        }
    }
}

@Composable
fun CurseIconStrip(
    curses: Set<Curse>,
    modifier: Modifier = Modifier,
) {
    if (curses.isEmpty()) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        curses.forEach { curse ->
            CurseSmallBadge(curse = curse)
        }
    }
}

@Composable
private fun CurseSmallBadge(
    curse: Curse,
    modifier: Modifier = Modifier,
) {
    val bmp = rememberAssetBitmap("images/curses/small/${curse.wireKey}.webp")
    val shape = RoundedCornerShape(2.dp)
    Box(
        modifier = modifier
            .size(width = 13.dp, height = 9.dp)
            .clip(shape)
            .background(WatchFieldColors.curseColor(curse).copy(alpha = 0.9f), shape)
            .border(0.5.dp, Color.White.copy(alpha = 0.75f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = curse.wireKey,
                filterQuality = FilterQuality.None,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Curved concentric top arc for Opponent Guardian + ALL active curses (up to 5 curses + guardian).
 */
@Composable
fun CurvedTopStatusArc(
    guardian: Guardian?,
    curses: Set<Curse>,
    modifier: Modifier = Modifier,
) {
    val totalCount = (if (guardian != null) 1 else 0) + curses.size
    if (totalCount == 0) return

    val orderedCurses = curses.sortedBy { it.index }
    val radiusDp = 82f
    val stepDeg = 11.5f
    val startDeg = -90f - ((totalCount - 1) * stepDeg) / 2f

    Box(modifier = modifier.fillMaxSize()) {
        var idx = 0
        if (guardian != null) {
            val angleDeg = startDeg + idx * stepDeg
            val rad = angleDeg * (PI / 180.0)
            val dx = (radiusDp * cos(rad)).toFloat().dp
            val dy = (radiusDp * sin(rad)).toFloat().dp
            GuardianMedallion(
                guardian = guardian,
                size = 13.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(x = dx, y = dy)
                    .rotate(angleDeg + 90f),
            )
            idx++
        }
        orderedCurses.forEach { curse ->
            val angleDeg = startDeg + idx * stepDeg
            val rad = angleDeg * (PI / 180.0)
            val dx = (radiusDp * cos(rad)).toFloat().dp
            val dy = (radiusDp * sin(rad)).toFloat().dp
            CurseSmallBadge(
                curse = curse,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(x = dx, y = dy)
                    .rotate(angleDeg + 90f),
            )
            idx++
        }
    }
}

/**
 * Curved left-rim arc for Player Guardian + ALL active curses along 9 o'clock without colliding
 * with South Lane cards or the inventory strip.
 */
@Composable
fun CurvedLeftStatusArc(
    guardian: Guardian?,
    curses: Set<Curse>,
    modifier: Modifier = Modifier,
) {
    val totalCount = (if (guardian != null) 1 else 0) + curses.size
    if (totalCount == 0) return

    val orderedCurses = curses.sortedBy { it.index }
    val radiusDp = 94f
    val stepDeg = 9.5f
    val startDeg = 180f - ((totalCount - 1) * stepDeg) / 2f

    Box(modifier = modifier.fillMaxSize()) {
        var idx = 0
        if (guardian != null) {
            val angleDeg = startDeg + idx * stepDeg
            val rad = angleDeg * (PI / 180.0)
            val dx = (radiusDp * cos(rad)).toFloat().dp
            val dy = (radiusDp * sin(rad)).toFloat().dp
            GuardianMedallion(
                guardian = guardian,
                size = 15.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(x = dx, y = dy),
            )
            idx++
        }
        orderedCurses.forEach { curse ->
            val angleDeg = startDeg + idx * stepDeg
            val rad = angleDeg * (PI / 180.0)
            val dx = (radiusDp * cos(rad)).toFloat().dp
            val dy = (radiusDp * sin(rad)).toFloat().dp
            CurseSmallBadge(
                curse = curse,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(x = dx, y = dy),
            )
            idx++
        }
    }
}

/**
 * Curved North-Lane tray for Enemy cards + Guardian + ATK/Action panel so outer cards
 * follow the top circular bezel and tuck cleanly under the curved opponent HUD tips.
 */
@Composable
fun CurvedEnemyCardTray(
    defs: List<ItemDefinition>,
    guardian: Guardian? = null,
    panelText: String? = null,
    panelTextColor: Color = WatchFieldColors.Ink,
    panelBgColor: Color = WatchFieldColors.Cream,
    panelBorderColor: Color = WatchFieldColors.OliveGold,
    panelElement: ItemElement? = null,
    badgeContext: CardBadgeContext = CardBadgeContext(isDefending = false, isPlayable = true),
    maxPanelWidth: Dp? = null,
    hiddenCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    val cardSize = 25.dp
    val effectiveCount = if (hiddenCount > 0) hiddenCount else defs.size
    val cardStep = if (effectiveCount <= 3) 26f else if (effectiveCount == 4) 22f else 18.5f
    val deckWidth = if (effectiveCount > 0) ((effectiveCount - 1) * cardStep + cardSize.value) else 0f
    val panelWidth = if (panelText != null) min(maxPanelWidth?.value ?: 62f, (panelText.length * 6.2f + 22f).coerceAtLeast(42f)) else 0f
    val guardianWidth = if (guardian != null) 18f else 0f
    val gap = 4f

    val segments = mutableListOf<Pair<String, Float>>()
    if (guardian != null) segments += "guardian" to guardianWidth
    if (hiddenCount > 0) segments += "hidden" to deckWidth
    else if (defs.isNotEmpty()) segments += "deck" to deckWidth
    if (panelText != null) segments += "panel" to panelWidth
    if (segments.isEmpty()) return

    val totalWidth = segments.sumOf { it.second.toDouble() }.toFloat() + (segments.size - 1) * gap
    var cursor = -totalWidth / 2f

    fun arcY(cx: Float): Dp = ((cx * cx) / 480f).dp
    fun arcRot(cx: Float): Float = (cx / 75f) * 11f

    Box(
        modifier = modifier.fillMaxWidth().height(34.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        segments.forEach { (kind, width) ->
            val segCenter = cursor + width / 2f
            when (kind) {
                "guardian" -> {
                    GuardianMedallion(
                        guardian = guardian,
                        size = 15.dp,
                        modifier = Modifier
                            .offset(x = segCenter.dp, y = arcY(segCenter) + 4.dp)
                            .rotate(arcRot(segCenter)),
                    )
                }
                "hidden" -> {
                    repeat(hiddenCount) { idx ->
                        val cardCenter = cursor + cardSize.value / 2f + idx * cardStep
                        val shape = RoundedCornerShape(4.dp)
                        Box(
                            modifier = Modifier
                                .offset(x = cardCenter.dp, y = arcY(cardCenter))
                                .rotate(arcRot(cardCenter))
                                .size(cardSize)
                                .clip(shape)
                                .background(Color(0xFF7C5CE0), shape)
                                .border(1.25.dp, WatchFieldColors.Cream, shape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "?",
                                color = WatchFieldColors.Cream,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                }
                "deck" -> {
                    defs.forEachIndexed { idx, def ->
                        val cardCenter = cursor + cardSize.value / 2f + idx * cardStep
                        InventoryCardTile(
                            def = def,
                            selected = false,
                            eligible = true,
                            badgeContext = badgeContext,
                            size = cardSize,
                            modifier = Modifier
                                .offset(x = cardCenter.dp, y = arcY(cardCenter))
                                .rotate(arcRot(cardCenter)),
                        )
                    }
                }
                "panel" -> {
                    OriginalCommandPanel(
                        text = panelText!!,
                        textColor = panelTextColor,
                        bgColor = panelBgColor,
                        borderColor = panelBorderColor,
                        element = panelElement,
                        height = 21.dp,
                        fontSizeSp = 9f,
                        modifier = Modifier
                            .offset(x = segCenter.dp, y = arcY(segCenter) + 2.dp)
                            .rotate(arcRot(segCenter))
                            .then(if (maxPanelWidth != null) Modifier.widthIn(max = maxPanelWidth) else Modifier),
                    )
                }
            }
            cursor += width + gap
        }
    }
}

@Composable
fun GuardianMedallion(
    guardian: Guardian?,
    size: Dp = 14.dp,
    modifier: Modifier = Modifier,
) {
    if (guardian == null) return
    val bmp = rememberAssetBitmap("images/guardians/small/${guardian.wireKey}.webp")
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.White, CircleShape)
            .border(1.dp, WatchFieldColors.Mint, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = guardian.wireKey,
                filterQuality = FilterQuality.None,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun GodFieldBevelBox(
    bgTop: Color,
    bgBottom: Color,
    outerBorder: Color,
    innerHairline: Color,
    cornerRadius: Dp = 12.dp,
    focused: Boolean = false,
    outerBorderWidth: Dp = if (focused) 2.25.dp else 1.5.dp,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val outerShape: Shape = RoundedCornerShape(cornerRadius)
    val innerShape: Shape = RoundedCornerShape((cornerRadius - 2.dp).coerceAtLeast(2.dp))
    val effectiveOuter = if (focused) WatchFieldColors.FocusGold else outerBorder
    val effectiveInner = if (focused) WatchFieldColors.FocusIvory.copy(alpha = 0.9f) else innerHairline.copy(alpha = 0.65f)

    Box(
        modifier = modifier
            .clip(outerShape)
            .background(Brush.verticalGradient(listOf(bgTop, bgBottom)), outerShape)
            .border(outerBorderWidth, effectiveOuter, outerShape)
            .padding(1.5.dp)
            .border(0.75.dp, effectiveInner, innerShape),
        contentAlignment = contentAlignment,
        content = content,
    )
}

@Composable
fun GodFieldSealButton(
    label: String,
    focused: Boolean,
    bgTop: Color,
    bgBottom: Color,
    borderColor: Color,
    innerColor: Color,
    textColor: Color = WatchFieldColors.Ink,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    GodFieldBevelBox(
        bgTop = bgTop,
        bgBottom = bgBottom,
        outerBorder = borderColor,
        innerHairline = innerColor,
        cornerRadius = 12.dp,
        focused = focused,
        modifier = modifier
            .scale(if (focused) 1.04f else 1f)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun GearIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val innerR = size.minDimension * 0.30f
        val toothW = size.minDimension * 0.19f
        val toothH = size.minDimension * 0.90f
        for (i in 0 until 4) {
            drawContext.canvas.save()
            drawContext.canvas.translate(cx, cy)
            drawContext.canvas.rotate(i * 45f)
            drawRoundRect(
                color = tint,
                topLeft = Offset(-toothW / 2f, -toothH / 2f),
                size = androidx.compose.ui.geometry.Size(toothW, toothH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(toothW * 0.3f, toothW * 0.3f),
            )
            drawContext.canvas.restore()
        }
        drawCircle(color = tint, radius = innerR, center = Offset(cx, cy))
        drawCircle(color = WatchFieldColors.AquaBg, radius = innerR * 0.46f, center = Offset(cx, cy))
    }
}

/**
 * Curved 3 o'clock right-edge circular arc pill (matching top/bottom CurvedRimText pills)
 * with a clean ~5.dp gap from the circular watch rim.
 */
@Composable
fun CurvedRightRimPill(
    label: String,
    fillColor: Color,
    borderColor: Color,
    textColor: Color,
    halfSweepDeg: Float = 17f,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val outerPad = 5.dp.toPx()
            val thicknessPx = 13.dp.toPx()
            val borderExtraPx = 2.6.dp.toPx()
            val radius = size.minDimension / 2f - outerPad - thicknessPx / 2f
            val cx = size.width / 2f
            val cy = size.height / 2f
            val rect = androidx.compose.ui.geometry.Rect(
                left = cx - radius,
                top = cy - radius,
                right = cx + radius,
                bottom = cy + radius,
            )
            val startAngle = -halfSweepDeg
            val sweepAngle = halfSweepDeg * 2f

            drawArc(
                color = borderColor,
                startAngle = startAngle,
                sweepAngle = sweepAngle,
                useCenter = false,
                topLeft = rect.topLeft,
                size = rect.size,
                style = Stroke(width = thicknessPx + borderExtraPx, cap = StrokeCap.Round),
            )
            drawArc(
                color = fillColor,
                startAngle = startAngle,
                sweepAngle = sweepAngle,
                useCenter = false,
                topLeft = rect.topLeft,
                size = rect.size,
                style = Stroke(width = thicknessPx, cap = StrokeCap.Round),
            )

            val textPath = android.graphics.Path().apply {
                addArc(RectF(rect.left, rect.top, rect.right, rect.bottom), startAngle, sweepAngle)
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textColor.toArgb()
                textSize = 7.5.sp.toPx()
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val fm = paint.fontMetrics
            val vOffset = -(fm.ascent + fm.descent) / 2f
            drawContext.canvas.nativeCanvas.drawTextOnPath(label, textPath, 0f, vOffset, paint)
        }

        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(width = 34.dp, height = 74.dp)
                .clickable(
                    indication = null,
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    onClick = onClick,
                )
                .semantics { contentDescription = label },
        )
    }
}

@Composable
fun TeamShapeIcon(
    team: Team,
    size: Dp = 12.dp,
    tint: Color = WatchFieldColors.teamBorderColor(team),
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        when (team) {
            Team.SOLO -> {
                drawCircle(color = tint, radius = w * 0.42f, center = Offset(w / 2f, h / 2f))
            }
            Team.TEAM1 -> {
                val path = Path().apply {
                    moveTo(w / 2f, h * 0.1f)
                    lineTo(w * 0.9f, h * 0.86f)
                    lineTo(w * 0.1f, h * 0.86f)
                    close()
                }
                drawPath(path = path, color = tint)
            }
            Team.TEAM2 -> {
                val path = Path().apply {
                    moveTo(w * 0.1f, h * 0.14f)
                    lineTo(w * 0.9f, h * 0.14f)
                    lineTo(w / 2f, h * 0.9f)
                    close()
                }
                drawPath(path = path, color = tint)
            }
            Team.TEAM3 -> {
                val path = Path().apply {
                    moveTo(w / 2f, h * 0.08f)
                    lineTo(w * 0.92f, h / 2f)
                    lineTo(w / 2f, h * 0.92f)
                    lineTo(w * 0.08f, h / 2f)
                    close()
                }
                drawPath(path = path, color = tint)
            }
            Team.TEAM4 -> {
                val pad = w * 0.15f
                drawRect(
                    color = tint,
                    topLeft = Offset(pad, pad),
                    size = androidx.compose.ui.geometry.Size(w - pad * 2f, h - pad * 2f),
                )
            }
        }
    }
}

@Composable
fun PadlockIcon(
    locked: Boolean,
    tint: Color,
    size: Dp = 12.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeW = (w * 0.14f).coerceAtLeast(1.4f)
        val shackleRadius = w * 0.22f
        val shackleTop = h * 0.12f
        val shackleCenterX = if (locked) w * 0.5f else w * 0.68f
        val arcRect = androidx.compose.ui.geometry.Rect(
            left = shackleCenterX - shackleRadius,
            top = shackleTop,
            right = shackleCenterX + shackleRadius,
            bottom = shackleTop + shackleRadius * 2f,
        )
        drawArc(
            color = tint,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = arcRect.topLeft,
            size = arcRect.size,
            style = Stroke(width = strokeW, cap = StrokeCap.Round),
        )
        // Left shackle leg
        drawLine(
            color = tint,
            start = Offset(arcRect.left, shackleTop + shackleRadius),
            end = Offset(arcRect.left, h * 0.48f),
            strokeWidth = strokeW,
            cap = StrokeCap.Round,
        )
        if (locked) {
            // Right shackle leg down into lock body
            drawLine(
                color = tint,
                start = Offset(arcRect.right, shackleTop + shackleRadius),
                end = Offset(arcRect.right, h * 0.48f),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
        }
        // Lock body
        val bodyLeft = w * 0.18f
        val bodyTop = h * 0.44f
        val bodyW = w * 0.64f
        val bodyH = h * 0.46f
        drawRoundRect(
            color = tint,
            topLeft = Offset(bodyLeft, bodyTop),
            size = androidx.compose.ui.geometry.Size(bodyW, bodyH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.14f, w * 0.14f),
        )
        // Keyhole dot
        drawCircle(
            color = Color.Black.copy(alpha = 0.25f),
            radius = w * 0.08f,
            center = Offset(w * 0.5f, bodyTop + bodyH * 0.45f),
        )
    }
}

@Composable
fun TargetReticleIcon(
    tint: Color = WatchFieldColors.RoyalRoseMid,
    size: Dp = 11.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val r = this.size.minDimension * 0.34f
        val strokeW = (this.size.minDimension * 0.13f).coerceAtLeast(1.3f)
        drawCircle(
            color = tint,
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = strokeW),
        )
        drawCircle(color = tint, radius = this.size.minDimension * 0.11f, center = Offset(cx, cy))
        val outer = this.size.minDimension * 0.48f
        val inner = r * 0.72f
        drawLine(tint, Offset(cx, cy - outer), Offset(cx, cy - inner), strokeWidth = strokeW, cap = StrokeCap.Round)
        drawLine(tint, Offset(cx, cy + inner), Offset(cx, cy + outer), strokeWidth = strokeW, cap = StrokeCap.Round)
        drawLine(tint, Offset(cx - outer, cy), Offset(cx - inner, cy), strokeWidth = strokeW, cap = StrokeCap.Round)
        drawLine(tint, Offset(cx + inner, cy), Offset(cx + outer, cy), strokeWidth = strokeW, cap = StrokeCap.Round)
    }
}

@Composable
fun AllyShieldIcon(
    tint: Color = WatchFieldColors.BrandBlue,
    size: Dp = 11.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.08f)
            lineTo(w * 0.88f, h * 0.24f)
            lineTo(w * 0.82f, h * 0.58f)
            lineTo(w * 0.5f, h * 0.92f)
            lineTo(w * 0.18f, h * 0.58f)
            lineTo(w * 0.12f, h * 0.24f)
            close()
        }
        drawPath(path = path, color = tint)
    }
}
