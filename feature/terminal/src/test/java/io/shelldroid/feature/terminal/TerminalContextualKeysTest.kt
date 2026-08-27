package io.shelldroid.feature.terminal

import com.google.common.truth.Truth.assertThat
import io.shelldroid.core.ssh.ContextualKey
import io.shelldroid.core.ssh.PendingContextualKeys
import org.junit.Test

class TerminalContextualKeysTest {
    @Test
    fun `captures pending keys once and retains them across lifecycle re-entry`() {
        val hostId = "herdr-lifecycle"
        val keys = listOf(ContextualKey("New", byteArrayOf(2, 'c'.code.toByte())))
        val state = TerminalContextualKeys()
        PendingContextualKeys.set(hostId, keys)

        state.capture(PendingContextualKeys.take(hostId))
        state.capture(PendingContextualKeys.take(hostId))

        assertThat(state.keys.value).containsExactlyElementsIn(keys)
    }

    @Test
    fun `retains keys when a recreated terminal presenter attaches to the same bridge`() {
        val hostId = "herdr-recreation"
        val keys = listOf(ContextualKey("Detach", byteArrayOf(2, 'q'.code.toByte())))
        val state = TerminalContextualKeys()
        PendingContextualKeys.set(hostId, keys)

        state.capture(PendingContextualKeys.take(hostId))
        // A recreated Activity obtains the existing bridge; its pending launch is empty.
        state.capture(PendingContextualKeys.take(hostId))

        assertThat(state.keys.value).containsExactlyElementsIn(keys)
    }

    @Test
    fun `clears keys when the bridge closes`() {
        val state = TerminalContextualKeys()
        state.capture(listOf(ContextualKey("New", byteArrayOf(2))))

        state.clear()

        assertThat(state.keys.value).isEmpty()
    }
}
