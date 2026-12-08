package dev.buildengine.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BuildEngineApp(ProjectStore(this)) }
    }
}

private val Bg = Color(0xFF090A12)
private val Panel = Color(0xFF171827)
private val Violet = Color(0xFF9B7BFF)
private val Muted = Color(0xFF9A9BB0)

@Composable
private fun BuildEngineApp(store: ProjectStore) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var project by remember { mutableStateOf<ProjectInfo?>(null) }
    var files by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var selected by remember { mutableStateOf<FileEntry?>(null) }
    var editorText by remember { mutableStateOf("") }
    var logText by remember { mutableStateOf("Build output will appear here.") }
    var tab by remember { mutableStateOf("Projects") }
    var status by remember { mutableStateOf("Ready · local workspace") }
    var busy by remember { mutableStateOf(false) }
    var workspacePath by remember { mutableStateOf(store.workspacePath()) }

    val workspacePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                store.setWorkspace(uri)
                workspacePath = store.workspacePath()
                status = if (workspacePath != null) "Workspace connected" else "Choose a folder in internal shared storage"
            }.onFailure { status = it.message ?: "Cannot access workspace" }
        }
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                busy = true
                status = "Importing and checking ZIP…"
                try {
                    val imported = withContext(Dispatchers.IO) { store.importZip(uri) }
                    project = imported
                    files = withContext(Dispatchers.IO) { store.listFiles(imported.name) }
                    selected = null
                    status = "Imported · ${imported.name}"
                } catch (e: Exception) {
                    status = e.message ?: "ZIP import failed"
                } finally {
                    busy = false
                }
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Violet, background = Bg, surface = Panel, onBackground = Color.White, onSurface = Color.White)) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1A1730), Bg, Color(0xFF080910))))) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("BUILD ENGINE", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
                        Text("ON-DEVICE ANDROID IDE", color = Muted, fontSize = 9.sp, letterSpacing = 2.sp)
                    }
                    Surface(color = Color(0xFF20352D), shape = RoundedCornerShape(50)) {
                        Text("LOCAL", Modifier.padding(horizontal = 12.dp, vertical = 7.dp), color = Color(0xFF8EE6B4), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(15.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    StatCard("WORKSPACE", if (workspacePath == null) "Not set" else "Connected", Modifier.weight(1f))
                    StatCard("RUNTIME", if (TermuxBridge.installed(context)) "Termux found" else "Not ready", Modifier.weight(1f))
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Projects", "Editor", "Build", "Runtime").forEach { label ->
                        NavChip(label, tab == label) { tab = label }
                    }
                }
                Spacer(Modifier.height(13.dp))
                when (tab) {
                    "Projects" -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Workspace", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Button(onClick = { zipPicker.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Violet), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                                Icon(Icons.Default.Add, null, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text("Import ZIP")
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        if (project == null) {
                            EmptyState("No project loaded", "Choose a workspace folder in Runtime, then import an Android Gradle project ZIP.")
                        } else {
                            Surface(color = Panel.copy(alpha = .92f), shape = RoundedCornerShape(16.dp)) {
                                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                    Text(project!!.name, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                    Spacer(Modifier.height(4.dp))
                                    Text(project!!.summary, color = Color(0xFFC9C4E8), fontSize = 11.sp)
                                    Text("${files.size} source/config files indexed", color = Muted, fontSize = 10.sp)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text("PROJECT FILES", color = Muted, fontSize = 10.sp, letterSpacing = 1.4.sp)
                            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                items(files, key = { it.relativePath }) { entry ->
                                    FileRow(entry) {
                                        selected = entry
                                        scope.launch {
                                            editorText = withContext(Dispatchers.IO) { store.read(entry.uri) }
                                            tab = "Editor"
                                        }
                                    }
                                }
                            }
                        }
                    }
                    "Editor" -> {
                        Text(selected?.relativePath ?: "Code Editor", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        if (selected == null) {
                            EmptyState("No file selected", "Import a project and select a source or configuration file.")
                        } else {
                            Surface(color = Color(0xFF10111B), shape = RoundedCornerShape(13.dp), modifier = Modifier.weight(1f).fillMaxWidth()) {
                                BasicTextField(
                                    value = editorText,
                                    onValueChange = { editorText = it },
                                    modifier = Modifier.fillMaxSize().padding(12.dp),
                                    textStyle = androidx.compose.ui.text.TextStyle(color = Color(0xFFE5E1FF), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = {
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) { store.save(selected!!.uri, editorText) }
                                        status = "Saved ${selected!!.name}"
                                    } catch (e: Exception) { status = e.message ?: "Save failed" }
                                }
                            }, colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
                                Icon(Icons.Default.Save, null); Spacer(Modifier.width(6.dp)); Text("Save file")
                            }
                        }
                    }
                    "Build" -> {
                        Text("Build Console", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text(project?.name ?: "No project selected", color = Muted, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = project != null && workspacePath != null && TermuxBridge.installed(context) && !busy,
                                onClick = {
                                    val p = project ?: return@Button
                                    val path = workspacePath?.trimEnd('/') + "/" + p.name
                                    try {
                                        TermuxBridge.build(context, path, "assembleDebug")
                                        status = "Debug build sent to Termux"
                                        logText = "Build started. Refresh logs in a moment."
                                    } catch (e: Exception) { status = e.message ?: "Could not start build" }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Violet)
                            ) { Icon(Icons.Default.PlayArrow, null); Text("Build Debug") }
                            OutlinedButton(onClick = {
                                val p = project
                                if (p != null) logText = store.buildLog(p.name)
                            }) { Icon(Icons.Default.Refresh, null); Text("Refresh log") }
                        }
                        Spacer(Modifier.height(9.dp))
                        Surface(color = Color(0xFF10111B), shape = RoundedCornerShape(13.dp), modifier = Modifier.weight(1f).fillMaxWidth()) {
                            androidx.compose.foundation.verticalScroll(rememberScrollState()).let { scroll ->
                                Text(logText, Modifier.fillMaxSize().padding(12.dp).then(scroll), color = Color(0xFFD8D4EA), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            enabled = project != null,
                            onClick = {
                                val uri = project?.let { store.artifact(it.name) }
                                if (uri == null) status = "APK not found yet. Refresh the build log."
                                else {
                                    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    runCatching { context.startActivity(intent) }.onFailure { status = "Cannot open APK: ${it.message}" }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF332A55))
                        ) { Icon(Icons.Default.Android, null); Spacer(Modifier.width(6.dp)); Text("Open generated APK") }
                    }
                    else -> {
                        Text("Local Runtime", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        RuntimeRow("Termux", if (TermuxBridge.installed(context)) "Detected" else "Not installed")
                        RuntimeRow("Workspace", workspacePath ?: "Not configured")
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { workspacePicker.launch(null) }, colors = ButtonDefaults.buttonColors(containerColor = Violet), modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(7.dp)); Text("Choose shared workspace")
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            enabled = workspacePath != null && TermuxBridge.installed(context),
                            onClick = {
                                try {
                                    TermuxBridge.setup(context, workspacePath!!)
                                    status = "Runtime setup command sent to Termux"
                                } catch (e: Exception) { status = e.message ?: "Runtime setup failed" }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF332A55)),
                            modifier = Modifier.fillMaxWidth()
                        ) { Icon(Icons.Default.Download, null); Spacer(Modifier.width(7.dp)); Text("Install local build tools in Termux") }
                        Spacer(Modifier.height(10.dp))
                        Surface(color = Panel, shape = RoundedCornerShape(14.dp)) {
                            Column(Modifier.padding(13.dp)) {
                                Text("One-time setup", fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                Text("1. Install Termux from its official source.\n2. In Termux, set allow-external-apps = true in ~/.termux/termux.properties and restart it.\n3. Run termux-setup-storage and grant storage access.\n4. Select a folder under internal shared storage here.\n5. Install the local toolchain.\n6. Import a trusted Gradle Android project and build it.", color = Muted, fontSize = 11.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Surface(color = Color(0xFF302719), shape = RoundedCornerShape(12.dp)) {
                            Text("The APK includes the IDE and setup bridge. JDK, Gradle and ARM64 Android tools run in the local Termux companion environment; they are not falsely presented as embedded binaries.", Modifier.padding(12.dp), color = Color(0xFFFFD89B), fontSize = 10.sp)
                        }
                    }
                }
                Spacer(Modifier.height(9.dp))
                Surface(color = Color(0xFF242239), shape = RoundedCornerShape(11.dp)) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Info, null, tint = Violet, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(if (busy) "Working…" else status, color = Color(0xFFD5D0ED), fontSize = 10.sp)
                    }
                }
                Text("BUILD ENGINE 0.2.0 · LOCAL FIRST", Modifier.align(Alignment.CenterHorizontally).padding(top = 5.dp), color = Color(0xFF67677B), fontSize = 8.sp, letterSpacing = 1.sp)
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier, color = Panel.copy(alpha = .92f), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(label, color = Muted, fontSize = 8.sp, letterSpacing = 1.2.sp)
            Spacer(Modifier.height(4.dp))
            Text(value, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1)
        }
    }
}

@Composable
private fun NavChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(color = if (selected) Color(0xFF382D5B) else Panel, shape = RoundedCornerShape(50), modifier = Modifier.clickable(onClick = onClick)) {
        Text(label, Modifier.padding(horizontal = 12.dp, vertical = 9.dp), color = if (selected) Color.White else Muted, fontSize = 11.sp)
    }
}

@Composable
private fun EmptyState(title: String, subtitle: String) {
    Surface(color = Panel.copy(alpha = .78f), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.FolderOpen, null, tint = Violet, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(9.dp))
            Text(title, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(5.dp))
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun FileRow(entry: FileEntry, onClick: () -> Unit) {
    Surface(color = Panel.copy(alpha = .8f), shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Code, null, tint = Violet, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(entry.relativePath, color = Color(0xFFE3E0F5), fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
private fun RuntimeRow(label: String, value: String) {
    Surface(color = Panel, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 11.sp)
            Text(value, color = Muted, fontSize = 10.sp, maxLines = 1)
        }
    }
}
