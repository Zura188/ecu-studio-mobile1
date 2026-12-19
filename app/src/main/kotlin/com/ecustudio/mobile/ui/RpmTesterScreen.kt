@file:OptIn(ExperimentalMaterial3Api::class)

package com.ecustudio.mobile.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ecustudio.core.rpm.ActualRpm
import com.ecustudio.core.rpm.ActualRpmStatus
import com.ecustudio.core.rpm.RpmTester
import com.ecustudio.mobile.AppViewModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Penguji RPM + tachometer. SEMUA angka di layar ini adalah SIMULASI buatan pengguna. RPM ECU asli ditampilkan
 * terpisah di panel bawah dan saat ini selalu "tidak tersedia" (belum ada protokol ECU terverifikasi).
 */
@Composable
fun RpmTesterScreen(vm: AppViewModel) {
    @Suppress("UNUSED_VARIABLE")
    val rev = vm.rpmRev
    val t = vm.rpmTester

    // Meninggalkan layar menghentikan penguji supaya tidak ada perulangan yang berjalan di latar.
    DisposableEffect(Unit) { onDispose { vm.rpmStop() } }

    ScreenColumn {
        Panel("Tachometer") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tag("RPM SIMULASI", Ecu.Amber)
                if (t.limiterActive) Tag("LIMITER AKTIF", Ecu.Red)
                else if (t.running) Tag("BERJALAN", Ecu.Green)
                else Tag("BERHENTI", Ecu.TextDim)
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Tachometer(
                    rpm = t.currentRpm,
                    scaleMax = t.scaleMax,
                    limiterRpm = t.limiterRpm,
                    limiterOn = t.limiterEnabled,
                    limiterActive = t.limiterActive,
                    modifier = Modifier.fillMaxWidth(0.92f)
                )
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        fmtNum(t.currentRpm, 0),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 34.sp,
                        color = if (t.limiterActive) Ecu.Red else Ecu.Amber
                    )
                    Dim("rpm · simulasi · target ${fmtNum(t.targetRpm, 0)}")
                }
            }
            Dim("Jarum, angka, dan grafik di sini buatan aplikasi (SIMULASI). Bukan data dari ECU atau sensor motor.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.rpmAct { start() } }, enabled = !t.running, modifier = Modifier.weight(1f)) { Text("Start") }
                OutlinedButton(onClick = { vm.rpmStop() }, enabled = t.running, modifier = Modifier.weight(1f)) { Text("Stop") }
                OutlinedButton(onClick = { vm.rpmReset() }, modifier = Modifier.weight(1f)) { Text("Reset") }
            }
        }

        TargetPanel(vm, t)
        SettingsPanel(vm, t)
        SweepPanel(vm, t)
        HistoryPanel(t)
        EcuRpmPanel(vm)
    }
}

// ------------------------------------------------------------------------------------ panel kontrol

@Composable
private fun TargetPanel(vm: AppViewModel, t: RpmTester) {
    var text by remember { mutableStateOf("") }
    Panel("Target RPM (simulasi)") {
        Slider(
            value = t.targetRpm.toFloat(),
            onValueChange = { v -> vm.rpmAct { setTarget((v / 50f).roundToInt() * 50.0) } },
            valueRange = 0f..t.scaleMax.toFloat(),
            enabled = !t.sweeping
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Ketik target (0–${fmtNum(t.scaleMax, 0)})") },
                singleLine = true,
                enabled = !t.sweeping,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    val v = parseD(text)
                    if (v == null) vm.say("Angka tidak valid.") else vm.rpmAct { setTarget(v) }
                },
                enabled = !t.sweeping
            ) { Text("Set") }
        }
        if (t.sweeping) Dim("Uji sapuan berjalan; target diatur otomatis. Tekan Stop untuk mengatur manual.")
        else Dim("Tekan Start agar jarum bergerak menuju target.")
    }
}

@Composable
private fun SettingsPanel(vm: AppViewModel, t: RpmTester) {
    var rise by remember { mutableStateOf(fmtNum(t.riseRate, 0)) }
    var fall by remember { mutableStateOf(fmtNum(t.fallRate, 0)) }
    var limit by remember { mutableStateOf(fmtNum(t.limiterRpm, 0)) }

    Panel("Laju perubahan dan limiter") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = rise, onValueChange = { rise = it }, label = { Text("Naik (rpm/dtk)") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = fall, onValueChange = { fall = it }, label = { Text("Turun (rpm/dtk)") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedButton(
            onClick = {
                val a = parseD(rise)
                val b = parseD(fall)
                if (a == null || b == null) vm.say("Laju tidak valid.") else vm.rpmAct { setRates(a, b) }
            },
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
        ) { Text("Terapkan laju") }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = limit, onValueChange = { limit = it }, label = { Text("Limiter (rpm)") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = t.limiterEnabled,
                onCheckedChange = { on ->
                    val v = parseD(limit) ?: t.limiterRpm
                    vm.rpmAct { setLimiter(v, on) }
                }
            )
        }
        OutlinedButton(
            onClick = {
                val v = parseD(limit)
                if (v == null) vm.say("Limiter tidak valid.") else vm.rpmAct { setLimiter(v, t.limiterEnabled) }
            },
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
        ) { Text("Terapkan limiter") }
        Dim("Limiter di sini hanya penahan jarum simulasi. Bukan pembatas RPM ECU dan tidak mengubah ECU mana pun.")
    }
}

@Composable
private fun SweepPanel(vm: AppViewModel, t: RpmTester) {
    var low by remember { mutableStateOf("1500") }
    var high by remember { mutableStateOf("8000") }
    Panel("Uji respons tampilan (sapuan)") {
        Dim("Target bergantian antara batas bawah dan atas untuk menguji kelancaran jarum dan angka.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = low, onValueChange = { low = it }, label = { Text("Bawah (rpm)") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = high, onValueChange = { high = it }, label = { Text("Atas (rpm)") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val a = parseD(low)
                    val b = parseD(high)
                    if (a == null || b == null) vm.say("Batas sapuan tidak valid.") else vm.rpmAct { startSweep(a, b) }
                },
                enabled = !t.sweeping,
                modifier = Modifier.weight(1f)
            ) { Text("Mulai sapuan") }
            OutlinedButton(onClick = { vm.rpmStop() }, enabled = t.sweeping, modifier = Modifier.weight(1f)) { Text("Hentikan") }
        }
    }
}

@Composable
private fun HistoryPanel(t: RpmTester) {
    val h = t.history
    Panel("Riwayat RPM simulasi") {
        if (h.size < 2) {
            Dim("Belum ada riwayat. Tekan Start.")
        } else {
            val seconds = (h.last().timeMs - h.first().timeMs) / 1000.0
            LineChart(
                series = listOf(ChartSeries("RPM simulasi", h.map { it.rpm }, Ecu.Amber)),
                height = 140.dp,
                xStartLabel = "−${fmtNum(seconds, 0)} dtk",
                xEndLabel = "sekarang",
                fixedMin = 0.0,
                fixedMax = t.scaleMax
            )
            Dim("${h.size} titik terakhir. Garis ini SIMULASI, bukan rekaman dari ECU.")
        }
    }
}

@Composable
private fun EcuRpmPanel(vm: AppViewModel) {
    val status = ActualRpm.status(vm.selectedProfile)
    Panel("RPM ECU (aktual)") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tag("RPM ECU", Ecu.Cyan)
            when (status) {
                is ActualRpmStatus.Unavailable -> Tag("TIDAK TERSEDIA", Ecu.TextDim)
                is ActualRpmStatus.Available -> Tag("TERHUBUNG", Ecu.Green)
            }
        }
        when (status) {
            is ActualRpmStatus.Unavailable -> {
                Text(
                    "— rpm",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    color = Ecu.TextDim
                )
                Dim(status.reason)
            }
            is ActualRpmStatus.Available -> {
                Text(
                    fmtNum(status.rpm, 0) + " rpm",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    color = Ecu.Green
                )
            }
        }
        Dim("RPM ECU hanya akan tampil bila komunikasi dan protokol ECU sudah benar-benar terverifikasi. Angka simulasi tidak pernah dipakai di sini.")
    }
}

// ------------------------------------------------------------------------------------ tachometer

/**
 * Tachometer melingkar 240°: busur skala, zona limiter (merah), busur nilai (amber), tanda tiap 500 rpm, label
 * tiap 1000 rpm (dalam ribuan), jarum, dan hub. Murni gambar dari nilai yang diberikan.
 */
@Composable
fun Tachometer(
    rpm: Double,
    scaleMax: Double,
    limiterRpm: Double,
    limiterOn: Boolean,
    limiterActive: Boolean,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = Ecu.TextDim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)

    Canvas(modifier.aspectRatio(1f)) {
        val startAngle = 150f
        val sweep = 240f
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension / 2f * 0.9f
        val band = 10.dp.toPx()
        val arcTopLeft = Offset(center.x - radius, center.y - radius)
        val arcSize = Size(radius * 2f, radius * 2f)

        fun fraction(v: Double): Float = (v / scaleMax).coerceIn(0.0, 1.0).toFloat()
        fun point(angleDeg: Float, r: Float): Offset {
            val a = angleDeg * (PI.toFloat() / 180f)
            return Offset(center.x + r * cos(a), center.y + r * sin(a))
        }

        // Latar skala
        drawArc(Ecu.Outline, startAngle, sweep, false, arcTopLeft, arcSize, style = Stroke(band, cap = StrokeCap.Butt))
        // Zona limiter
        if (limiterOn && limiterRpm < scaleMax) {
            val from = fraction(limiterRpm)
            drawArc(
                Ecu.Red.copy(alpha = 0.85f), startAngle + sweep * from, sweep * (1f - from), false,
                arcTopLeft, arcSize, style = Stroke(band, cap = StrokeCap.Butt)
            )
        }
        // Busur nilai
        val valueSweep = sweep * fraction(rpm)
        if (valueSweep > 0.5f) {
            drawArc(
                if (limiterActive) Ecu.Red else Ecu.Amber, startAngle, valueSweep, false,
                arcTopLeft, arcSize, style = Stroke(band * 0.45f, cap = StrokeCap.Round)
            )
        }

        // Tanda dan label
        val step = 500.0
        var v = 0.0
        while (v <= scaleMax + 1e-6) {
            val angle = startAngle + sweep * fraction(v)
            val major = (v % 1000.0) < 1e-6
            val outer = radius - band
            val inner = outer - (if (major) 14.dp.toPx() else 7.dp.toPx())
            drawLine(
                if (major) Ecu.Text else Ecu.TextDim, point(angle, inner), point(angle, outer),
                strokeWidth = if (major) 2.dp.toPx() else 1.dp.toPx()
            )
            if (major) {
                val label = (v / 1000.0).roundToInt().toString()
                val layout = measurer.measure(label, labelStyle)
                val p = point(angle, inner - 14.dp.toPx())
                drawText(layout, topLeft = Offset(p.x - layout.size.width / 2f, p.y - layout.size.height / 2f))
            }
            v += step
        }

        // Jarum
        val needleAngle = startAngle + sweep * fraction(rpm)
        drawLine(
            if (limiterActive) Ecu.Red else Ecu.Amber,
            point(needleAngle, -radius * 0.08f), point(needleAngle, radius - band - 20.dp.toPx()),
            strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round
        )
        drawCircle(Ecu.SurfaceHi, radius = 9.dp.toPx(), center = center)
        drawCircle(Ecu.Outline, radius = 9.dp.toPx(), center = center, style = Stroke(2.dp.toPx()))
        drawCircle(Color.White.copy(alpha = 0.85f), radius = 3.dp.toPx(), center = center)
    }
}
