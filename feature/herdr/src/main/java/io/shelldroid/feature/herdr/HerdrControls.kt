package io.shelldroid.feature.herdr

/**
 * Herdr's default command suffixes are intentionally local defaults. The app
 * does not inspect or mutate the remote `config.toml`.
 */
const val DEFAULT_HERDR_PREFIX = "Ctrl+B"

data class HerdrControl(
    val label: String,
    val iconName: String,
    val bytes: ByteArray,
)

/** Returns a canonical prefix only when Shelldroid can emit it as terminal input. */
fun normalizeHerdrPrefix(input: String): String? {
    val compact = input.trim().replace(Regex("\\s+"), "")
    val control = Regex("(?i)^ctrl\\+([a-z])$").matchEntire(compact)
    if (control != null) return "Ctrl+${control.groupValues[1].uppercase()}"

    val alt = Regex("(?i)^alt\\+([a-z])$").matchEntire(compact)
    if (alt != null) return "Alt+${alt.groupValues[1].uppercase()}"

    val function = Regex("(?i)^f([1-9]|1[0-2])$").matchEntire(compact)
    return function?.let { "F${it.groupValues[1]}" }
}

/**
 * Constructs the command chords used by Herdr's default bindings. Invalid
 * settings fall back to Ctrl+B so a malformed value can never disable input.
 */
fun buildHerdrControls(prefix: String): List<HerdrControl> {
    val prefixBytes = herdrPrefixBytes(normalizeHerdrPrefix(prefix) ?: DEFAULT_HERDR_PREFIX)
    fun chord(vararg suffix: ByteArray) = prefixBytes + suffix.flatMap { it.asIterable() }.toByteArray()

    return listOf(
        HerdrControl("Detach", "close", chord("q".encodeToByteArray())),
        HerdrControl("Goto", "search", chord("g".encodeToByteArray())),
        HerdrControl("Workspace up", "arrow_upward", chord("w".encodeToByteArray(), UP, ENTER)),
        HerdrControl("Workspace down", "arrow_downward", chord("w".encodeToByteArray(), DOWN, ENTER)),
        HerdrControl("Previous tab", "navigate_before", chord("p".encodeToByteArray())),
        HerdrControl("Next tab", "navigate_next", chord("n".encodeToByteArray())),
        HerdrControl("Toggle Herdr left sidebar", "sidebar_left", chord("b".encodeToByteArray())),
    )
}

private fun herdrPrefixBytes(prefix: String): ByteArray = when {
    prefix.startsWith("Ctrl+") -> byteArrayOf((prefix.last().code - 'A'.code + 1).toByte())
    prefix.startsWith("Alt+") -> byteArrayOf(ESC, prefix.last().lowercaseChar().code.toByte())
    else -> FUNCTION_KEYS.getValue(prefix)
}

private const val ESC: Byte = 0x1b
private val UP = "\u001b[A".encodeToByteArray()
private val DOWN = "\u001b[B".encodeToByteArray()
private val ENTER = byteArrayOf('\r'.code.toByte())
private val FUNCTION_KEYS = mapOf(
    "F1" to "\u001bOP", "F2" to "\u001bOQ", "F3" to "\u001bOR", "F4" to "\u001bOS",
    "F5" to "\u001b[15~", "F6" to "\u001b[17~", "F7" to "\u001b[18~", "F8" to "\u001b[19~",
    "F9" to "\u001b[20~", "F10" to "\u001b[21~", "F11" to "\u001b[23~", "F12" to "\u001b[24~",
).mapValues { it.value.encodeToByteArray() }
