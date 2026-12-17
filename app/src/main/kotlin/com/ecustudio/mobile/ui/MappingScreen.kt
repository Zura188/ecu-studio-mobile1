@file:OptIn(ExperimentalMaterial3Api::class)

package com.ecustudio.mobile.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ecustudio.core.codec.MapOrigin
import com.ecustudio.core.session.MapEditorSession
import com.ecustudio.core.sim.Simulation
import com.ecustudio.core.table.AdjustMode
import com.ecustudio.core.table.MapKind
import com.ecustudio.core.table.SafetyWarning
import com.ecustudio.mobile.AppViewModel
import com.ecustudio.mobile.data.SavedMapEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MappingScreen(vm: AppViewModel) {
    val rev = vm.mapRev
    val session = vm.mapSession
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importMap(uri)
    }

    if (session == null) {
        MapStart(vm) { importLauncher.launch(arrayOf("*/*")) }
    } else {
        MapEditor(vm, session, rev)
    }
}

// ------------------------------------------------------------------------------------ layar awal

@Composable
private fun MapStart(vm: AppViewModel, onImport: () -> Unit) {
    val saved = vm.savedMaps
    var toDelete by remember { mutableStateOf<SavedMapEntity?>(null) }

    ScreenColumn {
        Panel("Editor mapping") {
            Dim(
                "Bekerja pada tabel berformat aplikasi: data SIMULASI atau file .ecumap. Belum terhubung ke biner ECU " +
                    "mana pun, karena itu membutuhkan profil terverifikasi dengan format dan checksum yang diketahui."
            )
        }

        Panel("Buka tabel SIMULASI") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.openSimMap(MapKind.FUEL) }, modifier = Modifier.weight(1f)) { Text("Fuel") }
                Button(onClick = { vm.openSimMap(MapKind.IGNITION) }, modifier = Modifier.weight(1f)) { Text("Ignition") }
                Button(onClick = { vm.openSimMap(MapKind.AFR_TARGET) }, modifier = Modifier.weight(1f)) { Text("AFR") }
            }
            Dim(Simulation.DISCLAIMER)
        }

        Panel("Impor") {
            OutlinedButton(onClick = onImport) { Text("Impor file .ecumap") }
            Dim("Format .ecumap milik aplikasi ini (bukan format ECU). Isinya diperiksa dengan SHA-256 agar file rusak atau diubah di luar aplikasi ditolak.")
        }

        Panel("Tersimpan (${saved.size})") {
            if (saved.isEmpty()) {
                Dim("Belum ada mapping tersimpan.")
            } else {
                for (e in saved) {
                    SavedRow(e, onOpen = { vm.openSavedMap(e) }, onDelete = { toDelete = e })
                }
            }
        }
    }

    val target = toDelete
    if (target != null) {
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Hapus mapping tersimpan?") },
            text = { Text("\"${target.name}\" akan dihapus dari perangkat ini.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteSavedMap(target)
                    toDelete = null
                }) { Text("Hapus") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Batal") } }
        )
    }
}

@Composable
private fun SavedRow(e: SavedMapEntity, onOpen: () -> Unit, onDelete: () -> Unit) {
    val fmt = remember { SimpleDateFormat("dd MMM yyyy HH:mm", Locale.forLanguageTag("id-ID")) }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(e.name, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Dim("${e.origin} · ${fmt.format(Date(e.updatedAtMs))}")
        }
        OutlinedButton(onClick = onOpen) { Text("Buka") }
        TextButton(onClick = onDelete) { Text("Hapus") }
    }
}

// ------------------------------------------------------------------------------------ editor

private val toolbarPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)

@Composable
private fun MapEditor(vm: AppViewModel, s: MapEditorSession, @Suppress("UNUSED_PARAMETER") rev: Int) {
    var tab by remember { mutableIntStateOf(0) }
    var confirmClose by remember { mutableStateOf(false) }
    val table = s.table
    val warnings = s.warnings()

    ScreenColumn {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tag(s.origin.name, if (s.origin == MapOrigin.SIMULASI) Ecu.Amber else Ecu.Cyan)
            Text(
                table.name,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
        }
        if (s.origin == MapOrigin.SIMULASI) Dim(Simulation.DISCLAIMER)

        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.mapAct { undo() } }, enabled = s.canUndo, contentPadding = toolbarPadding) { Text("Undo") }
            OutlinedButton(onClick = { vm.mapAct { redo() } }, enabled = s.canRedo, contentPadding = toolbarPadding) { Text("Redo") }
            OutlinedButton(onClick = { vm.mapAct { resetToOriginal() } }, enabled = s.hasChanges, contentPadding = toolbarPadding) { Text("Ke original") }
            Button(onClick = { vm.saveCurrentMap() }, contentPadding = toolbarPadding) { Text("Simpan") }
            OutlinedButton(onClick = { vm.exportCurrentMap() }, contentPadding = toolbarPadding) { Text("Ekspor") }
            TextButton(
                onClick = { if (s.hasChanges) confirmClose = true else vm.closeMap() },
                contentPadding = toolbarPadding
            ) { Text("Tutup") }
        }

        if (warnings.isNotEmpty()) WarningsPanel(warnings)

        ScrollableTabRow(
            selectedTabIndex = tab,
            edgePadding = 0.dp,
            containerColor = Color.Transparent
        ) {
            listOf("Tabel", "2D", "3D", "Bandingkan", "Riwayat").forEachIndexed { i, title ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
            }
        }

        when (tab) {
            0 -> TableTab(vm, s)
            1 -> Chart2DTab(s)
            2 -> Chart3DTab(s)
            3 -> CompareTab(s)
            else -> HistoryTab(vm, s)
        }
    }

    if (confirmClose) {
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text("Tutup tabel?") },
            text = { Text("Perubahan yang belum disimpan atau diekspor akan hilang.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClose = false
                    vm.closeMap()
                }) { Text("Tutup") }
            },
            dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("Batal") } }
        )
    }
}

@Composable
private fun WarningsPanel(warnings: List<SafetyWarning>) {
    val sorted = warnings.sortedByDescending { it.severity.ordinal }
    Panel("Peringatan keselamatan (${warnings.size})") {
        for (w in sorted.take(6)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tag(w.severity.name, severityColor(w.severity))
                Text(
                    w.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (sorted.size > 6) Dim("+${sorted.size - 6} peringatan lain.")
    }
}

// ------------------------------------------------------------------------------------ tab: tabel

@Composable
private fun TableTab(vm: AppViewModel, s: MapEditorSession) {
    val t = s.table

    Panel("Tabel ${t.rows}×${t.cols} · ${t.unit}") {
        Dim(
            "Kolom = RPM, baris = ${t.loadLabel}. Ketuk sel untuk memilih; ketuk header untuk memilih satu baris atau kolom. " +
                "Titik amber = berbeda dari original. Batas nilai: ${fmtNum(t.minValue, t.decimals)} sampai ${fmtNum(t.maxValue, t.decimals)} ${t.unit}."
        )
        HeatGrid(
            table = t,
            original = s.original,
            selection = s.selection,
            onCell = { r, c -> vm.mapAct { toggle(r, c) } },
            onRow = { r -> vm.mapAct { selectRow(r) } },
            onColumn = { c -> vm.mapAct { selectColumn(c) } }
        )
    }

    EditPanel(vm, s)
}

@Composable
private fun EditPanel(vm: AppViewModel, s: MapEditorSession) {
    var amount by remember { mutableStateOf("1") }
    var mode by remember { mutableStateOf(AdjustMode.ADD) }
    var absolute by remember { mutableStateOf("") }
    val t = s.table
    val hasSelection = s.selection.isNotEmpty()

    fun applyAdjust(sign: Double) {
        val a = parseD(amount)
        if (a == null) vm.say("Jumlah tidak valid.") else vm.mapAct { adjustSelected(mode, a * sign) }
    }

    Panel("Edit sel terpilih (${s.selection.size})") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { vm.mapAct { selectAll() } },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) { Text("Semua") }
            OutlinedButton(
                onClick = { vm.mapAct { clearSelection() } },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) { Text("Kosongkan") }
            OutlinedButton(
                onClick = { vm.mapAct { smoothSelected() } },
                enabled = hasSelection,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) { Text("Haluskan") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = mode == AdjustMode.ADD,
                onClick = { mode = AdjustMode.ADD },
                label = { Text("Tambah (${t.unit})") }
            )
            FilterChip(
                selected = mode == AdjustMode.PERCENT,
                onClick = { mode = AdjustMode.PERCENT },
                label = { Text("Persen (%)") }
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it },
                label = { Text("Jumlah") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f)
            )
            Button(onClick = { applyAdjust(-1.0) }, enabled = hasSelection) { Text("−") }
            Button(onClick = { applyAdjust(1.0) }, enabled = hasSelection) { Text("+") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = absolute,
                onValueChange = { absolute = it },
                label = { Text("Nilai pasti (boleh negatif)") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    val v = parseD(absolute)
                    if (v == null) vm.say("Nilai tidak valid.") else vm.mapAct { setSelected(v) }
                },
                enabled = hasSelection
            ) { Text("Set") }
        }
        Dim("Nilai di luar batas ditolak utuh (tidak dipotong diam-diam) dan tabel tidak berubah.")
    }
}

// ------------------------------------------------------------------------------------ tab: grafik

@Composable
private fun Chart2DTab(s: MapEditorSession) {
    val t = s.table
    var row by remember { mutableIntStateOf(0) }
    val r = row.coerceIn(0, t.rows - 1)

    Panel("Grafik 2D: nilai terhadap RPM") {
        Dim("Pilih baris (${t.loadLabel}).")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 0 until t.rows) {
                FilterChip(selected = i == r, onClick = { row = i }, label = { Text(fmtAxis(t.loadAxis[i])) })
            }
        }
        LineChart(
            series = listOf(
                ChartSeries("Original", s.original.rowValues(r), Ecu.TextDim),
                ChartSeries("Sekarang", t.rowValues(r), Ecu.Amber)
            ),
            xStartLabel = "${fmtAxis(t.rpmAxis.first())} rpm",
            xEndLabel = "${fmtAxis(t.rpmAxis.last())} rpm"
        )
        Dim("Satuan: ${t.unit}")
    }
}

@Composable
private fun Chart3DTab(s: MapEditorSession) {
    Panel("Permukaan 3D") {
        Surface3D(s.table)
        Dim("Seret untuk memutar. Tinggi dan warna = nilai (biru rendah, merah tinggi). Sumbu: RPM × ${s.table.loadLabel}.")
    }
}

// ------------------------------------------------------------------------------------ tab: bandingkan & riwayat

@Composable
private fun CompareTab(s: MapEditorSession) {
    val diff = s.diff()
    val t = s.table

    Panel("Before & After terhadap original") {
        if (diff.changedCount == 0) {
            Dim("Tidak ada perubahan dibanding original.")
        } else {
            Text(
                "${diff.changedCount} sel berubah, selisih terbesar ${fmtNum(diff.maxAbsDelta, t.decimals)} ${t.unit}",
                color = MaterialTheme.colorScheme.onSurface
            )
            for (ch in diff.changes.take(150)) {
                val sign = if (ch.delta > 0) "+" else ""
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        "RPM ${fmtAxis(t.rpmAxis[ch.col])} · ${fmtAxis(t.loadAxis[ch.row])}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = Ecu.TextDim,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "${fmtNum(ch.before, t.decimals)} → ${fmtNum(ch.after, t.decimals)} ($sign${fmtNum(ch.delta, t.decimals)})",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = if (ch.delta > 0) Ecu.Amber else Ecu.Cyan
                    )
                }
            }
            if (diff.changedCount > 150) Dim("+${diff.changedCount - 150} perubahan lain tidak ditampilkan.")
        }
    }
}

@Composable
private fun HistoryTab(vm: AppViewModel, s: MapEditorSession) {
    val entries = s.history.entries()
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.ROOT) }

    Panel("Riwayat versi (${entries.size})") {
        Dim("Ketuk versi untuk melompat ke sana. Versi pertama selalu original.")
        entries.forEachIndexed { i, e ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { vm.mapAct { jumpTo(i) } }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "${i + 1}",
                    fontFamily = FontFamily.Monospace,
                    color = Ecu.TextDim,
                    modifier = Modifier.width(28.dp)
                )
                Column(Modifier.weight(1f)) {
                    Text(e.label, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
                    Dim(fmt.format(Date(e.timeMs)))
                }
                if (i == s.history.currentIndex) Tag("AKTIF", Ecu.Amber)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        }
    }
}
