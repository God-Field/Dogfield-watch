package com.watchfield.wear.ui

import androidx.compose.ui.graphics.Color
import com.watchfield.protocol.Category
import com.watchfield.protocol.Curse
import com.watchfield.protocol.Guardian
import com.watchfield.protocol.ItemDefinition
import com.watchfield.protocol.ItemElement
import com.watchfield.protocol.Team

data class CategoryStyle(
    val border: Color,
    val bgTop: Color,
    val bgBottom: Color,
    val mat: Color,
    val badgeBg: Color,
    val badgeText: Color,
)

object WatchFieldColors {
    // Base daylight Aqua Swirl + authentic Dogfield palette (src/ui/palette.ts)
    val Abyss = Color(0xFF000000)
    val AquaBg = Color(0xFFDFF7EC)
    val BrandJade = Color(0xFF008F6F)
    val BrandBlue = Color(0xFF006F8F)
    val BrandJadeDeep = Color(0xFF0D4A3A)
    val BrandJadeDark = Color(0xFF0A2B23)
    val Mint = Color(0xFF55BB99)
    val MintBorder = Color(0xFF3C987A)
    val MintBright = Color(0xFF8BE5BE)
    val MintPale = Color(0xFFDDFFCC)
    val MintLight = Color(0xFFEEFFEE)

    // Royal Duel Rose palette
    val RoyalRose = Color(0xFFDD6699)
    val RoyalRoseMid = Color(0xFFB3386F)
    val RoyalRoseDeep = Color(0xFF7D2549)
    val Rose = Color(0xFFEE99BB)
    val HotPink = Color(0xFFFF6699)
    val RoseWhisper = Color(0xFFFFEEEE)
    val RoseLight = Color(0xFFFFCCCC)

    // Exchange / Trade palette
    val Olive = Color(0xFF889955)
    val OliveGold = Color(0xFFCCBB44)
    val OliveDark = Color(0xFF5C4D14)
    val Gold = Color(0xFFEEBB00)
    val GoldText = Color(0xFF887000)
    val YellowPale = Color(0xFFFFFFAA)
    val Khaki = Color(0xFFDDDD88)
    val Cream = Color(0xFFFFFFEE)
    val AmberPale = Color(0xFFFFEEAA)
    val CreamYellow = Color(0xFFFFEEBB)

    // Action panels (exact Dogfield action-panels.ts)
    val PrayTeal = Color(0xFF008888)
    val PrayTealDeep = Color(0xFF005C5C)
    val CyanPale = Color(0xFFDDEEEE)
    val ForgiveBrick = Color(0xFFAA4444)
    val ForgiveBrickDeep = Color(0xFF772828)
    val RosePale = Color(0xFFEEDDDD)

    // Response badges
    val BounceGold = Color(0xFFEEBB00)
    val ReflectMagenta = Color(0xFFFF3399)
    val MagentaPale = Color(0xFFFFEEFF)
    val BlockGreen = Color(0xFF00AA00)

    // Cost / Stat colors
    val Periwinkle = Color(0xFF6666EE)
    val MpText = Color(0xFF3D3DCC)
    val Lavender = Color(0xFFEEEEFF)
    val FireRed = Color(0xFFDD3333)
    val WaterBlue = Color(0xFF4455EE)
    val LightAmber = Color(0xFFD47200)
    val WoodGreen = Color(0xFF008800)
    val StoneSteel = Color(0xFF557799)
    val DarkPurple = Color(0xFF9944BB)

    // Focus & Text
    val FocusGold = Color(0xFFEEBB00)
    val FocusIvory = Color(0xFFFFFFF0)
    val NeutralPill = Color(0xFFEEEEEE)
    val GrayBorder = Color(0xFFAAAAAA)
    val SlateLabel = Color(0xFF668888)
    val TextPrimary = Color(0xFF152B25)
    val TextGray = Color(0xFF4F4F4F)
    val Ink = Color(0xFF152B25)
    val EnemyName = Color(0xFF7D2549)
    val PlayerName = Color(0xFF0D4A3A)

    // Apocalypse crimson
    val ApocalypseRed = Color(0xFFD94A60)
    val ApocalypseDeep = Color(0xFF4D1320)

    fun elementColor(element: ItemElement?): Color = when (element) {
        ItemElement.FIRE -> FireRed
        ItemElement.WATER -> WaterBlue
        ItemElement.WOOD -> WoodGreen
        ItemElement.STONE -> StoneSteel
        ItemElement.LIGHT -> LightAmber
        ItemElement.DARKNESS -> DarkPurple
        null -> TextGray
    }

    fun guardianColor(guardian: Guardian): Color = when (guardian) {
        Guardian.MARS -> Color(0xFFFF6666)
        Guardian.MERCURY -> Color(0xFF6666FF)
        Guardian.JUPITER -> Color(0xFFFF9900)
        Guardian.SATURN -> Color(0xFF6688AA)
        Guardian.URANUS -> Color(0xFFC5C500)
        Guardian.PLUTO -> Color(0xFFAA55CC)
        Guardian.NEPTUNE -> Color(0xFF00AAEE)
        Guardian.VENUS -> WoodGreen
        Guardian.EARTH -> Color(0xFFEEAAAA)
        Guardian.MOON -> Color(0xFFBBBB77)
    }

    fun itemCommandColor(def: ItemDefinition?): Color =
        def?.guardian?.let(::guardianColor) ?: elementColor(def?.element)

    fun teamBgColor(team: Team): Color = when (team) {
        Team.SOLO -> Color(0xFFEEEEEE)
        Team.TEAM1 -> Color(0xFFCCFFCC)
        Team.TEAM2 -> Color(0xFFFFCCCC)
        Team.TEAM3 -> Color(0xFFFFFFCC)
        Team.TEAM4 -> Color(0xFFCCCCFF)
    }

    fun teamBorderColor(team: Team): Color = when (team) {
        Team.SOLO -> Color(0xFFAAAAAA)
        Team.TEAM1 -> Color(0xFF88BB88)
        Team.TEAM2 -> Color(0xFFBB8888)
        Team.TEAM3 -> Color(0xFFAAAA88)
        Team.TEAM4 -> Color(0xFF8888BB)
    }

    fun curseColor(curse: Curse): Color = when (curse) {
        Curse.COLD -> Color(0xFF6688AA)
        Curse.FEVER -> Color(0xFFFF6666)
        Curse.HELL -> Color(0xFFDD4444)
        Curse.HEAVEN -> Color(0xFFE5D840)
        Curse.FOG -> Color(0xFF7777FF)
        Curse.FLASH -> Color(0xFFC5C500)
        Curse.DREAM -> Color(0xFFFF9900)
        Curse.DARKCLOUD -> Color(0xFFAA55CC)
    }

    fun categoryStyle(category: Category?): CategoryStyle = when (category) {
        Category.WEAPONS -> CategoryStyle(
            border = Mint,
            bgTop = MintPale,
            bgBottom = MintLight,
            mat = Color.White,
            badgeBg = MintPale,
            badgeText = FireRed,
        )
        Category.ARMOR -> CategoryStyle(
            border = Mint,
            bgTop = MintPale,
            bgBottom = MintLight,
            mat = Color.White,
            badgeBg = MintPale,
            badgeText = WaterBlue,
        )
        Category.MIRACLES -> CategoryStyle(
            border = Periwinkle,
            bgTop = Lavender,
            bgBottom = MintPale,
            mat = Color.White,
            badgeBg = MintPale,
            badgeText = DarkPurple,
        )
        Category.SUNDRIES -> CategoryStyle(
            border = Mint,
            bgTop = MintPale,
            bgBottom = MintLight,
            mat = Color.White,
            badgeBg = MintPale,
            badgeText = BrandJadeDeep,
        )
        Category.TRADE -> CategoryStyle(
            border = OliveGold,
            bgTop = Cream,
            bgBottom = YellowPale,
            mat = Color.White,
            badgeBg = Cream,
            badgeText = GoldText,
        )
        Category.DEVILS, Category.GUARDIANS, Category.PHENOMENA, null -> CategoryStyle(
            border = RoyalRose,
            bgTop = RoseWhisper,
            bgBottom = RoseLight,
            mat = Color.White,
            badgeBg = RoseWhisper,
            badgeText = RoyalRoseDeep,
        )
    }
}
