package io.shelldroid.feature.terminal

private const val BRACKETED_PASTE_START = "\u001B[200~"
private const val BRACKETED_PASTE_END = "\u001B[201~"

internal enum class TerminalCopyAction {
    START_SELECTION,
    COPY_SELECTION,
    COPY_LAST_OUTPUT,
}

internal fun resolveCopyAction(
    selectionSupported: Boolean,
    selectionActive: Boolean,
): TerminalCopyAction = when {
    !selectionSupported -> TerminalCopyAction.COPY_LAST_OUTPUT
    selectionActive -> TerminalCopyAction.COPY_SELECTION
    else -> TerminalCopyAction.START_SELECTION
}

internal fun formatPastePayload(text: CharSequence, bracketedPaste: Boolean): ByteArray {
    val payload = if (bracketedPaste) {
        buildString(text.length + BRACKETED_PASTE_START.length + BRACKETED_PASTE_END.length) {
            append(BRACKETED_PASTE_START)
            append(text)
            append(BRACKETED_PASTE_END)
        }
    } else {
        text.toString()
    }
    return payload.toByteArray(Charsets.UTF_8)
}

internal fun preserveImeStateDuringSnippetPicker(
    currentRequestedState: Boolean,
    observedImeState: Boolean,
    snippetPickerVisible: Boolean,
): Boolean = if (snippetPickerVisible) currentRequestedState else observedImeState
