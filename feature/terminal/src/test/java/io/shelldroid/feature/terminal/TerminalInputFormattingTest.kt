package io.shelldroid.feature.terminal

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TerminalInputFormattingTest {
    @Test
    fun startsSelectionWhenSelectionSupportExistsAndNoSelectionIsActive() {
        val action = resolveCopyAction(selectionSupported = true, selectionActive = false)

        assertThat(action).isEqualTo(TerminalCopyAction.START_SELECTION)
    }

    @Test
    fun copiesSelectionWhenSelectionIsAlreadyActive() {
        val action = resolveCopyAction(selectionSupported = true, selectionActive = true)

        assertThat(action).isEqualTo(TerminalCopyAction.COPY_SELECTION)
    }

    @Test
    fun fallsBackToCopyLastOutputWhenSelectionSupportIsUnavailable() {
        val action = resolveCopyAction(selectionSupported = false, selectionActive = false)

        assertThat(action).isEqualTo(TerminalCopyAction.COPY_LAST_OUTPUT)
    }

    @Test
    fun wrapsClipboardPasteWithBracketedSequencesWhenModeIsActive() {
        val payload = formatPastePayload("echo hello", bracketedPaste = true)

        assertThat(payload.decodeToString()).isEqualTo("\u001B[200~echo hello\u001B[201~")
    }

    @Test
    fun preservesMultilineContentInsideBracketedPastePayload() {
        val payload = formatPastePayload("echo hello\npwd\n", bracketedPaste = true)

        assertThat(payload.decodeToString()).isEqualTo("\u001B[200~echo hello\npwd\n\u001B[201~")
    }

    @Test
    fun leavesClipboardPasteRawWhenBracketedPasteIsDisabled() {
        val payload = formatPastePayload("echo hello", bracketedPaste = false)

        assertThat(payload.decodeToString()).isEqualTo("echo hello")
    }

    @Test
    fun preservesUnicodeContentWithoutLosingUtf8Characters() {
        val payload = formatPastePayload("λ 你好 🚀", bracketedPaste = false)

        assertThat(payload.decodeToString()).isEqualTo("λ 你好 🚀")
    }

    @Test
    fun wrapsEmptyPayloadWithBracketedPasteMarkersWhenModeIsActive() {
        val payload = formatPastePayload("", bracketedPaste = true)

        assertThat(payload.decodeToString()).isEqualTo("\u001B[200~\u001B[201~")
    }

    @Test
    fun keepsRequestedImeStateWhenSnippetPickerIsVisible() {
        val requestedState = preserveImeStateDuringSnippetPicker(
            currentRequestedState = true,
            observedImeState = false,
            snippetPickerVisible = true,
        )

        assertThat(requestedState).isTrue()
    }
}
