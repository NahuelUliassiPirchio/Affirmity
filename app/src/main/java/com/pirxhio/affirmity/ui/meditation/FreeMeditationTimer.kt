package com.pirxhio.affirmity.ui.meditation

import android.content.Context
import android.media.MediaPlayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.pirxhio.affirmity.R
import com.pirxhio.affirmity.meditation.ClockEvent
import com.pirxhio.affirmity.meditation.RealSessionClock
import com.pirxhio.affirmity.meditation.SessionClock
import kotlinx.coroutines.CancellationException

/** One free timer for the lifetime of the tab host, independent of the selected tab. */
internal class FreeMeditationTimer(
    initialDurationSeconds: Int,
    private val clock: SessionClock,
    private val wallClockMillis: () -> Long = System::currentTimeMillis,
) {
    var durationSeconds by mutableIntStateOf(initialDurationSeconds)
        private set
    var secondsRemaining by mutableIntStateOf(initialDurationSeconds)
        private set
    var isRunning by mutableStateOf(false)
        private set
    private var completion by mutableStateOf<((ClockEvent.Completed) -> Unit)?>(null)
    val hasStarted: Boolean get() = completion != null

    fun applySavedDuration(seconds: Int) {
        if (!hasStarted) selectDuration(seconds)
    }

    fun selectDuration(seconds: Int) {
        if (isRunning) return
        clock.stop()
        completion = null
        durationSeconds = seconds
        secondsRemaining = seconds
    }

    /** [captureCompletion] binds the identity and wall time once, not on resume. */
    fun toggle(captureCompletion: (startMillis: Long) -> (ClockEvent.Completed) -> Unit) {
        when {
            isRunning -> {
                clock.pause()
                isRunning = false
            }
            hasStarted -> {
                isRunning = true
                clock.resume()
            }
            else -> {
                completion = captureCompletion(wallClockMillis())
                isRunning = true
                clock.start(durationSeconds * 1000L)
            }
        }
    }

    suspend fun collectClockEvents(playGong: () -> Unit) {
        clock.events.collect { event ->
            val complete = completion ?: return@collect
            when (event) {
                is ClockEvent.Tick -> event.remainingMillis?.let { secondsRemaining = (it / 1000L).toInt() }
                is ClockEvent.Completed -> {
                    completion = null
                    isRunning = false
                    secondsRemaining = durationSeconds
                    try {
                        playGong()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: RuntimeException) {
                        // Audio is best effort; still record completion and keep collecting.
                    }
                    complete(event)
                }
            }
        }
    }
}

@Composable
internal fun rememberFreeMeditationTimer(initialDurationSeconds: Int): FreeMeditationTimer {
    val scope = rememberCoroutineScope()
    val timer = remember {
        FreeMeditationTimer(
            initialDurationSeconds,
            RealSessionClock(scope = scope, timeSource = AndroidMonotonicTimeSource),
        )
    }
    val context = LocalContext.current.applicationContext
    val gong = remember(context) { FreeTimerGong(context) }
    DisposableEffect(gong) {
        onDispose { gong.release() }
    }
    LaunchedEffect(timer, initialDurationSeconds) {
        timer.applySavedDuration(initialDurationSeconds)
    }
    LaunchedEffect(timer, gong) {
        timer.collectClockEvents(gong::play)
    }
    return timer
}

private class FreeTimerGong(private val context: Context) {
    private var player: MediaPlayer? = null

    fun play() {
        val gong = player ?: MediaPlayer.create(context, R.raw.meditation_gong)?.also { player = it }
        gong?.seekTo(0)
        gong?.start()
    }

    fun release() {
        // Keep ringing if completion itself replaced the tab host (e.g. healer grant).
        player?.let { releaseAfterPlayback(it.asReleasablePlayer()) }
        player = null
    }
}
