package dev.buildengine.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

object TermuxBridge {
    private const val PACKAGE = "com.termux"
    private const val SERVICE = "com.termux.app.RunCommandService"
    private const val ACTION = "com.termux.RUN_COMMAND"
    private const val BASH = "/data/data/com.termux/files/usr/bin/bash"

    fun installed(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PACKAGE, PackageManager.GET_ACTIVITIES)
        true
    } catch (_: Exception) {
        false
    }

    fun setup(context: Context, workspacePath: String) {
        val script = """
            set -o pipefail
            mkdir -p "${'$'}HOME/tmp" "${'$'}HOME/.gradle"
            pkg update -y
            pkg install -y openjdk-17 gradle android-sdk aapt2 apksigner zipalign unzip git
            printf '%s\\n' 'org.gradle.jvmargs=-Xmx1536m -XX:MaxMetaspaceSize=512m -Dfile.encoding=UTF-8' 'org.gradle.daemon=false' "android.aapt2FromMavenOverride=${'$'}PREFIX/bin/aapt2" >> "${'$'}HOME/.gradle/gradle.properties"
            printf 'JAVA_HOME=%s\\nANDROID_HOME=%s\\n' "${'$'}PREFIX/lib/jvm/java-17-openjdk" "${'$'}PREFIX/opt/android-sdk" > "$workspacePath/.build-engine-runtime.txt"
            java -version
            gradle --version
        """.trimIndent()
        run(context, script, workspacePath)
    }

    fun build(context: Context, projectPath: String, variant: String = "assembleDebug") {
        require(variant in setOf("assembleDebug", "assembleRelease", "bundleDebug", "bundleRelease"))
        val path = shellQuote(projectPath)
        val script = """
            cd $path || exit 20
            rm -f .build-engine.exit
            echo "Build Engine started: $variant" > .build-engine.log
            if [ -f ./gradlew ]; then
              chmod +x ./gradlew 2>/dev/null || true
              bash ./gradlew --no-daemon --stacktrace $variant >> .build-engine.log 2>&1
              code=${'$'}?
            elif command -v gradle >/dev/null 2>&1; then
              gradle --no-daemon --stacktrace $variant >> .build-engine.log 2>&1
              code=${'$'}?
            else
              echo "Gradle is not installed. Open Runtime and install the local toolchain." >> .build-engine.log
              code=127
            fi
            echo ${'$'}code > .build-engine.exit
            exit ${'$'}code
        """.trimIndent()
        run(context, script, projectPath)
    }

    private fun run(context: Context, command: String, workdir: String) {
        check(installed(context)) { "Termux is not installed" }
        val intent = Intent(ACTION).apply {
            component = ComponentName(PACKAGE, SERVICE)
            putExtra("com.termux.RUN_COMMAND_PATH", BASH)
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", command))
            putExtra("com.termux.RUN_COMMAND_WORKDIR", workdir)
            putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
        }
        context.startService(intent)
    }

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
