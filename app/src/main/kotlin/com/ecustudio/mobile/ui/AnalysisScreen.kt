@file:OptIn(ExperimentalMaterial3Api::class)

package com.ecustudio.mobile.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ecustudio.core.log.LogAnalysis
import com.ecustudio.core.log.LogData
import com.ecustudio.core.log.LogPlayer
import com.ecustudio.core.log.channels
import com.ecustudio.core.log.series
import com.ecustudio.core.sim.SensorCheck
import com.ecustudio.core.sim.SensorStatus
import com.ecustudio.mobile.AppViewModel
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Titik terbanyak yang digambar per garis; log panjang diperjarang agar grafik tetap ringan. */
private const val MAX_POINTS = 400

private fun List<Double?>.forChart(): List<Double> {
    val v = filterNotNull().filter { it.isFinite() }
    if (v.size <= MAX_POINTS) return v
    val stride = v.size.toDouble() / MAX_POINTS
    return List(MAX_POINTS) { i -> v[(i * stride).toInt().coerceAtMost(v.size - 1)] }
}

private fun decimals(unit: String, id: String): Int = when (id) {
    "rpm", "load" -> 0
    "inj_pw", "afr", "batt" -> 2
    else -> if (unit == "rpm") 0 else 1
}

/**
 * Analisis log yang sudah direkam: putar ulang, grafik nilai terhadap RPM, perbandingan dua log, catatan uji,
 * dan ekspor laporan. Tidak mengukur daya atau torsi (bukan dyno) dan tidak membaca ECU.
 */
@Composable
fun AnalysisScreen(vm: AppViewModel) {
    val a = vm.analysisA
    val b = vm.analysisB
    var tab by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) { vm.refreshLogs() }

    ScreenColumn {
        Panel("Pilih log") {
            Dim(
                "Analisis dilakukan pada log yang direkam di tab Live. Ini bukan dyno: aplikasi tidak mengukur atau " +
                    "mengklaim daya atau torsi."
            )
            val files = vm.logFiles
            if (files.isEmpty()) {
                Dim("Belum ada file log. Mulai SIMULASI di tab Live lalu tekan Mulai merekam.")
            } else {
                for (f in files) {
                    Text(
                        f.name + if (a?.file == f) "  (A)" else if (b?.file == f) "  (B)" else "",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.loadAnalysis(f, asComparison = false) }, enabled = !vm.busy) { Text("Analisis (A)") }
                        OutlinedButton(onClick = { vm.loadAnalysis(f, asComparison = true) }, enabled = !vm.busy && a != null && a.file != f) {
                            Text("Bandingkan (B)")
                        }
                    }
                }
            }
        }

        if (a == null) {
            Panel { Dim("Pilih satu log di atas untuk mulai menganalisis.") }
        } else {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tag(a.data.mode, if (a.data.mode == "SIMULASI") Ecu.Amber else Ecu.Green)
                    Text(a.file.name, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                }
                Dim("${a.data.rows.size} baris · ${a.data.channels().size} kanal")
                if (a.data.mode == "SIMULASI") Dim("Data SIMULASI buatan aplikasi, bukan data ECU asli.")
            }

            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp, containerColor = Color.Transparent) {
                listOf("Putar ulang", "Grafik RPM", "Bandingkan", "Catatan").forEachIndexed { i, title ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
                }
            }
            when (tab) {
                0 -> PlaybackTab(a.data, a.file.name)
                1 -> RpmChartTab(a.data)
                2 -> CompareTab(vm, a.data, b?.data, b?.file?.name)
                else -> NoteTab(vm, a.file.name)
            }
        }
    }
}

// ------------------------------------------------------------------------------------ putar ulang

@Composable
private fun PlaybackTab(data: LogData, name: String) {
    val player = remember(data) {
        try {
            LogPlayer(data)
        } catch (e: IllegalArgumentException) {
            null
        }
    }
    if (player == null) {
        Panel("Putar ulang") { Dim("Log ini tidak bisa diputar (kolom waktu tidak valid atau log kosong).") }
        return
    }

    var tick by remember(data) { mutableIntStateOf(0) }
    var playing by remember(data) { mutableStateOf(false) }
    var speed by remember(data) { mutableStateOf(1.0) }
    @Suppress("UNUSED_VARIABLE")
    val subscribe = tick

    LaunchedEffect(playing, data) {
        if (playing) {
            player.play()
            while (player.playing) {
                delay(50)
                player.advance(50, speed)
                tick++
            }
            playing = false
        } else {
            player.pause()
        }
    }

    val channels = remember(data) { data.channels() }
    val current = player.current()

    Panel("Putar ulang · $name") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { playing = !playing }) { Text(if (playing) "Jeda" else "Putar") }
            OutlinedButton(onClick = {
                playing = false
                player.pause()
                player.seek(0)
                tick++
            }) { Text("Ke awal") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (s in listOf(0.5, 1.0, 2.0, 4.0)) {
                FilterChip(selected = speed == s, onClick = { speed = s }, label = { Text("${fmtAxis(s)}×") })
            }
        }
        Slider(
            value = player.index.toFloat(),
            onValueChange = {
                playing = false
                player.pause()
                player.seek(it.roundToInt())
                tick++
            },
            valueRange = 0f..(player.size - 1).coerceAtLeast(1).toFloat()
        )
        Dim("Waktu ${fmtNum(player.positionMs / 1000.0, 1)} dtk dari ${fmtNum(player.durationMs / 1000.0, 1)} dtk · baris ${player.index + 1}/${player.size}")
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        for (ch in channels) {
            val v = current.values[ch.id]
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${ch.id} [${ch.unit}]",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    v?.let { fmtNum(it, decimals(ch.unit, ch.id)) } ?: "tidak tersedia",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = if (v == null) Ecu.TextDim else MaterialTheme.colorScheme.onSurface
                )
                val st = SensorCheck.status(ch.id, v)
                if (v != null) Tag(st.label, if (st == SensorStatus.OK) Ecu.Green else Ecu.Red)
            }
        }
        Dim("Kanal tanpa nilai pada baris ini ditulis \"tidak tersedia\"; tidak ada angka yang dikarang.")
    }

    val rpm = remember(data) { data.series("rpm").forChart() }
    if (rpm.size >= 2) {
        Panel("RPM sepanjang log") {
            LineChart(
                series = listOf(ChartSeries("RPM", rpm, Ecu.Cyan)),
                height = 120.dp,
                xStartLabel = "awal",
                xEndLabel = "akhir"
            )
        }
    }
}

// ------------------------------------------------------------------------------------ nilai terhadap RPM

@Composable
private fun RpmChartTab(data: LogData) {
    val channels = remember(data) { data.channels().filter { it.id != "rpm" } }
    var chosen by remember(data) { mutableStateOf(channels.firstOrNull { it.id == "afr" }?.id ?: channels.firstOrNull()?.id) }
    var bucket by remember(data) { mutableStateOf(500.0) }

    Panel("Nilai terhadap RPM") {
        if (data.series("rpm").isEmpty()) {
            Dim("Log ini tidak punya kanal RPM, jadi grafik terhadap RPM tidak bisa dibuat.")
            return@Panel
        }
        Dim("Rata-rata kanal per kelompok RPM dari log yang direkam. Bukan kurva daya.")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (ch in channels) {
                FilterChip(selected = chosen == ch.id, onClick = { chosen = ch.id }, label = { Text(ch.id) })
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (w in listOf(250.0, 500.0, 1000.0)) {
                FilterChip(selected = bucket == w, onClick = { bucket = w }, label = { Text("${fmtAxis(w)} rpm") })
            }
        }
        val id = chosen
        if (id == null) {
            Dim("Tidak ada kanal lain di log ini.")
        } else {
            val points = remember(data, id, bucket) { LogAnalysis.byRpm(data, id, bucket) }
            if (points.size < 2) {
                Dim("Data belum cukup untuk digambar (butuh minimal dua kelompok RPM).")
            } else {
                val unit = channels.first { it.id == id }.unit
                LineChart(
                    series = listOf(ChartSeries("$id [$unit]", points.map { it.second }, Ecu.Amber)),
                    height = 160.dp,
                    xStartLabel = "${fmtAxis(points.first().first)} rpm",
                    xEndLabel = "${fmtAxis(points.last().first)} rpm"
                )
                Dim("${points.size} kelompok · kelompok yang tidak punya data dilewati, sumbu X bukan skala RPM linear bila ada celah.")
            }
        }
    }
}

// ------------------------------------------------------------------------------------ bandingkan

@Composable
private fun CompareTab(vm: AppViewModel, a: LogData, b: LogData?, bName: String?) {
    if (b == null) {
        Panel("Bandingkan dua log") {
            Dim("Pilih log kedua dengan tombol \"Bandingkan (B)\" di daftar atas.")
        }
        return
    }
    val cmp = remember(a, b) { LogAnalysis.compare(a, b) }
    var chosen by remember(a, b) { mutableStateOf(cmp.common.firstOrNull()?.id) }

    Panel("A terhadap B · ${bName ?: ""}") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tag("A: ${cmp.modeA}", if (cmp.modeA == "SIMULASI") Ecu.Amber else Ecu.Green)
            Tag("B: ${cmp.modeB}", if (cmp.modeB == "SIMULASI") Ecu.Amber else Ecu.Green)
        }
        for (w in cmp.warnings) Text(w, style = MaterialTheme.typography.bodySmall, color = Ecu.Red)
        if (cmp.common.isEmpty()) Dim("Tidak ada kanal yang sama (dengan satuan sama) di kedua log.")
        for (c in cmp.common) {
            val sign = if (c.meanDelta >= 0) "+" else ""
            Text(
                "${c.id} [${c.unit}]  A=${fmtNum(c.a.mean, 2)}  B=${fmtNum(c.b.mean, 2)}  Δrata=$sign${fmtNum(c.meanDelta, 2)}",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (cmp.onlyInA.isNotEmpty()) Dim("Hanya di A: ${cmp.onlyInA.joinToString(", ")}")
        if (cmp.onlyInB.isNotEmpty()) Dim("Hanya di B: ${cmp.onlyInB.joinToString(", ")}")
        if (cmp.unitMismatch.isNotEmpty()) Dim("Satuan berbeda, tidak dibandingkan: ${cmp.unitMismatch.joinToString(", ")}")
        OutlinedButton(onClick = { vm.clearAnalysisComparison() }) { Text("Lepas log B") }
    }

    val id = chosen
    if (cmp.common.isNotEmpty() && id != null) {
        Panel("Tumpang tindih grafik") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in cmp.common) FilterChip(selected = chosen == c.id, onClick = { chosen = c.id }, label = { Text(c.id) })
            }
            val sa = a.series(id).forChart()
            val sb = b.series(id).forChart()
            if (sa.size >= 2 && sb.size >= 2) {
                LineChart(
                    series = listOf(ChartSeries("A", sa, Ecu.Amber), ChartSeries("B", sb, Ecu.Cyan)),
                    height = 150.dp,
                    xStartLabel = "awal",
                    xEndLabel = "akhir"
                )
                Dim("Panjang log bisa berbeda; keduanya digambar merentang penuh lebar grafik.")
            } else {
                Dim("Data kanal ini terlalu sedikit untuk digambar.")
            }
        }
    }
}

// ------------------------------------------------------------------------------------ catatan

@Composable
private fun NoteTab(vm: AppViewModel, name: String) {
    var text by remember(name, vm.analysisNote) { mutableStateOf(vm.analysisNote) }
    Panel("Catatan uji · $name") {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Catatan (kondisi uji, suhu, bahan bakar, dll.)") },
            minLines = 4,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.saveAnalysisNote(text) }) { Text("Simpan catatan") }
            OutlinedButton(onClick = { vm.exportAnalysisReport(text) }) { Text("Ekspor laporan (.txt)") }
        }
        Dim("Laporan memuat mode data, statistik kanal, perbandingan (bila ada log B), dan catatan ini. Tidak memuat klaim daya.")
    }
}
