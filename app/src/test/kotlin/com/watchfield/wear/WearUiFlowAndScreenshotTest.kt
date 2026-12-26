package com.watchfield.wear

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import com.watchfield.protocol.AttackCommand
import com.watchfield.protocol.BattleEvent
import com.watchfield.protocol.BattleRules
import com.watchfield.protocol.Curse
import com.watchfield.protocol.GameMode
import com.watchfield.protocol.GameState
import com.watchfield.protocol.Guardian
import com.watchfield.protocol.ItemCatalog
import com.watchfield.protocol.ItemElement
import com.watchfield.protocol.ItemSlot
import com.watchfield.protocol.PlayerStatus
import com.watchfield.protocol.RoomPlayer
import com.watchfield.protocol.RoomState
import com.watchfield.protocol.RoomUser
import com.watchfield.protocol.ServerKind
import com.watchfield.protocol.Team
import com.watchfield.protocol.TurnPhase
import com.watchfield.protocol.UserCounts
import com.watchfield.wear.state.ApocalypsePickerTarget
import com.watchfield.wear.state.BattleLogEntry
import com.watchfield.wear.state.BattlePlaybackState
import com.watchfield.wear.state.BuyOfferModalState
import com.watchfield.wear.state.ExchangeFocus
import com.watchfield.wear.state.ExchangeModalState
import com.watchfield.wear.state.GameOverOutcome
import com.watchfield.wear.state.PlaybackBannerTone
import com.watchfield.wear.state.WatchFieldViewModel
import com.watchfield.wear.state.WatchScreen
import com.watchfield.wear.ui.CardBadgeContext
import com.watchfield.wear.ui.formatHandCardBadgeVisual
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w214dp-h214dp-round-327dpi")
class WearUiFlowAndScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val catalog = ItemCatalog.default

    private fun viewModel(): WatchFieldViewModel =
        ViewModelProvider(composeRule.activity)[WatchFieldViewModel::class.java]

    private fun itemId(name: String): Int =
        catalog.items.first { it.name == name }.id

    @Test
    fun `royal duel only UI flows and captures all 10 redesigned 438x438 screenshots`() {
        val vm = viewModel()
        composeRule.waitForIdle()

        // 1. HOME (Royal Duel ONLY — no Private / Training modes!)
        assertEquals(ServerKind.GODFIELD_NET, vm.uiState.value.selectedProfile.kind)
        vm.injectTestState {
            it.copy(
                screen = WatchScreen.HOME,
                userCounts = UserCounts(training = 12, privateCount = 18, duel = 1352),
                duelRating = 1642,
                homeFocusIndex = 0,
                errorBanner = null,
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Royal Duel").assertIsDisplayed()
        composeRule.onNodeWithText("Hidden Melee").assertIsDisplayed()
        composeRule.onNodeWithText("Training").assertIsDisplayed()
        composeRule.onNodeWithText("Quick 1v1").assertIsDisplayed()
        captureCircularScreenshot("home_royal_duel.png")

        // Ring rotates Home carousel ONLY through the 3 modes: 0 -> 1 -> 2 -> 0 (never Quick 1v1 or Settings)
        vm.handleRotary(1)
        assertEquals(1, vm.uiState.value.homeFocusIndex)
        assertEquals(1, vm.uiState.value.homeModeIndex)
        vm.handleRotary(1)
        assertEquals(2, vm.uiState.value.homeFocusIndex)
        assertEquals(2, vm.uiState.value.homeModeIndex)
        vm.handleRotary(1)
        assertEquals(0, vm.uiState.value.homeFocusIndex)
        assertEquals(0, vm.uiState.value.homeModeIndex)
        vm.openSettings()
        composeRule.waitForIdle()
        assertEquals(WatchScreen.SETTINGS, vm.uiState.value.screen)
        composeRule.onNodeWithText("Name").assertIsDisplayed()
        composeRule.onNodeWithText("Server").assertIsDisplayed()
        captureCircularScreenshot("settings.png")

        // Verify Name editor modal (index 0), capture screenshot, save & verify persistence
        vm.handleClick() // index 0 = Name -> opens NameEditModal
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.showNameEditor)
        vm.updateNameEditorDraft("SolarWatch")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Save").assertIsDisplayed()
        captureCircularScreenshot("name_editor.png")
        vm.handleRotary(1) // focus Save (index 1)
        vm.handleClick()
        composeRule.waitForIdle()
        assertFalse(vm.uiState.value.showNameEditor)
        assertEquals("SolarWatch", vm.uiState.value.prophetName)

        // Verify Server cycle, Haptics, SFX, Bezel sensitivity toggles
        vm.handleRotary(1) // index 1 = Server
        vm.handleClick() // index 1 = Server -> Emulator Dogfield
        assertEquals(ServerKind.CUSTOM_DOGFIELD, vm.uiState.value.selectedProfile.kind)
        vm.handleRotary(1) // index 2 = Haptics
        val prevHaptics = vm.uiState.value.hapticsEnabled
        vm.handleClick()
        assertEquals(!prevHaptics, vm.uiState.value.hapticsEnabled)
        vm.handleRotary(1) // index 3 = SFX
        val prevSfx = vm.uiState.value.sfxEnabled
        vm.handleClick()
        assertEquals(!prevSfx, vm.uiState.value.sfxEnabled)
        vm.handleRotary(1) // index 4 = Bezel
        vm.handleClick()
        assertEquals("Relaxed", vm.uiState.value.bezelSensitivityLabel)

        // Reset back to godfield.net for remaining screenshots
        vm.handleBack()
        assertEquals(WatchScreen.HOME, vm.uiState.value.screen)

        // 2. MATCHMAKING screen (verify dynamic mode title: Training vs Royal Duel)
        vm.injectTestState {
            it.copy(
                screen = WatchScreen.MATCHMAKING,
                activeMode = GameMode.TRAINING,
                statusBanner = "Starting 2P Training...",
                selectedProfile = com.watchfield.protocol.ServerProfile.GODFIELD_NET,
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Starting 2P Training...").assertIsDisplayed()

        vm.injectTestState {
            it.copy(
                screen = WatchScreen.MATCHMAKING,
                activeMode = GameMode.DUEL,
                statusBanner = "Searching opponent...",
                selectedProfile = com.watchfield.protocol.ServerProfile.GODFIELD_NET,
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Searching opponent...").assertIsDisplayed()
        captureCircularScreenshot("matchmaking.png")

        // 3. BATTLE (Multi-card Attack combo: Blaze Blade + Warrior's Bow + Battle Ball + Boomerang + <Fireball>)
        val attackHand = listOf(
            ItemSlot(1, itemId("Blaze Blade")),
            ItemSlot(2, itemId("Warrior's Bow")),
            ItemSlot(3, itemId("Battle Ball")),
            ItemSlot(4, itemId("Boomerang")),
            ItemSlot(5, itemId("<Fireball>")),
            ItemSlot(6, itemId("Blowgun")),
            ItemSlot(7, itemId("Exchange")),
        )
        val me = PlayerStatus(
            id = 1,
            userId = "u1",
            name = "Prophet",
            hp = 40,
            mp = 10,
            cp = 20,
            guardian = Guardian.NEPTUNE,
            items = attackHand,
        )
        val opp = PlayerStatus(
            id = 2,
            userId = "u2",
            name = "RivalGod",
            hp = 32,
            mp = 8,
            cp = 15,
            curses = setOf(Curse.FOG, Curse.FEVER),
            guardian = Guardian.MARS,
        )
        val attackGame = GameState(
            players = listOf(me, opp),
            gf = 4,
            tiebreakGF = 100,
            attackTurnPlayerId = 1,
            updateCount = 5,
        )
        vm.injectTestState {
            it.copy(
                screen = WatchScreen.BATTLE,
                activeMode = GameMode.DUEL,
                myUserId = "u1",
                gameState = attackGame,
                myPlayer = me,
                opponent = opp,
                turnPhase = TurnPhase.MY_ATTACK_TURN,
                turnDurationMs = 15_000L,
                turnStartedAtMs = System.currentTimeMillis() - 4_000L,
                handFocusIndex = 0,
                stagedSlotIds = emptyList(),
                battleLog = listOf(BattleLogEntry(1, "RivalGod caught Fog")),
                latestEventBanner = "RivalGod caught Fog",
            )
        }
        composeRule.waitForIdle()

        // 1v1 Target Picker pill is ALWAYS shown (includes You + Rival)
        assertTrue(composeRule.onAllNodesWithContentDescription("‹ 2/2").fetchSemanticsNodes().isNotEmpty())
        vm.openTargetPicker()
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.showTargetPicker)
        composeRule.onNodeWithText("You").assertIsDisplayed()
        // Select Self (index 0)
        vm.handleRotary(-1)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Prophet (You)").assertIsDisplayed()
        vm.handleClick()
        assertFalse(vm.uiState.value.showTargetPicker)
        assertEquals(1, vm.uiState.value.explicitTargetPlayerId)
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithContentDescription("‹ You").fetchSemanticsNodes().isNotEmpty())
        // Clear explicit self target back to normal for attack combo screenshot
        vm.injectTestState { it.copy(explicitTargetPlayerId = null) }

        // Holding weapons: Pray and Log orb must NOT be shown!
        assertEquals(0, composeRule.onAllNodesWithText("Pray").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithContentDescription("Log").fetchSemanticsNodes().size)

        // Bottom-half tap selects focused card (Blaze Blade), tapping Exchange (index 6) is blocked because unplayable
        vm.onBattleBottomHalfTap()
        assertEquals(listOf(1), vm.uiState.value.stagedSlotIds)
        vm.onBattleCardTap(6) // Exchange cannot stack onto Blaze Blade
        assertEquals(listOf(1), vm.uiState.value.stagedSlotIds)
        // Bottom-half tap again deselects Blaze Blade; top-half tap with empty selection is a no-op
        vm.onBattleBottomHalfTap()
        assertTrue(vm.uiState.value.stagedSlotIds.isEmpty())
        vm.onBattleTopHalfTap()
        assertTrue(vm.uiState.value.stagedSlotIds.isEmpty())

        // 1st click stages Blaze Blade; ring moves 1 step to Warrior's Bow (index 1; ATK/DEF info is non-selectable)
        vm.handleClick()
        assertEquals(listOf(1), vm.uiState.value.stagedSlotIds)
        vm.handleRotary(1) // focus Warrior's Bow (index 1)
        vm.handleClick()
        assertEquals(listOf(1, 2), vm.uiState.value.stagedSlotIds)
        // Verify ring includes <Fireball> (+ATK) at index 4, Blowgun at index 5, skips Exchange (6),
        // and wraps around from last playable card (Blowgun=5) -> first (Blaze Blade=0) and back!
        vm.handleRotary(2) // index 1 -> 2 (Battle Ball) -> 3 (Boomerang)
        assertEquals(3, vm.uiState.value.handFocusIndex)
        vm.handleRotary(2) // index 3 -> 4 (<Fireball>) -> 5 (Blowgun)
        assertEquals(5, vm.uiState.value.handFocusIndex)
        vm.handleRotary(1) // wraps around from last playable (5) -> first (0 = Blaze Blade)
        assertEquals(0, vm.uiState.value.handFocusIndex)
        vm.handleRotary(-1) // wraps around backwards from first (0) -> last playable (5 = Blowgun)
        assertEquals(5, vm.uiState.value.handFocusIndex)

        // Verify dual ATK+DEF card (Sword Shield) badge switches between ATK10 and DEF10
        val swordShield = catalog.requireById(itemId("Sword Shield"))
        assertEquals("ATK10", formatHandCardBadgeVisual(swordShield, CardBadgeContext(isDefending = false, isPlayable = true))?.text)
        assertEquals("DEF10", formatHandCardBadgeVisual(swordShield, CardBadgeContext(isDefending = true, isPlayable = true))?.text)
        assertEquals(
            com.watchfield.protocol.ItemElement.WATER,
            BattleRules.getSharedElement(listOf(catalog.requireById(itemId("Ice Armor")), catalog.requireById(itemId("Ice Shield")))),
        )
        // Stage 3 more cards to verify 5-card shingled deck (Fire ATK19)
        vm.injectTestState { it.copy(stagedSlotIds = listOf(1, 2, 3, 4, 5), handFocusIndex = 5) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ATK19").assertIsDisplayed()
        captureCircularScreenshot("battle_attack.png")

        // Top-half tap submits staged cards (in-flight, cleared, or errorBanner if no server in unit test)
        vm.onBattleTopHalfTap()
        val afterTap = vm.uiState.value
        assertTrue(afterTap.isSubmittingCommand || afterTap.stagedSlotIds.isEmpty() || afterTap.errorBanner != null)

        // 4. BATTLE (Multi-card Defend: 5 incoming Fire cards vs stacked Water armors + dual Sword Shield + unplayable weapon!)
        val defendHand = listOf(
            ItemSlot(11, itemId("Ice Armor")),
            ItemSlot(12, itemId("Ice Shield")),
            ItemSlot(13, itemId("Ice Helm")),
            ItemSlot(14, itemId("Sword Shield")),
            ItemSlot(15, itemId("Super Mirror")),
            ItemSlot(16, itemId("Blaze Blade")),
        )
        val meDefend = me.copy(guardian = Guardian.NEPTUNE, items = defendHand)
        val defendGame = GameState(
            players = listOf(meDefend, opp),
            gf = 5,
            tiebreakGF = 100,
            attackTurnPlayerId = 2,
            attack = AttackCommand(
                playerId = 2,
                itemModelIds = listOf(
                    itemId("Blaze Blade"),
                    itemId("Warrior's Bow"),
                    itemId("Battle Ball"),
                    itemId("Boomerang"),
                    itemId("<Fireball>"),
                ),
                attack = 0,
                targetPlayerId = 1,
            ),
            updateCount = 6,
        )
        vm.injectTestState {
            it.copy(
                activeMode = GameMode.TRAINING,
                gameState = defendGame,
                myPlayer = meDefend,
                turnPhase = TurnPhase.MY_DEFENSE_TURN,
                turnDurationMs = 0L,
                turnStartedAtMs = 0L,
                stagedSlotIds = listOf(11, 12, 13, 14),
                isSubmittingCommand = false,
                handFocusIndex = 4, // Sword Shield (DEF10!)
                errorBanner = null,
            )
        }
        composeRule.waitForIdle()
        // Forgive is NOT focusable via ring on defense (top-half tap handles Forgive)
        assertFalse(vm.passActionIndex(vm.uiState.value) in vm.focusableBattleIndices(vm.uiState.value))
        // Unplayable weapon (index 5 = Blaze Blade) cannot be tapped/selected on defense
        vm.onBattleCardTap(5)
        assertEquals(listOf(11, 12, 13, 14), vm.uiState.value.stagedSlotIds)
        composeRule.onNodeWithText("ATK19").assertIsDisplayed()
        composeRule.onNodeWithText("DEF25").assertIsDisplayed()
        captureCircularScreenshot("battle_defend.png")

        // Capture Forgive state (wider non-selectable Forgive pill) and verify top-half tap triggers Forgive
        vm.injectTestState { it.copy(stagedSlotIds = emptyList(), handFocusIndex = 0) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Forgive").assertIsDisplayed()
        captureCircularScreenshot("battle_defend_forgive.png")
        vm.onBattleTopHalfTap()
        assertTrue(vm.uiState.value.stagedSlotIds.isEmpty())
        vm.injectTestState { it.copy(errorBanner = null) }

        // 5. BATTLE (Apocalypse — no weapons in hand, so Pray IS legal and shown!)
        val noWeaponHand = listOf(
            ItemSlot(21, itemId("Ice Armor")),
            ItemSlot(22, itemId("Super Mirror")),
            ItemSlot(23, itemId("Exchange")),
        )
        val meNoWeapons = me.copy(hp = 9, curses = setOf(Curse.HELL), items = noWeaponHand)
        val apocGame = GameState(
            players = listOf(meNoWeapons, opp.copy(hp = 12)),
            gf = 102,
            tiebreakGF = 100,
            attackTurnPlayerId = 1,
            updateCount = 20,
        )
        vm.injectTestState {
            it.copy(
                gameState = apocGame,
                myPlayer = meNoWeapons,
                opponent = opp.copy(hp = 12),
                turnPhase = TurnPhase.MY_ATTACK_TURN,
                stagedSlotIds = emptyList(),
                handFocusIndex = 0, // Ice Armor SpeechBubble + Pray
                latestEventBanner = "Devils are coming!",
            )
        }
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.isApocalypse)
        composeRule.onNodeWithText("Pray").assertIsDisplayed()
        captureCircularScreenshot("battle_apocalypse.png")

        // 5b. PLAYBACK IN-BETWEEN CLASH: startGame 1-by-1 gift dealing, reflect lane swap, & battle_playback.png
        val startRoom = RoomState(
            game = GameState(
                players = listOf(me.copy(items = listOf(ItemSlot(1, itemId("Blaze Blade")), ItemSlot(2, itemId("Ice Armor")))), opp),
                gf = 1,
                tiebreakGF = 100,
                attackTurnPlayerId = 1,
                events = listOf(
                    BattleEvent(action = "startGame"),
                    BattleEvent(action = "gift", playerId = 1, item = ItemSlot(1, itemId("Blaze Blade"))),
                    BattleEvent(action = "gift", playerId = 2, item = ItemSlot(2, itemId("Punch"))),
                    BattleEvent(action = "gift", playerId = 1, item = ItemSlot(3, itemId("Ice Armor"))),
                    BattleEvent(action = "advanceGF", playerId = 1),
                ),
                updateCount = 1,
            ),
        )
        val startFrames = vm.buildPlaybackSteps(startRoom, prevMe = null, prevOpp = null, prevGame = null)
        assertEquals(3, startFrames.size) // startGame + 2 player gifts
        assertEquals("Let the Battle Begin!", startFrames[0].playback.popupTitle)
        assertEquals(0, startFrames[0].displayMe?.items?.size)
        assertEquals(1, startFrames[1].displayMe?.items?.size)
        assertEquals(0, startFrames[1].focusHandIndex)
        assertEquals(260L, startFrames[1].playback.durationMs)
        assertEquals(2, startFrames[2].displayMe?.items?.size)
        assertEquals(1, startFrames[2].focusHandIndex)

        // Reflect swaps attackerId so subsequent Forgive renders on the right side (South Lane)
        val reflectRoom = RoomState(
            game = GameState(
                players = listOf(me, opp),
                gf = 6,
                tiebreakGF = 100,
                attackTurnPlayerId = 1,
                events = listOf(
                    BattleEvent(action = "useAttackItems", items = listOf(ItemSlot(101, itemId("Blaze Blade")))),
                    BattleEvent(action = "setTargetPlayer", playerId = 2),
                    BattleEvent(action = "useDefenseItems", items = listOf(ItemSlot(102, itemId("Super Mirror")))),
                    BattleEvent(action = "reflect"),
                    BattleEvent(action = "useDefenseItems", items = emptyList()),
                ),
                updateCount = 7,
            ),
        )
        val reflectFrames = vm.buildPlaybackSteps(reflectRoom, prevMe = me, prevOpp = opp, prevGame = attackGame)
        assertEquals("Reflected!", reflectFrames[2].playback.popupTitle)
        assertEquals("Forgive", reflectFrames[3].playback.defenseLabel)
        assertTrue(reflectFrames[3].playback.attackerIsEnemy)

        val playbackRoom = RoomState(
            game = GameState(
                players = listOf(meDefend.copy(hp = 28), opp),
                gf = 6,
                tiebreakGF = 100,
                attackTurnPlayerId = 2,
                events = listOf(
                    BattleEvent(action = "useAttackItems", items = listOf(ItemSlot(101, itemId("Blaze Blade")), ItemSlot(102, itemId("Warrior's Bow")))),
                    BattleEvent(action = "setTargetPlayer", playerId = 1),
                    BattleEvent(action = "useDefenseItems", items = listOf(ItemSlot(11, itemId("Ice Armor")))),
                    BattleEvent(action = "hit"),
                    BattleEvent(action = "dealDamage", playerId = 1, damage = 12),
                ),
                updateCount = 7,
            ),
        )
        val frames = vm.buildPlaybackSteps(playbackRoom, prevMe = meDefend, prevOpp = opp, prevGame = defendGame)
        assertEquals(4, frames.size)
        assertEquals("ATK10", frames[0].playback.attackLabel)
        assertEquals("DEF6", frames[1].playback.defenseLabel)
        assertEquals("Hit!", frames[2].playback.popupTitle)
        assertEquals("12 damage", frames[3].playback.popupTitle)
        assertEquals(28, frames[3].displayMe?.hp)
        assertTrue(frames[0].playback.durationMs >= 1000L)
        assertTrue(frames[3].playback.durationMs >= 1200L)

        // Verify infocard does NOT flash while submitting command before playback begins
        vm.injectTestState {
            it.copy(
                turnPhase = TurnPhase.MY_ATTACK_TURN,
                stagedSlotIds = emptyList(),
                isSubmittingCommand = true,
                playback = null,
            )
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("Ice Armor").fetchSemanticsNodes().size)
        vm.injectTestState { it.copy(isSubmittingCommand = false) }

        vm.injectTestState {
            it.copy(
                myPlayer = frames[3].displayMe,
                opponent = frames[3].displayOpp,
                playback = frames[3].playback,
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("12 damage").assertIsDisplayed()
        captureCircularScreenshot("battle_playback.png")
        vm.injectTestState { it.copy(playback = null) }

        // 6. EXCHANGE Modal: ring + click adjusts MP & conserves HP+MP+CP
        vm.injectTestState {
            it.copy(
                exchangeModal = ExchangeModalState(
                    exchangeSlotId = 5,
                    baseHp = 40,
                    baseMp = 10,
                    baseCp = 20,
                    draftHp = 40,
                    draftMp = 10,
                    draftCp = 20,
                    focus = ExchangeFocus.MP,
                    isAdjusting = false,
                ),
            )
        }
        vm.handleClick()
        vm.handleRotary(3)
        vm.adjustExchangeStat(ExchangeFocus.MP, +1)
        vm.adjustExchangeStat(ExchangeFocus.MP, -1)
        val em = vm.uiState.value.exchangeModal!!
        assertTrue(em.isAdjusting)
        assertEquals(37, em.draftHp)
        assertEquals(13, em.draftMp)
        assertEquals(20, em.draftCp)
        composeRule.waitForIdle()
        captureCircularScreenshot("exchange_modal.png")

        // 6b. ALL COMBINED CURSES SHOWCASE (1 Disease + Fog + Flash + Dream + Darkcloud + Guardian on BOTH players)
        val allCursesMe = meDefend.copy(
            guardian = Guardian.NEPTUNE,
            curses = setOf(Curse.HELL, Curse.FOG, Curse.FLASH, Curse.DREAM, Curse.DARKCLOUD),
        )
        val allCursesOpp = opp.copy(
            guardian = Guardian.MARS,
            curses = setOf(Curse.HEAVEN, Curse.FOG, Curse.FLASH, Curse.DREAM, Curse.DARKCLOUD),
        )
        vm.injectTestState {
            it.copy(
                exchangeModal = null,
                myPlayer = allCursesMe,
                opponent = allCursesOpp,
                gameState = defendGame.copy(players = listOf(allCursesMe, allCursesOpp)),
                turnPhase = TurnPhase.MY_DEFENSE_TURN,
                stagedSlotIds = listOf(11, 12, 13, 14),
                handFocusIndex = 4,
            )
        }
        composeRule.waitForIdle()
        captureCircularScreenshot("battle_all_curses.png")

        // 7. BUY OFFER Modal & Enemy Buy/Decline Playback
        val buyOfferRoom = RoomState(
            game = GameState(
                players = listOf(me, opp),
                gf = 7,
                tiebreakGF = 100,
                attackTurnPlayerId = 2,
                events = listOf(
                    BattleEvent(action = "useAttackItems", items = listOf(ItemSlot(201, itemId("Buy")))),
                    BattleEvent(action = "setTargetPlayer", playerId = 1),
                    BattleEvent(action = "buy", item = ItemSlot(202, itemId("God Sword"))),
                ),
                updateCount = 8,
            ),
        )
        val offerFrames = vm.buildPlaybackSteps(buyOfferRoom, prevMe = me, prevOpp = opp, prevGame = null)
        assertEquals(2, offerFrames.size)
        assertEquals("Offer", offerFrames[1].playback.popupTitle)
        assertEquals(listOf("God Sword"), offerFrames[1].playback.defenseDefs.map { it.name })
        assertTrue(offerFrames[1].playback.defenseLabel?.contains("God Sword") == true)
        assertTrue(offerFrames[1].playback.defenseLabel?.contains("$30") == true)

        val enemyBoughtRoom = RoomState(
            game = GameState(
                players = listOf(me, opp),
                gf = 8,
                tiebreakGF = 100,
                attackTurnPlayerId = 2,
                events = listOf(
                    BattleEvent(action = "useAttackItems", items = listOf(ItemSlot(201, itemId("Buy")))),
                    BattleEvent(action = "setTargetPlayer", playerId = 1),
                    BattleEvent(action = "setBought", bought = true, item = ItemSlot(202, itemId("God Sword"))),
                ),
                updateCount = 9,
            ),
        )
        val boughtFrames = vm.buildPlaybackSteps(enemyBoughtRoom, prevMe = me, prevOpp = opp.copy(cp = 35), prevGame = null)
        assertEquals(2, boughtFrames.size)
        assertEquals("Bought!", boughtFrames[1].playback.popupTitle)
        assertEquals(listOf("God Sword"), boughtFrames[1].playback.defenseDefs.map { it.name })
        assertEquals(5, boughtFrames[1].displayOpp?.cp)
        assertEquals(50, boughtFrames[1].displayMe?.cp)

        val enemyDeclinedRoom = RoomState(
            game = GameState(
                players = listOf(me, opp),
                gf = 8,
                tiebreakGF = 100,
                attackTurnPlayerId = 2,
                events = listOf(
                    BattleEvent(action = "setBought", bought = false, item = ItemSlot(202, itemId("God Sword"))),
                ),
                updateCount = 10,
            ),
        )
        val declinedFrames = vm.buildPlaybackSteps(enemyDeclinedRoom, prevMe = me, prevOpp = opp, prevGame = null)
        assertEquals("Do NOT Buy", declinedFrames.first().playback.popupTitle)
        assertEquals(listOf("God Sword"), declinedFrames.first().playback.defenseDefs.map { it.name })

        vm.injectTestState {
            it.copy(
                exchangeModal = null,
                myPlayer = boughtFrames[1].displayMe,
                opponent = boughtFrames[1].displayOpp,
                playback = boughtFrames[1].playback,
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Bought!").assertIsDisplayed()
        captureCircularScreenshot("battle_enemy_buy.png")

        vm.injectTestState {
            it.copy(
                playback = null,
                buyOfferModal = BuyOfferModalState(
                    offeredItem = catalog.requireById(itemId("God Sword")),
                    myCp = 35,
                    focusBuy = true,
                ),
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Buy").assertIsDisplayed()
        composeRule.onNodeWithText("Do NOT Buy").assertIsDisplayed()
        captureCircularScreenshot("trade_modal.png")

        // Verify Exchange tap-to-scroll (MP -> $ stays in scroll mode!)
        val exMe = me.copy(hp = 30, mp = 10, cp = 10, items = listOf(ItemSlot(7, itemId("Exchange"))))
        vm.injectTestState {
            it.copy(
                buyOfferModal = null,
                myPlayer = exMe,
                turnPhase = TurnPhase.MY_ATTACK_TURN,
                stagedSlotIds = emptyList(),
                exchangeModal = ExchangeModalState(
                    exchangeSlotId = 7,
                    baseHp = 30,
                    baseMp = 10,
                    baseCp = 10,
                    draftHp = 30,
                    draftMp = 10,
                    draftCp = 10,
                ),
            )
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithContentDescription("MP")[0].performClick()
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.exchangeModal?.isAdjusting == true)
        assertEquals(ExchangeFocus.MP, vm.uiState.value.exchangeModal?.focus)
        vm.handleRotary(+2)
        assertEquals(12, vm.uiState.value.exchangeModal?.draftMp)
        assertEquals(28, vm.uiState.value.exchangeModal?.draftHp)
        // Switching directly to Money ($) keeps wheel scrolling active
        composeRule.onAllNodesWithContentDescription("Money")[0].performClick()
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.exchangeModal?.isAdjusting == true)
        assertEquals(ExchangeFocus.CP, vm.uiState.value.exchangeModal?.focus)
        vm.handleRotary(+3)
        assertEquals(13, vm.uiState.value.exchangeModal?.draftCp)
        assertEquals(25, vm.uiState.value.exchangeModal?.draftHp)
        composeRule.waitForIdle()
        captureCircularScreenshot("exchange_modal.png")
        vm.cancelExchange()
        assertEquals(null, vm.uiState.value.exchangeModal)

        // Verify enemy cards privacy: applyRoomSnapshot strips enemy hand, and Fog hides enemy self-buff cards
        val enemyWithHand = opp.copy(items = listOf(ItemSlot(99, itemId("God Sword"))))
        val meFogged = me.copy(curses = setOf(Curse.FOG))
        vm.applyRoomSnapshot(
            RoomState(
                game = GameState(
                    players = listOf(meFogged, enemyWithHand),
                    gf = 6,
                    attackTurnPlayerId = 2,
                    updateCount = 7,
                ),
            ),
        )
        assertTrue(vm.uiState.value.opponent?.items.orEmpty().isEmpty())
        assertTrue(vm.uiState.value.gameState?.players?.first { it.id == 2 }?.items.orEmpty().isEmpty())
        val boostHpCardId = catalog.items.first { it.ability == "boostHP" && it.category != com.watchfield.protocol.Category.MIRACLES }.id
        val fogHideFrames = vm.buildPlaybackSteps(
            RoomState(
                game = GameState(
                    players = listOf(meFogged, enemyWithHand.copy(hp = 42)),
                    gf = 6,
                    attackTurnPlayerId = 2,
                    events = listOf(
                        BattleEvent(action = "useAttackItems", items = listOf(ItemSlot(99, boostHpCardId))),
                        BattleEvent(action = "boostHP", playerId = 2, hp = 10),
                    ),
                    updateCount = 8,
                ),
            ),
            prevMe = meFogged,
            prevOpp = enemyWithHand.copy(items = emptyList()),
            prevGame = vm.uiState.value.gameState,
        )
        assertTrue(fogHideFrames.isNotEmpty())
        assertTrue(fogHideFrames.all { it.playback.hideEnemyAttackCards && it.playback.attackDefs.isEmpty() })

        // 8. BATTLE LOG Overlay
        vm.injectTestState {
            it.copy(
                buyOfferModal = null,
                showBattleLog = true,
                battleLog = listOf(
                    BattleLogEntry(1, "Prophet used Blaze Blade"),
                    BattleLogEntry(2, "RivalGod blocked!"),
                    BattleLogEntry(3, "RivalGod caught Fog"),
                    BattleLogEntry(4, "Devils are coming!"),
                ),
                battleLogScrollIndex = 0,
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Oracle Log").assertIsDisplayed()
        captureCircularScreenshot("battle_log.png")

        // 9. LEAVE CONFIRM Overlay
        vm.injectTestState {
            it.copy(
                showBattleLog = false,
                showLeaveConfirm = true,
                leaveConfirmStayFocused = true,
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Abandon the Battle").assertIsDisplayed()
        captureCircularScreenshot("leave_confirm.png")

        // Clean sanity check: Back closes Leave Confirm
        assertTrue(vm.handleBack())
        assertFalse(vm.uiState.value.showLeaveConfirm)

        // 10. HIDDEN MELEE MODE (9-player Battle, Concept 2D Target Picker with Teams, Third-Party Clash, Password & Lobby)
        val meleeRivals = listOf(
            opp.copy(team = Team.TEAM2),
            PlayerStatus(3, "u3", "Astra", team = Team.TEAM1, hp = 18, mp = 14, cp = 9, guardian = Guardian.VENUS, curses = setOf(Curse.HELL, Curse.DARKCLOUD)),
            PlayerStatus(4, "u4", "Kuro", team = Team.TEAM2, hp = 45, mp = 4, cp = 34, curses = setOf(Curse.DREAM)),
            PlayerStatus(5, "u5", "Nyx", team = Team.TEAM3, hp = 11, mp = 19, cp = 6, guardian = Guardian.PLUTO, curses = setOf(Curse.HEAVEN, Curse.FOG)),
            PlayerStatus(6, "u6", "Solis", team = Team.TEAM3, hp = 27, mp = 11, cp = 22),
            PlayerStatus(7, "u7", "Vex", team = Team.TEAM4, hp = 0, mp = 0, cp = 0, dead = true),
            PlayerStatus(8, "u8", "Mina", team = Team.TEAM4, hp = 36, mp = 9, cp = 18, guardian = Guardian.EARTH, curses = setOf(Curse.COLD)),
            PlayerStatus(9, "u9", "Zed", team = Team.TEAM2, hp = 0, mp = 0, cp = 0, dead = true),
        )
        val meleePlayers = listOf(meDefend.copy(team = Team.TEAM1)) + meleeRivals
        val meleeGame = defendGame.copy(players = meleePlayers)
        vm.injectTestState {
            it.copy(
                showLeaveConfirm = false,
                activeMode = GameMode.PRIVATE,
                gameState = meleeGame,
                myPlayer = meDefend.copy(team = Team.TEAM1),
                opponent = meleeRivals.first(),
                selectedTargetPlayerId = 2,
                turnPhase = TurnPhase.MY_DEFENSE_TURN,
                stagedSlotIds = listOf(11, 12, 13, 14),
                handFocusIndex = 0,
            )
        }
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.isMelee)
        captureCircularScreenshot("melee_battle.png")

        // Open Concept 2D Target Picker (Prophet (You) + RivalGod + Team 1 ally Astra + Team 2 Kuro)
        vm.openTargetPicker()
        vm.handleRotary(1) // Focus Astra (ally, index 2)
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.showTargetPicker)
        composeRule.onNodeWithText("Astra").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithContentDescription("Ally").fetchSemanticsNodes().size)
        assertTrue(composeRule.onAllNodesWithContentDescription("Target").fetchSemanticsNodes().isNotEmpty())
        captureCircularScreenshot("melee_target_picker.png")

        // Selecting ally (or self) is allowed for heals/MP/buffs; rotate to Kuro (Team 2) and select
        vm.handleClick()
        assertFalse(vm.uiState.value.showTargetPicker)
        assertEquals(3, vm.uiState.value.explicitTargetPlayerId)
        vm.openTargetPicker()
        vm.handleRotary(1) // Focus Kuro (index 3)
        vm.handleClick()
        assertFalse(vm.uiState.value.showTargetPicker)
        assertEquals(4, vm.uiState.value.selectedTargetPlayerId)

        // Third-party clash playback: RivalGod attacks Astra while You watch from 6 o'clock
        val thirdPartyRoom = RoomState(
            game = meleeGame.copy(
                events = listOf(
                    BattleEvent(action = "useAttackItems", items = listOf(ItemSlot(301, itemId("Blaze Blade")), ItemSlot(302, itemId("Warrior's Bow")))),
                    BattleEvent(action = "setTargetPlayer", playerId = 3),
                    BattleEvent(action = "useDefenseItems", items = listOf(ItemSlot(303, itemId("Ice Armor")))),
                    BattleEvent(action = "hit"),
                    BattleEvent(action = "dealDamage", playerId = 3, damage = 4),
                ),
                updateCount = 12,
            ),
        )
        val tpFrames = vm.buildPlaybackSteps(thirdPartyRoom, prevMe = meDefend.copy(team = Team.TEAM1), prevOpp = meleeRivals.first(), prevGame = meleeGame)
        val dmgFrame = tpFrames.last()
        assertTrue(dmgFrame.playback.isThirdPartyClash)
        assertEquals("Astra", dmgFrame.playback.thirdPartyDefender?.name)
        assertEquals(14, dmgFrame.playback.thirdPartyDefender?.hp)
        assertEquals(Guardian.VENUS, dmgFrame.playback.thirdPartyDefenderGuardian)
        assertEquals(setOf(Curse.HELL, Curse.DARKCLOUD), dmgFrame.playback.thirdPartyDefenderCurses)
        vm.injectTestState {
            it.copy(
                myPlayer = dmgFrame.displayMe,
                opponent = dmgFrame.displayOpp,
                playback = dmgFrame.playback,
            )
        }
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithContentDescription("Astra HP 14 MP 14 \$9").fetchSemanticsNodes().isNotEmpty())
        captureCircularScreenshot("melee_third_party_clash.png")

        // 10b. TRAINING SETUP MODAL (Dome Cancel/Start, Apocalypse button, big Bot stepper) + APOCALYPSE PICKER
        vm.injectTestState {
            it.copy(
                playback = null,
                screen = WatchScreen.HOME,
                showTrainingSetup = true,
                trainingBotCount = 1,
                trainingTiebreakGF = 100,
                trainingSetupFocusIndex = 1,
                errorBanner = null,
            )
        }
        vm.handleRotary(+2) // Wheel locked directly to bots: 1 -> 3 Bots
        assertEquals(3, vm.uiState.value.trainingBotCount)
        vm.handleRotary(-1) // 3 -> 2 Bots
        assertEquals(2, vm.uiState.value.trainingBotCount)
        vm.handleRotary(+1) // 2 -> 3 Bots
        vm.cycleTrainingTiebreak() // 100 -> 150
        composeRule.waitForIdle()
        composeRule.onNodeWithText("3 Bots").assertIsDisplayed()
        composeRule.onNodeWithText("G.F.150").assertIsDisplayed()
        captureCircularScreenshot("training_setup.png")

        // Open Apocalypse Picker modal, capture screenshot, select None via rotary + click
        vm.openApocalypsePicker(ApocalypsePickerTarget.TRAINING)
        composeRule.waitForIdle()
        assertEquals(ApocalypsePickerTarget.TRAINING, vm.uiState.value.apocalypsePickerTarget)
        composeRule.onNodeWithText("None").assertIsDisplayed()
        captureCircularScreenshot("apocalypse_picker.png")
        vm.handleRotary(1) // 150 (idx 4) -> None (idx 5)
        vm.handleClick()
        composeRule.waitForIdle()
        assertEquals(null, vm.uiState.value.apocalypsePickerTarget)
        assertEquals(null, vm.uiState.value.trainingTiebreakGF)
        composeRule.onNodeWithText("None").assertIsDisplayed()

        // 11. HIDDEN MELEE PASSWORD MODAL
        vm.injectTestState {
            it.copy(
                showTrainingSetup = false,
                screen = WatchScreen.HOME,
                showRoomPasswordModal = true,
                roomPasswordDraft = "godfield-77",
                roomPasswordFocusIndex = 1,
                errorBanner = null,
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Room Password").assertIsDisplayed()
        composeRule.onNodeWithText("Chant").assertIsDisplayed()
        captureCircularScreenshot("hidden_melee_password.png")

        // 12. HIDDEN MELEE LOBBY SCREEN (Host Team 6P, Host Solo 9P, Guest view)
        val teamLobbyUsers = listOf(
            RoomUser("u1", "SolarWatch"),
            RoomUser("u2", "Astra"),
            RoomUser("u3", "Kuro"),
            RoomUser("u4", "Nyx"),
            RoomUser("u5", "Solis"),
            RoomUser("u6", "Mina"),
            RoomUser("u7", "Vex"),
        )
        val teamLobbyEntries = listOf(
            RoomPlayer("u1", Team.TEAM1),
            RoomPlayer("u2", Team.TEAM1),
            RoomPlayer("u3", Team.TEAM2),
            RoomPlayer("u4", Team.TEAM2),
            RoomPlayer("u5", Team.TEAM3),
            RoomPlayer("u6", Team.TEAM3),
        )
        vm.injectTestState {
            it.copy(
                showRoomPasswordModal = false,
                screen = WatchScreen.LOBBY,
                activeMode = GameMode.PRIVATE,
                myUserId = "u1",
                activeRoomPassword = "godfield-77",
                lobbyFocusIndex = 8,
                roomState = RoomState(
                    users = teamLobbyUsers,
                    entries = teamLobbyEntries,
                    tiebreakGF = 100,
                    isLocked = false,
                ),
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Start Battle").assertIsDisplayed()
        composeRule.onNodeWithText("Shuffle").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithContentDescription("Open").fetchSemanticsNodes().isNotEmpty())
        captureCircularScreenshot("hidden_melee_lobby.png")

        val solo9Users = (1..9).map { RoomUser("u$it", if (it == 1) "SolarWatch" else "Prophet$it") }
        val solo9Entries = (1..9).map { RoomPlayer("u$it", Team.SOLO) }
        vm.injectTestState {
            it.copy(
                roomState = RoomState(
                    users = solo9Users,
                    entries = solo9Entries,
                    tiebreakGF = 150,
                    isLocked = true,
                ),
            )
        }
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithContentDescription("Locked").fetchSemanticsNodes().isNotEmpty())
        captureCircularScreenshot("hidden_melee_lobby_solo.png")

        // Guest view: Start Battle, Shuffle, and Lock icon MUST NOT be rendered for non-owners
        vm.injectTestState {
            it.copy(
                myUserId = "u2",
                roomState = RoomState(
                    users = teamLobbyUsers,
                    entries = teamLobbyEntries,
                    tiebreakGF = 100,
                    isLocked = true,
                ),
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Waiting for host...").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Start Battle").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Shuffle").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithContentDescription("Locked").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithContentDescription("Open").fetchSemanticsNodes().size)
        captureCircularScreenshot("hidden_melee_lobby_guest.png")

        // 13. GAME OVER OUTCOME & GUEST TOP-HALF TAP REGRESSION CHECKS
        val deadMeTeam1 = meDefend.copy(team = Team.TEAM1, hp = 0, dead = true)
        val aliveAllyTeam1 = PlayerStatus(3, "u3", "Astra", team = Team.TEAM1, hp = 14)
        val deadEnemyTeam2 = opp.copy(team = Team.TEAM2, hp = 0, dead = true)
        val aliveEnemyTeam2 = opp.copy(team = Team.TEAM2, hp = 12, dead = false)

        vm.injectTestState {
            it.copy(
                screen = WatchScreen.BATTLE,
                activeMode = GameMode.PRIVATE,
                myUserId = "u2",
                turnPhase = TurnPhase.GAME_OVER,
                myPlayer = deadMeTeam1,
                gameState = defendGame.copy(isOver = true, players = listOf(deadMeTeam1, aliveAllyTeam1, deadEnemyTeam2)),
                roomState = RoomState(users = teamLobbyUsers),
            )
        }
        assertEquals(GameOverOutcome.VICTORY, vm.uiState.value.gameOverOutcome())
        // Guest tapping top half on GAME_OVER in PRIVATE mode must NOT kick them back to Home
        vm.onBattleTopHalfTap()
        assertEquals(WatchScreen.BATTLE, vm.uiState.value.screen)

        vm.injectTestState {
            it.copy(
                myPlayer = deadMeTeam1.copy(team = Team.SOLO),
                gameState = defendGame.copy(isOver = true, players = listOf(deadMeTeam1.copy(team = Team.SOLO), aliveEnemyTeam2)),
            )
        }
        assertEquals(GameOverOutcome.DEFEAT, vm.uiState.value.gameOverOutcome())

        vm.injectTestState {
            it.copy(
                gameState = defendGame.copy(isOver = true, players = listOf(deadMeTeam1, deadEnemyTeam2)),
            )
        }
        assertEquals(GameOverOutcome.DRAW, vm.uiState.value.gameOverOutcome())
    }

    private fun captureCircularScreenshot(filename: String) {
        val outDir = resolveScreenshotDir()
        outDir.mkdirs()
        val outFile = File(outDir, filename)

        val rootView: View = composeRule.activity.window.decorView
        val width = rootView.width.coerceAtLeast(438)
        val height = rootView.height.coerceAtLeast(438)
        val raw = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val rawCanvas = Canvas(raw)
        rootView.draw(rawCanvas)

        val size = 438
        val scaled = Bitmap.createScaledBitmap(raw, size, size, true)
        val masked = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(masked)
        canvas.drawColor(Color.BLACK)

        val clipPath = Path().apply {
            addCircle(size / 2f, size / 2f, size / 2f - 2f, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawBitmap(scaled, 0f, 0f, null)
        canvas.restore()

        val bezelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.rgb(65, 88, 82)
        }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f - 2f, bezelPaint)

        FileOutputStream(outFile).use { fos ->
            masked.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        raw.recycle()
        scaled.recycle()
        masked.recycle()
    }

    private fun resolveScreenshotDir(): File {
        val candidates = listOf(
            File("docs/screenshots"),
            File("../docs/screenshots"),
        )
        return candidates.firstOrNull { it.parentFile?.exists() == true }
            ?: File("docs/screenshots")
    }
}
