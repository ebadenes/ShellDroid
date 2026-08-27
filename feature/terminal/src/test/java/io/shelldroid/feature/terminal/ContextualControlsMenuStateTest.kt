package io.shelldroid.feature.terminal

import com.google.common.truth.Truth.assertThat
import io.shelldroid.core.ssh.ContextualKey
import org.junit.Test

class ContextualControlsMenuStateTest {
    @Test
    fun `contextual trigger is visible only when contextual controls exist`() {
        assertThat(hasContextualControls(emptyList())).isFalse()
        assertThat(hasContextualControls(listOf(ContextualKey("Action", byteArrayOf(2))))).isTrue()
    }

    @Test
    fun `action invocation and dismissal close the contextual menu`() {
        assertThat(nextContextualControlsMenuState(false, ContextualControlsMenuEvent.TriggerTapped)).isTrue()
        assertThat(nextContextualControlsMenuState(true, ContextualControlsMenuEvent.TriggerTapped)).isFalse()
        assertThat(nextContextualControlsMenuState(true, ContextualControlsMenuEvent.ActionInvoked)).isFalse()
        assertThat(nextContextualControlsMenuState(true, ContextualControlsMenuEvent.Dismissed)).isFalse()
    }

    @Test
    fun `every invoked contextual action closes an open menu`() {
        listOf("Detach", "Goto", "Workspace up", "Workspace down", "Previous tab", "Next tab", "Sidebar")
            .forEach { _ ->
                assertThat(
                    nextContextualControlsMenuState(true, ContextualControlsMenuEvent.ActionInvoked),
                ).isFalse()
            }
    }
}
