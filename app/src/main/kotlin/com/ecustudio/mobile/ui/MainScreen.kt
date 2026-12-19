@file:OptIn(ExperimentalMaterial3Api::class)

package com.ecustudio.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ecustudio.core.comm.ConnectionState
import com.ecustudio.core.comm.SessionMode
import com.ecustudio.mobile.AppViewModel
import com.ecustudio.mobile.Route

private class NavItem(val route: Route, val label: String, val icon: ImageVector)

// Lima tab di bilah bawah (batas Material). Idle, File, Database ECU, dan Status Fitur dibuka dari menu Dasbor.
private val navItems = listOf(
    NavItem(Route.DASHBOARD, "Dasbor", Icons.Default.Home),
    NavItem(Route.MAPPING, "Mapping", Icons.Default.Build),
    NavItem(Route.RPM, "RPM", Icons.Default.Refresh),
    NavItem(Route.LIVE, "Live", Icons.AutoMirrored.Filled.List),
    NavItem(Route.CONNECTION, "Koneksi", Icons.Default.Settings)
)

private val disclaimerLines = listOf(
    "Mengubah mapping bahan bakar atau pengapian secara keliru dapat menyebabkan knocking (detonasi), " +
        "overheating, dan kerusakan mesin.",
    "Belum ada satu pun ECU yang terverifikasi di aplikasi ini. Semua profil Honda Vario berstatus " +
        "\"Belum didukung\" sampai ada bukti nyata (file dump dan uji hardware).",
    "Data berlabel SIMULASI adalah data buatan, bukan data ECU. Jangan dipakai untuk menyetel motor.",
    "Fitur flashing ECU dinonaktifkan pada versi ini.",
    "Selalu simpan backup original sebelum mengubah file apa pun.",
    "Gunakan hanya pada kendaraan milik sendiri. Seluruh risiko penggunaan ada pada Anda."
)

@Composable
fun MainScreen(vm: AppViewModel = viewModel()) {
    ExportHost(vm)
    BackHandler(enabled = vm.route != Route.DASHBOARD) { vm.route = Route.DASHBOARD }

    if (!vm.disclaimerAccepted) DisclaimerDialog(onAccept = { vm.acceptDisclaimer() })

    // Layar yang dibuka dari Dasbor ditandai sebagai bagian dari tab Dasbor.
    val highlighted = when (vm.route) {
        Route.ECU, Route.IDLE, Route.FILES, Route.FEATURES -> Route.DASHBOARD
        Route.ANALYSIS -> Route.LIVE
        else -> vm.route
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(vm.snackbar) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                for (item in navItems) {
                    NavigationBarItem(
                        selected = item.route == highlighted,
                        onClick = { vm.route = item.route },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label) }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
        ) {
            Header(vm)
            Crossfade(targetState = vm.route, modifier = Modifier.weight(1f), label = "route") { route ->
                when (route) {
                    Route.DASHBOARD -> DashboardScreen(vm)
                    Route.MAPPING -> MappingScreen(vm)
                    Route.IDLE -> IdleScreen(vm)
                    Route.FILES -> FilesScreen(vm)
                    Route.CONNECTION -> ConnectionScreen(vm)
                    Route.RPM -> RpmTesterScreen(vm)
                    Route.ANALYSIS -> AnalysisScreen(vm)
                    Route.ECU -> EcuScreen(vm)
                    Route.LIVE -> LiveScreen(vm)
                    Route.FEATURES -> FeaturesScreen(vm)
                }
            }
        }
    }
}

@Composable
private fun Header(vm: AppViewModel) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "ECU STUDIO MOBILE",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )
            Dim(vm.route.title)
        }
        ModeTag(vm.connState)
    }
}

@Composable
private fun ModeTag(state: ConnectionState) {
    when (state.mode) {
        SessionMode.SIMULATION -> Tag("SIMULASI", Ecu.Amber)
        SessionMode.ECU_REAL -> Tag("ECU ASLI", Ecu.Green)
        SessionMode.ADAPTER_LINK_ONLY -> Tag("ADAPTER", Ecu.Cyan)
        SessionMode.NONE -> Tag("TERPUTUS", Ecu.TextDim)
    }
}

@Composable
private fun DisclaimerDialog(onAccept: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text("Peringatan keselamatan") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (line in disclaimerLines) {
                    Text("• $line", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = { Button(onClick = onAccept) { Text("Saya mengerti") } }
    )
}
