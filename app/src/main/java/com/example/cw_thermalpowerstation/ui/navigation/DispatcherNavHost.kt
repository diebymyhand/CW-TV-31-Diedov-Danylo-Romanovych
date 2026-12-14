package com.example.cw_thermalpowerstation.ui.navigation

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.cw_thermalpowerstation.data.model.ConsoleData
import com.example.cw_thermalpowerstation.ui.alarms.AlarmsScreen
import com.example.cw_thermalpowerstation.ui.alarms.AlarmsViewModel
import com.example.cw_thermalpowerstation.ui.alarms.IncidentDetailScreen
import com.example.cw_thermalpowerstation.ui.overview.OverviewScreen
import com.example.cw_thermalpowerstation.ui.overview.OverviewViewModel
import com.example.cw_thermalpowerstation.ui.report.ReportScreen
import com.example.cw_thermalpowerstation.ui.report.ReportViewModel
import com.example.cw_thermalpowerstation.ui.trends.TrendsScreen
import com.example.cw_thermalpowerstation.ui.trends.TrendsViewModel
import kotlinx.coroutines.flow.Flow

private enum class Destination(val route: String, val title: String) {
    OVERVIEW("overview", "Огляд блока"),
    TRENDS("trends", "Тренди"),
    ALARMS("alarms_graph", "Журнал тривог"),
    REPORT("report", "Звіт зміни"),
}

private const val ALARM_LIST = "alarms"
private const val INCIDENT = "incident/{incidentId}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DispatcherNavigation(data: ConsoleData, requests: Flow<String>) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val detail = entry?.destination?.route == INCIDENT
    val destination = Destination.entries.firstOrNull { tab ->
        entry?.destination?.hierarchy?.any { it.route == tab.route } == true
    } ?: Destination.OVERVIEW

    fun select(tab: Destination) {
        if (entry?.destination?.hierarchy?.any { it.route == tab.route } == true) {
            if (tab == Destination.ALARMS && detail) nav.popBackStack(ALARM_LIST, false)
            return
        }
        nav.navigate(tab.route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openIncident(id: String) {
        if (nav.currentDestination?.hierarchy?.any { it.route == Destination.ALARMS.route } != true) {
            select(Destination.ALARMS)
        }
        if (nav.currentBackStackEntry?.arguments?.getString("incidentId") == id &&
            nav.currentDestination?.route == INCIDENT
        ) return
        nav.navigate("incident/${Uri.encode(id)}") {
            popUpTo(ALARM_LIST) { inclusive = false }
            launchSingleTop = true
        }
    }

    LaunchedEffect(nav, requests) { requests.collect(::openIncident) }

    val context = LocalContext.current
    var permissionGranted by remember {
        mutableStateOf(context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionGranted = it
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (detail) "Деталі інциденту" else destination.title, style = MaterialTheme.typography.titleLarge)
                        Text("Симуляція ПГУ", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary)
                    }
                },
                navigationIcon = {
                    if (detail) TextButton({ nav.popBackStack() }) { Text("Назад") }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                Destination.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = tab == destination,
                        onClick = { select(tab) },
                        icon = { RouteIcon(tab) },
                        label = { Text(tab.title, maxLines = 2) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = Destination.OVERVIEW.route,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable(Destination.OVERVIEW.route) {
                val model = viewModel<OverviewViewModel> { OverviewViewModel(data) }
                val state by model.state.collectAsStateWithLifecycle()
                OverviewScreen(state, model, if (permissionGranted) null else {
                    { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                })
            }
            composable(Destination.TRENDS.route) {
                val model = viewModel<TrendsViewModel> { TrendsViewModel(data) }
                val state by model.state.collectAsStateWithLifecycle()
                TrendsScreen(state)
            }
            navigation(startDestination = ALARM_LIST, route = Destination.ALARMS.route) {
                composable(ALARM_LIST) {
                    val model = viewModel<AlarmsViewModel> { AlarmsViewModel(data) }
                    val state by model.state.collectAsStateWithLifecycle()
                    AlarmsScreen(state, ::openIncident)
                }
                composable(INCIDENT, arguments = listOf(navArgument("incidentId") { type = NavType.StringType })) { backStack ->
                    val id = checkNotNull(backStack.arguments?.getString("incidentId"))
                    val model = viewModel<AlarmsViewModel>(key = id) { AlarmsViewModel(data, id) }
                    val state by model.state.collectAsStateWithLifecycle()
                    IncidentDetailScreen(state, model::acknowledge)
                }
            }
            composable(Destination.REPORT.route) {
                val model = viewModel<ReportViewModel> { ReportViewModel(data) }
                val state by model.state.collectAsStateWithLifecycle()
                ReportScreen(state, model, ::openIncident)
            }
        }
    }
}

@Composable
private fun RouteIcon(tab: Destination) {
    val ink = LocalContentColor.current
    Canvas(Modifier.size(22.dp)) {
        val q = size.width / 22f
        fun line(x: Int, y: Int, x2: Int, y2: Int) =
            drawLine(ink, Offset(x * q, y * q), Offset(x2 * q, y2 * q), 1.8f * q)
        when (tab) {
            Destination.OVERVIEW -> {
                drawCircle(ink, 8f * q, style = Stroke(1.8f * q))
                line(11, 11, 16, 7)
                drawCircle(ink, 1.6f * q)
            }
            Destination.TRENDS -> {
                line(3, 3, 3, 19)
                line(3, 19, 20, 19)
                line(5, 15, 9, 10)
                line(9, 10, 13, 12)
                line(13, 12, 19, 5)
            }
            Destination.ALARMS -> {
                line(11, 3, 20, 18)
                line(20, 18, 2, 18)
                line(2, 18, 11, 3)
                line(11, 8, 11, 13)
                drawCircle(ink, q, Offset(11 * q, 15.5f * q))
            }
            Destination.REPORT -> {
                drawRect(ink, Offset(5 * q, 2 * q), Size(12 * q, 18 * q), style = Stroke(1.8f * q))
                line(8, 7, 14, 7)
                line(8, 11, 14, 11)
                line(8, 15, 14, 15)
            }
        }
    }
}
