package com.watchfield.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

object WireCodec {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun encodeCommand(command: CommandPayload): JsonObject = buildJsonObject {
        command.itemIds?.takeIf { it.isNotEmpty() }?.let { ids ->
            put("itemIds", buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } })
        }
        command.mp?.let { put("mp", it) }
        command.cp?.let { put("cp", it) }
        command.targetPlayerId?.let { put("targetPlayerId", it) }
        command.bought?.let { put("bought", it) }
    }

    fun decodeUserCounts(obj: JsonObject): UserCounts = UserCounts(
        training = obj.int("training"),
        privateCount = obj.int("private"),
        duel = obj.int("duel"),
    )

    fun decodeDuelRecord(obj: JsonObject): DuelRecord = DuelRecord(
        rating = obj.int("rating"),
        gameCount = obj.int("gameCount"),
    )

    fun decodeRoomState(obj: JsonObject): RoomState {
        val users = obj.array("users").mapNotNull { elem ->
            val u = elem as? JsonObject ?: return@mapNotNull null
            RoomUser(
                userId = u.str("id"),
                displayName = u.str("name"),
            )
        }
        val entries = obj.array("entries").mapNotNull { elem ->
            val e = elem as? JsonObject ?: return@mapNotNull null
            RoomPlayer(
                userId = e.str("userId"),
                team = Team.fromWire(e.int("team")),
            )
        }
        val gameObj = obj["game"] as? JsonObject
        val teamsShuffled = obj["teamsShuffled"]?.jsonPrimitive?.booleanOrNull
        return RoomState(
            users = users,
            isLocked = obj.bool("isLocked"),
            entries = entries,
            tiebreakGF = obj.intOrNull("tiebreakGF"),
            game = gameObj?.let { decodeGameState(it) },
            teamsShuffled = teamsShuffled,
        )
    }

    fun decodeGameState(obj: JsonObject): GameState {
        val players = obj.array("players").mapNotNull { elem ->
            (elem as? JsonObject)?.let { decodePlayerStatus(it) }
        }
        val attacks = obj.array("attacks")
        val activeAttack = (attacks.firstOrNull() as? JsonObject)?.let { decodeAttackCommand(it) }
        val events = obj.array("events").mapNotNull { elem ->
            (elem as? JsonObject)?.let { decodeBattleEvent(it) }
        }
        return GameState(
            players = players,
            gf = obj.int("gf"),
            tiebreakGF = obj.intOrNull("tiebreakGF"),
            attackTurnPlayerId = obj.int("attackTurnPlayerId"),
            attack = activeAttack,
            isOver = obj.bool("isOver"),
            events = events,
            updateCount = obj.int("updateCount"),
        )
    }

    fun decodePlayerStatus(obj: JsonObject): PlayerStatus {
        val isBot = if (obj.containsKey("isBot")) obj.bool("isBot") else obj.bool("isAI")
        val curses = obj.array("curses")
            .mapNotNull { Curse.fromWire(it.jsonPrimitive.contentOrNull()) }
            .toSet()
        val items = obj.array("items")
            .mapNotNull { elem -> (elem as? JsonObject)?.let { decodeItemSlot(it) } }
            .filter { it.modelId > 0 }
        return PlayerStatus(
            id = obj.int("id"),
            userId = obj.strOrNull("userId"),
            name = obj.str("name"),
            alias = obj.strOrNull("alias"),
            team = Team.fromWire(obj.int("team")),
            isBot = isBot,
            hp = obj.int("hp"),
            mp = obj.int("mp"),
            cp = obj.int("cp"),
            curses = curses,
            guardian = Guardian.fromWire(obj.strOrNull("guardian")),
            confusionCount = obj.int("confusionCount"),
            dead = obj.bool("dead"),
            items = items,
            rating = obj.int("rating"),
            ratingGain = obj.int("ratingGain"),
        )
    }

    fun decodeItemSlot(obj: JsonObject): ItemSlot = ItemSlot(
        id = obj.int("id"),
        modelId = obj.int("modelId"),
        fakeModelId = obj.int("fakeModelId"),
        used = obj.bool("used"),
    )

    fun decodeAttackCommand(obj: JsonObject): AttackCommand = AttackCommand(
        playerId = obj.int("playerId"),
        guardian = Guardian.fromWire(obj.strOrNull("guardian")),
        itemModelIds = obj.array("itemModelIds").mapNotNull { it.jsonPrimitive.intOrNull },
        attack = obj.int("atk"),
        hitRate = obj.int("hitRate"),
        mp = obj.int("mp"),
        cp = obj.int("cp"),
        targetPlayerId = obj.int("targetPlayerId"),
        reversed = obj.bool("reversed"),
        buyingItemModelId = obj.int("buyingItemModelId"),
    )

    fun decodeBattleEvent(obj: JsonObject): BattleEvent = BattleEvent(
        action = obj.str("action"),
        playerId = obj.int("playerId"),
        attack = (obj["attack"] as? JsonObject)?.let { decodeAttackCommand(it) },
        damage = obj.int("damage"),
        hp = obj.int("hp"),
        mp = obj.int("mp"),
        cp = obj.int("cp"),
        curse = Curse.fromWire(obj.strOrNull("curse")),
        curses = obj.array("curses").mapNotNull { Curse.fromWire(it.jsonPrimitive.contentOrNull()) },
        guardian = Guardian.fromWire(obj.strOrNull("guardian")),
        guardians = obj.array("guardians").mapNotNull { Guardian.fromWire(it.jsonPrimitive.contentOrNull()) },
        itemModelId = obj.int("itemModelId"),
        item = (obj["item"] as? JsonObject)?.let { decodeItemSlot(it) },
        items = obj.array("items").mapNotNull { (it as? JsonObject)?.let { s -> decodeItemSlot(s) } },
        overflowItem = (obj["overflowItem"] as? JsonObject)?.let { decodeItemSlot(it) },
        index = obj.int("index"),
        bought = obj.bool("bought"),
        natural = obj.bool("natural"),
    )

    /**
     * Unwraps a Firestore REST API document response `{ "fields": { ... } }`
     * into a plain JSON object matching Dogfield's schema.
     */
    fun unwrapFirestoreDocument(doc: JsonObject): JsonObject {
        val fields = doc["fields"] as? JsonObject ?: return doc
        return unwrapFirestoreMap(fields)
    }

    private fun unwrapFirestoreMap(fields: JsonObject): JsonObject = buildJsonObject {
        for ((k, v) in fields) {
            put(k, unwrapFirestoreValue(v))
        }
    }

    private fun unwrapFirestoreValue(element: JsonElement): JsonElement {
        val obj = element as? JsonObject ?: return element
        return when {
            obj.containsKey("nullValue") -> JsonNull
            obj.containsKey("booleanValue") -> obj["booleanValue"] ?: JsonNull
            obj.containsKey("integerValue") -> {
                val raw = obj["integerValue"]?.jsonPrimitive?.content ?: "0"
                JsonPrimitive(raw.toLongOrNull() ?: 0L)
            }
            obj.containsKey("doubleValue") -> obj["doubleValue"] ?: JsonNull
            obj.containsKey("stringValue") -> obj["stringValue"] ?: JsonNull
            obj.containsKey("timestampValue") -> obj["timestampValue"] ?: JsonNull
            obj.containsKey("mapValue") -> {
                val mapFields = (obj["mapValue"] as? JsonObject)?.get("fields") as? JsonObject
                if (mapFields != null) unwrapFirestoreMap(mapFields) else JsonObject(emptyMap())
            }
            obj.containsKey("arrayValue") -> {
                val values = (obj["arrayValue"] as? JsonObject)?.get("values") as? JsonArray
                buildJsonArray {
                    values?.forEach { add(unwrapFirestoreValue(it)) }
                }
            }
            else -> obj
        }
    }

    private fun JsonObject.str(key: String): String =
        this[key]?.jsonPrimitive?.contentOrNull() ?: ""

    private fun JsonObject.strOrNull(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull()

    private fun JsonObject.int(key: String): Int =
        this[key]?.jsonPrimitive?.intOrNull ?: 0

    private fun JsonObject.intOrNull(key: String): Int? =
        this[key]?.jsonPrimitive?.intOrNull

    private fun JsonObject.bool(key: String): Boolean =
        this[key]?.jsonPrimitive?.booleanOrNull == true

    private fun JsonObject.array(key: String): JsonArray =
        (this[key] as? JsonArray) ?: JsonArray(emptyList())

    private fun JsonPrimitive.contentOrNull(): String? =
        if (isString) content else null
}
