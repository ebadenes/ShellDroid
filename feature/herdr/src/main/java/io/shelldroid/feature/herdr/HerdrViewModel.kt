package io.shelldroid.feature.herdr

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.shelldroid.core.ssh.SshSessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HerdrViewModel @Inject constructor(private val sessions: SshSessionManager) : ViewModel() {
    sealed interface State { data object Idle : State; data object Unavailable : State; data class Available(val sessions: List<HerdrSession>) : State }
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    fun preflight(hostId: String) = viewModelScope.launch {
        HerdrDiagnostics.log("preflight.start")
        val client = sessions.getClient(hostId)
        if (client == null) {
            HerdrDiagnostics.log("preflight.client available=false")
            updateState(State.Unavailable)
            return@launch
        }
        val execResult = runCatching { client.exec(HERDR_PREFLIGHT_COMMAND) }
        val output = execResult.getOrNull()
        HerdrDiagnostics.log("preflight.exec success=${execResult.isSuccess} stdoutLength=${output?.length ?: 0}")
        if (output.isNullOrBlank()) {
            HerdrDiagnostics.log("preflight.parse skipped=true validSessions=0")
            updateState(State.Unavailable)
            return@launch
        }
        val running = parseRunningHerdrSessions(output)
        HerdrDiagnostics.log("preflight.parse skipped=false validSessions=${running?.size ?: 0} valid=${running != null}")
        if (running == null) {
            updateState(State.Unavailable)
            return@launch
        }
        updateState(if (running.isEmpty()) State.Unavailable else State.Available(running))
    }
    fun reset() = updateState(State.Idle)

    private fun updateState(next: State) {
        HerdrDiagnostics.log(
            "viewModel.state=${when (next) { State.Idle -> "idle"; State.Unavailable -> "unavailable"; is State.Available -> "available" }}",
        )
        _state.value = next
    }
}
