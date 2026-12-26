package com.watchfield.protocol

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BattleRulesTest {
    private val catalog = ItemCatalog.default

    private fun item(name: String): ItemDefinition =
        catalog.items.first { it.name == name }

    @Test
    fun `element combination and defense matching follow God Field rules`() {
        assertEquals(ItemElement.FIRE, BattleRules.combineElements(ItemElement.FIRE, ItemElement.FIRE))
        assertNull(BattleRules.combineElements(ItemElement.FIRE, ItemElement.WATER))
        assertEquals(ItemElement.FIRE, BattleRules.combineElements(ItemElement.LIGHT, ItemElement.FIRE))
        assertNull(BattleRules.combineElements(ItemElement.DARKNESS, ItemElement.LIGHT))

        val fireArmor = item("Flame Shield")
        val waterArmor = item("Ice Shield")
        val lightArmor = item("Shining High Heels")
        assertTrue(waterArmor.matchesCommandElement(ItemElement.FIRE))
        assertTrue(lightArmor.matchesCommandElement(ItemElement.FIRE))
        assertFalse(fireArmor.matchesCommandElement(ItemElement.FIRE))
        // Light attacks cannot be defended by any element
        assertFalse(waterArmor.matchesCommandElement(ItemElement.LIGHT))
        assertFalse(lightArmor.matchesCommandElement(ItemElement.LIGHT))
    }

    @Test
    fun `weapon plus-attack and miracle cutCost combos validate cleanly`() {
        val sword = item("Bronze Club")
        val plusBow = item("Blowgun")
        val aura = item("<Aura>")
        val cutCost = item("Spiritual Staff")
        val fireball = item("<Fireball>")
        val ice = item("<Ice>")

        val normalCtx = CommandSelectionContext(mode = CommandMode.NORMAL)
        assertTrue(BattleRules.canApplyCommand(emptyList(), sword, normalCtx))
        assertTrue(BattleRules.canApplyCommand(listOf(sword), plusBow, normalCtx))
        assertTrue(BattleRules.canApplyCommand(listOf(sword), aura, normalCtx))
        assertFalse(BattleRules.canApplyCommand(listOf(sword), ice, normalCtx))
        assertFalse(BattleRules.canApplyCommand(listOf(sword), item("Leather Cap"), normalCtx))

        assertEquals(
            (sword.attack + plusBow.attack) * 2,
            BattleRules.calculateAttackDamage(listOf(sword, plusBow, aura)),
        )

        // Miracle + cutCost waives MP cost
        assertTrue(BattleRules.canApplyCommand(listOf(fireball), cutCost, normalCtx))
        assertEquals(0, BattleRules.calculateMpCost(listOf(fireball, cutCost)))
        assertEquals(fireball.cost, BattleRules.calculateMpCost(listOf(fireball)))
    }

    @Test
    fun `defense rules enforce Flash curse, Rainbow Curtain, and response exclusivity`() {
        val fireWeapon = item("Torch")
        val iceShield = item("Ice Shield")
        val woodShield = item("Wood Shield")
        val curtain = item("Rainbow Curtain")
        val mirror = item("Super Mirror")

        val incoming = IncomingAttackContext(items = listOf(fireWeapon), hasAttackValue = true)
        val defCtx = CommandSelectionContext(mode = CommandMode.DEFENSE, incomingAttack = incoming)

        assertTrue(BattleRules.canApplyCommand(emptyList(), iceShield, defCtx))
        assertFalse(BattleRules.canApplyCommand(emptyList(), woodShield, defCtx))
        assertTrue(BattleRules.canApplyCommand(emptyList(), curtain, defCtx))
        assertTrue(BattleRules.canApplyCommand(listOf(curtain), woodShield, defCtx))

        // Super Mirror cannot stack with normal armor
        assertTrue(BattleRules.canApplyCommand(emptyList(), mirror, defCtx))
        assertFalse(BattleRules.canApplyCommand(listOf(mirror), iceShield, defCtx))

        // Flash curse limits defense to 1 card
        val flashCtx = defCtx.copy(hasFlashCurse = true)
        assertFalse(BattleRules.canApplyCommand(listOf(iceShield), iceShield, flashCtx))
    }

    @Test
    fun `sell, discard, and pray validation rules match Dogfield`() {
        val sell = item("Sell")
        val discard = item("Discard")
        val club = item("Bronze Club")
        val cap = item("Leather Cap")
        val sunAmulet = item("Sun Amulet")
        val normalCtx = CommandSelectionContext(mode = CommandMode.NORMAL)

        assertTrue(BattleRules.canApplyCommand(listOf(sell), club, normalCtx))
        assertFalse(BattleRules.canApplyCommand(listOf(sell), discard, normalCtx))
        assertFalse(BattleRules.canApplyCommand(listOf(discard), club, normalCtx))
        assertFalse(BattleRules.canApplyCommand(listOf(discard), sunAmulet, normalCtx))
        assertTrue(BattleRules.canApplyCommand(listOf(discard), cap, normalCtx))

        assertEquals("sell", BattleRules.validateItemAction(listOf(sell), availableMp = 10, mode = CommandMode.NORMAL, hasWeaponsInHand = false))
        assertNull(BattleRules.validateItemAction(listOf(sell, club), availableMp = 10, mode = CommandMode.NORMAL, hasWeaponsInHand = false))
        assertEquals("pray", BattleRules.validateItemAction(emptyList(), availableMp = 10, mode = CommandMode.NORMAL, hasWeaponsInHand = true))
        assertNull(BattleRules.validateItemAction(emptyList(), availableMp = 10, mode = CommandMode.NORMAL, hasWeaponsInHand = false))
    }

    @Test
    fun `exchange stat transfer conserves total points within 0 to 99`() {
        val t1 = BattleRules.transferStat(hp = 40, target = 10, amount = 15)
        assertEquals(StatTransfer(hp = 25, target = 25), t1)
        assertEquals(50, t1.hp + t1.target)

        val t2 = BattleRules.transferStat(hp = 5, target = 95, amount = 10)
        assertEquals(StatTransfer(hp = 1, target = 99), t2)
        assertFalse(BattleRules.isStatTransferEnabled(hp = 1, target = 99, amount = 1))
        assertTrue(BattleRules.isStatTransferEnabled(hp = 1, target = 99, amount = -1))
    }

    @Test
    fun `turnPhaseFor assigns MY_BUY_OFFER to buyer playerId and WAITING to seller targetPlayerId`() {
        val game = GameState(
            players = listOf(PlayerStatus(id = 1), PlayerStatus(id = 2)),
            attackTurnPlayerId = 1,
            attack = AttackCommand(
                playerId = 1,
                targetPlayerId = 2,
                buyingItemModelId = 10,
            ),
        )
        assertEquals(TurnPhase.MY_BUY_OFFER, BattleRules.turnPhaseFor(game, myPlayerId = 1))
        assertEquals(TurnPhase.WAITING_FOR_OPPONENT, BattleRules.turnPhaseFor(game, myPlayerId = 2))
    }
}
