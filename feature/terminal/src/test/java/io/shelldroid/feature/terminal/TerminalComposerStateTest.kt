package io.shelldroid.feature.terminal

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TerminalComposerStateTest {
    @Test
    fun initialStateHasEmptyDraftAndAttachmentsAndCannotSubmit() {
        val state = initialComposerState()

        assertThat(state.draft).isEmpty()
        assertThat(state.attachments).isEmpty()
        assertThat(state.canSubmit).isFalse()
    }

    @Test
    fun reduceTextUpdatesDraft() {
        val state = reduceText(initialComposerState(), "ls -la")

        assertThat(state.draft).isEqualTo("ls -la")
    }

    @Test
    fun canSubmitIsTrueWhenDraftIsNonBlank() {
        val state = initialComposerState().copy(draft = "echo hello")

        assertThat(state.canSubmit).isTrue()
    }

    @Test
    fun canSubmitIsTrueWhenThereAreAttachments() {
        val state = initialComposerState().copy(
            attachments = listOf(ComposerAttachment(uri = "content://foo", displayName = "foo.txt")),
        )

        assertThat(state.canSubmit).isTrue()
    }

    @Test
    fun validateSubmitRejectsEmptyDraftAndNoAttachments() {
        val state = initialComposerState()

        assertThat(validateSubmit(state)).isFalse()
    }

    @Test
    fun validateSubmitRejectsWhitespaceOnlyDraftAndNoAttachments() {
        val state = initialComposerState().copy(draft = "   \n\t  ")

        assertThat(validateSubmit(state)).isFalse()
    }

    @Test
    fun buildPayloadWrapsMultilineDraftWithBracketedPasteMarkers() {
        val state = initialComposerState().copy(draft = "echo hello\npwd")

        val payload = buildPayload(state, bracketedPaste = true)

        assertThat(payload.decodeToString()).isEqualTo("\u001B[200~echo hello\npwd\u001B[201~")
    }

    @Test
    fun buildPayloadPassesThroughRawDraftWhenBracketedPasteIsDisabled() {
        val state = initialComposerState().copy(draft = "echo hello")

        val payload = buildPayload(state, bracketedPaste = false)

        assertThat(payload.decodeToString()).isEqualTo("echo hello")
    }

    @Test
    fun buildPayloadPreservesUnicodeCharacters() {
        val state = initialComposerState().copy(draft = "λ 你好 🚀")

        val payload = buildPayload(state, bracketedPaste = false)

        assertThat(payload.decodeToString()).isEqualTo("λ 你好 🚀")
    }

    @Test
    fun reduceAddAttachmentsAppendsToList() {
        val attachment = ComposerAttachment(uri = "content://foo", displayName = "foo.txt")
        val state = reduceAddAttachments(initialComposerState(), listOf(attachment))

        assertThat(state.attachments).containsExactly(attachment)
    }

    @Test
    fun reduceAddAttachmentsPreservesExistingAttachments() {
        val first = ComposerAttachment(uri = "content://first", displayName = "first.txt")
        val second = ComposerAttachment(uri = "content://second", displayName = "second.txt")
        val state = reduceAddAttachments(
            initialComposerState().copy(attachments = listOf(first)),
            listOf(second),
        )

        assertThat(state.attachments).containsExactly(first, second).inOrder()
    }

    @Test
    fun reduceRemoveAttachmentFiltersByUri() {
        val keep = ComposerAttachment(uri = "content://keep", displayName = "keep.txt")
        val remove = ComposerAttachment(uri = "content://remove", displayName = "remove.txt")
        val state = reduceRemoveAttachment(
            initialComposerState().copy(attachments = listOf(keep, remove)),
            uri = "content://remove",
        )

        assertThat(state.attachments).containsExactly(keep)
    }

    @Test
    fun reduceClearComposerResetsDraftAndAttachments() {
        val state = initialComposerState()
            .copy(draft = "echo hello", attachments = listOf(ComposerAttachment("content://x", "x.txt")))

        val cleared = reduceClearComposer(state)

        assertThat(cleared.draft).isEmpty()
        assertThat(cleared.attachments).isEmpty()
    }
}
