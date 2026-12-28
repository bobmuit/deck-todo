package app.vinkje.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.vinkje.deck.SpeechClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.io.File
import java.io.IOException

/**
 * Speaking tasks instead of typing them: one tap starts listening, the next one stops and
 * has the server write it out. The recording exists only until then.
 */
class Dictation(
    private val context: Context,
    private val speech: SpeechClient,
    private val scope: CoroutineScope,
    private val onText: suspend (String) -> Unit,
    private val onError: (String) -> Unit,
) {
    enum class State { IDLE, LISTENING, WRITING }

    var state by mutableStateOf(State.IDLE)
        private set

    /** Whether the speech server answers right now; kept up to date by [rememberDictation]. */
    var available by mutableStateOf(false)
        internal set

    /** Goes up after a failure, to ask the server again. */
    internal var checks by mutableIntStateOf(0)
        private set

    private var recorder: MediaRecorder? = null
    private var limit: Job? = null
    private val file = File(context.cacheDir, "dictation.m4a")

    fun start() {
        if (state != State.IDLE) return
        @Suppress("DEPRECATION")
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        this.recorder = recorder
        try {
            recorder.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioChannels(1)
            recorder.setAudioSamplingRate(16_000)
            recorder.setAudioEncodingBitRate(64_000)
            recorder.setOutputFile(file)
            recorder.prepare()
            recorder.start()
        } catch (_: Exception) { // another app holds the microphone, say
            discard()
            onError("De microfoon is nu niet beschikbaar")
            return
        }
        state = State.LISTENING
        scope.launch { runInterruptible(Dispatchers.IO) { speech.warmUp() } }
        limit = scope.launch { delay(MAX_MS); finish() }
    }

    fun finish() {
        if (state != State.LISTENING) return
        // stop() throws when it was tapped before any sound came in.
        val recorded = try { recorder?.stop(); true } catch (_: RuntimeException) { false }
        val audio = if (recorded) runCatching { file.readBytes() }.getOrNull() else null
        discard()
        if (audio == null) return onError(NOTHING_HEARD)
        state = State.WRITING
        scope.launch {
            try {
                onText(runInterruptible(Dispatchers.IO) { speech.transcribe(audio) })
            } catch (_: IOException) {
                checks++
                onError("Inspreken lukt nu niet")
            } finally {
                state = State.IDLE
            }
        }
    }

    /** Stops listening and forgets what was said; a recording already sent is left alone. */
    fun discard() {
        limit?.cancel()
        limit = null
        recorder?.release()
        recorder = null
        file.delete()
        if (state == State.LISTENING) state = State.IDLE
    }

    companion object {
        const val NOTHING_HEARD = "Niets verstaan"
        private const val MAX_MS = 60_000L
    }
}

/** Null without [speech]: logged out, or the login has expired. */
@Composable
fun rememberDictation(speech: SpeechClient?, onText: suspend (String) -> Unit, onError: (String) -> Unit): Dictation? {
    if (speech == null) return null
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnText by rememberUpdatedState(onText)
    val currentOnError by rememberUpdatedState(onError)
    val dictation = remember(speech) {
        Dictation(context.applicationContext, speech, scope, { currentOnText(it) }, { currentOnError(it) })
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(dictation, dictation.checks) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            context.networkChanges().collectLatest { online ->
                suspend fun check() = runInterruptible(Dispatchers.IO) { speech.available() }
                if (!online) {
                    dictation.available = false
                } else {
                    dictation.available = check()
                    // A network that just came up, or a VPN on top of it, may need a moment.
                    if (!dictation.available) { delay(3_000); dictation.available = check() }
                }
            }
        }
    }
    LifecycleStartEffect(dictation) { onStopOrDispose { dictation.discard() } }

    // The screen going dark would stop the recording halfway a list.
    val view = LocalView.current
    val listening = dictation.state == Dictation.State.LISTENING
    DisposableEffect(view, listening) {
        view.keepScreenOn = listening
        onDispose { view.keepScreenOn = false }
    }
    return dictation
}

/** True for every (different) network the phone switches to, false when there is none left. */
private fun Context.networkChanges(): Flow<Boolean> = callbackFlow {
    val manager = getSystemService(ConnectivityManager::class.java)
    var last: Any? = null
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            // Also called for every change in signal strength. A VPN stays the same network
            // while wifi and mobile data change places beneath it, hence the transports.
            val transports = TRANSPORTS.filter(capabilities::hasTransport)
            val now = Triple(network, capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED), transports)
            if (now != last) { last = now; trySend(true) }
        }

        override fun onLost(network: Network) {
            last = null
            trySend(false)
        }
    }
    if (manager.activeNetwork == null) trySend(false)
    manager.registerDefaultNetworkCallback(callback)
    awaitClose { manager.unregisterNetworkCallback(callback) }
}.conflate()

private val TRANSPORTS = listOf(NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_CELLULAR, NetworkCapabilities.TRANSPORT_ETHERNET)

/** The microphone in the "Taak toevoegen" bar; asks for the permission on the first tap. */
@Composable
fun DictationButton(dictation: Dictation, onDenied: () -> Unit) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) dictation.start() else onDenied()
    }
    when (dictation.state) {
        Dictation.State.IDLE -> IconButton(onClick = {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (granted) dictation.start() else permission.launch(Manifest.permission.RECORD_AUDIO)
        }) { Icon(Icons.Outlined.Mic, contentDescription = "Taken inspreken") }
        Dictation.State.LISTENING -> IconButton(onClick = dictation::finish) {
            Icon(Icons.Filled.Stop, contentDescription = "Klaar met inspreken", tint = MaterialTheme.colorScheme.error)
        }
        Dictation.State.WRITING -> CircularProgressIndicator(
            strokeWidth = 2.dp,
            modifier = Modifier.size(24.dp).semantics { contentDescription = "Wordt uitgeschreven" },
        )
    }
}
