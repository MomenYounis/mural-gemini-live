package chat.mural

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import chat.mural.core.Archive
import chat.mural.core.ArchiveCodec
import chat.mural.core.Fragment
import chat.mural.core.Preferences
import chat.mural.core.SessionRecord
import chat.mural.core.Speaker
import chat.mural.core.nowSeconds
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SettingsScrollTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private lateinit var vm: MuralViewModel
    private var originalPreferences: Preferences? = null
    private val addedSessionIds = mutableListOf<String>()
    private var rotatedToLandscape = false

    @Before
    fun setup() {
        vm = compose.awaitHistoryLoaded()
        compose.runOnIdle {
            originalPreferences = vm.archive.preferences.copy()
            vm.updatePreferences(originalPreferences!!.copy(hasOnboarded = true))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("tab-settings").performClick()
        compose.onNodeWithTag("settings-screen").assertIsDisplayed()
    }

    @After
    fun restore() {
        compose.runOnIdle {
            vm.dismissReport()
            addedSessionIds.forEach { vm.deleteSession(it) }
            addedSessionIds.clear()
            originalPreferences?.let { prefs ->
                val latestVm = ViewModelProvider(compose.activity)[MuralViewModel::class.java]
                latestVm.updatePreferences(prefs)
            }
        }
        if (rotatedToLandscape) {
            rotatedToLandscape = false
            compose.activityRule.scenario.onActivity {
                it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        }
    }

    @Test
    fun singleScrollDownThenFastFlingBackUpKeepsSettingsOpen() {
        val settings = compose.onNodeWithTag("settings-screen")
        settings.performTouchInput {
            swipe(
                start = Offset(centerX, bottom * 0.75f),
                end = Offset(centerX, bottom * 0.35f),
                durationMillis = 300L,
            )
        }
        compose.waitForIdle()

        settings.performTouchInput {
            swipeDown(
                startY = top + height * 0.2f,
                endY = top + height * 0.85f,
                durationMillis = 80L,
            )
        }
        compose.waitForIdle()
        settings.assertIsDisplayed()
        compose.onNodeWithTag("managed-account-settings").assertIsDisplayed()
    }

    @Test
    fun deepScrollDownThenMultipleSwipesBackUpKeepsSettingsOpen() {
        val settings = compose.onNodeWithTag("settings-screen")
        repeat(4) {
            settings.performTouchInput { swipeUp() }
            compose.waitForIdle()
        }

        repeat(4) {
            settings.performTouchInput { swipeDown() }
            compose.waitForIdle()
            settings.assertIsDisplayed()
        }
        compose.onNodeWithTag("managed-account-settings").assertIsDisplayed()
    }

    @Test
    fun slowContinuousDragPastTopKeepsSettingsOpen() {
        val settings = compose.onNodeWithTag("settings-screen")
        settings.performTouchInput {
            down(Offset(centerX, bottom * 0.7f))
            moveTo(Offset(centerX, bottom * 0.5f), delayMillis = 200L)
            up()
        }
        compose.waitForIdle()

        settings.performTouchInput {
            down(Offset(centerX, top + height * 0.15f))
            moveTo(Offset(centerX, top + height * 0.85f), delayMillis = 500L)
            up()
        }
        compose.waitForIdle()
        settings.assertIsDisplayed()
        compose.onNodeWithTag("managed-account-settings").assertIsDisplayed()
    }

    @Test
    fun continuousScrollDownThenReverseBackUpPastTopKeepsSettingsOpen() {
        val settings = compose.onNodeWithTag("settings-screen")
        settings.performTouchInput {
            down(Offset(centerX, centerY))
            moveTo(Offset(centerX, top + height * 0.2f), delayMillis = 200L)
            moveTo(Offset(centerX, bottom * 0.9f), delayMillis = 350L)
            up()
        }
        compose.waitForIdle()
        settings.assertIsDisplayed()
        compose.onNodeWithTag("managed-account-settings").assertIsDisplayed()
    }

    @Test
    fun rapidInterruptedMidFlingReversalKeepsSettingsOpen() {
        val settings = compose.onNodeWithTag("settings-screen")
        settings.performTouchInput {
            swipeUp(startY = bottom * 0.85f, endY = top + height * 0.15f, durationMillis = 60L)
            advanceEventTime(32L)
            swipeDown(startY = top + height * 0.15f, endY = bottom * 0.85f, durationMillis = 60L)
            advanceEventTime(32L)
            swipeDown(startY = top + height * 0.15f, endY = bottom * 0.85f, durationMillis = 60L)
        }
        compose.waitForIdle()
        settings.assertIsDisplayed()
    }

    @Test
    fun diagonalThumbSwipeBackUpKeepsSettingsOpen() {
        val settings = compose.onNodeWithTag("settings-screen")
        settings.performTouchInput { swipeUp() }
        compose.waitForIdle()

        repeat(3) {
            settings.performTouchInput {
                swipe(
                    start = Offset(centerX + width * 0.12f, top + height * 0.2f),
                    end = Offset(centerX - width * 0.08f, top + height * 0.85f),
                    durationMillis = 150L,
                )
            }
            compose.waitForIdle()
            settings.assertIsDisplayed()
        }
        compose.onNodeWithTag("managed-account-settings").assertIsDisplayed()
    }

    @Test
    fun swipingDownAtTopOfSettingsListDoesNotDismissSettings() {
        val settings = compose.onNodeWithTag("settings-screen")
        settings.performTouchInput {
            swipeDown(durationMillis = 80L)
        }
        compose.waitForIdle()
        settings.assertIsDisplayed()
        compose.onNodeWithTag("managed-account-settings").assertIsDisplayed()
    }

    @Test
    fun swipingDownFromSettingsHeaderScrollsBackUpInsteadOfDismissing() {
        val settings = compose.onNodeWithTag("settings-screen")
        compose.onNode(
            hasAnyDescendant(hasTestTag("settings-done")) and hasScrollAction(),
        ).assertDoesNotExist()
        repeat(3) {
            settings.performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        compose.onNodeWithTag("managed-account-settings").assertDoesNotExist()

        // Swiping down starting on the Done button itself must scroll back up without dismissing.
        compose.onNodeWithTag("settings-done").performTouchInput {
            swipe(
                start = center,
                end = Offset(centerX, centerY + 900f),
                durationMillis = 140L,
            )
        }
        compose.waitForIdle()
        settings.assertIsDisplayed()

        val header = compose.onNodeWithText(compose.activity.getString(R.string.settings_navigation_title))
        repeat(6) {
            header.performTouchInput {
                swipe(
                    start = Offset(centerX, bottom),
                    end = Offset(centerX, bottom + 900f),
                    durationMillis = 140L,
                )
            }
            compose.waitForIdle()
            settings.assertIsDisplayed()
        }
        compose.onNodeWithTag("managed-account-settings").assertIsDisplayed()
    }

    @Test
    fun subpagesIgnoreScrollAndHeaderSwipePastTop() {
        val settings = compose.onNodeWithTag("settings-screen")
        // Scrollable subpage: Memory
        settings.performScrollToNode(hasTestTag("settings-memory"))
        compose.onNodeWithTag("settings-memory").performScrollTo().performClick()
        compose.onNodeWithTag("memory-auto-update-switch").assertIsDisplayed()
        repeat(2) {
            settings.performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        // Swiping down from subpage header scrolls back up without closing Settings.
        compose.onNodeWithText("Memory & ${vm.language.name} Level").performTouchInput {
            swipe(
                start = center,
                end = Offset(centerX, centerY + 900f),
                durationMillis = 140L,
            )
        }
        compose.waitForIdle()
        settings.assertIsDisplayed()
        settings.performTouchInput { swipeDown() }
        compose.waitForIdle()
        settings.performTouchInput { swipeDown() }
        compose.waitForIdle()
        settings.assertIsDisplayed()
        compose.onNodeWithTag("memory-auto-update-switch").assertIsDisplayed()
        compose.onNodeWithTag("settings-done").performClick()

        // Short subpage: About
        settings.performScrollToNode(hasTestTag("settings-about"))
        compose.onNodeWithTag("settings-about").performScrollTo().performClick()
        compose.onNodeWithTag("settings-ai-permission").assertIsDisplayed()
        settings.performTouchInput { swipeDown() }
        compose.waitForIdle()
        compose.onNodeWithTag("settings-ai-permission").assertIsDisplayed()
        compose.onNodeWithTag("settings-done").performClick()
    }

    @Test
    fun populatedHistorySheetAndReportSheetIgnoreScrollBackUpPastTop() {
        val now = nowSeconds()
        val sessions = (1..20).map { i ->
            val id = UUID.randomUUID().toString()
            addedSessionIds += id
            SessionRecord(
                id = id,
                languageID = "es",
                startedAt = now - i * 3600.0,
                endedAt = now - i * 3600.0 + 300.0,
                title = "History Session #$i",
                fragments = mutableListOf(
                    Fragment(
                        id = "assistant-$id",
                        speaker = Speaker.assistant,
                        text = "Hola desde la sesión $i",
                        startMS = 0,
                        endMS = 600,
                    ),
                ),
            )
        }.toMutableList()
        compose.runOnIdle {
            assertTrue(vm.importData(ArchiveCodec.encode(Archive(sessions = sessions))))
        }
        compose.waitForIdle()

        val settings = compose.onNodeWithTag("settings-screen")
        settings.performScrollToNode(hasTestTag("settings-data"))
        compose.onNodeWithTag("settings-data").performClick()
        compose.onNodeWithTag("settings-history").performClick()

        val historyList = compose.onNodeWithTag("settings-history-list")
        historyList.assertIsDisplayed()
        repeat(3) {
            historyList.performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        // Swipe down from History header and list past top.
        compose.onNode(
            hasText(compose.activity.getString(R.string.history_section_title)) and isHeading(),
        ).performTouchInput {
            swipe(
                start = center,
                end = Offset(centerX, centerY + 900f),
                durationMillis = 140L,
            )
        }
        compose.waitForIdle()
        historyList.assertIsDisplayed()
        repeat(4) {
            historyList.performTouchInput { swipeDown(durationMillis = 80L) }
            compose.waitForIdle()
            historyList.assertIsDisplayed()
        }

        // Open a transcript and its ReportConversationSheet, then scroll down and back up past top.
        historyList.performScrollToNode(hasText("History Session #1"))
        compose.onNodeWithText("History Session #1").performClick()
        compose.onNodeWithTag("report-history-assistant-${addedSessionIds.first()}").performClick()
        val reportSheet = compose.onNodeWithTag("report-sheet")
        reportSheet.assertIsDisplayed()
        reportSheet.performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithText("Help Mural improve").performTouchInput {
            swipe(
                start = center,
                end = Offset(centerX, centerY + 900f),
                durationMillis = 140L,
            )
        }
        compose.waitForIdle()
        reportSheet.assertIsDisplayed()
        reportSheet.performTouchInput { swipeDown(durationMillis = 80L) }
        compose.waitForIdle()
        reportSheet.performTouchInput { swipeDown(durationMillis = 80L) }
        compose.waitForIdle()
        reportSheet.assertIsDisplayed()
    }

    @Test
    fun accountSheetAndLandscapeSettingsIgnoreScrollBackUpPastTop() {
        // Close Settings before rotating so Activity recreation never races an open Dialog window.
        compose.onNodeWithTag("settings-done").performClick()
        compose.onNodeWithTag("settings-screen").assertDoesNotExist()
        rotatedToLandscape = true
        compose.activityRule.scenario.onActivity {
            it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        compose.waitUntil(10_000) {
            var isLandscape = false
            compose.activityRule.scenario.onActivity {
                isLandscape = it.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            }
            isLandscape
        }
        compose.onNodeWithTag("tab-settings").performClick()

        val settings = compose.onNodeWithTag("settings-screen")
        settings.assertIsDisplayed()
        repeat(3) {
            settings.performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        repeat(4) {
            settings.performTouchInput { swipeDown(durationMillis = 80L) }
            compose.waitForIdle()
            settings.assertIsDisplayed()
        }

        // Open AccountSheet from Settings (scrollable in landscape) and scroll down then back up.
        compose.onNodeWithTag("managed-account-settings").performClick()
        val account = compose.onNodeWithTag("account-sheet")
        account.assertIsDisplayed()
        account.performTouchInput { swipeUp() }
        compose.waitForIdle()
        account.performTouchInput { swipeDown(durationMillis = 80L) }
        compose.waitForIdle()
        account.performTouchInput { swipeDown(durationMillis = 80L) }
        compose.waitForIdle()
        account.assertIsDisplayed()
        compose.onNodeWithTag("account-continue-guest").performScrollTo().performClick()
        compose.onNodeWithTag("settings-done").performClick()
        compose.waitForIdle()
    }

    @Test
    fun dragHandleSwipeDownStillDismissesSettings() {
        compose.onNodeWithContentDescription("Drag handle").performTouchInput {
            swipe(
                start = center,
                end = Offset(centerX, centerY + 1200f),
                durationMillis = 150L,
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("settings-screen").assertDoesNotExist()
    }

    @Test
    fun doneButtonStillDismissesSettings() {
        compose.onNodeWithTag("settings-done").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("settings-screen").assertDoesNotExist()
    }

    @Test
    fun scrimTapStillDismissesSettings() {
        compose.onNodeWithContentDescription("Close sheet").performTouchInput {
            click(Offset(centerX, top + 20f))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("settings-screen").assertDoesNotExist()
    }

    @Test
    fun systemBackButtonStillDismissesSettings() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        compose.onNodeWithTag("settings-screen").assertDoesNotExist()
    }
}
