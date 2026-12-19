@file:OptIn(ExperimentalMaterial3Api::class)

package com.ecustudio.mobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ecustudio.core.profile.FeatureBoard
import com.ecustudio.core.profile.FeatureState
import com.ecustudio.mobile.AppViewModel
import com.ecustudio.mobile.Route

/** Papan jujur: tiap fitur ditandai IMPLEMENTED, SIMULASI, HARDWARE PENDING, atau UNSUPPORTED. */
@Composable
fun FeaturesScreen(vm: AppViewModel) {
    val profile = vm.selectedProfile
    val rows = remember(profile) { FeatureBoard.rows(profile) }

    ScreenColumn {
        Panel("Profil yang dipakai untuk menghitung") {
            Text(
                profile?.displayName ?: "Belum ada profil dipilih",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (profile != null) Tag(profile.status.label, statusColor(profile.status))
            Button(onClick = { vm.route = Route.ECU }) { Text("Pilih profil lain") }
        }

        Dim(
            FeatureState.values().joinToString(" · ") { s -> "${s.label}: ${rows.count { it.state == s }}" }
        )
        Dim(
            "IMPLEMENTED = jalan sekarang tanpa hardware. SIMULASI = jalan hanya dengan data buatan. " +
                "HARDWARE PENDING = butuh hardware/protokol/verifikasi yang belum ada. UNSUPPORTED = tidak didukung."
        )

        for (row in rows) {
            Panel {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        row.name,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Tag(row.state.label, featureColor(row.state))
                }
                Dim(row.detail)
            }
        }
    }
}
