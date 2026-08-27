package io.shelldroid.feature.terminal

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.shelldroid.core.db.AppPreferences
import io.shelldroid.core.db.dao.HostDao
import io.shelldroid.core.db.entities.Snippet
import io.shelldroid.core.ssh.PendingAutoCommand
import io.shelldroid.core.ssh.PendingContextualKeys
import io.shelldroid.feature.snippets.data.SnippetRepository
import io.shelldroid.feature.terminal.skin.TerminalSkin
import io.shelldroid.feature.terminal.skin.TerminalSkinRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/**
 * Thin presenter around a [TerminalBridge] fetched from the
 * [TerminalBridgeRegistry]. The bridge OUTLIVES this VM — when the
 * user hits back on the terminal screen the VM is destroyed but the
 * bridge keeps running (reader, writer, emulator, shell channel) so
 * coming back to the terminal screen is instantaneous and never tears
 * down the libssh session state mid-flight (the BR1 race).
 *
 * Explicit disconnect via [disconnectAndRelease] releases the bridge
 * from the registry and tears it down.
 */
@HiltViewModel
class TerminalViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val hostDao: HostDao,
    private val bridgeRegistry: TerminalBridgeRegistry,
    private val snippetRepo: SnippetRepository,
    private val skinRepository: TerminalSkinRepository,
    private val appPreferences: AppPreferences,
) : ViewModel() {

    val skin: StateFlow<TerminalSkin> = skinRepository.selected
        .stateIn(viewModelScope, SharingStarted.Eagerly, skinRepository.current())

    /** User-controlled "keep screen on while in terminal" preference. */
    val keepScreenOn: StateFlow<Boolean> = appPreferences.keepScreenOnFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** All snippets, observable for the snippet picker dialog. */
    val snippets: StateFlow<List<Snippet>> = snippetRepo.observeAll()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _composerState = MutableStateFlow(initialComposerState())
    internal val composerState: StateFlow<ComposerState> = _composerState.asStateFlow()

    private val _composerVisible = MutableStateFlow(false)
    internal val composerVisible: StateFlow<Boolean> = _composerVisible.asStateFlow()

    internal fun onComposerText(text: String) {
        _composerState.value = reduceText(_composerState.value, text)
    }

    internal fun onAddAttachments(attachments: List<ComposerAttachment>) {
        _composerState.value = reduceAddAttachments(_composerState.value, attachments)
    }

    internal fun onRemoveAttachment(uri: String) {
        _composerState.value = reduceRemoveAttachment(_composerState.value, uri)
    }

    internal fun setComposerVisible(visible: Boolean) {
        _composerVisible.value = visible
    }

    /**
     * Read the content of a content [uri]. Returns a [AttachmentContent]
     * with either text content or base64-encoded binary content.
     */
    private sealed class AttachmentContent {
        data class Text(val content: String) : AttachmentContent()
        data class Binary(val base64: String, val fileName: String) : AttachmentContent()
    }

    private fun readAttachmentContent(uri: Uri, displayName: String): AttachmentContent? {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri) ?: return null
            inputStream.use { input ->
                val bytes = input.readBytes()
                // Try to decode as UTF-8
                val text = String(bytes, Charsets.UTF_8)
                // Validate it's valid UTF-8 by re-encoding and comparing
                if (text.toByteArray(Charsets.UTF_8).size == bytes.size) {
                    AttachmentContent.Text(text)
                } else {
                    // Binary file (image, etc.) - encode as base64
                    val base64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                    AttachmentContent.Binary(base64, displayName)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read attachment content", e)
            null
        }
    }

    /**
     * Submit the composer draft. The text payload is sent through the
     * bridge after waiting for Running. Attachments are sent via OSC 52
     * sequence to the remote terminal's clipboard buffer.
     * Empty drafts with no attachments are no-ops.
     * Draft and attachments are cleared on successful submit.
     */
    internal fun submitComposer() {
        val state = _composerState.value
        if (!validateSubmit(state)) return

        val bridge = _bridge.value ?: return
        viewModelScope.launch {
            bridge.state.first { it is TerminalBridge.State.Running }
            
            // Send text payload
            val bracketedPaste = bridge.terminalModeState.value.bracketedPaste
            val textPayload = buildPayload(state, bracketedPaste)
            if (textPayload.isNotEmpty()) {
                bridge.sendInput(textPayload)
                bridge.sendInput("\n".toByteArray(Charsets.UTF_8))
            }
            
            // Send attachments via OSC 52 (clipboard buffer)
            state.attachments.forEach { attachment ->
                val uri = Uri.parse(attachment.uri)
                readAttachmentContent(uri, attachment.displayName)?.let { content ->
                    when (content) {
                        is AttachmentContent.Text -> {
                            // Text files: send via OSC 52 as well
                            val base64 = android.util.Base64.encodeToString(
                                content.content.toByteArray(Charsets.UTF_8),
                                android.util.Base64.NO_WRAP
                            )
                            sendOsc52(bridge, base64)
                        }
                        is AttachmentContent.Binary -> {
                            // Binary files (images, PDFs): send via OSC 52
                            sendOsc52(bridge, content.base64)
                        }
                    }
                }
            }
            
            _composerState.value = reduceClearComposer(state)
        }
    }

    /**
     * Send base64 data to the remote terminal's clipboard via OSC 52 sequence.
     * Format: ESC ] 52 ; c ; <base64> BEL
     * The remote agent can read this from the clipboard buffer.
     */
    private fun sendOsc52(bridge: TerminalBridge, base64Data: String) {
        val osc52 = "\u001b]52;c;$base64Data\u0007"
        bridge.sendInput(osc52.toByteArray(Charsets.UTF_8))
        bridge.sendInput("\n".toByteArray(Charsets.UTF_8))
    }

    /**
     * Send a snippet's command text into the active shell channel.
     * Appends a newline so the command actually executes.
     */
    fun runSnippet(snippet: Snippet) {
        sendCommand(snippet.command)
    }

    /**
     * Send a raw command (plus newline) to the active bridge. Used both
     * by the in-terminal snippet picker ([runSnippet]) and by the
     * pending-auto-command drain in TerminalScreen.
     *
     * Waits for the bridge to be in the Running state before sending so
     * a command dispatched during connect is sent to the remote shell
     * and not dropped on the floor.
     */
    fun sendCommand(command: String) {
        val b = _bridge.value ?: return
        viewModelScope.launch {
            b.state.first { it is TerminalBridge.State.Running }
            b.sendInput((command + "\n").toByteArray(Charsets.UTF_8))
        }
    }

    private val _title = MutableStateFlow("Terminal")
    val title: StateFlow<String> = _title.asStateFlow()

    @Volatile private var currentHostId: String? = null

    private val _bridge = MutableStateFlow<TerminalBridge?>(null)
    /**
     * Backing [TerminalBridge] for the current [hostId]. Call [attach]
     * first to populate. Null before attach or after
     * [disconnectAndRelease]. Exposed as a [StateFlow] so the Compose
     * screen can recompose when it becomes available.
     */
    val bridge: StateFlow<TerminalBridge?> = _bridge.asStateFlow()

    /**
     * Attach to the warm SSH session for [hostId]. Idempotent —
     * subsequent calls while already attached to the same host are
     * no-ops, and calls for a different host while the previous one
     * is still alive implicitly rebind (but this VM is per-screen
     * anyway so that should not happen in practice).
     *
     * The bridge is fetched from the [TerminalBridgeRegistry] so the
     * same instance is returned across VM lifecycles for the same host.
     */
    fun attach(
        hostId: String,
        cols: Int,
        rows: Int,
        foreground: Int,
        background: Int,
    ) {
        if (currentHostId == hostId && _bridge.value != null) return
        currentHostId = hostId
        Log.d(TAG, "attach(host=$hostId ${cols}x${rows})")

        viewModelScope.launch {
            val host = hostDao.findById(hostId) ?: return@launch
            _title.value = host.name.ifBlank { "${host.username}@${host.hostname}" }
        }

        val b = bridgeRegistry.getOrCreate(hostId)
        _bridge.value = b
        b.captureContextualKeys(PendingContextualKeys.take(hostId))
        val currentSkin = skinRepository.current()
        b.attach(
            hostId = hostId,
            initialCols = cols,
            initialRows = rows,
            defaultForeground = foreground,
            defaultBackground = background,
            ansiPalette = currentSkin.ansi,
        )

        // Pending auto-commands stay lifecycle-driven so a snippet dispatched
        // after a warm re-entry is delivered to the running bridge.
    }

    /**
     * Hard-disconnect: release the bridge from the registry AND
     * disconnect the underlying SSH session from [SshSessionManager].
     * Called from the back dialog's "Desconectar" option. If the host
     * was created via Quick Connect without "Save connection" checked
     * (`ephemeral = true`), it is also deleted from the database so it
     * does not pollute the hosts list.
     */
    fun disconnectAndRelease() {
        val host = currentHostId ?: return
        Log.d(TAG, "disconnectAndRelease($host)")
        bridgeRegistry.release(host, disconnectSession = true)
        _bridge.value = null
        currentHostId = null
        viewModelScope.launch {
            val record = hostDao.findById(host)
            if (record != null && record.ephemeral) {
                hostDao.delete(record)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        // DO NOT detach the bridge. It lives in TerminalBridgeRegistry
        // and outlives this VM by design. The next TerminalScreen /
        // TerminalViewModel for the same host will get the same bridge
        // back instantly with zero reconnect work.
        Log.d(TAG, "onCleared — bridge left alive in registry for $currentHostId")
    }

    /** Persist the font size so it survives process death. */
    fun persistFontSize(sp: Float) {
        skinRepository.setFontSize(sp)
    }

    companion object {
        private const val TAG = "TerminalVM"
        private const val ATTACHMENTS_CACHE_DIR = "composer_attachments"
    }
}
