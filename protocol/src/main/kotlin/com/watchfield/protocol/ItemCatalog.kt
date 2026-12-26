package com.watchfield.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.InputStream

class ItemCatalog private constructor(
    val items: List<ItemDefinition>,
) {
    private val byIdMap: Map<Int, ItemDefinition> = items.associateBy { it.id }

    val size: Int get() = items.size

    fun byId(modelId: Int): ItemDefinition? = byIdMap[modelId]

    fun requireById(modelId: Int): ItemDefinition =
        byIdMap[modelId] ?: throw IllegalArgumentException("Unknown item modelId: $modelId")

    fun byIndex(index: Int): ItemDefinition? = items.getOrNull(index)

    fun resolveSlot(slot: ItemSlot): ItemDefinition =
        requireById(slot.effectiveModelId())

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        val default: ItemCatalog by lazy {
            val stream = ItemCatalog::class.java.classLoader
                ?.getResourceAsStream("catalog/en.json")
                ?: error("Missing classpath resource catalog/en.json")
            stream.use { load(it) }
        }

        fun load(input: InputStream): ItemCatalog {
            val text = input.bufferedReader(Charsets.UTF_8).readText()
            return loadFromJson(text)
        }

        fun loadFromJson(rawJson: String): ItemCatalog {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val array: JsonArray = root["items"]?.jsonArray ?: JsonArray(emptyList())
            val definitions = array.mapIndexed { index, element ->
                val obj = element.jsonObject
                val guardianAttackRate =
                    obj.int("guardianAttackRate").takeIf { it > 0 }
                        ?: obj.int("guardianActionRate")
                ItemDefinition(
                    id = index + 1,
                    name = obj.str("name"),
                    imageName = obj.str("imageName"),
                    category = Category.fromWire(obj.str("category")),
                    element = ItemElement.fromWire(obj.strOrNull("element")),
                    attack = obj.int("atk"),
                    isPlusAttack = obj["isPlusAtk"]?.jsonPrimitive?.booleanOrNull == true,
                    hitRate = obj.int("hitRate"),
                    defense = obj.int("def"),
                    ability = obj.str("ability"),
                    abilityValue = obj.int("abilityValue"),
                    curse = Curse.fromWire(obj.strOrNull("curse")),
                    guardian = Guardian.fromWire(obj.strOrNull("guardian")),
                    price = obj.int("price"),
                    cost = obj.int("cost"),
                    giftRate = obj.int("giftRate"),
                    appearanceRate = obj.int("appearanceRate"),
                    guardianAttackRate = guardianAttackRate,
                )
            }
            return ItemCatalog(definitions)
        }

        private fun JsonObject.str(key: String): String =
            this[key]?.jsonPrimitive?.let { if (it.isString) it.content else "" } ?: ""

        private fun JsonObject.strOrNull(key: String): String? =
            this[key]?.jsonPrimitive?.let { if (it.isString) it.content else null }

        private fun JsonObject.int(key: String): Int =
            this[key]?.jsonPrimitive?.intOrNull ?: 0
    }
}
