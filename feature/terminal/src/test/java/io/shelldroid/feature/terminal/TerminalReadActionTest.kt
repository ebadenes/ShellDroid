package io.shelldroid.feature.terminal

import com.google.common.truth.Truth.assertThat
import io.shelldroid.core.ssh.ShellChannel
import org.junit.Test

class TerminalReadActionTest {
    @Test
    fun retriesAfterSshAgainThenProcessesDataWithoutTerminating() {
        val actions = listOf(
            terminalReadAction(ShellChannel.SSH_AGAIN),
            terminalReadAction(4),
        )

        assertThat(actions).containsExactly(
            TerminalReadAction.RETRY,
            TerminalReadAction.DATA,
        ).inOrder()
        assertThat(actions).doesNotContain(TerminalReadAction.TERMINATE)
    }
}
