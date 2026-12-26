package ca.voiditswarranty.roadtripradar.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ca.voiditswarranty.roadtripradar.BuildConfig
import ca.voiditswarranty.roadtripradar.R
import ca.voiditswarranty.roadtripradar.data.PreferencesRepository
import ca.voiditswarranty.roadtripradar.model.MapStyle
import ca.voiditswarranty.roadtripradar.ui.tutorial.TutorialAnchors
import ca.voiditswarranty.roadtripradar.ui.tutorial.TutorialGroup
import ca.voiditswarranty.roadtripradar.ui.tutorial.stepsFor
import ca.voiditswarranty.roadtripradar.ui.tutorial.tutorialAnchor
import ca.voiditswarranty.roadtripradar.viewmodel.MapViewModel

private const val SUPPORT_PROJECT_URL = "https://ko-fi.com/voiditswarranty"

internal data class DrawerAction(
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
    /** When non-null, this cell renders as a toggle control reflecting the given state. */
    val toggleState: Boolean? = null,
    /** When non-null, registers this cell's bounds with the tutorial anchors state. */
    val tutorialAnchorId: String? = null,
)

private enum class ActionsDrawerPage { Main, Map, Weather, System, Help }

@Composable
fun ActionsDrawer(
    vm: MapViewModel,
    mapStyle: MapStyle,
    onStyleChange: (MapStyle) -> Unit,
) {
    val context = LocalContext.current
    var showQuitConfirm by remember { mutableStateOf(false) }
    var drawerPage by remember { mutableStateOf(ActionsDrawerPage.Main) }

    LaunchedEffect(vm.showActionsDrawer) {
        if (vm.showActionsDrawer) {
            drawerPage = ActionsDrawerPage.Main
        } else {
            drawerPage = ActionsDrawerPage.Main
            showQuitConfirm = false
            vm.cancelTutorial(TutorialGroup.MENU_MAIN)
            vm.cancelTutorial(TutorialGroup.MAP_SETTINGS)
        }
    }

    LaunchedEffect(vm.showActionsDrawer, drawerPage) {
        if (vm.showActionsDrawer && drawerPage == ActionsDrawerPage.Main) {
            vm.startTutorialIfNotCompleted(TutorialGroup.MENU_MAIN)
        } else if (drawerPage != ActionsDrawerPage.Main) {
            vm.cancelTutorial(TutorialGroup.MENU_MAIN)
        }
        if (vm.showActionsDrawer && drawerPage == ActionsDrawerPage.Map) {
            vm.startTutorialIfNotCompleted(TutorialGroup.MAP_SETTINGS)
        } else if (drawerPage != ActionsDrawerPage.Map) {
            vm.cancelTutorial(TutorialGroup.MAP_SETTINGS)
        }
    }

    var isSliderDragging by remember { mutableStateOf(false) }
    var sliderDisplayLabel by remember { mutableStateOf("") }
    val drawerContentAlpha by animateFloatAsState(
        targetValue = if (isSliderDragging) 0.12f else 1f,
        label = "drawerFade",
    )
    val scrimAlpha by animateFloatAsState(
        targetValue = if (isSliderDragging) 0f else 0.5f,
        label = "scrimFade",
    )

    Box(modifier = Modifier.fillMaxSize()) {
        BackHandler(enabled = vm.showActionsDrawer) {
            if (drawerPage != ActionsDrawerPage.Main) {
                drawerPage = ActionsDrawerPage.Main
            } else {
                vm.closeActionsDrawer()
            }
        }

        AnimatedVisibility(
            visible = vm.showActionsDrawer,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = scrimAlpha))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { vm.closeActionsDrawer() }
            )
        }

        AnimatedVisibility(
            visible = vm.showActionsDrawer,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            val closeToMap = DrawerAction(
                label = stringResource(R.string.action_close),
                icon = Icons.Default.KeyboardArrowDown,
                onClick = { vm.closeActionsDrawer() },
            )

            val backToMain = DrawerAction(
                label = stringResource(R.string.action_back),
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                onClick = { drawerPage = ActionsDrawerPage.Main },
            )

            val actions = when (drawerPage) {
                ActionsDrawerPage.Main -> listOf(
                    closeToMap,
                    DrawerAction(
                        label = stringResource(R.string.action_quit),
                        icon = Icons.Default.PowerSettingsNew,
                        onClick = { showQuitConfirm = true },
                    ),
                    DrawerAction(
                        label = stringResource(R.string.toggle_weather_radar),
                        icon = if (vm.weatherActive) Icons.Default.Cloud else Icons.Default.CloudOff,
                        onClick = { vm.toggleWeatherOnOff() },
                        toggleState = vm.weatherActive,
                        tutorialAnchorId = TutorialAnchors.MENU_WEATHER_TOGGLE,
                    ),
                    DrawerAction(
                        label = stringResource(R.string.toggle_north_up),
                        icon = Icons.Default.Navigation,
                        onClick = { vm.isNorthUp = !vm.isNorthUp },
                        toggleState = vm.isNorthUp,
                        tutorialAnchorId = TutorialAnchors.MENU_NORTH_UP,
                    ),
                    DrawerAction(
                        label = stringResource(R.string.action_nearby_places),
                        icon = Icons.Default.Place,
                        onClick = {
                            vm.openPoiCategoryPicker()
                            vm.closeActionsDrawer()
                        },
                        tutorialAnchorId = TutorialAnchors.MENU_NEARBY_PLACES,
                    ),
                    DrawerAction(
                        label = stringResource(R.string.action_clear_places),
                        icon = Icons.Default.Delete,
                        enabled = vm.poiLoadBounds != null,
                        onClick = {
                            vm.clearNearbyPois()
                            vm.closeActionsDrawer()
                        },
                    ),
                    DrawerAction(
                        label = stringResource(R.string.action_location_search),
                        icon = Icons.Default.Search,
                        onClick = {
                            vm.openPoiSearch()
                            vm.closeActionsDrawer()
                        },
                        tutorialAnchorId = TutorialAnchors.MENU_LOCATION_SEARCH,
                    ),
                    DrawerAction(
                        label = stringResource(R.string.action_clear_target),
                        icon = Icons.Default.Close,
                        enabled = vm.waypoints.isNotEmpty(),
                        onClick = {
                            vm.clearRoute()
                            vm.closeActionsDrawer()
                        },
                    ),
                )
                else -> emptyList()
            }

            val subMenuActions = when (drawerPage) {
                ActionsDrawerPage.Main -> listOf(
                    DrawerAction(
                        label = stringResource(R.string.menu_map),
                        icon = Icons.Default.Map,
                        onClick = { drawerPage = ActionsDrawerPage.Map },
                        tutorialAnchorId = TutorialAnchors.MENU_SUBMENU_MAP,
                    ),
                    DrawerAction(
                        label = stringResource(R.string.menu_weather),
                        icon = Icons.Default.Cloud,
                        onClick = { drawerPage = ActionsDrawerPage.Weather },
                        tutorialAnchorId = TutorialAnchors.MENU_SUBMENU_WEATHER,
                    ),
                    DrawerAction(
                        label = stringResource(R.string.menu_system),
                        icon = Icons.Default.Settings,
                        onClick = { drawerPage = ActionsDrawerPage.System },
                        tutorialAnchorId = TutorialAnchors.MENU_SUBMENU_SYSTEM,
                    ),
                    DrawerAction(
                        label = stringResource(R.string.menu_help),
                        icon = Icons.AutoMirrored.Filled.Help,
                        onClick = { drawerPage = ActionsDrawerPage.Help },
                        tutorialAnchorId = TutorialAnchors.MENU_SUBMENU_HELP,
                    ),
                )
                else -> emptyList()
            }

            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.75f)
                    .navigationBarsPadding()
                    .alpha(drawerContentAlpha),
            ) {
                CompositionLocalProvider(
                    LocalSliderDragCallback provides { dragging, label ->
                        isSliderDragging = dragging
                        sliderDisplayLabel = label
                    },
                ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    if (drawerPage != ActionsDrawerPage.Main) {
                        Text(
                            text = when (drawerPage) {
                                ActionsDrawerPage.Map -> stringResource(R.string.menu_map)
                                ActionsDrawerPage.Weather -> stringResource(R.string.menu_weather)
                                ActionsDrawerPage.System -> stringResource(R.string.menu_system)
                                ActionsDrawerPage.Help -> stringResource(R.string.menu_help_info)
                                ActionsDrawerPage.Main -> ""
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(bottom = 12.dp),
                        )
                    }
                    when (drawerPage) {
                        ActionsDrawerPage.Map -> {
                            val mapScroll = rememberScrollState()
                            val mapTopActions = listOf(
                                backToMain,
                                closeToMap,
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(mapScroll),
                            ) {
                                DrawerTopActionsGrid(actions = mapTopActions)
                                ThemeChooserRow(
                                    mapStyle = mapStyle,
                                    vm = vm,
                                )
                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                                MapDrawerSettingsContent(
                                    vm = vm,
                                    mapStyle = mapStyle,
                                    onStyleChange = onStyleChange,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                )
                            }
                        }
                        ActionsDrawerPage.Weather -> {
                            val weatherScroll = rememberScrollState()
                            val weatherTopActions = listOf(
                                backToMain,
                                closeToMap,
                                DrawerAction(
                                    label = stringResource(R.string.toggle_wind_temp),
                                    icon = Icons.Default.Air,
                                    onClick = { vm.updateWindEnabled(!vm.windEnabled) },
                                    toggleState = vm.windEnabled,
                                ),
                                DrawerAction(
                                    label = stringResource(R.string.toggle_legend),
                                    icon = if (vm.showLegend) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    enabled = vm.weatherActive,
                                    onClick = { vm.updateShowLegend(!vm.showLegend) },
                                    toggleState = vm.showLegend,
                                ),
                                DrawerAction(
                                    label = stringResource(R.string.toggle_timeline),
                                    icon = if (vm.showTimeline) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    enabled = vm.weatherActive,
                                    onClick = { vm.updateShowTimeline(!vm.showTimeline) },
                                    toggleState = vm.showTimeline,
                                ),
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(weatherScroll),
                            ) {
                                DrawerTopActionsGrid(actions = weatherTopActions)
                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                                WeatherDrawerSettingsContent(
                                    weatherActive = vm.weatherActive,
                                    radarOpacity = vm.radarOpacity,
                                    onRadarOpacityChange = vm::updateRadarOpacity,
                                    onRadarOpacityCommit = vm::saveRadarOpacity,
                                    windEnabled = vm.windEnabled,
                                    windSpeedUnit = vm.windSpeedUnit,
                                    onWindSpeedUnitChange = vm::updateWindSpeedUnit,
                                    temperatureUnit = vm.temperatureUnit,
                                    onTemperatureUnitChange = vm::updateTemperatureUnit,
                                    weatherWidgetSize = vm.weatherWidgetSize,
                                    onWeatherWidgetSizeChange = vm::updateWeatherWidgetSize,
                                    onWeatherWidgetSizeCommit = vm::saveWeatherWidgetSize,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                )
                            }
                        }
                        ActionsDrawerPage.System -> {
                            val settingsScroll = rememberScrollState()
                            val settingsTopActions = listOf(
                                backToMain,
                                closeToMap,
                                DrawerAction(
                                    label = stringResource(R.string.action_reset),
                                    icon = Icons.Default.Restore,
                                    onClick = { vm.openResetConfirm() },
                                ),
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(settingsScroll),
                            ) {
                                DrawerTopActionsGrid(actions = settingsTopActions)
                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                                SettingsDrawerContent(
                                    useGps = vm.useGps,
                                    gpsIconOpacity = vm.gpsIconOpacity,
                                    onGpsIconOpacityChange = vm::updateGpsIconOpacity,
                                    onGpsIconOpacityCommit = vm::saveGpsIconOpacity,
                                    speedSize = vm.speedSize,
                                    onSpeedSizeChange = vm::updateSpeedSize,
                                    onSpeedSizeCommit = vm::saveSpeedSize,
                                    compassWidgetSize = vm.compassWidgetSize,
                                    onCompassWidgetSizeChange = vm::updateCompassWidgetSize,
                                    onCompassWidgetSizeCommit = vm::saveCompassWidgetSize,
                                    navWidgetSize = vm.navWidgetSize,
                                    onNavWidgetSizeChange = vm::updateNavWidgetSize,
                                    onNavWidgetSizeCommit = vm::saveNavWidgetSize,
                                    keepScreenOn = vm.keepScreenOn,
                                    onKeepScreenOnChange = vm::updateKeepScreenOn,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                )
                            }
                        }
                        ActionsDrawerPage.Help -> {
                            val helpScroll = rememberScrollState()
                            val wikiUri = Uri.parse("https://github.com/digiexchris/RoadTripRadar/wiki")
                            val privacyUri =
                                Uri.parse("https://github.com/digiexchris/RoadTripRadar/wiki/Privacy-Policy")
                            val helpTopActions = listOf(backToMain, closeToMap)
                            val helpLinkActions = listOf(
                                DrawerAction(
                                    label = stringResource(R.string.help_show_tutorial),
                                    icon = Icons.AutoMirrored.Filled.Help,
                                    onClick = { vm.replayTutorials() },
                                ),
                                DrawerAction(
                                    label = stringResource(R.string.help_terms),
                                    icon = Icons.Default.Gavel,
                                    onClick = { vm.viewTerms() },
                                ),
                                DrawerAction(
                                    label = stringResource(R.string.help_safety),
                                    icon = Icons.Default.Warning,
                                    onClick = { vm.viewSafety() },
                                ),
                                DrawerAction(
                                    label = stringResource(R.string.help_radar_legend),
                                    icon = Icons.Default.Layers,
                                    onClick = { vm.openLegendDetail() },
                                ),
                                DrawerAction(
                                    label = stringResource(R.string.help_documentation),
                                    icon = Icons.AutoMirrored.Filled.LibraryBooks,
                                    onClick = {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, wikiUri),
                                        )
                                    },
                                ),
                                DrawerAction(
                                    label = stringResource(R.string.help_privacy_policy),
                                    icon = Icons.Default.Policy,
                                    onClick = {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, privacyUri),
                                        )
                                    },
                                ),
                                DrawerAction(
                                    label = stringResource(R.string.help_changelog),
                                    icon = Icons.Default.History,
                                    onClick = { vm.openFullChangelog() },
                                ),
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(helpScroll),
                            ) {
                                DrawerTopActionsGrid(actions = helpTopActions)
                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                                Text(
                                    text = stringResource(R.string.help_documentation_info),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 16.dp),
                                )
                                DrawerTopActionsGrid(actions = helpLinkActions)
                                Text(
                                    text = stringResource(R.string.version_label, BuildConfig.VERSION_NAME),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(top = 20.dp, bottom = 8.dp)
                                        .align(Alignment.CenterHorizontally),
                                )
                                if (BuildConfig.DEBUG) {
                                    TextButton(
                                        onClick = { vm.debugPreviewWhatsNewChangelog() },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp),
                                    ) {
                                        Text(stringResource(R.string.debug_preview_whats_new))
                                    }
                                }
                            }
                        }
                        else -> {
                            val mainGridState = rememberLazyGridState()

                            LaunchedEffect(
                                vm.tutorialActiveGroup,
                                vm.tutorialStepIndex,
                                drawerPage,
                            ) {
                                val group = vm.tutorialActiveGroup
                                if (group != TutorialGroup.MENU_MAIN) return@LaunchedEffect
                                if (drawerPage != ActionsDrawerPage.Main) return@LaunchedEffect
                                val step = stepsFor(group).getOrNull(vm.tutorialStepIndex)
                                    ?: return@LaunchedEffect
                                val anchorId = step.anchorId ?: return@LaunchedEffect
                                val actionIdx = actions.indexOfFirst { it.tutorialAnchorId == anchorId }
                                val targetIndex = if (actionIdx >= 0) {
                                    actionIdx
                                } else {
                                    val subIdx = subMenuActions.indexOfFirst {
                                        it.tutorialAnchorId == anchorId
                                    }
                                    if (subIdx < 0) {
                                        -1
                                    } else {
                                        actions.size +
                                            (if (subMenuActions.isNotEmpty()) 1 else 0) +
                                            subIdx
                                    }
                                }
                                if (targetIndex < 0) return@LaunchedEffect
                                mainGridState.animateScrollToItem(targetIndex)
                            }

                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                state = mainGridState,
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                items(actions) { action ->
                                    DrawerActionFab(
                                        label = action.label,
                                        icon = action.icon,
                                        enabled = action.enabled,
                                        onClick = action.onClick,
                                        toggleState = action.toggleState,
                                        tutorialAnchorId = action.tutorialAnchorId,
                                    )
                                }
                                if (subMenuActions.isNotEmpty()) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    }
                                    items(subMenuActions) { action ->
                                        DrawerActionFab(
                                            label = action.label,
                                            icon = action.icon,
                                            enabled = action.enabled,
                                            onClick = action.onClick,
                                            toggleState = action.toggleState,
                                            tutorialAnchorId = action.tutorialAnchorId,
                                        )
                                    }
                                }
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    DrawerTextButton(
                                        label = stringResource(R.string.action_support_project),
                                        onClick = {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(SUPPORT_PROJECT_URL)),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }
        }

        AnimatedVisibility(
            visible = isSliderDragging && sliderDisplayLabel.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                tonalElevation = 4.dp,
            ) {
                Text(
                    text = sliderDisplayLabel,
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
                )
            }
        }
    }

    if (vm.showResetConfirm) {
        AlertDialog(
            onDismissRequest = { vm.closeResetConfirm() },
            title = { Text(stringResource(R.string.dialog_reset_title)) },
            text = { Text(stringResource(R.string.dialog_reset_message)) },
            confirmButton = {
                TextButton(onClick = {
                    val systemDefault = PreferencesRepository.defaultMapStyleFor(context)
                    vm.resetToDefaults(systemDefault, onStyleChange)
                }) {
                    Text(stringResource(R.string.action_reset))
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.closeResetConfirm() }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showQuitConfirm) {
        val buttonShape = RoundedCornerShape(20.dp)
        AlertDialog(
            onDismissRequest = { showQuitConfirm = false },
            title = { Text(stringResource(R.string.dialog_quit_title)) },
            text = { Text(stringResource(R.string.dialog_quit_message)) },
            confirmButton = {
                LargeFloatingActionButton(
                    onClick = {
                        (context as? Activity)?.finishAffinity()
                        System.exit(0)
                    },
                    shape = buttonShape,
                    containerColor = Color(0xFFCC3333),
                    contentColor = Color.White,
                    modifier = Modifier.fillMaxWidth(0.45f),
                ) {
                    Text(stringResource(R.string.action_quit), style = MaterialTheme.typography.titleMedium)
                }
            },
            dismissButton = {
                LargeFloatingActionButton(
                    onClick = { showQuitConfirm = false },
                    shape = buttonShape,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.fillMaxWidth(0.45f),
                ) {
                    Text(stringResource(R.string.action_cancel), style = MaterialTheme.typography.titleMedium)
                }
            },
        )
    }
}

@Composable
internal fun DrawerTopActionsGrid(
    actions: List<DrawerAction>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        actions.chunked(2).forEach { rowActions ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                rowActions.forEach { action ->
                    DrawerActionFab(
                        label = action.label,
                        icon = action.icon,
                        enabled = action.enabled,
                        onClick = action.onClick,
                        toggleState = action.toggleState,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowActions.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun DrawerActionFab(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    toggleState: Boolean? = null,
    tutorialAnchorId: String? = null,
) {
    if (toggleState != null) {
        DrawerToggleFab(
            label = label,
            icon = icon,
            enabled = enabled,
            checked = toggleState,
            onCheckedChange = { onClick() },
            modifier = modifier,
            tutorialAnchorId = tutorialAnchorId,
        )
        return
    }

    val shape = RoundedCornerShape(20.dp)
    val containerColor = if (enabled) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val anchored = if (tutorialAnchorId != null) {
        modifier.tutorialAnchor(tutorialAnchorId)
    } else {
        modifier
    }

    LargeFloatingActionButton(
        onClick = { if (enabled) onClick() },
        shape = shape,
        modifier = anchored
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, shape),
        containerColor = containerColor,
        contentColor = contentColor,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .padding(vertical = 12.dp, horizontal = 8.dp)
                .alpha(if (enabled) 1f else 0.5f),
        ) {
            Icon(imageVector = icon, contentDescription = null)
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** A label-only drawer button, half the height of [DrawerActionFab] and in the same style. */
@Composable
internal fun DrawerTextButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun DrawerToggleFab(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    tutorialAnchorId: String? = null,
) {
    val shape = RoundedCornerShape(20.dp)
    val containerColor = if (enabled) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val anchored = if (tutorialAnchorId != null) {
        modifier.tutorialAnchor(tutorialAnchorId)
    } else {
        modifier
    }

    Surface(
        onClick = { if (enabled) onCheckedChange(!checked) },
        shape = shape,
        modifier = anchored
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, shape),
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        enabled = enabled,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .padding(vertical = 12.dp, horizontal = 8.dp)
                .alpha(if (enabled) 1f else 0.5f),
        ) {
            Icon(imageVector = icon, contentDescription = null)
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
            )
        }
    }
}
