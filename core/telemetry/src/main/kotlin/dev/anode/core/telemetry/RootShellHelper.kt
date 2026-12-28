package dev.anode.core.telemetry

import java.io.File
import java.util.concurrent.TimeUnit

internal object RootShellHelper {
    private val suPaths = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su")

    @Volatile
    private var rootGrantedCache: Boolean? = null

    fun isRootAvailable(): Boolean {
        rootGrantedCache?.let { return it }
        val hasSuBinary = suPaths.any { File(it).exists() }
        if (!hasSuBinary) {
            rootGrantedCache = false
            return false
        }
        val ok = runCatching {
            val proc = ProcessBuilder("su", "-c", "id")
                .redirectErrorStream(true)
                .start()
            val finished = proc.waitFor(2, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                false
            } else {
                proc.exitValue() == 0
            }
        }.getOrDefault(false)
        rootGrantedCache = ok
        return ok
    }

    fun execLines(command: String): List<String>? {
        if (!isRootAvailable()) return null
        return runCatching {
            val proc = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            val lines = proc.inputStream.bufferedReader().readLines()
            val finished = proc.waitFor(5, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return null
            }
            if (proc.exitValue() == 0) lines else null
        }.getOrNull()
    }
}
