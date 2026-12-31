package com.shieldrj.tvhome

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/** What the receiver last said about itself. */
data class Sound(val on: Boolean, val mode: String) {
    val stereo get() = mode == "STEREO"
    val words get() = when {
        !on -> "Off"
        stereo -> "Stereo"
        "DOLBY" in mode || "DSUR" in mode || "ATMOS" in mode -> "Dolby"
        mode.isEmpty() -> "On"
        else -> mode.lowercase().replaceFirstChar(Char::uppercase)
    }

    companion object {
        /** Null when the receiver did not say whether it is on. Lines such as MSSMART are not the mode. */
        fun parse(lines: List<String>): Sound? {
            val power = lines.lastOrNull { it == "PWON" || it == "PWSTANDBY" } ?: return null
            val mode = lines.lastOrNull { it.startsWith("MS") && !it.startsWith("MSSMART") && !it.startsWith("MSQUICK") }
            return Sound(power == "PWON", mode?.removePrefix("MS").orEmpty())
        }
    }
}

/** The living-room receiver, over its plain-text control port. It takes one connection at a time: ask, then hang up. */
class Denon(private val host: String = "192.168.1.177") {
    private suspend fun ask(vararg commands: String): List<String> = withContext(Dispatchers.IO) {
        runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(host, 23), 2000)
                val said = StringBuilder()
                val buffer = ByteArray(1024)
                for (c in commands) {
                    s.getOutputStream().apply { write("$c\r".toByteArray()); flush() }
                    s.soTimeout = 900
                    try {
                        while (true) {
                            val n = s.getInputStream().read(buffer)
                            if (n < 0) break
                            said.append(String(buffer, 0, n, Charsets.US_ASCII))
                            s.soTimeout = 200
                        }
                    } catch (_: SocketTimeoutException) {
                    }
                }
                said.split('\r').map { it.trim() }.filter { it.isNotEmpty() }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun sound(): Sound? = Sound.parse(ask("PW?", "MS?"))

    /** Stereo to Dolby, or anything else to stereo. The answer is what the receiver says afterwards, not what was asked. */
    suspend fun switch(): Sound? {
        val before = sound() ?: return null
        if (!before.on) return before
        // The receiver calls this mode "DOLBY AUDIO-DSUR" but only takes the old name for it.
        ask(if (before.stereo) "MSDOLBY DIGITAL" else "MSSTEREO")
        delay(300)
        return sound()
    }
}
