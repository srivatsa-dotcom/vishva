package com.vishva.scanner

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                VishvaApp()
            }
        }
    }
}

private sealed interface Screen {
    data object Gallery : Screen
    data object Scan : Screen
    data class View(val file: File) : Screen
}

@Composable
private fun VishvaApp() {
    val context = LocalContext.current
    val dir = remember { File(context.filesDir, "scans").apply { mkdirs() } }
    var screen by remember { mutableStateOf<Screen>(Screen.Gallery) }
    BackHandler(screen != Screen.Gallery) { screen = Screen.Gallery }
    when (val s = screen) {
        Screen.Gallery -> GalleryScreen(dir, onScan = { screen = Screen.Scan }, onOpen = { screen = Screen.View(it) })
        Screen.Scan -> ScanScreen(dir, onDone = { f -> screen = if (f != null) Screen.View(f) else Screen.Gallery })
        is Screen.View -> ViewerScreen(s.file, onBack = { screen = Screen.Gallery })
    }
}

private fun listScans(dir: File) =
    dir.listFiles { f -> f.extension == "ply" }.orEmpty().sortedByDescending { it.lastModified() }

private fun shareScan(context: Context, f: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", f)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/octet-stream")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Export ${f.name}"))
}

@Composable
private fun GalleryScreen(dir: File, onScan: () -> Unit, onOpen: (File) -> Unit) {
    val context = LocalContext.current
    var scans by remember { mutableStateOf(listScans(dir)) }
    var toDelete by remember { mutableStateOf<File?>(null) }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onScan()
        else Toast.makeText(context, "Vishva needs the camera to scan. Allow it in Settings > Apps > Vishva.", Toast.LENGTH_LONG).show()
    }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) onScan()
                else askCamera.launch(Manifest.permission.CAMERA)
            }) { Text("New scan") }
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Text("Vishva", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(16.dp))
            if (scans.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "No scans yet.\nTap New scan, then walk slowly around an object.",
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                    items(scans, key = { it.name }) { f ->
                        ListItem(
                            headlineContent = { Text(DateUtils.formatDateTime(context, f.lastModified(), DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)) },
                            supportingContent = { Text(Formatter.formatShortFileSize(context, f.length())) },
                            trailingContent = {
                                Row {
                                    TextButton(onClick = { shareScan(context, f) }) { Text("Export") }
                                    TextButton(onClick = { toDelete = f }) { Text("Delete") }
                                }
                            },
                            modifier = Modifier.clickable(onClickLabel = "Open scan") { onOpen(f) },
                        )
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
                TextButton(onClick = { f.delete(); scans = listScans(dir); toDelete = null }) { Text("Delete scan") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Keep") } },
        )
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
private fun ScanScreen(dir: File, onDone: (File?) -> Unit) {
    val activity = LocalActivity.current!!
    var points by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf<String?>("Starting camera…") }
    var saving by remember { mutableStateOf(false) }
    val renderer = remember {
        ScanRenderer(activity) { n, h -> activity.runOnUiThread { points = n; hint = h } }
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
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${"%,d".format(points)} points", style = MaterialTheme.typography.titleMedium)
                Text(hint ?: "Walk slowly around the object, keeping it in view")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { onDone(null) }, enabled = !saving) { Text("Discard") }
                    Button(
                        onClick = {
                            saving = true
                            glView.queueEvent {
                                val f = runCatching { renderer.save(dir) }
                                glView.post {
                                    f.exceptionOrNull()?.let { Toast.makeText(activity, "Couldn't save scan: ${it.message}", Toast.LENGTH_LONG).show() }
                                    onDone(f.getOrNull())
                                }
                            }
                        },
                        enabled = points > 0 && !saving,
                    ) { Text(if (saving) "Saving…" else "Finish scan") }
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
    OnLifecycle(onResume = viewer::onResume, onPause = viewer::onPause)
    Box(Modifier.fillMaxSize()) {
        AndroidView({ viewer }, Modifier.fillMaxSize())
        Row(
            Modifier.statusBarsPadding().padding(8.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FilledTonalButton(onClick = onBack) { Text("Back") }
            FilledTonalButton(onClick = { shareScan(context, file) }) { Text("Export PLY") }
        }
    }
}
