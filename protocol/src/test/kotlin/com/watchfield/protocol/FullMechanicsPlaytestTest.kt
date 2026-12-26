package com.watchfield.protocol

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterAll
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
class FullMechanicsPlaytestTest {
    private val catalog = ItemCatalog.default
    private var serverProcess: Process? = null
    private lateinit var tempDataDir: File
    private var port: Int = 0
    private lateinit var serverProfile: ServerProfile
    private val registry = ServerAdapterRegistry()

    @BeforeAll
    fun startServer() {
        val dogfieldDir = locateDogfieldDir()
        tempDataDir = Files.createTempDirectory("watchfield-playtest-").toFile()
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
        serverProfile = ServerProfile.customDogfield("http://127.0.0.1:$port", "Local Playtest Dogfield")
    }

    @AfterAll
    fun stopServer() {
        serverProcess?.let { stopServerProcess(it) }
        serverProcess = null
        if (::tempDataDir.isInitialized) {
            tempDataDir.deleteRecursively()
        }
    }

    @Test
    fun `10 complete Bot 1v1 games finish cleanly without submit-command failures`() = runBlocking {
        repeat(10) { gameIdx ->
            val client = GodFieldClient(registry.createTransport(serverProfile))
            val roomFlow = MutableStateFlow<RoomState?>(null)
            var watchJob: kotlinx.coroutines.Job? = null
            try {
                val auth = client.connect()
                val session = client.startTraining("BotTester$gameIdx", playerCount = 2, tiebreakGF = 100)
                watchJob = launch {
                    client.watchRoom(session.mode, session.roomId).collect { roomFlow.value = it }
                }

                var lastUpdate = -1
                var turns = 0
                while (turns < 300) {
                    val room = withTimeout(10_000) {
                        roomFlow.first { r ->
                            val g = r?.game ?: return@first false
                            if (g.isOver) return@first true
                            if (g.updateCount <= lastUpdate) return@first false
                            val me = g.players.firstOrNull { it.userId == auth.uid } ?: return@first false
                            BattleRules.turnPhaseFor(g, me.id) != TurnPhase.WAITING_FOR_OPPONENT
                        }!!
                    }
                    val game = room.game!!
                    if (game.isOver) break
                    lastUpdate = game.updateCount
                    val me = game.players.first { it.userId == auth.uid }
                    val opp = game.players.first { it.id != me.id }
                    val cmd = chooseVariedCommand(game, me, opp, turns)
                    client.submitCommand(cmd, updateCount = null)
                    turns++
                }
                val finalGame = withTimeout(10_000) {
                    roomFlow.first { it?.game?.isOver == true }!!.game!!
                }
                assertTrue(finalGame.isOver, "Bot game $gameIdx did not reach GAME_OVER")
            } finally {
                watchJob?.cancelAndJoin()
                client.leaveRoom()
                client.close()
            }
        }
    }

    @Test
    fun `5 complete 2-player Royal Duel games finish cleanly exercising buy, exchange, and combos`() = runBlocking {
        repeat(5) { gameIdx ->
            val clientA = GodFieldClient(registry.createTransport(serverProfile))
            val clientB = GodFieldClient(registry.createTransport(serverProfile))
            val flowA = MutableStateFlow<RoomState?>(null)
            val flowB = MutableStateFlow<RoomState?>(null)
            var jobA: kotlinx.coroutines.Job? = null
            var jobB: kotlinx.coroutines.Job? = null
            try {
                val authA = clientA.connect()
                val authB = clientB.connect()
                val sA = clientA.joinDuelQueue("DuelA$gameIdx")
                val sB = clientB.joinDuelQueue("DuelB$gameIdx")
                assertTrue(sA.roomId == sB.roomId)

                jobA = launch { clientA.watchRoom(GameMode.DUEL, sA.roomId).collect { flowA.value = it } }
                jobB = launch { clientB.watchRoom(GameMode.DUEL, sB.roomId).collect { flowB.value = it } }

                var lastUpdate = -1
                var turns = 0
                while (turns < 350) {
                    val room = withTimeout(10_000) {
                        flowA.first { r ->
                            val g = r?.game ?: return@first false
                            g.isOver || g.updateCount > lastUpdate
                        }!!
                    }
                    val game = room.game!!
                    if (game.isOver) break
                    lastUpdate = game.updateCount
                    val pA = game.players.first { it.userId == authA.uid }
                    val pB = game.players.first { it.userId == authB.uid }
                    val phaseA = BattleRules.turnPhaseFor(game, pA.id)
                    val phaseB = BattleRules.turnPhaseFor(game, pB.id)
                    when {
                        phaseA != TurnPhase.WAITING_FOR_OPPONENT && phaseA != TurnPhase.GAME_OVER ->
                            clientA.submitCommand(chooseVariedCommand(game, pA, pB, turns), updateCount = null)
                        phaseB != TurnPhase.WAITING_FOR_OPPONENT && phaseB != TurnPhase.GAME_OVER ->
                            clientB.submitCommand(chooseVariedCommand(game, pB, pA, turns), updateCount = null)
                    }
                    turns++
                }
                val finalGame = withTimeout(10_000) {
                    flowA.first { it?.game?.isOver == true }!!.game!!
                }
                assertTrue(finalGame.isOver, "Duel game $gameIdx did not reach GAME_OVER")
            } finally {
                jobA?.cancelAndJoin()
                jobB?.cancelAndJoin()
                clientA.leaveRoom()
                clientB.leaveRoom()
                clientA.close()
                clientB.close()
            }
        }
    }

    private fun chooseVariedCommand(
        game: GameState,
        me: PlayerStatus,
        opp: PlayerStatus,
        turnSeed: Int,
    ): CommandPayload {
        val phase = BattleRules.turnPhaseFor(game, me.id)
        if (phase == TurnPhase.MY_BUY_OFFER) {
            val offer = catalog.byId(game.attack?.buyingItemModelId ?: 0)
            return CommandPayload(bought = offer != null && me.cp >= offer.price)
        }
        val hand = me.items
        if (phase == TurnPhase.MY_DEFENSE_TURN) {
            val incoming = game.attack ?: return CommandPayload(itemIds = emptyList())
            val incDefs = incoming.itemModelIds.mapNotNull { catalog.byId(it) }
            val ctx = CommandSelectionContext(
                mode = CommandMode.DEFENSE,
                hasFlashCurse = Curse.FLASH in me.curses,
                incomingAttack = IncomingAttackContext(
                    items = incDefs,
                    hasAttackValue = BattleRules.hasAttackValue(incDefs, incoming.attack),
                ),
            )
            val chosenIds = mutableListOf<Int>()
            val chosenDefs = mutableListOf<ItemDefinition>()
            for (slot in hand) {
                val def = catalog.byId(slot.effectiveModelId()) ?: continue
                if (BattleRules.canApplyCommand(chosenDefs, def, ctx.copy(candidateUsedOverlay = slot.used))) {
                    val trial = chosenDefs + def
                    if (BattleRules.calculateMpCost(trial) <= me.mp) {
                        chosenIds += slot.id
                        chosenDefs += def
                    }
                }
            }
            return CommandPayload(itemIds = chosenIds)
        }

        // MY_ATTACK_TURN: prioritize Guardian Pot / Release, Exchange, Sell, Buy, Weapons + plus combos, Miracles, Pray
        val ctx = CommandSelectionContext(mode = CommandMode.NORMAL)
        val playable = hand.mapNotNull { slot ->
            val def = catalog.byId(slot.effectiveModelId()) ?: return@mapNotNull null
            if (!BattleRules.canApplyCommand(emptyList(), def, ctx)) return@mapNotNull null
            if (def.category == Category.MIRACLES && def.cost > me.mp) return@mapNotNull null
            slot to def
        }
        if (playable.isEmpty()) {
            val hasWeapons = hand.any { catalog.byId(it.effectiveModelId())?.category == Category.WEAPONS }
            return if (!hasWeapons) CommandPayload(itemIds = emptyList())
            else CommandPayload(itemIds = listOf(0, hand.first().id))
        }

        // Try guardian / phenomenon / trade / weapon in varied order so all mechanics get exercised
        val sorted = playable.sortedBy { (_, def) ->
            when {
                def.ability == "setGuardian" -> 0
                def.ability == "callPhenomenon" -> 1
                def.ability == "exchange" -> 2
                def.ability == "buy" -> 3
                def.ability == "sell" -> 4
                def.category == Category.WEAPONS -> 5 + (turnSeed % 3)
                else -> 10
            }
        }
        for ((firstSlot, firstDef) in sorted) {
            if (firstDef.ability == "exchange") {
                return CommandPayload(itemIds = listOf(firstSlot.id), mp = me.mp, cp = me.cp)
            }
            val selectedIds = mutableListOf(firstSlot.id)
            val selectedDefs = mutableListOf(firstDef)
            for (other in hand) {
                if (other.id == firstSlot.id) continue
                val otherDef = catalog.byId(other.effectiveModelId()) ?: continue
                if (BattleRules.canApplyCommand(selectedDefs, otherDef, ctx.copy(candidateUsedOverlay = other.used))) {
                    val trial = selectedDefs + otherDef
                    if (BattleRules.calculateMpCost(trial) <= me.mp) {
                        selectedIds += other.id
                        selectedDefs += otherDef
                        if (firstDef.ability in BattleRules.removalActions) break
                    }
                }
            }
            if (BattleRules.validateItemAction(selectedDefs, me.mp, CommandMode.NORMAL, hasWeaponsInHand = false) == null) {
                val needsTarget = selectedDefs.none { it.ability == "attackEveryEnemy" } &&
                    (firstDef.isDirectTargetCommand() || firstDef.ability == "atkBy2xMP")
                return CommandPayload(
                    itemIds = selectedIds,
                    targetPlayerId = if (needsTarget) opp.id else null,
                )
            }
        }
        return CommandPayload(itemIds = emptyList())
    }

    private fun locateDogfieldDir(): File {
        val candidates = listOf(File("_ref/Dogfield"), File("../_ref/Dogfield"))
        return candidates.firstOrNull { File(it, "server/start.ts").exists() }
            ?: error("Could not find ./_ref/Dogfield/server/start.ts")
    }

    private fun waitForServerReady(url: String) {
        val deadline = System.currentTimeMillis() + 15_000L
        while (System.currentTimeMillis() < deadline) {
            val ok = runCatching {
                val conn = URI(url).toURL().openConnection() as HttpURLConnection
                conn.connectTimeout = 500
                conn.readTimeout = 500
                conn.responseCode in 200..499
            }.getOrDefault(false)
            if (ok) return
            Thread.sleep(150L)
        }
        error("Dogfield local server failed to boot at $url")
    }

    private fun stopServerProcess(process: Process) {
        if (!process.isAlive) return
        process.destroy()
        if (!process.waitFor(3, TimeUnit.SECONDS)) {
            process.destroyForcibly()
        }
    }
}
