package com.watchfield.protocol

import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URI
import java.nio.file.Files
import java.util.concurrent.TimeUnit

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LocalServerIntegrationTest {
    private val catalog = ItemCatalog.default
    private var serverProcess: Process? = null
    private lateinit var tempDataDir: File
    private var port: Int = 0
    private lateinit var serverProfile: ServerProfile
    private val registry = ServerAdapterRegistry()

    @BeforeAll
    fun startLocalDogfieldServer() {
        val dogfieldDir = locateDogfieldDir()
        tempDataDir = Files.createTempDirectory("watchfield-dogfield-test-").toFile()
        port = ServerSocket(0).use { it.localPort }

        val process = ProcessBuilder("npx", "tsx", "server/start.ts")
            .directory(dogfieldDir)
            .apply {
                environment()["HOST"] = "127.0.0.1"
                environment()["PORT"] = port.toString()
                environment()["FLASH_PORT"] = "0"
                environment()["DATA_DIR"] = tempDataDir.absolutePath
            }
            .redirectErrorStream(true)
            .start()

        serverProcess = process
        Runtime.getRuntime().addShutdownHook(Thread {
            stopServerProcess(process)
            tempDataDir.deleteRecursively()
        })

        waitForServerReady("http://127.0.0.1:$port/")
        serverProfile = ServerProfile.customDogfield("http://127.0.0.1:$port", "Local Test Dogfield")
    }

    @AfterAll
    fun stopLocalDogfieldServer() {
        serverProcess?.let { stopServerProcess(it) }
        serverProcess = null
        if (::tempDataDir.isInitialized) {
            tempDataDir.deleteRecursively()
        }
    }

    @Test
    fun `private 1v1 match plays complete multi-turn game over SSE until game over`() = runBlocking {
        val clientA = GodFieldClient(registry.createTransport(serverProfile))
        val clientB = GodFieldClient(registry.createTransport(serverProfile))
        try {
            val authA = clientA.connect()
            val authB = clientB.connect()

            val password = "wf-${System.currentTimeMillis()}"
            val sessionA = clientA.createOrJoinPrivateRoom("WatchA", password)
            val sessionB = clientB.createOrJoinPrivateRoom("WatchB", password)
            assertEquals(sessionA.roomId, sessionB.roomId)

            val roomFlowA = MutableStateFlow<RoomState?>(null)
            val roomFlowB = MutableStateFlow<RoomState?>(null)
            val watchJobA = launch { clientA.watchRoom(GameMode.PRIVATE, sessionA.roomId).collect { roomFlowA.value = it } }
            val watchJobB = launch { clientB.watchRoom(GameMode.PRIVATE, sessionB.roomId).collect { roomFlowB.value = it } }

            try {
                clientA.makeEntry(Team.SOLO)
                clientB.makeEntry(Team.SOLO)
                withTimeout(5_000) {
                    roomFlowA.first { it != null && it.entries.size == 2 }
                }

                clientA.startGame()
                val initialRoom = withTimeout(5_000) {
                    roomFlowA.first { it?.game != null }!!
                }
                val initialGame = initialRoom.game!!
                assertEquals(2, initialGame.players.size)
                val pA = initialGame.players.first { it.userId == authA.uid }
                val pB = initialGame.players.first { it.userId == authB.uid }
                assertEquals(GameConstants.STARTING_HP, pA.hp)
                assertEquals(GameConstants.STARTING_MP, pA.mp)
                assertEquals(GameConstants.STARTING_CP, pA.cp)
                assertEquals(GameConstants.INITIAL_ITEM_COUNT, pA.items.size)
                assertEquals(GameConstants.INITIAL_ITEM_COUNT, pB.items.size)

                var lastUpdate = -1
                var turnsPlayed = 0
                withTimeout(30_000) {
                    while (true) {
                        val room = roomFlowA.first {
                            val g = it?.game
                            g != null && (g.isOver || g.updateCount > lastUpdate)
                        }!!
                        val game = room.game!!
                        lastUpdate = game.updateCount
                        if (game.isOver) break

                        val meA = game.players.first { it.userId == authA.uid }
                        val meB = game.players.first { it.userId == authB.uid }

                        val phaseA = BattleRules.turnPhaseFor(game, meA.id)
                        val phaseB = BattleRules.turnPhaseFor(game, meB.id)

                        when {
                            phaseA != TurnPhase.WAITING_FOR_OPPONENT -> {
                                val cmd = pickLegalCommand(game, meA, meB, phaseA)
                                clientA.submitCommand(cmd, game.updateCount)
                                turnsPlayed++
                            }
                            phaseB != TurnPhase.WAITING_FOR_OPPONENT -> {
                                val cmd = pickLegalCommand(game, meB, meA, phaseB)
                                clientB.submitCommand(cmd, game.updateCount)
                                turnsPlayed++
                            }
                        }
                    }
                }
                val finalGame = roomFlowA.value?.game
                assertNotNull(finalGame)
                assertTrue(finalGame!!.isOver, "Expected 1v1 game to reach isOver=true")
                assertTrue(turnsPlayed > 0, "Expected multiple turns played, got $turnsPlayed")
            } finally {
                watchJobA.cancelAndJoin()
                watchJobB.cancelAndJoin()
            }
        } finally {
            clientA.leaveRoom()
            clientB.leaveRoom()
            clientA.close()
            clientB.close()
        }
    }

    @Test
    fun `royal duel 1v1 matchmaking pairs two clients and exchanges turns`() = runBlocking {
        val clientA = GodFieldClient(registry.createTransport(serverProfile))
        val clientB = GodFieldClient(registry.createTransport(serverProfile))
        try {
            val authA = clientA.connect()
            val authB = clientB.connect()

            val sessionA = clientA.joinDuelQueue("DuelistA")
            val sessionB = clientB.joinDuelQueue("DuelistB")
            assertEquals(sessionA.roomId, sessionB.roomId)

            val room = withTimeout(5_000) {
                var current = clientA.fetchRoom(GameMode.DUEL, sessionA.roomId)
                while (current.game == null) {
                    kotlinx.coroutines.delay(100)
                    current = clientA.fetchRoom(GameMode.DUEL, sessionA.roomId)
                }
                current
            }
            val game = room.game!!
            val meA = game.players.first { it.userId == authA.uid }
            val meB = game.players.first { it.userId == authB.uid }
            val activeClient = if (game.attackTurnPlayerId == meA.id) clientA else clientB
            val activePlayer = if (game.attackTurnPlayerId == meA.id) meA else meB
            val opponent = if (activePlayer.id == meA.id) meB else meA

            val cmd = pickLegalCommand(game, activePlayer, opponent, TurnPhase.MY_ATTACK_TURN)
            activeClient.submitCommand(cmd, game.updateCount)

            val updated = clientA.fetchRoom(GameMode.DUEL, sessionA.roomId).game!!
            assertTrue(updated.updateCount > game.updateCount)
        } finally {
            clientA.leaveRoom()
            clientB.leaveRoom()
            clientA.close()
            clientB.close()
        }
    }

    @Test
    fun `training 1v1 vs bot and reconnect resumes state`() = runBlocking {
        val client = GodFieldClient(registry.createTransport(serverProfile))
        try {
            val auth = client.connect()
            val session = client.startTraining("SoloWatch", playerCount = 2, tiebreakGF = 50)
            val room = client.fetchRoom(GameMode.TRAINING, session.roomId)
            val game = room.game!!
            assertEquals(2, game.players.size)
            val me = game.players.first { it.userId == auth.uid }
            val bot = game.players.first { it.id != me.id }
            assertTrue(bot.isBot)

            // Reconnect with same session
            client.reconnectRoom(GameMode.TRAINING, session.roomId, "SoloWatch")
            val resumed = client.fetchRoom(GameMode.TRAINING, session.roomId)
            assertEquals(game.updateCount, resumed.game?.updateCount)
        } finally {
            client.close()
        }
    }

    private fun pickLegalCommand(
        game: GameState,
        me: PlayerStatus,
        opponent: PlayerStatus,
        phase: TurnPhase,
    ): CommandPayload {
        if (phase == TurnPhase.MY_BUY_OFFER) {
            val offer = catalog.byId(game.attack?.buyingItemModelId ?: 0)
            val canAfford = offer != null && me.cp >= offer.price
            return CommandPayload(bought = canAfford)
        }
        if (phase == TurnPhase.MY_DEFENSE_TURN) {
            val incoming = game.attack ?: return CommandPayload(itemIds = emptyList())
            val attackDefs = incoming.itemModelIds.mapNotNull { catalog.byId(it) }
            val ctx = CommandSelectionContext(
                mode = CommandMode.DEFENSE,
                hasFlashCurse = Curse.FLASH in me.curses,
                incomingAttack = IncomingAttackContext(
                    items = attackDefs,
                    hasAttackValue = BattleRules.hasAttackValue(attackDefs, incoming.attack),
                ),
            )
            val chosenSlots = mutableListOf<ItemSlot>()
            val chosenDefs = mutableListOf<ItemDefinition>()
            for (slot in me.items) {
                val def = catalog.byId(slot.effectiveModelId()) ?: continue
                if (BattleRules.canApplyCommand(chosenDefs, def, ctx) &&
                    BattleRules.calculateMpCost(chosenDefs + def) <= me.mp
                ) {
                    chosenSlots += slot
                    chosenDefs += def
                }
            }
            return CommandPayload(itemIds = chosenSlots.map { it.id })
        }

        // MY_ATTACK_TURN: prefer attacking with weapon(s) + plusAtk to end match quickly
        val ctx = CommandSelectionContext(mode = CommandMode.NORMAL)
        val weapons = me.items.filter { slot ->
            val def = catalog.byId(slot.effectiveModelId())
            def != null && def.category == Category.WEAPONS && !def.isPlusAttack && def.attack > 0
        }
        if (weapons.isNotEmpty()) {
            val firstSlot = weapons.first()
            val firstDef = catalog.requireById(firstSlot.effectiveModelId())
            val selectedSlots = mutableListOf(firstSlot)
            val selectedDefs = mutableListOf(firstDef)
            for (slot in me.items) {
                if (slot.id == firstSlot.id) continue
                val def = catalog.byId(slot.effectiveModelId()) ?: continue
                if (BattleRules.canApplyCommand(selectedDefs, def, ctx) &&
                    BattleRules.calculateMpCost(selectedDefs + def) <= me.mp
                ) {
                    selectedSlots += slot
                    selectedDefs += def
                }
            }
            return CommandPayload(
                itemIds = selectedSlots.map { it.id },
                targetPlayerId = if (firstDef.isDirectTargetCommand()) opponent.id else null,
            )
        }

        // Try Exchange if held
        val exchange = me.items.firstOrNull {
            catalog.byId(it.effectiveModelId())?.ability == "exchange"
        }
        if (exchange != null && me.hp > 2) {
            val transfer = BattleRules.transferStat(me.hp, me.mp, 1)
            return CommandPayload(
                itemIds = listOf(exchange.id),
                mp = transfer.target,
                cp = me.cp,
            )
        }

        // Otherwise Pray if no weapons in hand
        val hasWeapons = me.items.any { catalog.byId(it.effectiveModelId())?.category == Category.WEAPONS }
        if (!hasWeapons) {
            return CommandPayload(itemIds = emptyList())
        }

        // Fallback: any legal single card
        val anyLegal = me.items.firstOrNull { slot ->
            val def = catalog.byId(slot.effectiveModelId()) ?: return@firstOrNull false
            BattleRules.canApplyCommand(emptyList(), def, ctx) &&
                def.ability !in setOf("sell", "discard", "sacrifice", "exchange") &&
                BattleRules.calculateMpCost(listOf(def)) <= me.mp
        }
        if (anyLegal != null) {
            val def = catalog.requireById(anyLegal.effectiveModelId())
            return CommandPayload(
                itemIds = listOf(anyLegal.id),
                targetPlayerId = if (def.isDirectTargetCommand()) opponent.id else null,
            )
        }
        return CommandPayload(itemIds = emptyList())
    }

    private fun locateDogfieldDir(): File {
        val candidates = listOf(
            File("_ref/Dogfield"),
            File("../_ref/Dogfield"),
        )
        return candidates.firstOrNull { File(it, "server/start.ts").exists() }
            ?: error("Could not locate _ref/Dogfield from ${File(".").absolutePath}")
    }

    private fun waitForServerReady(url: String) {
        val deadline = System.currentTimeMillis() + 15_000L
        while (System.currentTimeMillis() < deadline) {
            try {
                val conn = URI(url).toURL().openConnection() as HttpURLConnection
                conn.connectTimeout = 500
                conn.readTimeout = 500
                if (conn.responseCode == 200) {
                    conn.disconnect()
                    return
                }
                conn.disconnect()
            } catch (_: Exception) {
            }
            Thread.sleep(200)
        }
        error("Local Dogfield server failed to start within 15s on $url")
    }

    private fun stopServerProcess(process: Process) {
        runCatching {
            process.descendants().forEach { it.destroyForcibly() }
            process.destroyForcibly()
            process.waitFor(5, TimeUnit.SECONDS)
        }
    }
}
