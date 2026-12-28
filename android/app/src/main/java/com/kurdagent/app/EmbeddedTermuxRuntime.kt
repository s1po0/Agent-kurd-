package com.kurdagent.app

import android.content.Context
import android.os.Build
import android.system.Os
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

/** Installs and launches the headless Termux bootstrap inside this app's private sandbox. */
internal class EmbeddedTermuxRuntime(private val context: Context) {
    private val appFiles = File("/data/data/${context.packageName}/files")
    private val prefix = File(appFiles, "usr")
    private val stagingPrefix = File(appFiles, "usr-staging")
    private val home = File(appFiles, "home")

    fun startScript(mode: String, apiKey: String, script: String): Process {
        ensureBootstrap()
        val logDirectory = File(home, ".hermes/logs").apply { mkdirs() }
        val processBuilder = ProcessBuilder("${prefix.absolutePath}/bin/bash", "-s", "--", mode)
            .directory(home)
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(File(logDirectory, "kurd-agent-runtime.log")))
        val environment = processBuilder.environment()
        environment["PREFIX"] = prefix.absolutePath
        environment["HOME"] = home.absolutePath
        environment["TMPDIR"] = File(prefix, "tmp").absolutePath
        environment["PATH"] = "${File(prefix, "bin").absolutePath}:/system/bin:/system/xbin"
        environment["SHELL"] = File(prefix, "bin/bash").absolutePath
        environment["TERM"] = "xterm-256color"
        environment["LANG"] = "en_US.UTF-8"
        environment["API_KEY"] = apiKey
        environment.remove("LD_LIBRARY_PATH")
        File(prefix, "lib/libtermux-exec.so").takeIf { it.isFile }?.let {
            environment["LD_PRELOAD"] = it.absolutePath
        }
        val process = processBuilder.start()
        process.outputStream.bufferedWriter(StandardCharsets.UTF_8).use { writer -> writer.write(script) }
        return process
    }

    private fun ensureBootstrap() {
        synchronized(installLock) {
            if (File(prefix, "bin/bash").canExecute()) return
            if (Build.SUPPORTED_ABIS.firstOrNull() != "arm64-v8a") {
                throw IllegalStateException("The embedded Hermes runtime currently supports ARM64 phones only.")
            }
            if (context.packageName != "com.termux") {
                throw IllegalStateException("Embedded Termux bootstrap requires the Kurd Agent runtime APK package.")
            }
            stagingPrefix.deleteRecursively()
            if (prefix.exists() && !prefix.deleteRecursively()) {
                throw IllegalStateException("Could not clear the incomplete embedded runtime directory.")
            }
            if (!stagingPrefix.mkdirs()) throw IllegalStateException("Could not create the runtime installation directory.")

            val symlinks = mutableListOf<Pair<String, File>>()
            try {
                context.assets.open("embedded-termux/bootstrap-aarch64.zip").use { input ->
                    ZipInputStream(input).use { zip ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val entry = zip.nextEntry ?: break
                            if (entry.name == "SYMLINKS.txt") {
                                val reader = BufferedReader(InputStreamReader(zip, StandardCharsets.UTF_8))
                                while (true) {
                                    val line = reader.readLine() ?: break
                                    val parts = line.split('←', limit = 2)
                                    if (parts.size != 2) throw IllegalStateException("Malformed Termux bootstrap symlink entry.")
                                    val link = safeChild(stagingPrefix, parts[1])
                                    link.parentFile?.mkdirs()
                                    symlinks += parts[0] to link
                                }
                            } else {
                                val target = safeChild(stagingPrefix, entry.name)
                                if (entry.isDirectory) {
                                    if (!target.isDirectory && !target.mkdirs()) throw IllegalStateException("Could not create a runtime directory.")
                                } else {
                                    target.parentFile?.mkdirs()
                                    FileOutputStream(target).use { output ->
                                        while (true) {
                                            val count = zip.read(buffer)
                                            if (count < 0) break
                                            output.write(buffer, 0, count)
                                        }
                                    }
                                    if (isExecutableBootstrapFile(entry.name)) Os.chmod(target.absolutePath, 448)
                                }
                            }
                            zip.closeEntry()
                        }
                    }
                }
                if (symlinks.isEmpty()) throw IllegalStateException("Termux bootstrap archive is missing its symlink table.")
                symlinks.forEach { (target, link) -> Os.symlink(target, link.absolutePath) }
                if (!stagingPrefix.renameTo(prefix)) throw IllegalStateException("Could not activate the embedded Termux runtime.")
                home.mkdirs()
                File(prefix, "tmp").mkdirs()
            } catch (error: Exception) {
                stagingPrefix.deleteRecursively()
                throw IllegalStateException("Embedded Termux setup failed: ${error.message ?: error.javaClass.simpleName}", error)
            }
        }
    }

    private fun safeChild(root: File, child: String): File {
        val rootPath = root.canonicalFile.toPath()
        val result = File(root, child).canonicalFile
        if (!result.toPath().startsWith(rootPath)) throw IllegalStateException("Invalid path in Termux bootstrap archive.")
        return result
    }

    private fun isExecutableBootstrapFile(path: String): Boolean =
        path.startsWith("bin/") || path.startsWith("libexec/") ||
            path == "lib/apt/apt-helper" || path.startsWith("lib/apt/methods/")

    companion object {
        private val installLock = Any()
    }
}
