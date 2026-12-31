package ru.munchkin.tv

import java.net.URI
import java.net.URLEncoder
import java.util.Locale

data class ActiveRoomInfo(
    val code: String,
    val mode: String,
    val phase: String,
    val players: Int,
    val maxPlayers: Int,
)

object TvDiscoveryHelper {
    const val DEFAULT_PORT = 8000
    const val DEFAULT_SERVER_URL = "http://192.168.0.110:8000"

    private val HOST_NO_SCHEME = Regex("^[a-zA-Z0-9._-]+(:\\d+)?(/.*)?$")
    private val ROOM_OBJ_REGEX = Regex("\\{[^{}]*\"code\"\\s*:\\s*\"([^\"]+)\"[^{}]*\\}")
    private val STR_FIELD = { key: String -> Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"") }
    private val INT_FIELD = { key: String -> Regex("\"$key\"\\s*:\\s*(\\d+)") }

    fun normalizeBaseUrl(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.US)
        if (lower.startsWith("javascript:") || lower.startsWith("file:") || lower.startsWith("data:")) {
            return null
        }
        val withScheme = when {
            lower.startsWith("http://") || lower.startsWith("https://") -> trimmed
            HOST_NO_SCHEME.matches(trimmed) -> "http://$trimmed"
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
        return "$scheme://$host$portPart"
    }

    fun buildBigScreenUrl(baseUrl: String, roomCode: String): String? {
        val base = normalizeBaseUrl(baseUrl) ?: return null
        val cleanRoom = roomCode.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9_-]"), "").take(12)
        if (cleanRoom.isEmpty()) return null
        return "$base/?room=${URLEncoder.encode(cleanRoom, "UTF-8")}&screen=1"
    }

    /** Pure-JVM parser for `/api/info` `active_rooms` array (works cleanly in JUnit without Android stubs). */
    fun parseActiveRooms(infoJson: String): List<ActiveRoomInfo> {
        val marker = "\"active_rooms\""
        val idx = infoJson.indexOf(marker)
        if (idx < 0) return emptyList()
        val arrStart = infoJson.indexOf('[', idx)
        if (arrStart < 0) return emptyList()
        val arrEnd = infoJson.indexOf(']', arrStart)
        if (arrEnd < 0) return emptyList()
        val slice = infoJson.substring(arrStart + 1, arrEnd)
        val rooms = mutableListOf<ActiveRoomInfo>()
        val modeRx = STR_FIELD("mode")
        val phaseRx = STR_FIELD("phase")
        val playersRx = INT_FIELD("players")
        val maxRx = INT_FIELD("max_players")
        ROOM_OBJ_REGEX.findAll(slice).forEach { m ->
            val obj = m.value
            val code = m.groupValues[1].uppercase(Locale.US)
            val mode = modeRx.find(obj)?.groupValues?.getOrNull(1) ?: "lan"
            val phase = phaseRx.find(obj)?.groupValues?.getOrNull(1) ?: "lobby"
            val players = playersRx.find(obj)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val maxPlayers = maxRx.find(obj)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 6
            rooms.add(ActiveRoomInfo(code, mode, phase, players, maxPlayers))
        }
        return rooms
    }

    fun phaseLabelRu(phase: String): String = when (phase) {
        "lobby" -> "Лобби (ожидание)"
        "kick_door" -> "Вышибить дверь"
        "door_revealed" -> "Открытая дверь"
        "combat" -> "⚔ Идёт бой!"
        "run_away" -> "🏃 Смывка"
        "curse_resolution" -> "⚡ Проклятие"
        "loot_or_trouble" -> "Чистим нычки"
        "charity" -> "От щедрот"
        "game_over" -> "🏆 Финал"
        else -> phase
    }

    fun subnetPrefix(ipv4: String): String? {
        val parts = ipv4.trim().split('.')
        if (parts.size != 4) return null
        if (parts.any { it.toIntOrNull() !in 0..255 }) return null
        return "${parts[0]}.${parts[1]}.${parts[2]}."
    }
}
