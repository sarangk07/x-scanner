@file:OptIn(ExperimentalMaterial3Api::class)

package com.xscanner.app.ui

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xscanner.app.BleState
import com.xscanner.app.Permissions
import com.xscanner.app.ScanViewModel
import com.xscanner.app.WifiState
import com.xscanner.app.model.MODE_ROOM
import com.xscanner.app.model.TYPE_BLE
import com.xscanner.app.model.TYPE_WIFI
import com.xscanner.app.util.Signal

private enum class Screen(val label: String) { SCAN("Scan"), RADAR("Radar"), MAP("Map"), TOOLS("Tools") }

private fun Screen.icon(): ImageVector = when (this) {
    Screen.SCAN -> AppIcons.Wifi
    Screen.RADAR -> AppIcons.Radar
    Screen.MAP -> Icons.Default.Place
    Screen.TOOLS -> Icons.Default.Build
}

@Composable
fun XScannerApp(vm: ScanViewModel = viewModel()) {
    val context = LocalContext.current
    val wifi by vm.wifi.collectAsStateWithLifecycle()
    val ble by vm.ble.collectAsStateWithLifecycle()
    val survey by vm.survey.collectAsStateWithLifecycle()
    val alertsEnabled by vm.alertsEnabled.collectAsStateWithLifecycle()
    val classicEnabled by vm.classicEnabled.collectAsStateWithLifecycle()
    val now = rememberElapsedNow()

    var granted by remember { mutableStateOf(Permissions.allGranted(context)) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var locationOn by remember { mutableStateOf(Permissions.isLocationEnabled(context)) }
    var screen by rememberSaveable { mutableStateOf(Screen.SCAN) }
    var scanTab by rememberSaveable { mutableIntStateOf(0) }
    var mapIndoor by rememberSaveable { mutableStateOf(false) }
    var openWifi by rememberSaveable { mutableStateOf<String?>(null) }
    var openBle by rememberSaveable { mutableStateOf<String?>(null) }
    var hunt by rememberSaveable { mutableStateOf<String?>(null) } // "type|key"
    val snackbar = remember { SnackbarHostState() }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        granted = Permissions.allGranted(context)
        denied = !granted
    }
    val enableBtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { }

    // Scan only while the app is on screen.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    granted = Permissions.allGranted(context)
                    locationOn = Permissions.isLocationEnabled(context)
                    if (granted) vm.start()
                }
                Lifecycle.Event.ON_PAUSE -> vm.stop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(granted) {
        if (granted && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            vm.start()
        }
    }
    LaunchedEffect(Unit) {
        vm.alerts.collect { snackbar.showSnackbar(it, withDismissAction = true) }
    }
    LaunchedEffect(hunt) { vm.setFastUpdates(hunt != null) }
    KeepScreenOn(survey.recording || hunt != null)

    BackHandler(enabled = hunt == null && screen != Screen.SCAN) { screen = Screen.SCAN }

    val huntParts = hunt?.split("|", limit = 2)

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (huntParts != null) {
                        IconButton(onClick = { hunt = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }
                },
                title = {
                    Column {
                        Text(if (huntParts != null) "Find it" else "X-Scanner", fontWeight = FontWeight.Bold)
                        Text(
                            text = when {
                                !granted -> "Waiting for permission"
                                survey.recording -> "● Recording walk · ${wifi.networks.size} WiFi · ${ble.devices.size} BT"
                                else -> "Live · ${wifi.networks.size} WiFi · ${ble.devices.size} Bluetooth"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (survey.recording) Color(0xFFFF5252) else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (granted && huntParts == null && (screen == Screen.SCAN || screen == Screen.RADAR)) {
                        IconButton(onClick = { vm.scanWifiNow() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Scan WiFi now")
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (granted && huntParts == null) {
                NavigationBar {
                    Screen.entries.forEach { s ->
                        NavigationBarItem(
                            selected = screen == s,
                            onClick = { screen = s },
                            icon = { Icon(s.icon(), contentDescription = null) },
                            label = { Text(s.label) },
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when {
                !granted -> PermissionScreen(
                    denied = denied,
                    onAllow = { permissionLauncher.launch(Permissions.required) },
                    onOpenSettings = { openAppSettings(context) },
                )

                huntParts != null && huntParts.size == 2 -> HunterScreen(
                    type = huntParts[0],
                    key = huntParts[1],
                    wifi = wifi,
                    ble = ble,
                    now = now,
                    onClose = { hunt = null },
                )

                else -> {
                    if (!locationOn) {
                        NoticeCard(
                            title = "Location is off",
                            message = "Android hides WiFi networks from apps while the Location switch is off.",
                            action = "Turn on",
                            onAction = { safeStart(context, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                    when (screen) {
                        Screen.SCAN -> ScanTabs(
                            tab = scanTab,
                            onTab = { scanTab = it },
                            wifi = wifi,
                            ble = ble,
                            now = now,
                            classicEnabled = classicEnabled,
                            onClassicChange = { vm.setClassicEnabled(it) },
                            onOpenWifi = { openWifi = it },
                            onOpenBle = { openBle = it },
                            onOpenWifiSettings = { openWifiSettings(context) },
                            onEnableBluetooth = { enableBluetooth(context, enableBtLauncher) },
                        )
                        Screen.RADAR -> RadarScreen(
                            wifi = wifi,
                            ble = ble,
                            onOpenWifi = { openWifi = it },
                            onOpenBle = { openBle = it },
                        )
                        Screen.MAP -> MapScreen(
                            vm = vm,
                            survey = survey,
                            wifi = wifi,
                            ble = ble,
                            now = now,
                            indoor = mapIndoor,
                            onIndoorChange = { mapIndoor = it },
                        )
                        Screen.TOOLS -> ToolsScreen(
                            vm = vm,
                            wifi = wifi,
                            survey = survey,
                            alertsEnabled = alertsEnabled,
                            onShowSession = { s ->
                                vm.openSession(s.id)
                                mapIndoor = s.mode == MODE_ROOM
                                screen = Screen.MAP
                            },
                        )
                    }
                }
            }
        }
    }

    if (huntParts == null) {
        wifi.networks.firstOrNull { it.bssid == openWifi }?.let { n ->
            DetailSheet(
                title = n.ssid.ifEmpty { "(hidden network)" },
                rssi = n.rssi,
                history = n.history,
                rows = listOf(
                    "MAC (BSSID)" to n.bssid,
                    "Band" to n.band,
                    "Channel" to "${n.channel}  (${n.frequencyMhz} MHz)",
                    "Width" to (n.channelWidthMhz?.let { "$it MHz" } ?: "?"),
                    "Security" to n.security,
                    "Standard" to (n.standard ?: "?"),
                    "Distance" to "${Signal.formatDistance(n.distanceM)} (rough guess)",
                    "Flags" to n.capabilities,
                ),
                onDismiss = { openWifi = null },
                actionLabel = "Find it",
                onAction = {
                    hunt = "$TYPE_WIFI|${n.bssid}"
                    openWifi = null
                },
            )
        }

        ble.devices.firstOrNull { it.address == openBle }?.let { d ->
            DetailSheet(
                title = d.name ?: d.kind ?: "Unknown device",
                rssi = d.rssi,
                history = d.history,
                rows = listOf(
                    "MAC address" to d.address,
                    "Bluetooth" to (if (d.classic) "Classic" else "Low Energy (LE)"),
                    "Maker" to (d.maker ?: "?"),
                    "Type" to (d.kind ?: "?"),
                    "Connectable" to (if (d.connectable) "yes" else "no"),
                    "TX power" to (d.txPower?.let { "$it dBm" } ?: "not sent"),
                    "Distance" to "${Signal.formatDistance(d.distanceM)} (rough guess)",
                ),
                onDismiss = { openBle = null },
                actionLabel = "Find it",
                onAction = {
                    hunt = "$TYPE_BLE|${d.address}"
                    openBle = null
                },
            )
        }
    }
}

@Composable
private fun ScanTabs(
    tab: Int,
    onTab: (Int) -> Unit,
    wifi: WifiState,
    ble: BleState,
    now: Long,
    classicEnabled: Boolean,
    onClassicChange: (Boolean) -> Unit,
    onOpenWifi: (String) -> Unit,
    onOpenBle: (String) -> Unit,
    onOpenWifiSettings: () -> Unit,
    onEnableBluetooth: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { onTab(0) }, text = { Text("WiFi (${wifi.networks.size})") })
            Tab(selected = tab == 1, onClick = { onTab(1) }, text = { Text("Bluetooth (${ble.devices.size})") })
        }
        if (tab == 0) {
            WifiTab(state = wifi, now = now, onOpen = onOpenWifi, onOpenWifiSettings = onOpenWifiSettings)
        } else {
            BleTab(
                state = ble,
                now = now,
                classicEnabled = classicEnabled,
                onClassicChange = onClassicChange,
                onOpen = onOpenBle,
                onEnableBluetooth = onEnableBluetooth,
            )
        }
    }
}

/** Keeps the screen awake while recording a walk or hunting a device. */
@Composable
private fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
private fun PermissionScreen(denied: Boolean, onAllow: () -> Unit, onOpenSettings: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("📡", fontSize = 56.sp)
        Spacer(Modifier.height(16.dp))
        Text(
            text = "X-Scanner needs two permissions",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "• Location (choose \"Precise\"): Android only shows WiFi networks to apps with location " +
                "access, and the map uses GPS.\n\n" +
                "• Nearby devices: to find Bluetooth devices.\n\n" +
                "Everything stays on your phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onAllow) { Text("Allow") }
        if (denied) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onOpenSettings) { Text("Open app settings") }
            Text(
                text = "If no popup appears, allow them in app settings → Permissions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun safeStart(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        // No settings screen for this on this phone; ignore.
    }
}

private fun openAppSettings(context: Context) = safeStart(
    context,
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
)

private fun openWifiSettings(context: Context) = safeStart(
    context,
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        Intent(Settings.Panel.ACTION_WIFI)
    } else {
        Intent(Settings.ACTION_WIFI_SETTINGS)
    },
)

private fun enableBluetooth(context: Context, launcher: ActivityResultLauncher<Intent>) {
    try {
        launcher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
    } catch (e: Exception) {
        safeStart(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }
}
