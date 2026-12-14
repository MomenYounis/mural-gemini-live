package chat.mural

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import chat.mural.core.AIReportSubmission
import chat.mural.ui.MuralTheme
import chat.mural.ui.ReportConversationSheet
import chat.mural.core.ReportDelivery
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReportConversationSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test fun sendingRequiresReasonAndExplicitConsentAndAnEditClearsConsent() {
        val delivery = mutableStateOf(ReportDelivery.IDLE)
        val submitted = mutableListOf<AIReportSubmission>()
        lateinit var focus: androidx.compose.ui.focus.FocusManager
        compose.setContent { MuralTheme {
            focus = androidx.compose.ui.platform.LocalFocusManager.current
            ReportConversationSheet("Una frase de prueba.", "es", true, delivery.value, {
                submitted += it; delivery.value = ReportDelivery.SENDING
            }, {})
        } }
        compose.onNodeWithTag("report-send").assertIsNotEnabled()
        compose.onNodeWithTag("report-reason-incorrect").performScrollTo().performClick()
        compose.onNodeWithTag("report-send").assertIsNotEnabled()
        compose.onNodeWithTag("report-consent").performScrollTo().performClick()
        compose.onNodeWithTag("report-send").assertIsEnabled()
        compose.onNodeWithTag("report-excerpt").performScrollTo().performTextReplacement("Solo este fragmento.")
        compose.onNodeWithTag("report-send").assertIsNotEnabled()
        // Finish editing before scrolling to consent; IME animation can otherwise move the tap target.
        compose.runOnIdle { focus.clearFocus(force = true) }
        compose.onNodeWithTag("report-consent").performScrollTo().performClick()
        compose.onNodeWithTag("report-consent").assertIsOn()
        compose.onNodeWithTag("report-send").assertIsEnabled()
        compose.onNodeWithTag("report-send").performClick()
        compose.onNodeWithTag("report-send").assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals(1, submitted.size)
            assertEquals("Solo este fragmento.", submitted.single().excerpt)
            assertEquals("incorrect", submitted.single().reason)
            assertEquals("ai-report-v1", submitted.single().consentVersion)
            delivery.value = ReportDelivery.FAILED
        }
        compose.onNodeWithTag("report-send").assertIsEnabled()
        compose.onNodeWithTag("report-send").performClick()
        compose.runOnIdle { assertEquals(submitted.first().reportID, submitted.last().reportID) }
    }

    @Test fun unavailableAndCredentialStatesCannotSubmit() {
        var submissions = 0
        compose.setContent { MuralTheme {
            ReportConversationSheet("Bearer " + "z".repeat(43), "es", false, ReportDelivery.UNAVAILABLE, { submissions++ }, {})
        } }
        compose.onNodeWithTag("report-send").assertIsNotEnabled()
        compose.onNodeWithTag("report-credential-warning").assertExists()
        compose.onNodeWithTag("report-status").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, submissions) }
    }

    @Test fun receiptUsesSpanishCopyAndDoesNotShowTheSubmittedExcerpt() {
        var dismissals = 0
        compose.setContent { MuralTheme {
            ReportConversationSheet("Private selected text.", "es", true, ReportDelivery.SENT, {}, { dismissals++ }, "es")
        } }
        compose.onNodeWithTag("report-success").assertTextEquals("Hemos recibido tu informe.")
        compose.onNodeWithTag("report-excerpt").assertDoesNotExist()
        compose.onNodeWithText("Listo").performClick()
        compose.runOnIdle { assertEquals(1, dismissals) }
    }

    @Test fun checkingAvailabilityDoesNotFlashUnavailableOrAllowSubmission() {
        var submissions = 0
        compose.setContent { MuralTheme {
            ReportConversationSheet("Una frase.", "es", false, ReportDelivery.CHECKING, { submissions++ }, {})
        } }
        compose.onNodeWithTag("report-send").assertIsNotEnabled()
        compose.onNodeWithTag("report-status").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Checking availability…").assertIsDisplayed()
        compose.onNodeWithTag("report-support").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, submissions) }
    }

    @Test fun swipingDownFromBottomActionButtonWhileScrolledDownDoesNotDismissReportSheet() {
        var dismissed = false
        val submitted = mutableListOf<AIReportSubmission>()
        compose.setContent { MuralTheme {
            ReportConversationSheet(
                initialExcerpt = "Una frase de prueba para revisar el desplazamiento.",
                languageID = "es",
                available = true,
                delivery = ReportDelivery.IDLE,
                onSubmit = { submitted += it },
                onDismiss = { dismissed = true },
            )
        } }
        val sheet = compose.onNodeWithTag("report-sheet")
        sheet.assertIsDisplayed()
        // Only the scrollable body container should advertise scroll semantics (not header/footer).
        assertEquals(1, compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size)
        repeat(2) {
            sheet.performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        // Swiping down on disabled Send button, its bottom/side padding, and top Close button
        // while scrolled down scrolls back up without dismissing.
        compose.onNodeWithText("Close").performTouchInput {
            swipe(
                start = center,
                end = androidx.compose.ui.geometry.Offset(centerX, centerY + 600f),
                durationMillis = 120L,
            )
        }
        compose.waitForIdle()
        sheet.assertIsDisplayed()
        sheet.performTouchInput {
            swipe(
                start = androidx.compose.ui.geometry.Offset(centerX, bottom - 4f),
                end = androidx.compose.ui.geometry.Offset(centerX, bottom + 600f),
                durationMillis = 120L,
            )
        }
        compose.waitForIdle()
        sheet.assertIsDisplayed()
        repeat(3) {
            compose.onNodeWithTag("report-send").performTouchInput {
                swipe(
                    start = androidx.compose.ui.geometry.Offset(centerX, top + 4f),
                    end = androidx.compose.ui.geometry.Offset(centerX, top + 600f),
                    durationMillis = 120L,
                )
            }
            compose.waitForIdle()
            sheet.assertIsDisplayed()
        }
        compose.onNodeWithTag("report-excerpt").assertIsDisplayed()

        // Enable the Send button, scroll down again, swipe down on the enabled button, then tap it.
        compose.onNodeWithTag("report-reason-incorrect").performScrollTo().performClick()
        compose.onNodeWithTag("report-consent").performScrollTo().performClick()
        compose.onNodeWithTag("report-send").assertIsEnabled()
        compose.onNodeWithTag("report-send").performTouchInput {
            swipe(
                start = androidx.compose.ui.geometry.Offset(centerX, top + 4f),
                end = androidx.compose.ui.geometry.Offset(centerX, top + 600f),
                durationMillis = 120L,
            )
        }
        compose.waitForIdle()
        sheet.assertIsDisplayed()
        compose.runOnIdle {
            assertFalse(dismissed)
            assertTrue(submitted.isEmpty())
        }
        compose.onNodeWithTag("report-send").performClick()
        compose.runOnIdle {
            assertFalse(dismissed)
            assertEquals(1, submitted.size)
        }
    }

    @Test fun swipingDownFromSentReceiptDoneButtonDoesNotDismissReportSheet() {
        var dismissed = false
        compose.setContent { MuralTheme {
            ReportConversationSheet(
                initialExcerpt = "Private selected text.",
                languageID = "es",
                available = true,
                delivery = ReportDelivery.SENT,
                onSubmit = {},
                onDismiss = { dismissed = true },
            )
        } }
        val sheet = compose.onNodeWithTag("report-sheet")
        sheet.assertIsDisplayed()
        assertEquals(1, compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size)
        compose.onNodeWithText("Done").performTouchInput {
            swipe(
                start = androidx.compose.ui.geometry.Offset(centerX, top + 4f),
                end = androidx.compose.ui.geometry.Offset(centerX, top + 600f),
                durationMillis = 120L,
            )
        }
        compose.waitForIdle()
        sheet.assertIsDisplayed()
        compose.runOnIdle { assertFalse(dismissed) }
        compose.onNodeWithText("Done").performClick()
        compose.runOnIdle { assertTrue(dismissed) }
    }

    @Test fun imeOpenAndMultilineExcerptSwipeDownKeepsReportSheetOpenAndDragHandleDismisses() {
        var dismissed = false
        val longExcerpt = (1..15).joinToString("\n") {
            "Line $it of a long reported utterance to force vertical scrolling inside the excerpt field."
        }
        compose.setContent { MuralTheme {
            ReportConversationSheet(
                initialExcerpt = longExcerpt,
                languageID = "es",
                available = true,
                delivery = ReportDelivery.IDLE,
                onSubmit = {},
                onDismiss = { dismissed = true },
            )
        } }
        val sheet = compose.onNodeWithTag("report-sheet")
        val excerpt = compose.onNodeWithTag("report-excerpt")
        sheet.assertIsDisplayed()
        excerpt.performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()

        repeat(2) {
            sheet.performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        repeat(3) {
            compose.onNodeWithTag("report-send").performTouchInput {
                swipe(
                    start = androidx.compose.ui.geometry.Offset(centerX, top + 4f),
                    end = androidx.compose.ui.geometry.Offset(centerX, top + 600f),
                    durationMillis = 120L,
                )
            }
            compose.waitForIdle()
            sheet.assertIsDisplayed()
        }
        excerpt.performScrollTo()
        compose.waitForIdle()
        repeat(2) {
            excerpt.performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        repeat(4) {
            excerpt.performTouchInput { swipeDown(durationMillis = 100L) }
            compose.waitForIdle()
            sheet.assertIsDisplayed()
        }
        compose.runOnIdle { assertFalse(dismissed) }

        compose.onNodeWithContentDescription("Drag handle").performTouchInput {
            swipe(
                start = center,
                end = androidx.compose.ui.geometry.Offset(centerX, centerY + 1200f),
                durationMillis = 150L,
            )
        }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(dismissed) }
    }
}
