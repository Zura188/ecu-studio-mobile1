@file:OptIn(ExperimentalMaterial3Api::class)

package com.ecustudio.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ecustudio.core.session.CurveEditorSession
import com.ecustudio.core.sim.Simulation
import com.ecustudio.mobile.AppViewModel

@Composable
fun IdleScreen(vm: AppViewModel) {
    val rev = vm.idleRev
    IdleContent(vm, vm.idleSession, rev)
}

@Composable
private fun IdleContent(vm: AppViewModel, s: CurveEditorSession, @Suppress("UNUSED_PARAMETER") rev: Int) {
    val curve = s.curve
    val original = s.original
    val warnings = s.warnings()
    val selected = s.selectedIndex

    var step by remember { mutableStateOf("50") }
    var exact by remember { mutableStateOf("") }

    ScreenColumn {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tag("SIMULASI", Ecu.Amber)
            Text(
                curve.name,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
        }
        Dim(
            "Kurva target RPM idle terhadap suhu mesin (ECT). ${Simulation.DISCLAIMER} " +
                "Perubahan hanya tersimpan di aplikasi dan belum ditulis ke ECU mana pun."
        )

        if (warnings.isNotEmpty()) {
            Panel("Peringatan keselamatan (${warnings.size})") {
                for (w in warnings) {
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
            }
        }

        Panel("Grafik: target idle terhadap ${curve.xLabel}") {
            LineChart(
                series = listOf(
                    ChartSeries("Original", original.values(), Ecu.TextDim),
                    ChartSeries("Sekarang", curve.values(), Ecu.Amber)
                ),
                xStartLabel = "${fmtAxis(curve.xAxis.first())} ${curve.xLabel}",
                xEndLabel = "${fmtAxis(curve.xAxis.last())} ${curve.xLabel}"
            )
        }

        Panel("Titik kurva") {
            Dim("Ketuk satu baris untuk memilihnya, lalu ubah di bawah.")
            for (i in 0 until curve.size) {
                val isSel = selected == i
                val changed = curve[i] != original[i]
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            if (isSel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                            RoundedCornerShape(8.dp)
                        )
                        .clickable { vm.idleAct { select(i) } }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "${fmtAxis(curve.xAxis[i])} ${curve.xLabel}",
                        fontFamily = FontFamily.Monospace,
                        color = Ecu.TextDim,
                        modifier = Modifier.width(96.dp)
                    )
                    Text(
                        "${fmtNum(curve[i], curve.decimals)} ${curve.yUnit}",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (changed) {
                        val delta = curve[i] - original[i]
                        Tag("${if (delta > 0) "+" else ""}${fmtNum(delta, curve.decimals)}", if (delta > 0) Ecu.Amber else Ecu.Cyan)
                    }
                }
            }
        }

        Panel(if (selected == null) "Edit titik" else "Edit titik ${selected + 1}") {
            if (selected == null) {
                Dim("Belum ada titik dipilih.")
            } else {
                Dim("Batas nilai: ${fmtNum(curve.minValue, 0)} sampai ${fmtNum(curve.maxValue, 0)} ${curve.yUnit}. Nilai di luar batas ditolak.")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = step,
                    onValueChange = { step = it },
                    label = { Text("Langkah (${curve.yUnit})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        val d = parseD(step)
                        if (d == null) vm.say("Langkah tidak valid.") else vm.idleAct { stepSelected(-d) }
                    },
                    enabled = selected != null
                ) { Text("−") }
                Button(
                    onClick = {
                        val d = parseD(step)
                        if (d == null) vm.say("Langkah tidak valid.") else vm.idleAct { stepSelected(d) }
                    },
                    enabled = selected != null
                ) { Text("+") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = exact,
                    onValueChange = { exact = it },
                    label = { Text("Nilai pasti (${curve.yUnit})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        val v = parseD(exact)
                        if (v == null) vm.say("Nilai tidak valid.") else vm.idleAct { setSelected(v) }
                    },
                    enabled = selected != null
                ) { Text("Set") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.idleAct { undo() } }, enabled = s.canUndo) { Text("Undo") }
                OutlinedButton(onClick = { vm.idleAct { redo() } }, enabled = s.canRedo) { Text("Redo") }
                OutlinedButton(onClick = { vm.idleAct { resetToOriginal() } }, enabled = s.hasChanges) { Text("Ke original") }
            }
        }

        Panel("IACV / ISC") {
            Text("BELUM DIIMPLEMENTASIKAN", color = Ecu.TextDim, fontWeight = FontWeight.Bold)
            Dim(
                "Kalibrasi IACV/ISC membutuhkan definisi parameter ECU terverifikasi (alamat, satuan, mekanisme kerja). " +
                    "Belum ada untuk profil mana pun, jadi tidak ada kontrol palsu di sini."
            )
        }
    }
}
