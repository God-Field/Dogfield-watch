package com.watchfield.protocol

enum class Category(val wireKey: String, val index: Int) {
    TRADE("trade", 0),
    WEAPONS("weapons", 1),
    ARMOR("armor", 2),
    SUNDRIES("sundries", 3),
    MIRACLES("miracles", 4),
    DEVILS("devils", 5),
    GUARDIANS("guardians", 6),
    PHENOMENA("phenomena", 7);

    companion object {
        fun fromWire(key: String?): Category =
            entries.firstOrNull { it.wireKey == key }
                ?: throw IllegalArgumentException("Invalid category: $key")
    }
}

enum class ItemElement(val wireKey: String, val index: Int) {
    FIRE("fire", 0),
    WATER("water", 1),
    WOOD("wood", 2),
    STONE("stone", 3),
    LIGHT("light", 4),
    DARKNESS("darkness", 5);

    companion object {
        fun fromWire(key: String?): ItemElement? =
            if (key.isNullOrEmpty()) null else entries.firstOrNull { it.wireKey == key }
    }
}

enum class Curse(val wireKey: String, val index: Int) {
    COLD("cold", 0),
    FEVER("fever", 1),
    HELL("hell", 2),
    HEAVEN("heaven", 3),
    FOG("fog", 4),
    FLASH("flash", 5),
    DREAM("dream", 6),
    DARKCLOUD("darkcloud", 7);

    companion object {
        fun fromWire(key: String?): Curse? =
            if (key.isNullOrEmpty()) null else entries.firstOrNull { it.wireKey == key }
    }
}

enum class Guardian(val wireKey: String, val index: Int) {
    MARS("mars", 0),
    MERCURY("mercury", 1),
    JUPITER("jupiter", 2),
    SATURN("saturn", 3),
    URANUS("uranus", 4),
    PLUTO("pluto", 5),
    NEPTUNE("neptune", 6),
    VENUS("venus", 7),
    EARTH("earth", 8),
    MOON("moon", 9);

    companion object {
        fun fromWire(key: String?): Guardian? =
            if (key.isNullOrEmpty()) null else entries.firstOrNull { it.wireKey == key }
    }
}

enum class Team(val wireKey: Int) {
    SOLO(0),
    TEAM1(1),
    TEAM2(2),
    TEAM3(3),
    TEAM4(4);

    companion object {
        fun fromWire(key: Int): Team =
            entries.firstOrNull { it.wireKey == key } ?: SOLO
    }
}

enum class GameMode(val wireKey: String) {
    TRAINING("training"),
    PRIVATE("private"),
    DUEL("duel");

    companion object {
        fun fromWire(key: String?): GameMode? =
            entries.firstOrNull { it.wireKey == key }
    }
}
