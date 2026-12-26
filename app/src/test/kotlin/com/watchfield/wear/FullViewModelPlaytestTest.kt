package com.watchfield.wear

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows
import com.watchfield.protocol.AttackCommand
import com.watchfield.protocol.BattleEvent
import com.watchfield.protocol.BattleRules
import com.watchfield.protocol.CommandPayload
import com.watchfield.protocol.GameMode
import com.watchfield.protocol.GameState
import com.watchfield.protocol.GodFieldClient
import com.watchfield.protocol.Guardian
import com.watchfield.protocol.ItemCatalog
import com.watchfield.protocol.ItemSlot
import com.watchfield.protocol.PlayerStatus
import com.watchfield.protocol.RoomState
import com.watchfield.protocol.ServerAdapterRegistry
import com.watchfield.protocol.ServerProfile
import com.watchfield.protocol.Team
import com.watchfield.protocol.TurnPhase
import com.watchfield.wear.state.WatchFieldViewModel
import com.watchfield.wear.state.WatchScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URI
import java.nio.file.Files
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w214dp-h214dp-round-327dpi")
class FullViewModelPlaytestTest {

    companion object {
        private var serverProcess: Process? = null
        private lateinit var tempDataDir: File
        private var port: Int = 0
        private lateinit var serverUrl: String

        @JvmStatic
        @BeforeClass
        fun startServer() {
            val dogfieldDir = listOf(File("_ref/Dogfield"), File("../_ref/Dogfield"))
                .firstOrNull { File(it, "server/start.ts").exists() }
                ?: error("Missing _ref/Dogfield")
            tempDataDir = Files.createTempDirectory("watchfield-vm-playtest-").toFile()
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
            val deadline = System.currentTimeMillis() + 15_000L
            while (System.currentTimeMillis() < deadline) {
                val ok = runCatching {
                    val conn = URI("http://127.0.0.1:$port/").toURL().openConnection() as HttpURLConnection
                    conn.connectTimeout = 500
                    conn.readTimeout = 500
                    conn.responseCode in 200..499
                }.getOrDefault(false)
                if (ok) break
                Thread.sleep(150L)
            }
            serverUrl = "http://127.0.0.1:$port"
        }

        @JvmStatic
        @AfterClass
        fun stopServer() {
            serverProcess?.let { p ->
                if (p.isAlive) {
                    p.destroy()
                    if (!p.waitFor(3, TimeUnit.SECONDS)) p.destroyForcibly()
                }
            }
            serverProcess = null
            if (::tempDataDir.isInitialized) tempDataDir.deleteRecursively()
        }
    }

    private val catalog = ItemCatalog.default
    private fun itemId(name: String): Int = catalog.items.first { it.name == name }.id

    @Test
    fun `real WatchFieldViewModel plays complete Bot 1v1 game using UI actions with zero errors`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = WatchFieldViewModel(app)
        fun pumpMain() {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        try {
            vm.selectServerProfile(ServerProfile.customDogfield(serverUrl, "Local VM Test"))
            vm.startBotDuel()

            val startDeadline = System.currentTimeMillis() + 10_000L
            while (vm.uiState.value.screen != WatchScreen.BATTLE && System.currentTimeMillis() < startDeadline) {
                pumpMain()
                delay(40L)
            }
            assertEquals(WatchScreen.BATTLE, vm.uiState.value.screen)

            var steps = 0
            val gameDeadline = System.currentTimeMillis() + 35_000L
            while (System.currentTimeMillis() < gameDeadline && steps < 400) {
                pumpMain()
                val s = vm.uiState.value
                assertNull("Unexpected errorBanner: ${s.errorBanner}", s.errorBanner)

                // Exercise real skipPlayback mid-stream
                if (s.playback != null) {
                    assertTrue(vm.skipPlayback())
                    pumpMain()
                    delay(30L)
                    continue
                }
                if (s.isSubmittingCommand) {
                    delay(40L)
                    continue
                }
                if (s.buyOfferModal != null) {
                    vm.handleClick()
                    pumpMain()
                    delay(60L)
                    steps++
                    continue
                }
                if (s.exchangeModal != null) {
                    // Rotate to CONFIRM (MP -> CP -> CONFIRM) and click!
                    vm.handleRotary(2)
                    vm.handleClick()
                    pumpMain()
                    delay(60L)
                    steps++
                    continue
                }
                if (s.turnPhase == TurnPhase.GAME_OVER) {
                    break
                }
                if (s.turnPhase == TurnPhase.MY_DEFENSE_TURN) {
                    val hand = s.myPlayer?.items.orEmpty()
                    val playableIdx = hand.indexOfFirst { vm.isSlotPlayable(s, it) }
                    if (playableIdx >= 0) {
                        vm.onBattleCardTap(playableIdx)
                    }
                    // Top half tap submits defense OR Forgives!
                    vm.onBattleTopHalfTap()
                    pumpMain()
                    delay(80L)
                    steps++
                    continue
                }
                if (s.turnPhase == TurnPhase.MY_ATTACK_TURN) {
                    val hand = s.myPlayer?.items.orEmpty()
                    val playableIdx = hand.indexOfFirst { vm.isSlotPlayable(s, it) }
                    if (playableIdx >= 0) {
                        vm.onBattleCardTap(playableIdx)
                        if (vm.uiState.value.exchangeModal != null) {
                            vm.handleRotary(2)
                            vm.handleClick()
                        } else {
                            // Try stacking a second playable card if legal
                            val s2 = vm.uiState.value
                            val secondIdx = s2.myPlayer?.items.orEmpty().indexOfFirst {
                                it.id !in s2.stagedSlotIds && vm.isSlotPlayable(s2, it)
                            }
                            if (secondIdx >= 0) vm.onBattleCardTap(secondIdx)
                            vm.onBattleTopHalfTap()
                        }
                    } else if (vm.canPray(s)) {
                        val passIdx = vm.passActionIndex(s)
                        vm.injectTestState { it.copy(handFocusIndex = passIdx) }
                        vm.handleClick()
                    }
                    pumpMain()
                    delay(80L)
                    steps++
                    continue
                }
                delay(40L)
            }
            assertEquals(TurnPhase.GAME_OVER, vm.uiState.value.turnPhase)
            assertNull(vm.uiState.value.errorBanner)
        } finally {
            vm.leaveCurrentRoom()
            pumpMain()
        }
    }

    @Test
    fun `guardian summon, guardian attack, solar eclipse, and phenomenon playback behave accurately`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = WatchFieldViewModel(app)
        val me = PlayerStatus(id = 1, userId = "u1", name = "Prophet", hp = 40, mp = 10, cp = 20)
        val opp = PlayerStatus(id = 2, userId = "u2", name = "Rival", hp = 40, mp = 10, cp = 20)
        vm.injectTestState { it.copy(myUserId = "u1", myPlayer = me, opponent = opp) }

        // 1. Guardian Pot summons Neptune (self-targeted, no arrow at opponent!)
        val summonRoom = RoomState(
            game = GameState(
                players = listOf(me.copy(guardian = Guardian.NEPTUNE), opp),
                attackTurnPlayerId = 1,
                events = listOf(
                    BattleEvent(action = "useAttackItems", items = listOf(ItemSlot(1, itemId("Guardian Pot")))),
                    BattleEvent(action = "setTargetPlayer", playerId = 1),
                    BattleEvent(action = "setGuardian", playerId = 0, guardian = Guardian.NEPTUNE),
                ),
                updateCount = 2,
            ),
        )
        val summonFrames = vm.buildPlaybackSteps(summonRoom, me, opp, null)
        assertEquals(2, summonFrames.size)
        assertNull(summonFrames[1].playback.targetIsEnemy)
        assertEquals(Guardian.NEPTUNE, summonFrames[1].displayMe?.guardian)

        // 2. Guardian attacks opponent: hit(playerId=2) + dealDamage(playerId=0) must damage opponent, NOT player!
        val guardianAtkRoom = RoomState(
            game = GameState(
                players = listOf(me.copy(guardian = Guardian.MARS), opp.copy(hp = 33)),
                attackTurnPlayerId = 1,
                events = listOf(
                    BattleEvent(
                        action = "attackByGuardian",
                        attack = AttackCommand(
                            playerId = 1,
                            guardian = Guardian.MARS,
                            itemModelIds = listOf(itemId("Fire Shout")),
                            targetPlayerId = 2,
                        ),
                    ),
                    BattleEvent(action = "hit", playerId = 2),
                    BattleEvent(action = "dealDamage", playerId = 0, damage = 7),
                ),
                updateCount = 3,
            ),
        )
        val atkFrames = vm.buildPlaybackSteps(guardianAtkRoom, me.copy(guardian = Guardian.MARS), opp, summonRoom.game)
        assertEquals(3, atkFrames.size)
        assertEquals(true, atkFrames[1].playback.targetIsEnemy)
        assertEquals(40, atkFrames[2].displayMe?.hp)
        assertEquals(33, atkFrames[2].displayOpp?.hp)

        // 3. Solar Eclipse (setGuardianOfEverybody with plural guardians list)
        val eclipseRoom = RoomState(
            game = GameState(
                players = listOf(me.copy(guardian = Guardian.EARTH), opp.copy(guardian = Guardian.MOON)),
                attackTurnPlayerId = 1,
                events = listOf(
                    BattleEvent(action = "phenomenon", itemModelId = itemId("Solar Eclipse")),
                    BattleEvent(action = "setGuardianOfEverybody", guardians = listOf(Guardian.EARTH, Guardian.MOON)),
                ),
                updateCount = 4,
            ),
        )
        val eclipseFrames = vm.buildPlaybackSteps(eclipseRoom, me, opp, guardianAtkRoom.game)
        assertEquals(Guardian.EARTH, eclipseFrames.last().displayMe?.guardian)
        assertEquals(Guardian.MOON, eclipseFrames.last().displayOpp?.guardian)

        // 4. String of Fate + Gigantic Tub strips callPhenomenon cleanly in BattleRules
        val tub = catalog.requireById(itemId("Gigantic Tub"))
        val stringOfFate = catalog.requireById(itemId("String of Fate"))
        assertEquals(listOf(tub), BattleRules.effectiveAttackItems(listOf(stringOfFate, tub)))
        assertEquals(tub.attack, BattleRules.calculateAttackDamage(listOf(stringOfFate, tub)))

        // 5. Virtual Discard (normal) & Sacrifice (Apocalypse) + strict deselection revalidation
        val hand = listOf(
            ItemSlot(10, itemId("Blaze Blade")),
            ItemSlot(11, itemId("Strength Powder")),
            ItemSlot(12, itemId("Leather Cap")),
        )
        val meHand = me.copy(items = hand)
        val normalGame = GameState(players = listOf(meHand, opp), gf = 2, tiebreakGF = 100, attackTurnPlayerId = 1, updateCount = 5)
        vm.injectTestState {
            it.copy(
                screen = WatchScreen.BATTLE,
                gameState = normalGame,
                myPlayer = meHand,
                opponent = opp,
                turnPhase = TurnPhase.MY_ATTACK_TURN,
                stagedSlotIds = emptyList(),
            )
        }
        val effNormal = vm.effectiveBattleHand(vm.uiState.value)
        assertEquals(4, effNormal.size)
        assertEquals(0, effNormal.last().id)
        assertEquals("Discard", catalog.byId(effNormal.last().modelId)?.name)

        // Apocalypse switches virtual slot 0 to Sacrifice
        vm.injectTestState { it.copy(gameState = normalGame.copy(gf = 100)) }
        assertEquals("Sacrifice", catalog.byId(vm.effectiveBattleHand(vm.uiState.value).last().modelId)?.name)

        // Stage Blaze Blade + Strength Powder, then deselect Blaze Blade -> Strength Powder must be cleared too!
        vm.injectTestState { it.copy(gameState = normalGame, stagedSlotIds = emptyList()) }
        vm.onBattleCardTap(0) // Blaze Blade
        vm.onBattleCardTap(1) // Strength Powder
        assertEquals(listOf(10, 11), vm.uiState.value.stagedSlotIds)
        vm.onBattleCardTap(0) // Deselect lead Blaze Blade
        assertTrue(vm.uiState.value.stagedSlotIds.isEmpty())
    }

    @Test
    fun `real WatchFieldViewModel plays Hidden Melee Lobby to 3-player Battle and resets to Lobby`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = WatchFieldViewModel(app)
        val registry = ServerAdapterRegistry()
        val peerProfile = ServerProfile.customDogfield(serverUrl, "Local Melee Peer")
        val peer2 = GodFieldClient(registry.createTransport(peerProfile))
        val peer3 = GodFieldClient(registry.createTransport(peerProfile))
        fun pumpMain() {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        try {
            vm.selectServerProfile(peerProfile)
            vm.openRoomPasswordModal()
            assertTrue(vm.uiState.value.showRoomPasswordModal)
            vm.updateRoomPasswordDraft("watch-melee")
            vm.submitRoomPassword()

            val lobbyDeadline = System.currentTimeMillis() + 10_000L
            while ((vm.uiState.value.screen != WatchScreen.LOBBY || vm.uiState.value.roomState == null) &&
                System.currentTimeMillis() < lobbyDeadline
            ) {
                pumpMain()
                delay(40L)
            }
            assertEquals(WatchScreen.LOBBY, vm.uiState.value.screen)
            assertTrue(vm.uiState.value.isRoomOwner)

            // Connect two peer clients to the same Hidden Melee password
            peer2.connect()
            peer2.createOrJoinPrivateRoom("Astra", "watch-melee")
            peer3.connect()
            peer3.createOrJoinPrivateRoom("Kuro", "watch-melee")

            // All 3 enter Solo; host exercises Apocalypse GF, Room Lock, and Shuffle Teams
            vm.toggleLobbyTeam(Team.SOLO)
            peer2.makeEntry(Team.SOLO)
            peer3.makeEntry(Team.SOLO)

            val entriesDeadline = System.currentTimeMillis() + 6_000L
            while ((vm.uiState.value.roomState?.entries?.size ?: 0) < 3 &&
                System.currentTimeMillis() < entriesDeadline
            ) {
                pumpMain()
                delay(40L)
            }
            assertEquals(3, vm.uiState.value.roomState?.entries?.size)
            assertTrue(vm.canShuffleLobbyTeams(vm.uiState.value))
            assertTrue(vm.canStartLobbyGame(vm.uiState.value))

            vm.cycleLobbyTiebreak()
            delay(150L)
            pumpMain()
            assertEquals(150, vm.uiState.value.roomState?.tiebreakGF)
            // Cycle 150 -> null -> 1 -> 50 so 3P match reaches Apocalypse quickly if needed
            repeat(3) {
                vm.cycleLobbyTiebreak()
                delay(100L)
                pumpMain()
            }
            assertEquals(50, vm.uiState.value.roomState?.tiebreakGF)

            vm.toggleLobbyLock()
            delay(150L)
            pumpMain()
            assertTrue(vm.uiState.value.roomState?.isLocked == true)
            vm.toggleLobbyLock()
            delay(150L)
            pumpMain()
            assertEquals(false, vm.uiState.value.roomState?.isLocked)

            // Start 3-player Hidden Melee battle from Lobby
            vm.startLobbyBattle()
            val startDeadline = System.currentTimeMillis() + 10_000L
            while (vm.uiState.value.screen != WatchScreen.BATTLE && System.currentTimeMillis() < startDeadline) {
                pumpMain()
                delay(40L)
            }
            assertEquals(WatchScreen.BATTLE, vm.uiState.value.screen)
            assertTrue(vm.uiState.value.isMelee)
            assertEquals(3, vm.uiState.value.gameState?.players?.size)

            // Verify target picker opens, rotates, and switches target
            vm.openTargetPicker()
            assertTrue(vm.uiState.value.showTargetPicker)
            vm.handleRotary(1)
            vm.handleClick()
            assertEquals(false, vm.uiState.value.showTargetPicker)

            // Run peers until game over
            val roomId = vm.uiState.value.activeRoomId!!
            suspend fun stepPeer(peer: GodFieldClient) {
                val room = peer.fetchRoom(GameMode.PRIVATE, roomId)
                val g = room.game ?: return
                if (g.isOver) return
                val me = g.players.firstOrNull { it.userId == peer.userId } ?: return
                val phase = BattleRules.turnPhaseFor(g, me.id)
                when (phase) {
                    TurnPhase.MY_DEFENSE_TURN -> peer.submitCommand(CommandPayload(itemIds = emptyList()), g.updateCount)
                    TurnPhase.MY_BUY_OFFER -> peer.submitCommand(CommandPayload(bought = false), g.updateCount)
                    TurnPhase.MY_ATTACK_TURN -> {
                        val ctx = com.watchfield.protocol.CommandSelectionContext(
                            mode = com.watchfield.protocol.CommandMode.NORMAL,
                            hasFlashCurse = com.watchfield.protocol.Curse.FLASH in me.curses,
                        )
                        val playable = me.items.firstOrNull { slot ->
                            val d = catalog.byId(slot.effectiveModelId()) ?: return@firstOrNull false
                            d.ability != "exchange" &&
                                BattleRules.canApplyCommand(emptyList(), d, ctx.copy(candidateUsedOverlay = slot.used)) &&
                                BattleRules.validateItemAction(listOf(d), me.mp, com.watchfield.protocol.CommandMode.NORMAL, hasWeaponsInHand = false) == null
                        }
                        val target = g.players.firstOrNull { !it.dead && it.id != me.id }
                        if (playable != null) {
                            val d = catalog.requireById(playable.effectiveModelId())
                            val needsTarget = d.isDirectTargetCommand() || d.ability == "atkBy2xMP"
                            peer.submitCommand(
                                CommandPayload(
                                    itemIds = listOf(playable.id),
                                    targetPlayerId = if (needsTarget) target?.id else null,
                                ),
                                g.updateCount,
                            )
                        } else {
                            peer.submitCommand(CommandPayload(itemIds = emptyList()), g.updateCount)
                        }
                    }
                    else -> Unit
                }
            }

            var steps = 0
            val gameDeadline = System.currentTimeMillis() + 60_000L
            while (System.currentTimeMillis() < gameDeadline && steps < 400) {
                pumpMain()
                val s = vm.uiState.value
                assertNull("Unexpected errorBanner: ${s.errorBanner}", s.errorBanner)

                if (s.playback != null) {
                    assertTrue(vm.skipPlayback())
                    pumpMain()
                    delay(20L)
                    continue
                }
                if (s.isSubmittingCommand) {
                    delay(30L)
                    continue
                }
                if (s.buyOfferModal != null) {
                    vm.handleClick()
                    pumpMain()
                    delay(50L)
                    steps++
                    continue
                }
                if (s.exchangeModal != null) {
                    vm.handleRotary(2)
                    vm.handleClick()
                    pumpMain()
                    delay(50L)
                    steps++
                    continue
                }
                if (s.turnPhase == TurnPhase.GAME_OVER) {
                    break
                }
                if (s.turnPhase == TurnPhase.MY_DEFENSE_TURN) {
                    val hand = s.myPlayer?.items.orEmpty()
                    val playableIdx = hand.indexOfFirst { vm.isSlotPlayable(s, it) }
                    if (playableIdx >= 0) vm.onBattleCardTap(playableIdx)
                    vm.onBattleTopHalfTap()
                    pumpMain()
                    delay(60L)
                    steps++
                    continue
                }
                if (s.turnPhase == TurnPhase.MY_ATTACK_TURN) {
                    val hand = s.myPlayer?.items.orEmpty()
                    val playableIdx = hand.indexOfFirst { vm.isSlotPlayable(s, it) }
                    if (playableIdx >= 0) {
                        vm.onBattleCardTap(playableIdx)
                        if (vm.uiState.value.exchangeModal != null) {
                            vm.handleRotary(2)
                            vm.handleClick()
                        } else {
                            val s2 = vm.uiState.value
                            val secondIdx = s2.myPlayer?.items.orEmpty().indexOfFirst {
                                it.id !in s2.stagedSlotIds && vm.isSlotPlayable(s2, it)
                            }
                            if (secondIdx >= 0) vm.onBattleCardTap(secondIdx)
                            vm.onBattleTopHalfTap()
                        }
                    } else if (vm.canPray(s)) {
                        val passIdx = vm.passActionIndex(s)
                        vm.injectTestState { it.copy(handFocusIndex = passIdx) }
                        vm.handleClick()
                    }
                    pumpMain()
                    delay(60L)
                    steps++
                    continue
                }
                runCatching { stepPeer(peer2) }
                runCatching { stepPeer(peer3) }
                delay(50L)
            }
            assertEquals(TurnPhase.GAME_OVER, vm.uiState.value.turnPhase)
            assertNull(vm.uiState.value.errorBanner)

            // Owner resets game back to Hidden Melee Lobby
            vm.finishPrivateBattle()
            val resetDeadline = System.currentTimeMillis() + 6_000L
            while (vm.uiState.value.screen != WatchScreen.LOBBY && System.currentTimeMillis() < resetDeadline) {
                pumpMain()
                delay(40L)
            }
            assertEquals(WatchScreen.LOBBY, vm.uiState.value.screen)
        } finally {
            runCatching { peer2.leaveRoom(); peer2.close() }
            runCatching { peer3.leaveRoom(); peer3.close() }
            vm.leaveCurrentRoom()
            pumpMain()
        }
    }

    @Test
    fun `real WatchFieldViewModel starts custom Training with 2 bots and null Apocalypse GF`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = WatchFieldViewModel(app)
        fun pumpMain() {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        try {
            vm.selectServerProfile(ServerProfile.customDogfield(serverUrl, "Local Training Test"))
            vm.openTrainingSetup()
            vm.adjustTrainingBotCount(+1) // 2 Bots -> 3 Players
            vm.cycleTrainingTiebreak() // 100 -> 150
            vm.cycleTrainingTiebreak() // 150 -> null (None)
            assertEquals(2, vm.uiState.value.trainingBotCount)
            assertNull(vm.uiState.value.trainingTiebreakGF)
            vm.startCustomTraining()

            val startDeadline = System.currentTimeMillis() + 10_000L
            while (vm.uiState.value.screen != WatchScreen.BATTLE && System.currentTimeMillis() < startDeadline) {
                pumpMain()
                delay(40L)
            }
            assertEquals(WatchScreen.BATTLE, vm.uiState.value.screen)
            assertEquals(3, vm.uiState.value.gameState?.players?.size)
            assertNull(vm.uiState.value.gameState?.tiebreakGF)

            // Verify enemy hands are NEVER exposed in WatchFieldUiState
            val myId = vm.uiState.value.myPlayer?.id
            assertTrue(vm.uiState.value.opponent?.items.orEmpty().isEmpty())
            assertTrue(
                vm.uiState.value.gameState?.players
                    ?.filter { it.id != myId }
                    ?.all { it.items.isEmpty() } == true,
            )

            // Verify Target Picker works in 1v1/Training and includes Self + Rivals
            vm.openTargetPicker()
            assertTrue(vm.uiState.value.showTargetPicker)
            assertEquals(myId, vm.uiState.value.targetPickerPlayers.first().id)
            vm.selectTarget(myId!!)
            assertTrue(!vm.uiState.value.showTargetPicker)
            assertEquals(myId, vm.uiState.value.explicitTargetPlayerId)
        } finally {
            vm.leaveCurrentRoom()
            pumpMain()
        }
    }
}
