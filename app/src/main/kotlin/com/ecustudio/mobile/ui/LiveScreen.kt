@file:OptIn(ExperimentalMaterial3Api::class)

package com.ecustudio.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ecustudio.core.comm.SessionMode
import com.ecustudio.core.profile.Feature
import com.ecustudio.core.profile.FeatureGate
import com.ecustudio.core.sim.SensorStatus
import com.ecustudio.core.sim.SimLive
import com.ecustudio.core.sim.Simulation
import com.ecustudio.mobile.AppViewModel
import com.ecustudio.mobile.Route
import java.io.File

@Composable
fun LiveScreen(vm: AppViewModel) {
    // Dibaca agar layar dihitung ulang tiap sampel baru (liveRev naik setiap ~100 ms saat SIMULASI aktif).
    val rev = vm.liveRev
    val mode = vm.connState.mode

    ScreenColumn {
        ModeBanner(vm.connState)
        if (mode == SessionMode.SIMULATION) {
            LiveContent(vm, rev)
        } else {
            NoLiveSource(vm, mode)
        }
        LogPanel(vm, rev)
    }
}

@Composable
private fun NoLiveSource(vm: AppViewModel, mode: SessionMode) {
    val gate = FeatureGate.check(vm.selectedProfile, Feature.LIVE_DATA_REAL)
    Panel("Live data") {
        Text(
            "Live data ECU asli belum tersedia.",
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Dim(
            "Belum ada protokol ECU yang terverifikasi dengan hardware asli, jadi aplikasi tidak membaca apa pun dari ECU. " +
                "Grafik di bawah hanya muncul pada mode SIMULASI dan selalu berlabel SIMULASI."
        )
        if (!gate.allowed) Dim("Syarat profil: ${gate.reason}")
        Dim("Parameter ECU asli saat ini (semuanya tidak tersedia, tidak ada angka yang dikarang):")
        for (ch in SimLive.channels) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${ch.label} [${ch.unit}]", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                Text("tidak tersedia", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Ecu.TextDim)
            }
        }
        if (mode == SessionMode.NONE) {
            Button(onClick = { vm.startSimulation() }, enabled = !vm.busy) { Text("Mulai SIMULASI") }
        } else {
            Dim("Putuskan sesi yang aktif di tab Koneksi untuk memakai mode SIMULASI.")
        }
    }
}

@Composable
private fun LiveContent(vm: AppViewModel, @Suppress("UNUSED_PARAMETER") rev: Int) {
    val buffer = vm.liveBuffer
    val latest = buffer.latest()

    Panel {
        Tag(Simulation.LABEL, Ecu.Amber)
        Dim(Simulation.DISCLAIMER)
    }

    for (pair in SimLive.channels.chunked(2)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (ch in pair) {
                val v = latest?.values?.get(ch.id)
                Gauge(
                    label = ch.label,
                    value = v?.let { fmtNum(it, decimalsFor(ch.id)) } ?: "—",
                    unit = ch.unit,
                    color = colorFor(ch.id),
                    modifier = Modifier.weight(1f)
                )
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }

    Panel("RPM (SIMULASI)") {
        LineChart(
            series = listOf(ChartSeries("RPM", buffer.series("rpm"), Ecu.Cyan)),
            height = 120.dp,
            xStartLabel = "terlama",
            xEndLabel = "terbaru",
            fixedMin = 0.0,
            fixedMax = 8000.0
        )
    }
    Panel("TPS % (SIMULASI)") {
        LineChart(
            series = listOf(ChartSeries("TPS", buffer.series("tps"), Ecu.Blue)),
            height = 120.dp,
            xStartLabel = "terlama",
            xEndLabel = "terbaru",
            fixedMin = 0.0,
            fixedMax = 100.0
        )
    }
    Panel("AFR (SIMULASI)") {
        LineChart(
            series = listOf(ChartSeries("AFR", buffer.series("afr"), Ecu.Amber)),
            height = 120.dp,
            xStartLabel = "terlama",
            xEndLabel = "terbaru",
            fixedMin = 10.0,
            fixedMax = 16.0
        )
    }
    Panel("MAP kPa (SIMULASI)") {
        LineChart(
            series = listOf(ChartSeries("MAP", buffer.series("map"), Ecu.Green)),
            height = 120.dp,
            xStartLabel = "terlama",
            xEndLabel = "terbaru",
            fixedMin = 0.0,
            fixedMax = 110.0
        )
    }
    Panel("Injector duty % (SIMULASI)") {
        LineChart(
            series = listOf(ChartSeries("Duty", buffer.series("inj_duty"), Ecu.Red)),
            height = 120.dp,
            xStartLabel = "terlama",
            xEndLabel = "terbaru",
            fixedMin = 0.0,
            fixedMax = 100.0
        )
    }

    Panel("Status sensor (SIMULASI)") {
        Dim("Penilaian kewajaran nilai dari rentang fisik umum, bukan batas sensor/ECU tertentu.")
        if (latest == null) {
            Dim("Menunggu sampel pertama.")
        } else {
            val status = SimLive.sensorStatus(latest)
            for (ch in SimLive.channels) {
                val st = status.getValue(ch.id)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(ch.label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                    Tag(st.label, if (st == SensorStatus.OK) Ecu.Green else if (st == SensorStatus.OUT_OF_RANGE) Ecu.Red else Ecu.TextDim)
                }
            }
        }
    }
}

@Composable
private fun Gauge(label: String, value: String, unit: String, color: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .padding(12.dp)
    ) {
        Dim(label)
        Text(
            value,
            color = color,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
        Dim(unit)
    }
}

private fun decimalsFor(channelId: String): Int = when (channelId) {
    "rpm", "load" -> 0
    "afr", "batt", "inj_pw" -> 2
    else -> 1
}

private fun colorFor(channelId: String): Color = when (channelId) {
    "rpm" -> Ecu.Cyan
    "tps" -> Ecu.Blue
    "afr" -> Ecu.Amber
    "map" -> Ecu.Green
    "inj_pw", "inj_duty" -> Ecu.Red
    else -> Ecu.Text
}

@Composable
private fun LogPanel(vm: AppViewModel, @Suppress("UNUSED_PARAMETER") rev: Int) {
    val logging = vm.loggingFileName
    val inSimulation = vm.connState.mode == SessionMode.SIMULATION
    var confirmDelete by remember { mutableStateOf<File?>(null) }

    Panel("Data logging") {
        if (logging != null) {
            Text(
                "Merekam: $logging",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Dim("${vm.loggedRows} baris tercatat")
            Button(onClick = { vm.stopLogging() }) { Text("Berhenti merekam") }
        } else {
            if (!inSimulation) {
                Dim(
                    "Perekaman hanya tersedia selama mode SIMULASI. Log live data ECU asli belum tersedia " +
                        "karena belum ada protokol ECU yang terverifikasi."
                )
            }
            Button(onClick = { vm.startLogging() }, enabled = inSimulation) { Text("Mulai merekam (SIMULASI)") }
        }
        Dim("Header setiap file log mencatat mode (# mode=SIMULASI) agar tidak tertukar dengan data ECU asli.")
        OutlinedButton(onClick = { vm.route = Route.ANALYSIS }) { Text("Analisis, putar ulang & bandingkan log") }

        // Ukuran file dihitung sekali per perubahan daftar, bukan di setiap pembaruan 10 Hz.
        val items = remember(vm.logFiles) { vm.logFiles.map { it to it.length() } }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        if (items.isEmpty()) {
            Dim("Belum ada file log.")
        } else {
            for ((file, size) in items) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        file.name,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Dim(fmtBytes(size))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.exportLog(file) }) { Text("Ekspor") }
                        OutlinedButton(
                            onClick = { confirmDelete = file },
                            enabled = file.name != logging
                        ) { Text("Hapus") }
                    }
                }
            }
        }
    }

    confirmDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Hapus file log?") },
            text = { Text("${f.name} akan dihapus permanen dari perangkat ini.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteLog(f)
                    confirmDelete = null
                }) { Text("Hapus") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Batal") } }
        )
    }
}
