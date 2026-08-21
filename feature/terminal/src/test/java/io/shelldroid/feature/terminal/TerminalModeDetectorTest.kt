package io.shelldroid.feature.terminal

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TerminalModeDetectorTest {
    @Test
    fun detectsModesSplitAcrossOutputChunks() {
        val detector = TerminalModeDetector()

        assertThat(detector.consume("\u001B[?100".encodeToByteArray())).isNull()
        assertThat(detector.consume("0h".encodeToByteArray())).isEqualTo(
            TerminalModeState(mouseTracking = true),
        )
    }

    @Test
    fun remainsActiveUntilAllMouseCaptureModesAreDisabled() {
        val detector = TerminalModeDetector()

        assertThat(detector.consume("\u001B[?1000h\u001B[?1002h".encodeToByteArray())?.mouseTracking).isTrue()
        assertThat(detector.consume("\u001B[?1000l".encodeToByteArray())?.mouseTracking).isTrue()
        assertThat(detector.consume("\u001B[?1002l".encodeToByteArray())?.mouseTracking).isFalse()
    }

    @Test
    fun tracksSgrMouseSeparatelyFromMouseCapture() {
        val detector = TerminalModeDetector()

        assertThat(detector.consume("\u001B[?1006h".encodeToByteArray())).isEqualTo(
            TerminalModeState(sgrMouse = true),
        )
        assertThat(detector.consume("\u001B[?1000h".encodeToByteArray())).isEqualTo(
            TerminalModeState(mouseTracking = true, sgrMouse = true),
        )
        assertThat(detector.consume("\u001B[?1006l".encodeToByteArray())).isEqualTo(
            TerminalModeState(mouseTracking = true),
        )
    }

    @Test
    fun tracksAlternateScreenAndBracketedPaste() {
        val detector = TerminalModeDetector()

        assertThat(detector.consume("\u001B[?1049;2004h".encodeToByteArray())).isEqualTo(
            TerminalModeState(alternateScreen = true, bracketedPaste = true),
        )
        assertThat(detector.consume("\u001B[?1049l".encodeToByteArray())).isEqualTo(
            TerminalModeState(bracketedPaste = true),
        )
    }

    @Test
    fun handlesSeveralPrivateModesInOneControlSequence() {
        val detector = TerminalModeDetector()

        assertThat(detector.consume("\u001B[?1000;1006;1049h".encodeToByteArray())).isEqualTo(
            TerminalModeState(mouseTracking = true, sgrMouse = true, alternateScreen = true),
        )
        assertThat(detector.consume("\u001B[?1000;1006;1049l".encodeToByteArray())).isEqualTo(
            TerminalModeState(),
        )
    }

    @Test
    fun ignoresRegularTerminalOutput() {
        val detector = TerminalModeDetector()

        assertThat(detector.consume("hello\r\n".encodeToByteArray())).isNull()
        assertThat(detector.state).isEqualTo(TerminalModeState())
    }

    @Test
    fun encodesSgrMouseWheelEventsWithRealCellCoordinates() {
        val events = encodeMouseWheelEvents(
            steps = 2,
            column = 12,
            row = 7,
            sgrMouse = true,
            maxEvents = 16,
        )

        assertThat(events.map { it.decodeToString() }).containsExactly(
            "\u001B[<65;12;7M",
            "\u001B[<65;12;7M",
        )
    }

    @Test
    fun encodesLegacyX10MouseWheelEventsWithRealCellCoordinates() {
        val events = encodeMouseWheelEvents(
            steps = -1,
            column = 12,
            row = 7,
            sgrMouse = false,
            maxEvents = 16,
        )

        assertThat(events.single().toList()).containsExactly(
            27.toByte(),
            91.toByte(),
            77.toByte(),
            96.toByte(),
            44.toByte(),
            39.toByte(),
        ).inOrder()
    }

    @Test
    fun encodesSgrLeftClickAsPressThenRelease() {
        val events = encodeMouseClickEvents(
            column = 12,
            row = 7,
            sgrMouse = true,
        )

        assertThat(events.map { it.decodeToString() }).containsExactly(
            "\u001B[<0;12;7M",
            "\u001B[<0;12;7m",
        ).inOrder()
    }

    @Test
    fun encodesLegacyX10LeftClickAsPressThenRelease() {
        val events = encodeMouseClickEvents(
            column = 12,
            row = 7,
            sgrMouse = false,
        )

        assertThat(events.map { it.toList() }).containsExactly(
            listOf(
                27.toByte(),
                91.toByte(),
                77.toByte(),
                32.toByte(),
                44.toByte(),
                39.toByte(),
            ),
            listOf(
                27.toByte(),
                91.toByte(),
                77.toByte(),
                35.toByte(),
                44.toByte(),
                39.toByte(),
            ),
        ).inOrder()
    }

    @Test
    fun capsMouseWheelEventsPerGestureTick() {
        val events = encodeMouseWheelEvents(
            steps = 20,
            column = 1,
            row = 1,
            sgrMouse = true,
            maxEvents = 3,
        )

        assertThat(events).hasSize(3)
    }
}
