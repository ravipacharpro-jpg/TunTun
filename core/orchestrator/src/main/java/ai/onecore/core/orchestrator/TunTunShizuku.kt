package ai.onecore.core.orchestrator

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * Shizuku gives shell-level commands without wireless ADB, for devices where Wi-Fi is
 * unavailable. TunTun only uses it after the user grants permission in Shizuku itself.
 */
object TunTunShizuku {
    const val PERMISSION_REQUEST_CODE = 4102

    fun isInstalled(): Boolean = runCatching {
        // Shizuku's provider registers the binder when the manager app is installed/running.
        Shizuku.pingBinder()
    }.getOrDefault(false)

    fun isReady(): Boolean = runCatching {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun requestPermission() {
        runCatching {
            if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(PERMISSION_REQUEST_CODE)
            }
        }
    }

    /** Runs a shell command as the Shizuku identity. Blocking — call from IO dispatcher. */
    fun run(command: String, timeoutMs: Long = 20_000L): String {
        if (!isReady()) return "Shizuku is not ready. Grant permission in the Shizuku app first."
        return runCatching {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java,
            ).apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            try {
                process.outputStream.close()
                val exit = try {
                    process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
                    if (process.isAlive) {
                        process.destroy()
                        return "Command timed out after ${timeoutMs / 1000}s"
                    }
                    process.exitValue()
                } finally {
                    process.destroy()
                }
                val out = ByteArrayOutputStream()
                val err = ByteArrayOutputStream()
                process.inputStream.copyTo(out)
                process.errorStream.copyTo(err)
                val text = out.toString().ifBlank { err.toString() }.trim()
                if (exit == 0) text.ifBlank { "Done" } else "Exit $exit: $text"
            } finally {
                runCatching { process.destroy() }
            }
        }.getOrElse { "Shizuku command failed: ${it.message}" }
    }
}
