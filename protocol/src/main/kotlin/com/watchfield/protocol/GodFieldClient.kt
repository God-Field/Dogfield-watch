package com.watchfield.protocol

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class ActiveRoomSession(
    val mode: GameMode,
    val roomId: String,
    val userName: String,
)

class GodFieldClient(
    private val transport: GodFieldTransport,
) {
    val profile: ServerProfile get() = transport.profile
    val userId: String? get() = transport.currentSession?.uid

    var activeRoom: ActiveRoomSession? = null
        private set

    suspend fun connect(): AuthSession = transport.authenticate()

    suspend fun fetchUserCounts(): UserCounts =
        WireCodec.decodeUserCounts(transport.getDocument("status/user_count"))

    suspend fun getDuelRecord(): DuelRecord {
        val result = transport.invokeFunction(
            "get-record",
            buildJsonObject { put("mode", GameMode.DUEL.wireKey) },
        )
        return WireCodec.decodeDuelRecord(result)
    }

    suspend fun createOrJoinPrivateRoom(
        userName: String,
        password: String,
        lang: String = "en",
    ): ActiveRoomSession {
        val created = transport.invokeFunction(
            "create-room",
            buildJsonObject {
                put("mode", GameMode.PRIVATE.wireKey)
                put("userName", userName)
                put("password", password)
                put("lang", lang)
            },
        )
        val roomId = created["roomId"]?.jsonPrimitive?.content
            ?: error("Missing roomId in create-room response")
        transport.invokeFunction(
            "join-room",
            buildJsonObject {
                put("mode", GameMode.PRIVATE.wireKey)
                put("roomId", roomId)
                put("userName", userName)
            },
        )
        return ActiveRoomSession(GameMode.PRIVATE, roomId, userName).also { activeRoom = it }
    }

    suspend fun joinDuelQueue(userName: String, lang: String = "en"): ActiveRoomSession {
        val created = transport.invokeFunction(
            "create-room",
            buildJsonObject {
                put("mode", GameMode.DUEL.wireKey)
                put("userName", userName)
                put("lang", lang)
            },
        )
        val roomId = created["roomId"]?.jsonPrimitive?.content
            ?: error("Missing roomId in create-room response")
        transport.invokeFunction(
            "join-room",
            buildJsonObject {
                put("mode", GameMode.DUEL.wireKey)
                put("roomId", roomId)
                put("userName", userName)
            },
        )
        return ActiveRoomSession(GameMode.DUEL, roomId, userName).also { activeRoom = it }
    }

    suspend fun startTraining(
        userName: String,
        playerCount: Int = 2,
        tiebreakGF: Int? = 100,
        lang: String = "en",
    ): ActiveRoomSession {
        val created = transport.invokeFunction(
            "create-room",
            buildJsonObject {
                put("mode", GameMode.TRAINING.wireKey)
                put("userName", userName)
                put("lang", lang)
            },
        )
        val roomId = created["roomId"]?.jsonPrimitive?.content
            ?: error("Missing roomId in create-room response")
        transport.invokeFunction(
            "start-game",
            buildJsonObject {
                put("mode", GameMode.TRAINING.wireKey)
                put("roomId", roomId)
                put("playerCount", playerCount)
                put("gf", if (tiebreakGF == null) JsonNull else JsonPrimitive(tiebreakGF))
            },
        )
        return ActiveRoomSession(GameMode.TRAINING, roomId, userName).also { activeRoom = it }
    }

    suspend fun reconnectRoom(mode: GameMode, roomId: String, userName: String): ActiveRoomSession {
        if (mode != GameMode.TRAINING) {
            transport.invokeFunction(
                "join-room",
                buildJsonObject {
                    put("mode", mode.wireKey)
                    put("roomId", roomId)
                    put("userName", userName)
                },
            )
        }
        return ActiveRoomSession(mode, roomId, userName).also { activeRoom = it }
    }

    suspend fun makeEntry(team: Team = Team.SOLO) {
        val room = requireActiveRoom()
        transport.invokeFunction(
            "make-entry",
            buildJsonObject {
                put("mode", room.mode.wireKey)
                put("roomId", room.roomId)
                put("team", team.wireKey)
            },
        )
    }

    suspend fun cancelEntry() {
        val room = requireActiveRoom()
        transport.invokeFunction(
            "cancel-entry",
            buildJsonObject {
                put("mode", room.mode.wireKey)
                put("roomId", room.roomId)
            },
        )
    }

    suspend fun startGame() {
        val room = requireActiveRoom()
        transport.invokeFunction(
            "start-game",
            buildJsonObject {
                put("mode", room.mode.wireKey)
                put("roomId", room.roomId)
            },
        )
    }

    suspend fun shuffleTeams() {
        val room = requireActiveRoom()
        transport.invokeFunction(
            "shuffle-teams",
            buildJsonObject {
                put("mode", room.mode.wireKey)
                put("roomId", room.roomId)
            },
        )
    }

    suspend fun setTiebreak(gf: Int?) {
        val room = requireActiveRoom()
        transport.invokeFunction(
            "set-tiebreak",
            buildJsonObject {
                put("mode", room.mode.wireKey)
                put("roomId", room.roomId)
                put("gf", if (gf == null) JsonNull else JsonPrimitive(gf))
            },
        )
    }

    suspend fun setRoomLocked(isLocked: Boolean) {
        val room = requireActiveRoom()
        transport.invokeFunction(
            "set-room-locked",
            buildJsonObject {
                put("mode", room.mode.wireKey)
                put("roomId", room.roomId)
                put("isLocked", isLocked)
            },
        )
    }

    suspend fun kickUser(userId: String) {
        val room = requireActiveRoom()
        transport.invokeFunction(
            "kick-user",
            buildJsonObject {
                put("mode", room.mode.wireKey)
                put("roomId", room.roomId)
                put("userId", userId)
            },
        )
    }

    suspend fun keepAlive() {
        val room = activeRoom ?: return
        runCatching {
            transport.invokeFunction(
                "keep-alive",
                buildJsonObject {
                    put("mode", room.mode.wireKey)
                    put("roomId", room.roomId)
                },
            )
        }
    }

    suspend fun resetGame() {
        val room = requireActiveRoom()
        transport.invokeFunction(
            "reset-game",
            buildJsonObject {
                put("mode", room.mode.wireKey)
                put("roomId", room.roomId)
            },
        )
    }

    suspend fun leaveRoom() {
        val room = activeRoom ?: return
        runCatching {
            transport.invokeFunction(
                "leave-room",
                buildJsonObject {
                    put("mode", room.mode.wireKey)
                    put("roomId", room.roomId)
                },
            )
        }
        activeRoom = null
    }

    suspend fun kickTimedOutPlayer() {
        val room = activeRoom ?: return
        runCatching {
            transport.invokeFunction(
                "kick-user",
                buildJsonObject {
                    put("mode", room.mode.wireKey)
                    put("roomId", room.roomId)
                },
            )
        }
    }

    suspend fun submitCommand(command: CommandPayload, updateCount: Int? = null) {
        val room = requireActiveRoom()
        val payload = buildJsonObject {
            put("mode", room.mode.wireKey)
            put("roomId", room.roomId)
            if (updateCount != null && profile.kind != ServerKind.GODFIELD_NET) {
                put("updateCount", updateCount)
            }
            put("command", WireCodec.encodeCommand(command))
        }
        transport.invokeFunction("submit-command", payload)
    }

    fun watchRoom(mode: GameMode, roomId: String): Flow<RoomState> =
        transport.watchDocument("modes/${mode.wireKey}/rooms/$roomId")
            .map { WireCodec.decodeRoomState(it) }

    suspend fun fetchRoom(mode: GameMode, roomId: String): RoomState =
        WireCodec.decodeRoomState(transport.getDocument("modes/${mode.wireKey}/rooms/$roomId"))

    fun close() {
        activeRoom = null
        transport.close()
    }

    private fun requireActiveRoom(): ActiveRoomSession =
        activeRoom ?: error("No active room session")
}
