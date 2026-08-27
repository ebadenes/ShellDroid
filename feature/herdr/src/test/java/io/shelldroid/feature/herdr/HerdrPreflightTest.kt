package io.shelldroid.feature.herdr

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HerdrPreflightTest {
    @Test fun `builds a login-shell probe with clean JSON stdout`() {
        assertThat(HERDR_PREFLIGHT_COMMAND).isEqualTo(
            "sh -lc 'herdr_path=\$(command -v herdr) || exit 127; exec \"\$herdr_path\" session list --json'",
        )
    }

    @Test fun `parses only active valid named sessions`() {
        val result = parseRunningHerdrSessions("""[{"name":"work","running":true},{"name":"old","running":false},{"name":"bad name","active":true}]""")
        assertThat(result).containsExactly(HerdrSession("work"))
    }
    @Test fun `parses the real Herdr sessions envelope without throwing`() {
        val output = """{"sessions":[{"default":true,"name":"default","running":true,"session_dir":"/var/lib/herdr/sessions/default","socket_path":"/var/run/herdr/default.sock"}]}"""

        assertThat(parseRunningHerdrSessions(output)).containsExactly(HerdrSession("default"))
    }
    @Test fun `rejects malformed or contaminated stdout`() {
        assertThat(parseRunningHerdrSessions("not json")).isNull()
        assertThat(parseRunningHerdrSessions("notice [{\"name\":\"work\",\"running\":true}]")).isNull()
        assertThat(parseRunningHerdrSessions("{\"sessions\":[}")).isNull()
        assertThat(parseRunningHerdrSessions("{\"sessions\":[]} trailing")).isNull()
    }
    @Test fun `parses an empty JSON session list`() {
        assertThat(parseRunningHerdrSessions("[]")).isEmpty()
    }
    @Test fun `does not act until the preference is loaded`() {
        assertThat(herdrPreflightGate(null)).isEqualTo(HerdrPreflightGate.AwaitingPreference)
        assertThat(herdrPreflightGate(false)).isEqualTo(HerdrPreflightGate.Skip)
        assertThat(herdrPreflightGate(true)).isEqualTo(HerdrPreflightGate.Probe)
    }
    @Test fun `gates every new connection through Herdr when enabled`() {
        assertThat(herdrNavigationGate(HerdrLaunchIntent.NewConnection, true))
            .isEqualTo(HerdrPreflightGate.Probe)
    }
    @Test fun `falls back directly for a new connection when Herdr is disabled or unresolved`() {
        assertThat(herdrNavigationGate(HerdrLaunchIntent.NewConnection, false))
            .isEqualTo(HerdrPreflightGate.Skip)
        assertThat(herdrNavigationGate(HerdrLaunchIntent.NewConnection, null))
            .isEqualTo(HerdrPreflightGate.AwaitingPreference)
    }
    @Test fun `resuming an existing terminal never waits for or probes Herdr`() {
        assertThat(herdrNavigationGate(HerdrLaunchIntent.ResumeExistingTerminal, null))
            .isEqualTo(HerdrPreflightGate.Skip)
        assertThat(herdrNavigationGate(HerdrLaunchIntent.ResumeExistingTerminal, true))
            .isEqualTo(HerdrPreflightGate.Skip)
    }
    @Test fun `builds the confirmed attach command`() { assertThat(attachCommand(HerdrSession("work"))).isEqualTo("herdr session attach work") }
}
