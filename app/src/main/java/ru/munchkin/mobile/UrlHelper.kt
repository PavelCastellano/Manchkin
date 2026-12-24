package ru.munchkin.mobile

import java.net.URI
import java.net.URLEncoder
import java.util.Locale

data class ParsedTarget(
    val mobileUrl: String,
    val baseUrl: String,
    val roomCode: String?,
)

object UrlHelper {
    private const val DEFAULT_PORT = 8000
    private val IPV4_OR_HOST_NO_SCHEME = Regex("^[a-zA-Z0-9._-]+(:\\d+)?(/.*)?$")
    private val ROOM_PARAM_REGEX = Regex("(?:^|&)room=([^&]+)", RegexOption.IGNORE_CASE)

    /**
     * Normalizes user-entered server address or scanned QR link into the dedicated `/mobile` URL.
     * Supports bare IP (`192.168.0.110`), host:port (`192.168.0.110:8000`), and full http/https URLs.
     */
    fun parseTarget(rawInput: String, roomOverride: String = ""): ParsedTarget? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        val lower = trimmed.lowercase(Locale.US)
        if (lower.startsWith("javascript:") || lower.startsWith("file:") || lower.startsWith("data:")) {
            return null
        }

        val withScheme = when {
            lower.startsWith("http://") || lower.startsWith("https://") -> trimmed
            IPV4_OR_HOST_NO_SCHEME.matches(trimmed) -> "http://$trimmed"
            else -> return null
        }

        val uri = try {
            URI(withScheme)
        } catch (_: Exception) {
            return null
        }

        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return null

        val explicitPort = uri.port
        val isBareIpv4 = host.matches(Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$")) || host.equals("localhost", ignoreCase = true)
        val portPart = when {
            explicitPort > 0 -> ":$explicitPort"
            scheme == "http" && isBareIpv4 -> ":$DEFAULT_PORT"
            else -> ""
        }
        val baseUrl = "$scheme://$host$portPart"

        val queryRoom = uri.rawQuery?.let { q ->
            ROOM_PARAM_REGEX.find(q)?.groupValues?.getOrNull(1)
        }
        val cleanRoom = (roomOverride.trim().ifEmpty { queryRoom.orEmpty() })
            .uppercase(Locale.US)
            .replace(Regex("[^A-Z0-9_-]"), "")
            .take(12)
            .ifEmpty { null }

        val mobileUrl = if (cleanRoom != null) {
            "$baseUrl/mobile?room=${URLEncoder.encode(cleanRoom, "UTF-8")}"
        } else {
            "$baseUrl/mobile"
        }

        return ParsedTarget(
            mobileUrl = mobileUrl,
            baseUrl = baseUrl,
            roomCode = cleanRoom,
        )
    }

    fun normalizeServerUrl(rawInput: String, roomCode: String = ""): String? {
        return parseTarget(rawInput, roomCode)?.mobileUrl
    }

    fun extractBaseUrl(rawInput: String): String? {
        return parseTarget(rawInput)?.baseUrl
    }

    fun isSameOrigin(urlA: String, urlB: String): Boolean {
        val a = extractBaseUrl(urlA) ?: return false
        val b = extractBaseUrl(urlB) ?: return false
        return a.equals(b, ignoreCase = true)
    }
}
