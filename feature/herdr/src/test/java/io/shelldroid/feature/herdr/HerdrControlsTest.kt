package io.shelldroid.feature.herdr

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HerdrControlsTest {
    @Test
    fun `normalizes supported prefixes and rejects unsupported input`() {
        assertThat(normalizeHerdrPrefix(" ctrl + b ")).isEqualTo("Ctrl+B")
        assertThat(normalizeHerdrPrefix("ALT+x")).isEqualTo("Alt+X")
        assertThat(normalizeHerdrPrefix("f12")).isEqualTo("F12")
        assertThat(normalizeHerdrPrefix("Ctrl+1")).isNull()
        assertThat(normalizeHerdrPrefix("Shift+X")).isNull()
    }

    @Test
    fun `builds every Herdr default chord in the requested order`() {
        val controls = buildHerdrControls("Ctrl+B")

        assertThat(controls.map { it.label }).containsExactly(
            "Detach", "Goto", "Workspace up", "Workspace down", "Previous tab", "Next tab",
            "Toggle Herdr left sidebar",
        ).inOrder()
        assertThat(controls.map { it.bytes.decodeToString() }).containsExactly(
            "\u0002q", "\u0002g", "\u0002w\u001b[A\r", "\u0002w\u001b[B\r", "\u0002p", "\u0002n", "\u0002b",
        ).inOrder()
    }

    @Test
    fun `supports alt and function-key prefixes and falls back safely`() {
        assertThat(buildHerdrControls("Alt+X").first().bytes.decodeToString()).isEqualTo("\u001bxq")
        assertThat(buildHerdrControls("F12").first().bytes.decodeToString()).isEqualTo("\u001b[24~q")
        assertThat(buildHerdrControls("broken").first().bytes.decodeToString()).isEqualTo("\u0002q")
    }
}
