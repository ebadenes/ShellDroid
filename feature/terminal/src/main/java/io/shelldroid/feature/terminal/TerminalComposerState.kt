package io.shelldroid.feature.terminal

internal data class ComposerAttachment(
    val uri: String,
    val displayName: String,
)

internal data class ComposerState(
    val draft: String = "",
    val attachments: List<ComposerAttachment> = emptyList(),
) {
    val canSubmit: Boolean get() = draft.isNotBlank() || attachments.isNotEmpty()
}

internal fun initialComposerState(): ComposerState = ComposerState()

internal fun reduceText(s: ComposerState, t: String): ComposerState = s.copy(draft = t)

internal fun reduceAddAttachments(
    s: ComposerState,
    attachments: List<ComposerAttachment>,
): ComposerState = s.copy(attachments = s.attachments + attachments)

internal fun reduceRemoveAttachment(
    s: ComposerState,
    uri: String,
): ComposerState = s.copy(attachments = s.attachments.filterNot { it.uri == uri })

internal fun reduceClearComposer(s: ComposerState): ComposerState =
    s.copy(draft = "", attachments = emptyList())

internal fun validateSubmit(s: ComposerState): Boolean = s.canSubmit

internal fun buildPayload(s: ComposerState, bracketedPaste: Boolean): ByteArray =
    formatPastePayload(s.draft, bracketedPaste)
