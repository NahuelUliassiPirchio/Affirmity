package com.pirxhio.affirmity.ui.meditation

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.pirxhio.affirmity.R
import com.pirxhio.affirmity.meditation.ClockEvent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FreeMeditationTimerTabTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun runningAndPausedTimerSurviveDestinationDisposal() {
        val showsMeditation = mutableStateOf(true)
        var sessionsStarted = 0
        compose.setContent {
            MaterialTheme {
                val timer = rememberFreeMeditationTimer(initialDurationSeconds = 15 * 60)
                if (showsMeditation.value) {
                    MeditationScreen(
                        freeTimer = timer,
                        onDurationSelected = {},
                        captureFreeTimerCompletion = {
                            sessionsStarted++
                            val complete: (ClockEvent.Completed) -> Unit = {}
                            complete
                        },
                        entries = emptyList(),
                        decisionFor = { error("An empty catalog has no launch decisions") },
                        onLaunch = {},
                        onUpgradeClick = {},
                        onWatchAd = { _, _ -> },
                    )
                } else {
                    Text("Other destination")
                }
            }
        }

        val start = compose.onNodeWithContentDescription(
            compose.activity.getString(R.string.meditation_start_content_description),
        )
        val pause = compose.onNodeWithContentDescription(
            compose.activity.getString(R.string.meditation_pause_content_description),
        )

        fun leaveAndReturn() {
            compose.runOnIdle { showsMeditation.value = false }
            compose.onNodeWithText("Other destination").assertIsDisplayed()
            start.assertDoesNotExist()
            pause.assertDoesNotExist()
            compose.runOnIdle { showsMeditation.value = true }
        }

        start.performClick()
        leaveAndReturn()
        pause.assertIsDisplayed().performClick()
        leaveAndReturn()
        start.assertIsDisplayed().performClick()
        pause.assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, sessionsStarted) }
    }
}
