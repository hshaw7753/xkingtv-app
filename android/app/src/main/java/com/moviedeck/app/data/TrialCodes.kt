package com.moviedeck.app.data

import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Remote unlock-code validation for the test-drive build.
 *
 * Codes are never shipped in the APK: the lock screen hashes the entered code
 * and compares it against a list of SHA-256 hashes hosted in the owner's
 * releases repo (codes.txt). Rotating the code = replacing the contents of
 * that file, which invalidates every shared copy of the old code. Devices
 * that already unlocked are re-verified against the list at each app start.
 */
object TrialCodes {
    const val REMOTE_URL =
        "https://raw.githubusercontent.com/hshaw7753/moviedeck-releases/main/codes.txt"

    fun sha256(code: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest(code.trim().uppercase().toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /** Fetches the current hash list; null when unreachable. */
    fun fetchRemoteHashes(): List<String>? = runCatching {
        val conn = URL(REMOTE_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 6000
        conn.readTimeout = 6000
        conn.instanceFollowRedirects = true
        if (conn.responseCode != 200) return null
        conn.inputStream.bufferedReader().use { reader ->
            reader.readLines()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
        }
    }.getOrNull()
}
