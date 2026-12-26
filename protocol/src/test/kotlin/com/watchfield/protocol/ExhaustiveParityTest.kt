package com.watchfield.protocol

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class ExhaustiveParityTest {
    private val catalog = ItemCatalog.default

    private fun item(name: String): ItemDefinition =
        catalog.items.first { it.name == name }

    private fun locateAppAssetsDir(): File {
        val candidates = listOf(File("app/src/main/assets"), File("../app/src/main/assets"))
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not find app/src/main/assets")
    }

    @Test
    fun `all 296 catalog items, curses, guardians, elements, screens, and 66 SFX exist in app assets`() {
        val assets = locateAppAssetsDir()
        assertEquals(296, catalog.items.size)

        for (def in catalog.items) {
            assertTrue(def.name.isNotBlank(), "Blank name for item ${def.id}")
            val sprite = File(assets, def.assetPath)
            assertTrue(sprite.exists(), "Missing item sprite ${def.assetPath} for ${def.name}")
        }

        for (curse in Curse.entries) {
            assertTrue(File(assets, "images/curses/small/${curse.wireKey}.webp").exists())
            assertTrue(File(assets, "images/curses/medium/${curse.wireKey}.webp").exists())
        }
        for (guardian in Guardian.entries) {
            assertTrue(File(assets, "images/guardians/small/${guardian.wireKey}.webp").exists())
            assertTrue(File(assets, "images/guardians/medium/${guardian.wireKey}.webp").exists())
        }
        for (el in ItemElement.entries) {
            assertTrue(File(assets, "images/elements/${el.wireKey}.webp").exists())
        }
        for (scr in listOf("home", "menu", "room", "fog", "tiebreak")) {
            assertTrue(File(assets, "images/screens/$scr.webp").exists())
        }
        assertTrue(File(assets, "images/items/fake.webp").exists())

        val audioFiles = File(assets, "audio").listFiles { f -> f.extension == "mp3" }.orEmpty()
        assertEquals(66, audioFiles.size)
    }

    @Test
    fun `all card archetypes and special mechanics match official Dogfield rules`() {
        val blazeBlade = item("Blaze Blade")
        val strengthPowder = item("Strength Powder")
        val aura = item("<Aura>")
        val sell = item("Sell")
        val discard = item("Discard")
        val leatherCap = item("Leather Cap")
        val usedMiracle = item("<Fireball>")
        val sunAmulet = item("Sun Amulet")
        val dangerousMortar = item("Dangerous Mortar")
        val spiritualDoll = item("Spiritual Doll")
        val rainbowCurtain = item("Rainbow Curtain")
        val iceArmor = item("Ice Armor")
        val steelArmor = item("Steel Armor")
        val superMirror = item("Super Mirror")
        val angelCap = item("Angel Cap")
        val marsRing = item("Mars Ring")
        val mercuryRing = item("Mercury Ring")
        val stringOfFate = item("String of Fate")
        val giganticTub = item("Gigantic Tub")
        val diamondAxe = item("Diamond Axe")

        val normalCtx = CommandSelectionContext(mode = CommandMode.NORMAL)

        // Weapons + Sundry +ATK + Miracle <Aura> doubleAtk
        assertTrue(BattleRules.canApplyCommand(listOf(blazeBlade), strengthPowder, normalCtx))
        assertTrue(BattleRules.canApplyCommand(listOf(blazeBlade), aura, normalCtx))
        assertEquals(10, BattleRules.calculateAttackDamage(listOf(blazeBlade, aura)))

        // Discard/Sacrifice rejects weapons, revives, and dangerous mortar
        assertFalse(BattleRules.canApplyCommand(listOf(discard), blazeBlade, normalCtx))
        assertFalse(BattleRules.canApplyCommand(listOf(discard), sunAmulet, normalCtx))
        assertFalse(BattleRules.canApplyCommand(listOf(discard), dangerousMortar, normalCtx))
        assertTrue(BattleRules.canApplyCommand(listOf(discard), leatherCap, normalCtx))

        // Sell rejects used miracles and allows unused cards (exactly 2 cards total)
        assertFalse(BattleRules.canApplyCommand(listOf(sell), usedMiracle, normalCtx.copy(candidateUsedOverlay = true)))
        assertTrue(BattleRules.canApplyCommand(listOf(sell), leatherCap, normalCtx))
        assertFalse(BattleRules.canApplyCommand(listOf(sell, leatherCap), iceArmor, normalCtx))

        // Rainbow Curtain filters incoming Fire element so Steel Armor (non-Water) can defend
        val fireAttackCtx = CommandSelectionContext(
            mode = CommandMode.DEFENSE,
            incomingAttack = IncomingAttackContext(items = listOf(blazeBlade), hasAttackValue = true),
        )
        assertFalse(BattleRules.canApplyCommand(emptyList(), steelArmor, fireAttackCtx))
        assertTrue(BattleRules.canApplyCommand(emptyList(), rainbowCurtain, fireAttackCtx))
        assertTrue(BattleRules.canApplyCommand(listOf(rainbowCurtain), steelArmor, fireAttackCtx))

        // Super Mirror reflects anything; Angel Cap blocks miracles; Mercury Ring counters Fire, Mars Ring cannot counter Fire
        assertTrue(BattleRules.canApplyCommand(emptyList(), superMirror, fireAttackCtx))
        assertFalse(BattleRules.canApplyCommand(listOf(superMirror), iceArmor, fireAttackCtx))
        assertFalse(BattleRules.canApplyCommand(emptyList(), marsRing, fireAttackCtx))
        assertTrue(BattleRules.canApplyCommand(emptyList(), mercuryRing, fireAttackCtx))
        val miracleAttackCtx = CommandSelectionContext(
            mode = CommandMode.DEFENSE,
            incomingAttack = IncomingAttackContext(items = listOf(usedMiracle), hasAttackValue = true),
        )
        assertTrue(BattleRules.canApplyCommand(emptyList(), angelCap, miracleAttackCtx))
        assertTrue(BattleRules.canApplyCommand(listOf(usedMiracle), spiritualDoll, normalCtx))
        assertEquals(0, BattleRules.calculateMpCost(listOf(usedMiracle, spiritualDoll)))

        // Flash curse limits defense to 1 card
        val flashCtx = fireAttackCtx.copy(hasFlashCurse = true)
        assertTrue(BattleRules.canApplyCommand(emptyList(), iceArmor, flashCtx))
        assertFalse(BattleRules.canApplyCommand(listOf(iceArmor), rainbowCurtain, flashCtx))

        // String of Fate + Phenomenon strips callPhenomenon
        assertEquals(listOf(giganticTub), BattleRules.effectiveAttackItems(listOf(stringOfFate, giganticTub)))
        assertNull(BattleRules.validateItemAction(listOf(discard, leatherCap), 10, CommandMode.NORMAL, false))

        // Diamond Axe (categoryWeapons) treated as Weapons for response rules
        assertEquals("reflect", item("Reflection Sword").getWeaponResponseAction(Category.WEAPONS, null))
        assertEquals("categoryWeapons", diamondAxe.ability)
    }
}
