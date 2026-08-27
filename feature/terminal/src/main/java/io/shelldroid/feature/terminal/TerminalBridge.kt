package io.shelldroid.feature.terminal

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.ui.graphics.Color
import io.shelldroid.core.ssh.ContextualKey
import io.shelldroid.core.ssh.ShellChannel
import io.shelldroid.core.ssh.SshSessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.connectbot.terminal.TerminalEmulator
import org.connectbot.terminal.TerminalEmulatorFactory

/**
 * Glue between libssh's [ShellChannel] and ConnectBot's
 * [TerminalEmulator]. Modelled after `TerminalBridge` in ConnectBot:
 *
 *   - Owns a [scope] that survives the [TerminalViewModel] (SupervisorJob
 *     on Dispatchers.IO), so cleanup on back/destroy never blocks main.
 *   - Emulator is created immediately on [attach] with the provided skin
 *     colors. User keystrokes from Termlib are pushed into a
 *     [Channel<ByteArray>] which is drained by a writer coroutine as
 *     soon as the SSH [ShellChannel] is ready.
 *   - A reader coroutine polls `readStdoutNonblocking` with an adaptive
 *     0 -> 50 ms backoff (same pattern JuiceSSH uses in its SSH streams)
 *     and posts the bytes to `emulator.writeInput` via the main Handler.
 *   - `onResize` from the emulator is forwarded to the remote pty.
 *
 * Not Hilt-injected: one instance per [TerminalViewModel].
 */
class TerminalBridge(
    private val sessionManager: SshSessionManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val writeChannel = Channel<ByteArray>(capacity = Channel.UNLIMITED)

    private val _emulator = MutableStateFlow<TerminalEmulator?>(null)
    val emulator: StateFlow<TerminalEmulator?> = _emulator.asStateFlow()

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val terminalModeDetector = TerminalModeDetector()
    private val _terminalModeState = MutableStateFlow(TerminalModeState())
    val terminalModeState: StateFlow<TerminalModeState> = _terminalModeState.asStateFlow()

    private val contextualKeyState = TerminalContextualKeys()
    val contextualKeys: StateFlow<List<ContextualKey>> = contextualKeyState.keys

    sealed interface State {
        data object Idle : State
        data object Connecting : State
        data object Running : State
        data class Error(val message: String) : State
        data object Closed : State
    }

    @Volatile private var shellChannel: ShellChannel? = null
    @Volatile private var hostIdCache: String? = null
    private var readerJob: Job? = null
    private var writerJob: Job? = null

    /**
     * Attach this bridge to the warm SSH session for [hostId]. Creates the
     * emulator synchronously on the caller thread (typically main) and
     * kicks off the channel open + reader + writer on IO. Returns `true`
     * iff a warm session exists; `false` means the caller forgot to
     * connect via [SshSessionManager] first.
     */
    fun attach(
        hostId: String,
        initialCols: Int,
        initialRows: Int,
        defaultForeground: Int,
        defaultBackground: Int,
        ansiPalette: IntArray? = null,
    ): Boolean {
        if (_emulator.value != null) return true // already attached
        val client = sessionManager.getClient(hostId)
        if (client == null) {
            _state.value = State.Error("no warm SSH session for $hostId")
            return false
        }
        hostIdCache = hostId
        _state.value = State.Connecting

        val em = TerminalEmulatorFactory.create(
            initialRows = initialRows,
            initialCols = initialCols,
            defaultForeground = Color(defaultForeground),
            defaultBackground = Color(defaultBackground),
            onKeyboardInput = { data ->
                // Called by Termlib on every user keystroke (IME + physical).
                // Enqueue to the writer; the coroutine drains on IO and
                // calls ShellChannel.write under the session mutex.
                writeChannel.trySend(data)
            },
            onBell = { /* TODO: haptic or sound */ },
            onResize = { dims ->
                // Termlib reflowed the grid; tell the remote pty.
                scope.launch {
                    try {
                        shellChannel?.resize(dims.columns, dims.rows)
                    } catch (_: Throwable) {
                        // channel might be closed; ignore
                    }
                }
            },
            onClipboardCopy = { /* TODO: wire to ClipboardManager */ },
            onProgressChange = { _, _ -> /* OSC 9;4 — TODO */ },
        )
        // Apply the full 16-color ANSI palette + fg/bg/cursor so the
        // terminal renders with the skin's colors instead of termlib's
        // built-in defaults. Without this the shell's own ANSI escapes
        // render with termlib's palette which doesn't match the skin.
        if (ansiPalette != null && ansiPalette.size >= 16) {
            em.applyColorScheme(ansiPalette, defaultForeground, defaultBackground)
        }

        _emulator.value = em

        scope.launch {
            val ch: ShellChannel = try {
                client.openShell(initialCols, initialRows)
            } catch (t: Throwable) {
                Log.e(TAG, "openShell failed", t)
                _state.value = State.Error("openShell: ${t.message}")
                return@launch
            }
            shellChannel = ch
            _state.value = State.Running
            startReader(ch, em)
            startWriter(ch)
        }
        return true
    }

    private fun startReader(ch: ShellChannel, em: TerminalEmulator) {
        readerJob = scope.launch {
            val buf = ByteArray(4096)
            var backoffMs = 0
            while (isActive) {
                val n = try {
                    ch.readStdoutNonblocking(buf)
                } catch (t: Throwable) {
                    Log.e(TAG, "reader error", t)
                    break
                }
                when (terminalReadAction(n)) {
                    TerminalReadAction.DATA -> {
                        backoffMs = 0
                        val copy = buf.copyOf(n)
                        terminalModeDetector.consume(copy)?.let { _terminalModeState.value = it }
                        mainHandler.post {
                            try {
                                em.writeInput(copy, 0, n)
                            } catch (_: Throwable) {
                                // emulator might be torn down; ignore
                            }
                        }
                    }
                    TerminalReadAction.RETRY -> {
                        if (backoffMs < 50) backoffMs += 1
                        delay(backoffMs.toLong())
                    }
                    TerminalReadAction.CHECK_EOF -> {
                        if (ch.isEof()) {
                            Log.d(TAG, "reader: EOF")
                            break
                        }
                        if (backoffMs < 50) backoffMs += 1
                        delay(backoffMs.toLong())
                    }
                    TerminalReadAction.TERMINATE -> {
                        Log.d(TAG, "reader: read=$n, exiting")
                        break
                    }
                }
            }
            _state.value = State.Closed
            contextualKeyState.clear()
            // Shell exited — the session is dead. Clean up so the FGS
            // notification disappears and activeCountFlow drops to 0.
            val host = hostIdCache
            if (host != null) {
                try { sessionManager.disconnect(host) } catch (_: Throwable) {}
            }
        }
    }

    private fun startWriter(ch: ShellChannel) {
        writerJob = scope.launch {
            for (data in writeChannel) {
                try {
                    ch.write(data, 0, data.size)
                } catch (_: Throwable) {
                    // channel closed; drop remaining
                    break
                }
            }
        }
    }

    /**
     * Tear down the shell channel and free the emulator. If
     * [disconnectSession] is true, also fully disconnects the libssh
     * session via [SshSessionManager]; otherwise the session stays warm
     * so the user can reconnect instantly.
     *
     * All teardown runs on the bridge's own IO scope, never blocking
     * the caller thread.
     */
    fun detach(disconnectSession: Boolean) {
        val host = hostIdCache
        hostIdCache = null
        contextualKeyState.clear()
        terminalModeDetector.reset()
        _terminalModeState.value = TerminalModeState()
        // Snapshot jobs/channel BEFORE launching, so the cleanup coroutine
        // can operate on stable references even if a concurrent reattach
        // mutates the fields.
        val reader = readerJob
        val writer = writerJob
        val ch = shellChannel
        readerJob = null
        writerJob = null
        shellChannel = null
        scope.launch {
            try {
                // CRITICAL: wait for the reader AND writer to actually
                // exit their native calls before closing the channel.
                // Without this, ch.close() races with a ssh_channel_read
                // / ssh_channel_write in progress and corrupts libssh's
                // per-session cipher state — manifesting as
                // "Packet len too high" on the NEXT ssh_channel_open_session
                // the user triggers (i.e. the "Mantener" back then
                // reconnect flow).
                writeChannel.close()
                try { reader?.cancelAndJoin() } catch (_: Throwable) {}
                try { writer?.cancelAndJoin() } catch (_: Throwable) {}
                try { ch?.close() } catch (_: Throwable) {}
                _emulator.value = null
                if (disconnectSession && host != null) {
                    sessionManager.disconnect(host)
                }
            } finally {
                // kill the scope last so the in-flight teardown above
                // gets to complete
                scope.cancel()
            }
        }
    }

    /**
     * Apply a new color scheme to the running emulator. Call this when
     * the user changes the terminal skin in Settings while a session
     * is active.
     */
    fun applyColors(ansi: IntArray, fg: Int, bg: Int) {
        _emulator.value?.applyColorScheme(ansi, fg, bg)
    }

    /**
     * Inject raw bytes into the write channel, as if the user typed them.
     * Used by the snippet runner and potentially by paste operations.
     */
    fun sendInput(data: ByteArray) {
        writeChannel.trySend(data)
    }

    /** Retain launch-time contextual controls for this bridge's lifetime. */
    fun captureContextualKeys(keys: List<ContextualKey>) {
        contextualKeyState.capture(keys)
    }

    /** Sends mouse-wheel events to the remote PTY at the current terminal cell. */
    fun sendMouseWheel(steps: Int, column: Int, row: Int) {
        val ch = shellChannel ?: return
        if (steps == 0) return

        val events = encodeMouseWheelEvents(
            steps = steps,
            column = column,
            row = row,
            sgrMouse = _terminalModeState.value.sgrMouse,
            maxEvents = MAX_MOUSE_EVENTS,
        )
        scope.launch {
            for (event in events) {
                try {
                    ch.write(event, 0, event.size)
                } catch (_: Throwable) {
                    return@launch
                }
            }
        }
    }

    /** Sends a left mouse click to the remote PTY at the current terminal cell. */
    fun sendMouseClick(column: Int, row: Int) {
        val ch = shellChannel ?: return
        val events = encodeMouseClickEvents(
            column = column,
            row = row,
            sgrMouse = _terminalModeState.value.sgrMouse,
        )
        scope.launch {
            for (event in events) {
                try {
                    ch.write(event, 0, event.size)
                } catch (_: Throwable) {
                    return@launch
                }
            }
        }
    }

    companion object {
        private const val TAG = "TerminalBridge"
        private const val MAX_MOUSE_EVENTS = 16
    }
}
