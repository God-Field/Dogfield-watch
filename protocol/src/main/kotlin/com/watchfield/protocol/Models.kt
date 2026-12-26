package com.watchfield.protocol

object GameConstants {
    const val BASE_RATING = 1500
    const val MAX_STAT = 99
    const val STARTING_HP = 40
    const val STARTING_MP = 10
    const val STARTING_CP = 20
    const val INITIAL_ITEM_COUNT = 9
    const val MAX_ITEM_SLOTS = 18
}

data class ItemDefinition(
    val id: Int,
    val name: String,
    val imageName: String,
    val category: Category,
    val element: ItemElement? = null,
    val attack: Int = 0,
    val isPlusAttack: Boolean = false,
    val hitRate: Int = 0,
    val defense: Int = 0,
    val ability: String = "",
    val abilityValue: Int = 0,
    val curse: Curse? = null,
    val guardian: Guardian? = null,
    val price: Int = 0,
    val cost: Int = 0,
    val giftRate: Int = 0,
    val appearanceRate: Int = 0,
    val guardianAttackRate: Int = 0,
) {
    val assetPath: String
        get() = "images/items/${category.wireKey}/$imageName.webp"

    fun isItemTargetingCommand(): Boolean = when (category) {
        Category.TRADE, Category.WEAPONS -> true
        Category.SUNDRIES -> !isPlusAttack && ability !in NON_TARGETING_SUNDRY_ABILITIES
        Category.MIRACLES -> !(isPlusAttack && attack == 0) && ability !in RESPONSE_ABILITIES
        else -> false
    }

    fun isDirectTargetCommand(forGuardian: Boolean = false): Boolean {
        if (hitRate > 0) return false
        if (attack > 0 || (!forGuardian && category == Category.WEAPONS)) return true
        return ability in DIRECT_TARGET_ABILITIES
    }

    fun getWeaponResponseAction(itemCategory: Category, filter: ItemElement?): String? {
        if (ability == "reflectAnything") return "reflect"
        if (itemCategory == Category.WEAPONS && filter == null) {
            return WEAPON_RESPONSES[ability]
        }
        if (itemCategory == Category.MIRACLES) {
            return MIRACLE_RESPONSES[ability]
        }
        return null
    }

    fun matchesCommandElement(targetElement: ItemElement?): Boolean = when (targetElement) {
        ItemElement.FIRE -> element == ItemElement.WATER || element == ItemElement.LIGHT
        ItemElement.WATER -> element == ItemElement.FIRE || element == ItemElement.LIGHT
        ItemElement.WOOD -> element == ItemElement.STONE || element == ItemElement.LIGHT
        ItemElement.STONE -> element == ItemElement.WOOD || element == ItemElement.LIGHT
        ItemElement.LIGHT -> false
        null, ItemElement.DARKNESS -> true
    }

    companion object {
        private val NON_TARGETING_SUNDRY_ABILITIES = setOf("cutCost", "revive", "attractDanger")
        private val RESPONSE_ABILITIES = setOf(
            "bounceWeapon", "reflectWeapon", "blockWeapon",
            "reflectAnything",
            "bounceMiracle", "reflectMiracle", "blockMiracle",
        )
        private val DIRECT_TARGET_ABILITIES = setOf(
            "sell", "buy", "boostCPToEnemy", "takeCP",
            "addCurse", "removeItems", "removeUsedMiracles",
        )
        private val WEAPON_RESPONSES = mapOf(
            "bounceWeapon" to "bounce",
            "reflectWeapon" to "reflect",
            "blockWeapon" to "block",
        )
        private val MIRACLE_RESPONSES = mapOf(
            "bounceMiracle" to "bounce",
            "reflectMiracle" to "reflect",
            "blockMiracle" to "block",
        )
    }
}

data class ItemSlot(
    val id: Int,
    val modelId: Int,
    val fakeModelId: Int = 0,
    val used: Boolean = false,
) {
    fun effectiveModelId(): Int = if (fakeModelId > 0) fakeModelId else modelId
}

data class AttackCommand(
    val playerId: Int,
    val guardian: Guardian? = null,
    val itemModelIds: List<Int> = emptyList(),
    val attack: Int = 0,
    val hitRate: Int = 0,
    val mp: Int = 0,
    val cp: Int = 0,
    val targetPlayerId: Int = 0,
    val reversed: Boolean = false,
    val buyingItemModelId: Int = 0,
)

data class BattleEvent(
    val action: String,
    val playerId: Int = 0,
    val attack: AttackCommand? = null,
    val damage: Int = 0,
    val hp: Int = 0,
    val mp: Int = 0,
    val cp: Int = 0,
    val curse: Curse? = null,
    val curses: List<Curse> = emptyList(),
    val guardian: Guardian? = null,
    val guardians: List<Guardian> = emptyList(),
    val itemModelId: Int = 0,
    val item: ItemSlot? = null,
    val items: List<ItemSlot> = emptyList(),
    val overflowItem: ItemSlot? = null,
    val index: Int = 0,
    val bought: Boolean = false,
    val natural: Boolean = false,
)

data class PlayerStatus(
    val id: Int,
    val userId: String? = null,
    val name: String = "",
    val alias: String? = null,
    val team: Team = Team.SOLO,
    val isBot: Boolean = false,
    val hp: Int = 0,
    val mp: Int = 0,
    val cp: Int = 0,
    val curses: Set<Curse> = emptySet(),
    val guardian: Guardian? = null,
    val confusionCount: Int = 0,
    val dead: Boolean = false,
    val items: List<ItemSlot> = emptyList(),
    val rating: Int = 0,
    val ratingGain: Int = 0,
) {
    fun isAllyOf(other: PlayerStatus?): Boolean =
        other != null && team != Team.SOLO && team == other.team
}

data class GameState(
    val players: List<PlayerStatus> = emptyList(),
    val gf: Int = 0,
    val tiebreakGF: Int? = null,
    val attackTurnPlayerId: Int = 0,
    val attack: AttackCommand? = null,
    val isOver: Boolean = false,
    val events: List<BattleEvent> = emptyList(),
    val updateCount: Int = 0,
)

data class RoomUser(
    val userId: String,
    val displayName: String,
)

data class RoomPlayer(
    val userId: String,
    val team: Team = Team.SOLO,
)

data class RoomState(
    val users: List<RoomUser> = emptyList(),
    val isLocked: Boolean = false,
    val entries: List<RoomPlayer> = emptyList(),
    val tiebreakGF: Int? = null,
    val game: GameState? = null,
    val teamsShuffled: Boolean? = null,
)

data class UserCounts(
    val training: Int = 0,
    val privateCount: Int = 0,
    val duel: Int = 0,
)

data class DuelRecord(
    val rating: Int = 0,
    val gameCount: Int = 0,
)

data class CommandPayload(
    val itemIds: List<Int>? = null,
    val mp: Int? = null,
    val cp: Int? = null,
    val targetPlayerId: Int? = null,
    val bought: Boolean? = null,
)
