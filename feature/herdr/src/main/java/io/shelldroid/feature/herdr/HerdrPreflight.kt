package io.shelldroid.feature.herdr

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Pure protocol boundary for the optional Herdr feature. */
data class HerdrSession(val name: String)

/**
 * Resolve Herdr from the remote user's login environment, then replace the
 * shell with the resolved executable. The command writes only Herdr's JSON to
 * stdout; command lookup and shell diagnostics remain on stderr.
 */
internal const val HERDR_PREFLIGHT_COMMAND =
    "sh -lc 'herdr_path=\$(command -v herdr) || exit 127; exec \"\$herdr_path\" session list --json'"

/** Distinguishes an unresolved preference from an explicit opt-in/out. */
enum class HerdrPreflightGate { AwaitingPreference, Skip, Probe }

fun herdrPreflightGate(enabled: Boolean?): HerdrPreflightGate = when (enabled) {
    null -> HerdrPreflightGate.AwaitingPreference
    true -> HerdrPreflightGate.Probe
    false -> HerdrPreflightGate.Skip
}

/** Explains whether opening a terminal starts a connection or resumes one. */
enum class HerdrLaunchIntent { NewConnection, ResumeExistingTerminal }

/**
 * The single navigation gate for every terminal entry point. A notification
 * resume must not probe or alter the already running terminal, while every
 * newly established connection follows the optional Herdr preflight.
 */
fun herdrNavigationGate(
    intent: HerdrLaunchIntent,
    enabled: Boolean?,
): HerdrPreflightGate = when (intent) {
    HerdrLaunchIntent.NewConnection -> herdrPreflightGate(enabled)
    HerdrLaunchIntent.ResumeExistingTerminal -> HerdrPreflightGate.Skip
}

internal fun parseRunningHerdrSessions(output: String): List<HerdrSession>? {
    val trimmed = output.trim()
    if (trimmed.isEmpty() || trimmed.length > 64 * 1024) return null
    return try {
        val sessions = when (val root = Json.parseToJsonElement(trimmed)) {
            is JsonArray -> root
            is JsonObject -> root["sessions"] as? JsonArray ?: return null
            else -> return null
        }
        sessions.mapNotNull { session ->
            val objectJson = session as? JsonObject ?: return@mapNotNull null
            val name = (objectJson["name"] as? JsonPrimitive)
                ?.takeIf { it.isString }
                ?.content
            val running = objectJson.booleanValue("running") || objectJson.booleanValue("active")
            name?.takeIf { running && it.all { char -> char.isLetterOrDigit() || char in "._-" } }?.let(::HerdrSession)
        }.distinctBy { it.name }
    } catch (_: SerializationException) {
        null
    }
}

private fun JsonObject.booleanValue(name: String): Boolean =
    (this[name] as? JsonPrimitive)
        ?.takeUnless { it.isString }
        ?.content
        ?.toBooleanStrictOrNull() == true

fun attachCommand(session: HerdrSession): String = "herdr session attach ${session.name}"
