package com.openstream.tv.data

import android.content.Context
import android.content.SharedPreferences
import com.openstream.tv.model.AppSettings
import com.openstream.tv.model.BuiltInPlaylists
import com.openstream.tv.model.PlaylistSource
import com.openstream.tv.model.VideoQualityPref
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class PreferencesStore(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("openstream_tv_prefs", Context.MODE_PRIVATE)

    private val cacheDir: File = File(context.cacheDir, "m3u_cache").apply { mkdirs() }

    fun loadPlaylists(): List<PlaylistSource> {
        val raw = prefs.getString(KEY_PLAYLISTS, null) ?: return BuiltInPlaylists.defaults
        return try {
            val arr = JSONArray(raw)
            val savedById = LinkedHashMap<String, PlaylistSource>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val p = PlaylistSource(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    url = obj.getString("url"),
                    isBuiltIn = obj.optBoolean("isBuiltIn", false),
                    isEnabled = obj.optBoolean("isEnabled", true),
                    channelCount = obj.optInt("channelCount", 0),
                    lastUpdatedMs = obj.optLong("lastUpdatedMs", 0L),
                    lastError = obj.optString("lastError", "").takeIf { it.isNotBlank() }
                )
                savedById[p.id] = p
            }
            // Ensure any new built-in playlists are also present while preserving user toggles
            val merged = mutableListOf<PlaylistSource>()
            for (def in BuiltInPlaylists.defaults) {
                val existing = savedById.remove(def.id)
                if (existing != null) {
                    merged.add(existing.copy(url = def.url, isBuiltIn = true))
                } else {
                    merged.add(def)
                }
            }
            // Append remaining custom user playlists
            merged.addAll(savedById.values.filter { !it.isBuiltIn })
            merged
        } catch (_: Exception) {
            BuiltInPlaylists.defaults
        }
    }

    fun savePlaylists(playlists: List<PlaylistSource>) {
        val arr = JSONArray()
        for (p in playlists) {
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("url", p.url)
                    put("isBuiltIn", p.isBuiltIn)
                    put("isEnabled", p.isEnabled)
                    put("channelCount", p.channelCount)
                    put("lastUpdatedMs", p.lastUpdatedMs)
                    put("lastError", p.lastError.orEmpty())
                }
            )
        }
        prefs.edit().putString(KEY_PLAYLISTS, arr.toString()).apply()
    }

    fun loadFavorites(): Set<String> {
        val raw = prefs.getString(KEY_FAVORITES, null) ?: return emptySet()
        return try {
            val arr = JSONArray(raw)
            val result = LinkedHashSet<String>()
            for (i in 0 until arr.length()) {
                result.add(arr.getString(i))
            }
            result
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun saveFavorites(urls: Set<String>) {
        val arr = JSONArray()
        urls.forEach { arr.put(it) }
        prefs.edit().putString(KEY_FAVORITES, arr.toString()).apply()
    }

    fun loadRecentUrls(): List<String> {
        val raw = prefs.getString(KEY_RECENTS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                result.add(arr.getString(i))
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveRecentUrls(urls: List<String>) {
        val arr = JSONArray()
        urls.take(30).forEach { arr.put(it) }
        prefs.edit().putString(KEY_RECENTS, arr.toString()).apply()
    }

    fun loadSettings(): AppSettings {
        return AppSettings(
            videoQuality = VideoQualityPref.fromName(prefs.getString(KEY_QUALITY, null)),
            backgroundAudioEnabled = prefs.getBoolean(KEY_BG_AUDIO, true),
            autoPlayLastChannel = prefs.getBoolean(KEY_AUTO_PLAY, false),
            lastChannelUrl = prefs.getString(KEY_LAST_URL, null)
        )
    }

    fun saveSettings(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_QUALITY, settings.videoQuality.name)
            .putBoolean(KEY_BG_AUDIO, settings.backgroundAudioEnabled)
            .putBoolean(KEY_AUTO_PLAY, settings.autoPlayLastChannel)
            .putString(KEY_LAST_URL, settings.lastChannelUrl)
            .apply()
    }

    fun readCachedPlaylist(playlistId: String): String? {
        val file = File(cacheDir, sanitizeFileName(playlistId) + ".m3u")
        return if (file.exists()) runCatching { file.readText() }.getOrNull() else null
    }

    fun writeCachedPlaylist(playlistId: String, content: String) {
        val file = File(cacheDir, sanitizeFileName(playlistId) + ".m3u")
        try {
            file.writeText(content)
        } catch (_: Exception) {
        }
    }

    fun deleteCachedPlaylist(playlistId: String) {
        val file = File(cacheDir, sanitizeFileName(playlistId) + ".m3u")
        try {
            file.delete()
        } catch (_: Exception) {
        }
    }

    fun clearAllCache() {
        cacheDir.listFiles()?.forEach { it.delete() }
    }

    private fun sanitizeFileName(id: String): String =
        id.replace(Regex("[^a-zA-Z0-9._-]"), "_")

    companion object {
        private const val KEY_PLAYLISTS = "playlists_v1"
        private const val KEY_FAVORITES = "favorites_v1"
        private const val KEY_RECENTS = "recents_v1"
        private const val KEY_QUALITY = "video_quality"
        private const val KEY_BG_AUDIO = "background_audio"
        private const val KEY_AUTO_PLAY = "auto_play_last"
        private const val KEY_LAST_URL = "last_channel_url"
    }
}
