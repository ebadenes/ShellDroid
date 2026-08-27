package io.shelldroid.feature.terminal

import io.shelldroid.core.ssh.ShellChannel

/** Maps a non-blocking shell read result to the terminal reader's next action. */
internal enum class TerminalReadAction {
    DATA,
    RETRY,
    CHECK_EOF,
    TERMINATE,
}

internal fun terminalReadAction(bytesRead: Int): TerminalReadAction = when {
    bytesRead > 0 -> TerminalReadAction.DATA
    bytesRead == ShellChannel.SSH_AGAIN -> TerminalReadAction.RETRY
    bytesRead == 0 -> TerminalReadAction.CHECK_EOF
    else -> TerminalReadAction.TERMINATE
}
