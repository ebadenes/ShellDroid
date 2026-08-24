package io.shelldroid.feature.terminal

data class TerminalModeState(
    val mouseTracking: Boolean = false,
    val sgrMouse: Boolean = false,
    val alternateScreen: Boolean = false,
    val bracketedPaste: Boolean = false,
)

/** Tracks xterm private modes in a stream of terminal output bytes. */
internal class TerminalModeDetector {
    private val pending = StringBuilder()
    private val mouseModes = mutableSetOf<Int>()
    private var alternateScreen = false
    private var bracketedPaste = false

    var state: TerminalModeState = TerminalModeState()
        private set

    fun reset() {
        pending.clear()
        mouseModes.clear()
        alternateScreen = false
        bracketedPaste = false
        state = TerminalModeState()
    }

    /** Returns the new state when a mode change was detected. */
    fun consume(bytes: ByteArray): TerminalModeState? {
        var changed = false

        for (byte in bytes) {
            pending.append(byte.toInt().and(0xff).toChar())
            if (pending.length > MAX_PENDING_LENGTH) {
                pending.delete(0, pending.length - MAX_PENDING_LENGTH)
            }

            while (true) {
                val match = PRIVATE_MODE.find(pending) ?: break
                val enabling = match.groupValues[2] == "h"
                match.groupValues[1]
                    .split(';')
                    .mapNotNull(String::toIntOrNull)
                    .forEach { mode ->
                        when (mode) {
                            in MOUSE_TRACKING_MODES -> if (enabling) mouseModes += mode else mouseModes -= mode
                            MODE_ALTERNATE_SCREEN -> alternateScreen = enabling
                            MODE_BRACKETED_PASTE -> bracketedPaste = enabling
                        }
                    }
                pending.delete(0, match.range.last + 1)
                changed = true
            }
        }

        val newState = TerminalModeState(
            mouseTracking = mouseModes.any { it in MOUSE_CAPTURE_MODES },
            sgrMouse = MODE_SGR_MOUSE in mouseModes,
            alternateScreen = alternateScreen,
            bracketedPaste = bracketedPaste,
        )
        if (newState == state) return if (changed) state else null
        state = newState
        return state
    }

    private companion object {
        const val MAX_PENDING_LENGTH = 64
        const val MODE_SGR_MOUSE = 1006
        const val MODE_ALTERNATE_SCREEN = 1049
        const val MODE_BRACKETED_PASTE = 2004
        val MOUSE_CAPTURE_MODES = setOf(1000, 1002, 1003)
        val MOUSE_TRACKING_MODES = MOUSE_CAPTURE_MODES + MODE_SGR_MOUSE
        val PRIVATE_MODE = Regex("\\u001B\\[\\?([0-9;]+)([hl])")
    }
}

internal fun encodeMouseWheelEvents(
    steps: Int,
    column: Int,
    row: Int,
    sgrMouse: Boolean,
    maxEvents: Int,
): List<ByteArray> {
    if (steps == 0 || maxEvents <= 0) return emptyList()

    val button = if (steps > 0) MOUSE_WHEEL_DOWN_BUTTON else MOUSE_WHEEL_UP_BUTTON
    val events = kotlin.math.abs(steps).coerceAtMost(maxEvents)
    return List(events) {
        encodeMouseEvent(
            button = button,
            column = column,
            row = row,
            sgrMouse = sgrMouse,
            release = false,
        )
    }
}

internal fun encodeMouseClickEvents(
    column: Int,
    row: Int,
    sgrMouse: Boolean,
): List<ByteArray> = listOf(
    encodeMouseEvent(
        button = MOUSE_LEFT_BUTTON,
        column = column,
        row = row,
        sgrMouse = sgrMouse,
        release = false,
    ),
    encodeMouseEvent(
        button = MOUSE_LEFT_BUTTON,
        column = column,
        row = row,
        sgrMouse = sgrMouse,
        release = true,
    ),
)

private fun encodeMouseEvent(
    button: Int,
    column: Int,
    row: Int,
    sgrMouse: Boolean,
    release: Boolean,
): ByteArray {
    val col = column.coerceAtLeast(1)
    val line = row.coerceAtLeast(1)
    return if (sgrMouse) {
        val suffix = if (release) 'm' else 'M'
        "\u001B[<$button;$col;${line}$suffix".encodeToByteArray()
    } else {
        val legacyButton = when {
            release -> MOUSE_RELEASE_BUTTON
            else -> button
        }
        byteArrayOf(
            27, 91, 77,
            (legacyButton + 32).toByte(),
            (col + 32).coerceIn(0, 255).toByte(),
            (line + 32).coerceIn(0, 255).toByte(),
        )
    }
}

private const val MOUSE_LEFT_BUTTON = 0
private const val MOUSE_RELEASE_BUTTON = 3
private const val MOUSE_WHEEL_UP_BUTTON = 64
private const val MOUSE_WHEEL_DOWN_BUTTON = 65
