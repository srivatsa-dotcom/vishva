package com.vishva.scanner

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.io.File

/** User settings, kept in plain SharedPreferences. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("vishva", Context.MODE_PRIVATE)
    var welcomed: Boolean
        get() = sp.getBoolean("welcomed", false)
        set(v) = sp.edit().putBoolean("welcomed", v).apply()
    var rangeMm: Int
        get() = sp.getInt("range_mm", 3000)
        set(v) = sp.edit().putInt("range_mm", v).apply()
    var detailMm: Int
        get() = sp.getInt("detail_mm", 5)
        set(v) = sp.edit().putInt("detail_mm", v).apply()
}

private val ranges = listOf(
    Triple(1500, "Objects", "Up to 1.5 m away"),
    Triple(3000, "Rooms", "Up to 3 m away"),
    Triple(5000, "Large spaces", "Up to 5 m away. Far points are less accurate"),
)
private val details = listOf(
    Triple(5, "Fine", "5 mm between points. Uses more memory"),
    Triple(10, "Balanced", "1 cm between points. Lighter files, longer scans"),
)

@Composable
fun SettingsScreen(dir: File, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    var range by remember { mutableIntStateOf(prefs.rangeMm) }
    var detail by remember { mutableIntStateOf(prefs.detailMm) }
    var scans by remember { mutableStateOf(listScans(dir)) }
    var confirmDeleteAll by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("Back") }
            Text("Settings", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 8.dp))
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Section("Scan range") {
                Choices(ranges, range) { range = it; prefs.rangeMm = it }
            }
            Section("Detail") {
                Choices(details, detail) { detail = it; prefs.detailMm = it }
            }
            Section("Storage") {
                Text(
                    "${scans.size} ${if (scans.size == 1) "scan" else "scans"} · ${Formatter.formatShortFileSize(context, scans.sumOf { it.length() })}",
                    style = MaterialTheme.typography.bodyLarge,
                )
                OutlinedButton(
                    onClick = { confirmDeleteAll = true },
                    enabled = scans.isNotEmpty(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete all scans") }
            }
            Section("About") {
                Text(
                    "In the Puranas, Sage Vishvamitra created a second heaven for King Trishanku, with its own stars, " +
                        "planets and constellations. Vishva lets you make your own copy of the world, one point of light at a time.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Privacy: scans are made and stored only on this phone. Vishva has no internet access and no accounts.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Version ${context.packageManager.getPackageInfo(context.packageName, 0).versionName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text("Delete all ${scans.size} scans?") },
            text = { Text("They will be removed from this phone. Exported copies are not affected.") },
            confirmButton = {
                TextButton(onClick = {
                    scans.forEach(File::delete)
                    scans = listScans(dir)
                    confirmDeleteAll = false
                }) { Text("Delete ${scans.size} scans", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text("Keep them") } },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
        content()
    }
}

@Composable
private fun Choices(options: List<Triple<Int, String, String>>, selected: Int, onSelect: (Int) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, contentColor = Starlight, shape = MaterialTheme.shapes.large) {
        Column(Modifier.selectableGroup()) {
            for ((value, label, sub) in options) {
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(selected = value == selected, role = Role.RadioButton) { onSelect(value) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = value == selected, onClick = null)
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
