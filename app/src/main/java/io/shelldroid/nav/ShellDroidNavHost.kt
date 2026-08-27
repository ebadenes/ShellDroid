package io.shelldroid.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.shelldroid.feature.hosts.HostEditScreen
import io.shelldroid.feature.hosts.HostKeyDialogHost
import io.shelldroid.feature.hosts.HostsListViewModel
import io.shelldroid.feature.hosts.HostsScreen
import io.shelldroid.feature.hosts.tofu.ComposeHostKeyPrompter
import io.shelldroid.feature.identities.IdentitiesScreen
import io.shelldroid.feature.identities.IdentityEditScreen
import io.shelldroid.feature.portforward.PortForwardEditScreen
import io.shelldroid.feature.portforward.PortForwardsScreen
import io.shelldroid.feature.snippets.SnippetEditScreen
import io.shelldroid.feature.snippets.SnippetsScreen
import io.shelldroid.feature.terminal.TerminalLaunchRequest
import io.shelldroid.feature.terminal.TerminalScreen
import io.shelldroid.feature.herdr.HerdrViewModel
import io.shelldroid.feature.herdr.HerdrDiagnostics
import io.shelldroid.feature.herdr.HerdrLaunchIntent
import io.shelldroid.feature.herdr.HerdrPreflightGate
import io.shelldroid.feature.herdr.attachCommand
import io.shelldroid.feature.herdr.herdrNavigationGate
import io.shelldroid.feature.herdr.buildHerdrControls
import io.shelldroid.core.db.AppPreferences
import io.shelldroid.core.ssh.PendingAutoCommand
import io.shelldroid.core.ssh.PendingContextualKeys
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import io.shelldroid.ui.settings.KnownHostsScreen
import io.shelldroid.ui.settings.LicensesScreen
import io.shelldroid.ui.settings.SettingsScreen

object Routes {
    const val HOSTS = "hosts"
    const val HOST_EDIT = "host/edit?id={id}"
    fun hostEdit(id: String? = null): String = "host/edit?id=${id.orEmpty()}"

    const val IDENTITIES = "identities"
    const val IDENTITY_EDIT = "identity/edit?id={id}"
    fun identityEdit(id: String? = null): String = "identity/edit?id=${id.orEmpty()}"

    const val TERMINAL = "terminal/{hostId}"
    fun terminal(hostId: String): String = "terminal/$hostId"

    const val SNIPPETS = "snippets"
    const val SNIPPET_EDIT = "snippet/edit?id={id}"
    fun snippetEdit(id: String? = null): String = "snippet/edit?id=${id.orEmpty()}"

    const val PORTFORWARDS = "portforwards"
    const val PORTFORWARD_EDIT = "portforward/edit?id={id}"
    fun portForwardEdit(id: String? = null): String = "portforward/edit?id=${id.orEmpty()}"

    const val SETTINGS = "settings"
    const val KNOWN_HOSTS = "known_hosts"
    const val LICENSES = "licenses"
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface HostKeyPrompterEntryPoint {
    fun composeHostKeyPrompter(): ComposeHostKeyPrompter
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppPreferencesEntryPoint { fun appPreferences(): AppPreferences }

private data class TerminalLaunch(
    val hostId: String,
    val intent: HerdrLaunchIntent,
)

@Composable
private fun rememberHostKeyPrompter(): ComposeHostKeyPrompter {
    val context = LocalContext.current.applicationContext
    val entryPoint = EntryPointAccessors.fromApplication(
        context,
        HostKeyPrompterEntryPoint::class.java,
    )
    return entryPoint.composeHostKeyPrompter()
}

@Composable
fun ShellDroidNavHost(navController: NavHostController = rememberNavController()) {
    // Mount TOFU dialog host above NavHost so prompts overlay any screen.
    val prompter = rememberHostKeyPrompter()
    val appContext = LocalContext.current.applicationContext
    val preferences = EntryPointAccessors.fromApplication(appContext, AppPreferencesEntryPoint::class.java).appPreferences()
    // Do not treat a not-yet-loaded persisted opt-in as false. A connection
    // may complete before DataStore's first value reaches this composition.
    val herdrEnabled by preferences.herdrEnabledFlow.collectAsState(initial = null as Boolean?)
    val herdrPrefix by preferences.herdrPrefixFlow.collectAsState(initial = null as String?)
    val herdrVm: HerdrViewModel = hiltViewModel()
    val herdrState by herdrVm.state.collectAsState()
    var pendingTerminalLaunch by remember { mutableStateOf<TerminalLaunch?>(null) }

    fun navigateToTerminal(hostId: String) {
        navController.navigate(Routes.terminal(hostId)) { launchSingleTop = true }
    }

    fun completeDirectLaunch(launch: TerminalLaunch) {
        navigateToTerminal(launch.hostId)
        pendingTerminalLaunch = null
        herdrVm.reset()
    }

    HostKeyDialogHost(prompter)

    // A foreground-service notification resumes an existing bridge, unlike a
    // completed Hosts connection which starts a new terminal launch.
    LaunchedEffect(Unit) {
        TerminalLaunchRequest.requests.collect { hostId ->
            pendingTerminalLaunch = TerminalLaunch(hostId, HerdrLaunchIntent.ResumeExistingTerminal)
        }
    }

    LaunchedEffect(pendingTerminalLaunch, herdrEnabled) {
        val launch = pendingTerminalLaunch ?: return@LaunchedEffect
        val gate = herdrNavigationGate(launch.intent, herdrEnabled)
        HerdrDiagnostics.log("navigation intent=${launch.intent} preferenceResolved=${herdrEnabled != null} gate=$gate")
        when (gate) {
            HerdrPreflightGate.AwaitingPreference -> Unit
            HerdrPreflightGate.Probe -> herdrVm.preflight(launch.hostId)
            HerdrPreflightGate.Skip -> completeDirectLaunch(launch)
        }
    }

    LaunchedEffect(herdrState, pendingTerminalLaunch) {
        val launch = pendingTerminalLaunch ?: return@LaunchedEffect
        if (launch.intent == HerdrLaunchIntent.NewConnection && herdrState is HerdrViewModel.State.Unavailable) {
            HerdrDiagnostics.log("navigation branch=preflight_unavailable_to_terminal")
            completeDirectLaunch(launch)
        }
    }

    val offered = herdrState as? HerdrViewModel.State.Available
    if (offered != null && herdrPrefix != null && pendingTerminalLaunch?.intent == HerdrLaunchIntent.NewConnection) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Herdr sessions") },
            text = { androidx.compose.foundation.layout.Column { offered.sessions.forEach { session ->
                TextButton(onClick = {
                    val launch = pendingTerminalLaunch ?: return@TextButton
                    HerdrDiagnostics.log("navigation branch=attach_selected_to_terminal")
                    PendingAutoCommand.set(launch.hostId, attachCommand(session))
                    PendingContextualKeys.set(launch.hostId, buildHerdrControls(herdrPrefix!!).map {
                        io.shelldroid.core.ssh.ContextualKey(it.label, it.bytes, it.iconName)
                    })
                    completeDirectLaunch(launch)
                }) { Text(session.name) }
            } } },
            confirmButton = { TextButton(onClick = {
                pendingTerminalLaunch?.let(::completeDirectLaunch)
            }) { Text("Skip") } },
        )
    }

    NavHost(navController = navController, startDestination = Routes.HOSTS) {
        composable(Routes.HOSTS) {
            // Hoist HostsListViewModel so we can observe Connected and navigate.
            val vm: HostsListViewModel = hiltViewModel()
            val connectState by vm.connectState.collectAsState()
            LaunchedEffect(connectState) {
                val s = connectState
                if (s is HostsListViewModel.ConnectState.Connected) {
                    pendingTerminalLaunch = TerminalLaunch(s.hostId, HerdrLaunchIntent.NewConnection)
                    vm.resetConnectState()
                }
            }
            HostsScreen(
                onAddHost = { navController.navigate(Routes.hostEdit()) },
                onEditHost = { id -> navController.navigate(Routes.hostEdit(id)) },
                onOpenIdentities = { navController.navigate(Routes.IDENTITIES) },
                onOpenSnippets = { navController.navigate(Routes.SNIPPETS) },
                onOpenPortForwards = { navController.navigate(Routes.PORTFORWARDS) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                prompter = null, // mounted at NavHost level
                viewModel = vm,
            )
        }
        composable(Routes.SNIPPETS) {
            SnippetsScreen(
                onAddSnippet = { navController.navigate(Routes.snippetEdit()) },
                onEditSnippet = { id -> navController.navigate(Routes.snippetEdit(id)) },
                onOpenTerminal = { hostId ->
                    navController.navigate(Routes.terminal(hostId)) {
                        launchSingleTop = true
                    }
                },
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            route = Routes.SNIPPET_EDIT,
            arguments = listOf(
                navArgument("id") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { backStack ->
            val id = backStack.arguments?.getString("id")?.takeIf { it.isNotEmpty() }
            SnippetEditScreen(
                snippetId = id,
                onDone = { navController.popBackStack() },
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            route = Routes.HOST_EDIT,
            arguments = listOf(
                navArgument("id") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { backStack ->
            val id = backStack.arguments?.getString("id")?.takeIf { it.isNotEmpty() }
            HostEditScreen(
                hostId = id,
                onDone = { navController.popBackStack() },
            )
        }
        composable(Routes.IDENTITIES) {
            IdentitiesScreen(
                onAddIdentity = { navController.navigate(Routes.identityEdit()) },
                onEditIdentity = { id -> navController.navigate(Routes.identityEdit(id)) },
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            route = Routes.IDENTITY_EDIT,
            arguments = listOf(
                navArgument("id") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { backStack ->
            val id = backStack.arguments?.getString("id")?.takeIf { it.isNotEmpty() }
            IdentityEditScreen(
                identityId = id,
                onDone = { navController.popBackStack() },
            )
        }
        composable(Routes.PORTFORWARDS) {
            PortForwardsScreen(
                onAdd = { navController.navigate(Routes.portForwardEdit()) },
                onEdit = { id -> navController.navigate(Routes.portForwardEdit(id)) },
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            route = Routes.PORTFORWARD_EDIT,
            arguments = listOf(
                navArgument("id") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { backStack ->
            val id = backStack.arguments?.getString("id")?.takeIf { it.isNotEmpty() }
            PortForwardEditScreen(
                portForwardId = id,
                onDone = { navController.popBackStack() },
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.TERMINAL) { backStack ->
            val hostId = backStack.arguments?.getString("hostId").orEmpty()
            TerminalScreen(
                hostId = hostId,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenKnownHosts = { navController.navigate(Routes.KNOWN_HOSTS) },
                onOpenLicenses = { navController.navigate(Routes.LICENSES) },
            )
        }
        composable(Routes.KNOWN_HOSTS) {
            KnownHostsScreen(
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.LICENSES) {
            LicensesScreen(
                onBack = { navController.popBackStack() },
            )
        }
    }
}
