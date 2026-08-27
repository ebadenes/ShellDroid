package io.shelldroid.feature.terminal

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ToolsMenuStateTest {
    @Test
    fun `tools trigger toggles the menu and every action closes it`() {
        assertThat(nextToolsMenuState(false, ToolsMenuEvent.TriggerTapped)).isTrue()
        assertThat(nextToolsMenuState(true, ToolsMenuEvent.TriggerTapped)).isFalse()
        assertThat(nextToolsMenuState(true, ToolsMenuEvent.ActionInvoked)).isFalse()
        assertThat(nextToolsMenuState(true, ToolsMenuEvent.Dismissed)).isFalse()
    }
}
