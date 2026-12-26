package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cable
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Scale
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.Scale
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppDestination
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.screens.ConnectScreen
import com.example.ui.screens.ProtocolScreen
import com.example.ui.screens.ScaleScreen
import com.example.ui.screens.TestLogScreen
import com.example.ui.theme.ScaleLinkTheme
import com.example.viewmodel.ScaleUiState
import com.example.viewmodel.ScaleViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: ScaleViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val darkTheme = state.settings.darkTheme

            LaunchedEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.Transparent.toArgb())
                    } else {
                        SystemBarStyle.light(Color.Transparent.toArgb(), Color.Transparent.toArgb())
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.Transparent.toArgb())
                    } else {
                        SystemBarStyle.light(Color.Transparent.toArgb(), Color.Transparent.toArgb())
                    },
                )
            }

            ScaleLinkTheme(darkTheme = darkTheme) {
                ScaleLinkApp(state = state, viewModel = viewModel)
            }
        }
    }
}

private fun destinationIcon(dest: AppDestination, selected: Boolean): ImageVector = when (dest) {
    AppDestination.SCALE -> if (selected) Icons.Rounded.Scale else Icons.Outlined.Scale
    AppDestination.CONNECT -> if (selected) Icons.Rounded.Cable else Icons.Outlined.Cable
    AppDestination.PROTOCOL -> if (selected) Icons.Rounded.Tune else Icons.Outlined.Tune
    AppDestination.TEST_LOG -> if (selected) Icons.Rounded.Terminal else Icons.Outlined.Terminal
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScaleLinkApp(
    state: ScaleUiState,
    viewModel: ScaleViewModel,
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    BackHandler(enabled = state.currentDestination != AppDestination.SCALE) {
        viewModel.navigateTo(AppDestination.SCALE)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 840.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                    title = {
                        Column(verticalArrangement = Arrangement.Center) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                            Text(
                                text = "v${BuildConfig.VERSION_NAME} · Build ${BuildConfig.VERSION_CODE}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.testTag("app_version_label"),
                            )
                        }
                    },
                    actions = {
                        ConnectionStatusPill(
                            transport = state.settings.activeTransport,
                            status = state.activeStatus,
                            onClick = { viewModel.navigateTo(AppDestination.CONNECT) },
                        )
                        IconButton(
                            onClick = { viewModel.toggleTheme() },
                            modifier = Modifier.testTag("theme_toggle_button"),
                        ) {
                            Icon(
                                imageVector = if (state.settings.darkTheme) Icons.Outlined.LightMode
                                else Icons.Outlined.DarkMode,
                                contentDescription = stringResource(R.string.cd_theme_toggle),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        AppDestination.entries.forEach { dest ->
                            val selected = state.currentDestination == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.navigateTo(dest) },
                                icon = {
                                    val showBadge = dest == AppDestination.TEST_LOG &&
                                        state.settings.echoModeEnabled
                                    if (showBadge) {
                                        BadgedBox(
                                            badge = {
                                                Badge(containerColor = MaterialTheme.colorScheme.secondary) {
                                                    Text("E")
                                                }
                                            },
                                        ) {
                                            Icon(
                                                destinationIcon(dest, selected),
                                                contentDescription = dest.label,
                                            )
                                        }
                                    } else {
                                        Icon(
                                            destinationIcon(dest, selected),
                                            contentDescription = dest.label,
                                        )
                                    }
                                },
                                label = { Text(dest.label, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                                modifier = Modifier.testTag("nav_${dest.name.lowercase()}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars),
                    ) {
                        AppDestination.entries.forEach { dest ->
                            val selected = state.currentDestination == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.navigateTo(dest) },
                                icon = {
                                    Icon(destinationIcon(dest, selected), contentDescription = dest.label)
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("rail_${dest.name.lowercase()}"),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Crossfade(
                        targetState = state.currentDestination,
                        animationSpec = tween(durationMillis = 180),
                        label = "screen_transition",
                    ) { dest ->
                        when (dest) {
                            AppDestination.SCALE -> ScaleScreen(state = state, viewModel = viewModel)
                            AppDestination.CONNECT -> ConnectScreen(state = state, viewModel = viewModel)
                            AppDestination.PROTOCOL -> ProtocolScreen(state = state, viewModel = viewModel)
                            AppDestination.TEST_LOG -> TestLogScreen(state = state, viewModel = viewModel)
                        }
                    }
                }
            }
        }
    }
}
