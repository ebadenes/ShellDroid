package io.shelldroid.core.ssh

import java.util.concurrent.ConcurrentHashMap

/** Neutral, one-shot keyboard extension point for a terminal launch. */
data class ContextualKey(
    val label: String,
    val bytes: ByteArray,
    /** Optional generic Material icon identifier supplied by a contextual feature. */
    val iconName: String? = null,
)

object PendingContextualKeys {
    private val values = ConcurrentHashMap<String, List<ContextualKey>>()
    fun set(hostId: String, keys: List<ContextualKey>) { values[hostId] = keys }
    fun take(hostId: String): List<ContextualKey> = values.remove(hostId).orEmpty()
}
