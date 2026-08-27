package io.shelldroid.feature.terminal

import com.google.common.truth.Truth.assertThat
import java.nio.file.Files
import java.nio.file.Path
import org.junit.Test

class TerminalKeyboardRequestTest {
    @Test
    fun forceShowKeyboardDoesNotMutateComposerVisibility() {
        val source = Files.readAllBytes(
            Path.of(
                "src/main/java/io/shelldroid/feature/terminal/TerminalScreen.kt",
            ),
        ).decodeToString()
        val function = source.substringAfter("fun forceShowKeyboard() {")
            .substringBefore("\n    // ── Dialogs")

        assertThat(function).doesNotContain("showComposer")
    }
}
