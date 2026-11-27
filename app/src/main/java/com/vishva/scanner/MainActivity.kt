package com.vishva.scanner

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color.TRANSPARENT
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(TRANSPARENT), SystemBarStyle.dark(TRANSPARENT))
        setContent { VishvaTheme { VishvaApp() } }
    }
}

private sealed interface Screen {
    data object Welcome : Screen
    data object Gallery : Screen
    data object Scan : Screen
    data object Settings : Screen
    data class View(val file: File) : Screen
}

@Composable
internal fun VishvaApp() {
    val context = LocalContext.current
    val dir = remember { File(context.filesDir, "scans").apply { mkdirs() } }
    val prefs = remember { Prefs(context) }
    var screen by remember { mutableStateOf(if (prefs.welcomed) Screen.Gallery else Screen.Welcome) }
    BackHandler(screen != Screen.Gallery && screen != Screen.Welcome) { screen = Screen.Gallery }
    Box(Modifier.fillMaxSize().background(Night)) {
        when (val s = screen) {
            Screen.Welcome -> WelcomeScreen(onContinue = { prefs.welcomed = true; screen = Screen.Gallery })
            Screen.Gallery -> GalleryScreen(
                dir,
                onScan = { screen = Screen.Scan },
                onOpen = { screen = Screen.View(it) },
                onSettings = { screen = Screen.Settings },
            )
            Screen.Scan -> ScanScreen(dir, prefs, onDone = { f -> screen = if (f != null) Screen.View(f) else Screen.Gallery })
            Screen.Settings -> SettingsScreen(dir, onBack = { screen = Screen.Gallery })
            is Screen.View -> ViewerScreen(s.file, onBack = { screen = Screen.Gallery })
        }
    }
}

internal fun listScans(dir: File) =
    dir.listFiles { f -> f.extension == "ply" }.orEmpty().sortedByDescending { it.lastModified() }

private fun pointCount(f: File) = runCatching { f.inputStream().use(PointCloud::readHeader) }.getOrNull()

private fun shareScan(context: Context, f: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", f)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/octet-stream")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Export ${f.name}"))
}

@Composable
internal fun WelcomeScreen(onContinue: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        StarField(Modifier.fillMaxSize())
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Spacer(Modifier.weight(1f))
            Constellation(Modifier.fillMaxWidth().height(140.dp))
            Text("Vishva", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                "Sage Vishvamitra once built a second heaven for King Trishanku, with its own stars, planets and constellations.",
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                "Vishva lets you do the same for the world around you. Walk around an object or a room and it becomes a 3D world of points you can turn, explore and export.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Everything stays on this phone. No account, no internet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Button(onClick = onContinue, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Get started") }
        }
    }
}

@Composable
internal fun GalleryScreen(dir: File, onScan: () -> Unit, onOpen: (File) -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    var scans by remember { mutableStateOf(listScans(dir)) }
    var toDelete by remember { mutableStateOf<File?>(null) }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onScan()
        else Toast.makeText(context, "Vishva needs the camera to scan. Allow it in Settings > Apps > Vishva.", Toast.LENGTH_LONG).show()
    }

    Scaffold(
        containerColor = Night,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) onScan()
                    else askCamera.launch(Manifest.permission.CAMERA)
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Text("New scan") }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize()) {
            StarField(Modifier.fillMaxSize(), count = 70)
            Column(Modifier.padding(pad).fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Vishva", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                    TextButton(onClick = onSettings) { Text("Settings") }
                }
                if (scans.isEmpty()) {
                    Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Constellation(Modifier.size(200.dp, 110.dp))
                        Spacer(Modifier.height(24.dp))
                        Text("No worlds yet", style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Tap New scan, then walk slowly around an object or a room.",
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Text(
                        "${scans.size} ${if (scans.size == 1) "world" else "worlds"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(scans, key = { it.name }) { f -> ScanCard(f, onOpen = { onOpen(f) }, onExport = { shareScan(context, f) }, onDelete = { toDelete = f }) }
                    }
                }
            }
        }
    }

    toDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete this scan?") },
            text = { Text("It will be removed from this phone. Exported copies are not affected.") },
            confirmButton = {
                TextButton(onClick = { f.delete(); scans = listScans(dir); toDelete = null }) {
                    Text("Delete scan", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Keep") } },
        )
    }
}

@Composable
private fun ScanCard(f: File, onOpen: () -> Unit, onExport: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    val points = remember(f) { pointCount(f) }
    Surface(
        onClick = onOpen,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = Starlight,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, Line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 4.dp)) {
            Text(
                DateUtils.formatDateTime(context, f.lastModified(), DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                listOfNotNull(points?.let { "%,d points".format(it) }, Formatter.formatShortFileSize(context, f.length())).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onExport) { Text("Export") }
                TextButton(onClick = onDelete, colors = ButtonDefaults.textButtonColors(contentColor = Dusk)) { Text("Delete") }
            }
        }
    }
}

/** Calls GLSurfaceView/ARCore pause and resume in step with the activity, as both require. */
@Composable
private fun OnLifecycle(onResume: () -> Unit, onPause: () -> Unit, onDispose: () -> Unit = {}) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) onResume()
            if (e == Lifecycle.Event.ON_PAUSE) onPause()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            onPause()
            onDispose()
        }
    }
}

@Composable
private fun ScanScreen(dir: File, prefs: Prefs, onDone: (File?) -> Unit) {
    val activity = LocalActivity.current!!
    var points by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf<String?>("Starting camera…") }
    var saving by remember { mutableStateOf(false) }
    val renderer = remember {
        ScanRenderer(activity, prefs.rangeMm, prefs.detailMm) { n, h -> activity.runOnUiThread { points = n; hint = h } }
    }
    val glView = remember {
        GLSurfaceView(activity).apply {
            preserveEGLContextOnPause = true
            setEGLContextClientVersion(2)
            setRenderer(renderer)
            contentDescription = "Camera view. Captured points appear on top as you scan."
        }
    }
    OnLifecycle(
        onResume = { hint = renderer.resume(); glView.onResume() },
        onPause = { glView.onPause(); renderer.session?.pause() },
        onDispose = { renderer.session?.close() },
    )

    Box(Modifier.fillMaxSize()) {
        AndroidView({ glView }, Modifier.fillMaxSize())
        ScanPanel(
            points = points,
            hint = hint,
            saving = saving,
            onDiscard = { onDone(null) },
            onFinish = {
                saving = true
                glView.queueEvent {
                    val f = runCatching { renderer.save(dir) }
                    glView.post {
                        f.exceptionOrNull()?.let { Toast.makeText(activity, "Couldn't save scan: ${it.message}", Toast.LENGTH_LONG).show() }
                        onDone(f.getOrNull())
                    }
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
internal fun ScanPanel(points: Int, hint: String?, saving: Boolean, onDiscard: () -> Unit, onFinish: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = NightRaised.copy(alpha = 0.92f),
        contentColor = Starlight,
        shape = MaterialTheme.shapes.extraLarge,
        border = BorderStroke(1.dp, Line),
        modifier = modifier.navigationBarsPadding().padding(16.dp).fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("%,d".format(points), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                Text(" points", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
            }
            Text(hint ?: "Walk slowly around the object, keeping it in view", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onDiscard, enabled = !saving, modifier = Modifier.weight(1f)) { Text("Discard") }
                Button(onClick = onFinish, enabled = points > 0 && !saving, modifier = Modifier.weight(1f)) {
                    Text(if (saving) "Saving…" else "Finish scan")
                }
            }
        }
    }
}

@Composable
private fun ViewerScreen(file: File, onBack: () -> Unit) {
    val context = LocalContext.current
    val viewer = remember(file) {
        CloudViewer(context, file) { msg -> Toast.makeText(context, msg, Toast.LENGTH_LONG).show(); onBack() }
    }
    val points = remember(file) { pointCount(file) }
    OnLifecycle(onResume = viewer::onResume, onPause = viewer::onPause)
    Box(Modifier.fillMaxSize()) {
        AndroidView({ viewer }, Modifier.fillMaxSize())
        Row(
            Modifier.statusBarsPadding().padding(12.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FilledTonalButton(onClick = onBack) { Text("Back") }
            Button(onClick = { shareScan(context, file) }) { Text("Export PLY") }
        }
        Text(
            listOfNotNull(points?.let { "%,d points".format(it) }, "Drag to rotate · Pinch to zoom").joinToString("  ·  "),
            style = MaterialTheme.typography.bodySmall,
            color = Dusk,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp),
        )
    }
}
