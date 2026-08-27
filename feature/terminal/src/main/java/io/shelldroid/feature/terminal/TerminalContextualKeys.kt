package io.shelldroid.feature.terminal

import io.shelldroid.core.ssh.ContextualKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Contextual controls owned by one live terminal bridge. */
internal class TerminalContextualKeys {
    private val _keys = MutableStateFlow<List<ContextualKey>>(emptyList())
    val keys: StateFlow<List<ContextualKey>> = _keys.asStateFlow()

    /** Transfers a launch-time offer without erasing controls on re-entry. */
    fun capture(pending: List<ContextualKey>) {
        if (pending.isNotEmpty()) _keys.value = pending
    }

    fun clear() {
        _keys.value = emptyList()
    }
}
