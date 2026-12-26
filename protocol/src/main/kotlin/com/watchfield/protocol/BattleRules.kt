package com.watchfield.protocol

import kotlin.math.max
import kotlin.math.min

enum class CommandMode { NORMAL, DEFENSE }

enum class TurnPhase {
    WAITING_FOR_OPPONENT,
    MY_ATTACK_TURN,
    MY_DEFENSE_TURN,
    MY_BUY_OFFER,
    GAME_OVER,
}

data class IncomingAttackContext(
    val items: List<ItemDefinition>,
    val hasAttackValue: Boolean,
)

data class CommandSelectionContext(
    val mode: CommandMode,
    val hasFlashCurse: Boolean = false,
    val incomingAttack: IncomingAttackContext? = null,
    val candidateUsedOverlay: Boolean = false,
)

data class StatTransfer(val hp: Int, val target: Int)

object BattleRules {
    val removalActions = setOf("discard", "sacrifice", "sell")
    private val nonTargetActions = setOf("revive", "attractDanger")
    private const val FILTER_COMMAND = "filterAtkElement"

    fun combineElements(left: ItemElement?, right: ItemElement?): ItemElement? {
        if (left == right) return left
        if (left == null || right == null || left == ItemElement.DARKNESS || right == ItemElement.DARKNESS) {
            return null
        }
        if (left == ItemElement.LIGHT) return right
        if (right == ItemElement.LIGHT) return left
        return null
    }

    fun getSharedElement(items: List<ItemDefinition>): ItemElement? {
        if (items.isEmpty()) return null
        var element = items.first().element
        for (item in items.drop(1)) {
            element = combineElements(element, item.element)
        }
        return element
    }

    fun effectiveAttackItems(items: List<ItemDefinition>): List<ItemDefinition> =
        if (items.size > 1 && items.first().ability == "callPhenomenon") items.drop(1) else items

    fun getAttackElement(items: List<ItemDefinition>): ItemElement? {
        val eff = effectiveAttackItems(items)
        if (eff.isEmpty()) return null
        var element = eff.first().element
        for (item in eff.drop(1)) {
            when (item.ability) {
                FILTER_COMMAND -> element = null
                "setElement" -> element = item.element
                "cutCost" -> Unit
                else -> element = combineElements(element, item.element)
            }
        }
        return element
    }

    fun calculateMpCost(items: List<ItemDefinition>): Int {
        if (items.isEmpty() || items[0].ability in setOf("discard", "sacrifice", "sell", "addItem")) {
            return 0
        }
        var cost = 0
        for (i in items.indices) {
            val item = items[i]
            val next = items.getOrNull(i + 1)
            if (item.category == Category.MIRACLES && next?.ability != "cutCost") {
                cost += item.cost
            }
        }
        return cost
    }

    fun calculateAttackDamage(items: List<ItemDefinition>, overrideAttack: Int = 0): Int {
        val eff = effectiveAttackItems(items)
        if (eff.isEmpty()) return 0
        var attack = if (overrideAttack > 0) overrideAttack else eff[0].attack
        for (item in eff.drop(1)) {
            when (item.ability) {
                "doubleAtk" -> attack *= 2
                "cutCost" -> Unit
                else -> attack += item.attack
            }
        }
        return attack
    }

    fun calculateDefenseTotal(items: List<ItemDefinition>): Int =
        items.sumOf { it.defense }

    fun hasAttackValue(items: List<ItemDefinition>, attackOverride: Int = 0): Boolean {
        val eff = effectiveAttackItems(items)
        if (eff.isEmpty()) return false
        val first = eff[0]
        return attackOverride > 0 || first.attack > 0 || first.category == Category.WEAPONS
    }

    fun canApplyCommand(
        selected: List<ItemDefinition>,
        candidate: ItemDefinition,
        context: CommandSelectionContext,
    ): Boolean {
        if (context.mode == CommandMode.DEFENSE) {
            if (context.hasFlashCurse && selected.isNotEmpty()) return false
            if (selected.isNotEmpty() && selected.last().category == Category.MIRACLES && candidate.ability == "cutCost") {
                return true
            }
            val incoming = context.incomingAttack
                ?: error("Missing incoming attack context")
            val attacks = effectiveAttackItems(incoming.items)
            if (attacks.isEmpty()) return false
            val firstAttack = attacks.first()
            val category = if (firstAttack.ability == "categoryWeapons") Category.WEAPONS else firstAttack.category
            val element = if (selected.isNotEmpty() && selected.first().ability == FILTER_COMMAND) {
                null
            } else {
                getAttackElement(attacks)
            }
            val candidateResponse = candidate.getWeaponResponseAction(category, element)
            if (candidateResponse != null) {
                return selected.isEmpty() || selected.last().ability == FILTER_COMMAND
            }
            val selectedHasResponse = selected.any {
                it.getWeaponResponseAction(category, element) != null
            }
            if (selectedHasResponse) return false
            if (!incoming.hasAttackValue || !(candidate.defense > 0 || candidate.category == Category.ARMOR)) {
                return false
            }
            if (candidate.ability == FILTER_COMMAND) {
                return selected.isEmpty() || selected.last().ability == FILTER_COMMAND
            }
            return candidate.matchesCommandElement(element)
        }

        // NORMAL mode
        if (selected.isEmpty()) return candidate.isItemTargetingCommand()
        val initial = selected.first()
        when (initial.ability) {
            "discard", "sacrifice" ->
                return candidate.category != Category.WEAPONS && candidate.ability !in nonTargetActions
            "sell" ->
                return selected.size == 1 &&
                    !context.candidateUsedOverlay &&
                    candidate.ability != "discard" &&
                    candidate.ability != "sacrifice"
        }
        if (selected.last().category == Category.MIRACLES && candidate.ability == "cutCost") {
            return true
        }
        return candidate.isPlusAttack && initial.category == Category.WEAPONS && initial.hitRate == 0
    }

    fun validateItemAction(
        models: List<ItemDefinition>,
        availableMp: Int,
        mode: CommandMode,
        hasWeaponsInHand: Boolean,
    ): String? {
        if (availableMp < calculateMpCost(models)) return "miracles"
        if (mode == CommandMode.NORMAL) {
            if (models.isEmpty()) {
                if (hasWeaponsInHand) return "pray"
            } else {
                val action = models[0].ability
                if ((action == "discard" || action == "sacrifice") && models.size < 2) return action
                if (action == "sell" && models.size != 2) return "sell"
            }
        }
        return null
    }

    fun transferStat(hp: Int, target: Int, amount: Int): StatTransfer {
        var curHp = hp
        var curTarget = target
        if (amount > 0) {
            repeat(amount) {
                if (curHp <= 0 || curTarget >= GameConstants.MAX_STAT) return@repeat
                curHp--
                curTarget++
            }
        } else if (amount < 0) {
            repeat(-amount) {
                if (curTarget <= 0 || curHp >= GameConstants.MAX_STAT) return@repeat
                curTarget--
                curHp++
            }
        }
        return StatTransfer(
            hp = min(GameConstants.MAX_STAT, max(0, curHp)),
            target = min(GameConstants.MAX_STAT, max(0, curTarget)),
        )
    }

    fun isStatTransferEnabled(hp: Int, target: Int, amount: Int): Boolean {
        if (amount > 0 && (hp <= 0 || target >= GameConstants.MAX_STAT)) return false
        if (amount < 0 && (target <= 0 || hp >= GameConstants.MAX_STAT)) return false
        return amount != 0
    }

    fun turnPhaseFor(game: GameState, myPlayerId: Int): TurnPhase {
        if (game.isOver) return TurnPhase.GAME_OVER
        val incoming = game.attack
        if (incoming != null) {
            if (incoming.buyingItemModelId > 0) {
                return if (incoming.playerId == myPlayerId) {
                    TurnPhase.MY_BUY_OFFER
                } else {
                    TurnPhase.WAITING_FOR_OPPONENT
                }
            }
            return if (incoming.targetPlayerId == myPlayerId) {
                TurnPhase.MY_DEFENSE_TURN
            } else {
                TurnPhase.WAITING_FOR_OPPONENT
            }
        }
        return if (game.attackTurnPlayerId == myPlayerId) {
            TurnPhase.MY_ATTACK_TURN
        } else {
            TurnPhase.WAITING_FOR_OPPONENT
        }
    }
}
