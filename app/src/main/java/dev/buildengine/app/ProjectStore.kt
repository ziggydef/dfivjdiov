package dev.buildengine.app

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import java.util.zip.ZipInputStream

data class ProjectInfo(val name: String, val summary: String)
data class FileEntry(val uri: Uri, val relativePath: String, val name: String)

class ProjectStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("build_engine", Context.MODE_PRIVATE)
    private val allowedText = setOf("kt", "java", "xml", "gradle", "kts", "properties", "txt", "md", "pro", "json", "toml", "yml", "yaml", "sh", "html", "css", "js")

    fun setWorkspace(uri: Uri) {
        prefs.edit().putString("workspace_uri", uri.toString()).apply()
    }

    fun workspaceUri(): Uri? = prefs.getString("workspace_uri", null)?.let(Uri::parse)

    fun workspace(): DocumentFile? = workspaceUri()?.let { DocumentFile.fromTreeUri(context, it) }

    fun workspacePath(): String? {
        val uri = workspaceUri() ?: return null
        return runCatching {
            val id = DocumentsContract.getTreeDocumentId(uri)
            if (!id.startsWith("primary:")) return null
            "/storage/emulated/0/" + id.removePrefix("primary:").trimStart('/')
        }.getOrNull()
    }

    fun importZip(uri: Uri): ProjectInfo {
        val workspace = workspace() ?: error("Choose a workspace folder first")
        val name = displayName(uri).substringBeforeLast('.', displayName(uri))
            .replace(Regex("[^A-Za-z0-9._ -]"), "_").take(48).ifBlank { "AndroidProject" }
        val projectName = if (workspace.findFile(name) == null) name else "$name-${System.currentTimeMillis()}"
        val root = workspace.createDirectory(projectName) ?: error("Cannot create project folder")
        var expanded = 0L
        var entries = 0
        context.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(raw).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    entries++
                    require(entries <= 20000) { "Archive has too many entries" }
                    val normalized = entry.name.replace('\\\\', '/')
                    require(!normalized.startsWith("/") && !normalized.split('/').any { it == ".." || it.isBlank() }) {
                        "Unsafe ZIP path: ${entry.name}"
                    }
                    val parts = normalized.split('/').filter { it.isNotEmpty() }
                    if (parts.isNotEmpty()) {
                        var parent = root
                        for (part in parts.dropLast(1)) {
                            parent = parent.findFile(part) ?: parent.createDirectory(part)
                                ?: error("Cannot create directory")
                        }
                        if (entry.isDirectory) {
                            if (parent.findFile(parts.last()) == null) parent.createDirectory(parts.last())
                        } else {
                            val file = parent.createFile("application/octet-stream", parts.last())
                                ?: error("Cannot create file")
                            context.contentResolver.openOutputStream(file.uri, "w")!!.use { out ->
                                val buffer = ByteArray(32768)
                                while (true) {
                                    val n = zip.read(buffer)
                                    if (n < 0) break
                                    expanded += n
                                    require(expanded <= 500L * 1024L * 1024L) { "Expanded ZIP exceeds 500 MB" }
                                    out.write(buffer, 0, n)
                                }
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
        } ?: error("Cannot read selected ZIP")
        prefs.edit().putString("last_project", projectName).apply()
        return ProjectInfo(projectName, analyze(root))
    }

    fun lastProject(): String? = prefs.getString("last_project", null)

    fun listFiles(projectName: String): List<FileEntry> {
        val root = workspace()?.findFile(projectName) ?: return emptyList()
        val out = mutableListOf<FileEntry>()
        fun walk(dir: DocumentFile, prefix: String) {
            dir.listFiles().sortedBy { it.name?.lowercase() ?: "" }.forEach { child ->
                val name = child.name ?: return@forEach
                val rel = if (prefix.isEmpty()) name else "$prefix/$name"
                if (child.isDirectory) {
                    if (out.size < 3000) walk(child, rel)
                } else if (name.substringAfterLast('.', "").lowercase() in allowedText && (child.length() <= 2L * 1024L * 1024L)) {
                    if (out.size < 3000) out += FileEntry(child.uri, rel, name)
                }
            }
        }
        walk(root, "")
        return out
    }

    fun read(uri: Uri): String = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        ?: error("Cannot read file")

    fun save(uri: Uri, value: String) {
        require(value.length <= 2_000_000) { "File is too large for the built-in editor" }
        context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { it.write(value) }
            ?: error("Cannot save file")
    }

    fun buildLog(projectName: String): String {
        val file = find(projectName, ".build-engine.log") ?: return "No build log yet."
        return runCatching { read(file.uri).takeLast(24000) }.getOrDefault("Unable to read build log.")
    }

    fun artifact(projectName: String): Uri? {
        val candidates = listOf(
            "app/build/outputs/apk/debug/app-debug.apk",
            "build/outputs/apk/debug/app-debug.apk"
        )
        return candidates.firstNotNullOfOrNull { find(projectName, it)?.uri }
    }

    private fun find(projectName: String, relative: String): DocumentFile? {
        var current = workspace()?.findFile(projectName) ?: return null
        for (part in relative.split('/')) current = current.findFile(part) ?: return null
        return current
    }

    private fun displayName(uri: Uri): String {
        val cursor = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        return cursor?.use { if (it.moveToFirst()) it.getString(0) else "AndroidProject.zip" } ?: "AndroidProject.zip"
    }

    private fun analyze(root: DocumentFile): String {
        val settings = root.findFile("settings.gradle") != null || root.findFile("settings.gradle.kts") != null
        val wrapper = root.findFile("gradlew") != null
        val app = root.findFile("app")?.let { it.findFile("build.gradle") != null || it.findFile("build.gradle.kts") != null } == true
        return listOf(
            if (settings) "Gradle settings detected" else "Gradle settings missing",
            if (wrapper) "Gradle wrapper present" else "System Gradle required",
            if (app) "app module detected" else "app module not detected"
        ).joinToString(" · ")
    }
}
