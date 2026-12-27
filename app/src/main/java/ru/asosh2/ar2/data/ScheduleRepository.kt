package ru.asosh2.ar2.data

import android.content.Context
import android.content.SharedPreferences
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ScheduleRepository(private val context: Context) {

    companion object {
        private const val PREFS_NAME = "ar2_prefs"
        private const val KEY_THEME = "theme" // "light" | "dark" | "system"
        private const val KEY_CATALOG_URL = "catalog_url"
        private const val KEY_CATALOG_TITLE = "catalog_title"
        private const val KEY_CATALOG_ENTRIES = "catalog_entries"
        private const val KEY_CUSTOM_ENTRIES = "custom_entries"
        private const val KEY_ACTIVE_ID = "active_schedule_id"
        private const val KEY_ACTIVE_NAME = "active_schedule_name"
        private const val KEY_ACTIVE_URL = "active_schedule_url"
        private const val KEY_ACTIVE_JSON = "active_schedule_json"
        private const val KEY_LAST_SYNC = "last_sync_label"
        private const val KEY_CACHE_PREFIX = "cache_schedule_"

        const val BUILTIN_ID = "7b_builtin"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 10_000
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // --- Theme ---

    fun getThemeMode(): String = prefs.getString(KEY_THEME, "system") ?: "system"

    fun setThemeMode(mode: String) {
        prefs.edit().putString(KEY_THEME, mode).apply()
    }

    // --- Catalog URL ---

    fun getCatalogUrl(): String = prefs.getString(KEY_CATALOG_URL, "") ?: ""

    fun setCatalogUrl(url: String) {
        prefs.edit().putString(KEY_CATALOG_URL, url.trim()).apply()
    }

    fun getCatalogTitle(): String =
        prefs.getString(KEY_CATALOG_TITLE, "АСОШ №2 — Расписания") ?: "АСОШ №2 — Расписания"

    fun getLastSyncLabel(): String =
        prefs.getString(KEY_LAST_SYNC, "Офлайн (встроенное 7Б)") ?: "Офлайн (встроенное 7Б)"

    fun getActiveScheduleId(): String =
        prefs.getString(KEY_ACTIVE_ID, BUILTIN_ID) ?: BUILTIN_ID

    fun getActiveScheduleUrl(): String =
        prefs.getString(KEY_ACTIVE_URL, "") ?: ""

    // --- Built-in & Active schedule ---

    fun loadBuiltInSchedule(): ScheduleData {
        val raw = context.assets.open("default_7b.json").bufferedReader().use { it.readText() }
        return JsonParser.parseSchedule(raw, BUILTIN_ID)
    }

    fun getActiveSchedule(): ScheduleData {
        val cachedJson = prefs.getString(KEY_ACTIVE_JSON, null)
        if (!cachedJson.isNullOrBlank()) {
            try {
                return JsonParser.parseSchedule(cachedJson, getActiveScheduleId())
            } catch (_: Exception) {
                // Fall back to built-in
            }
        }
        return loadBuiltInSchedule()
    }

    fun setActiveBuiltIn() {
        val raw = context.assets.open("default_7b.json").bufferedReader().use { it.readText() }
        prefs.edit()
            .putString(KEY_ACTIVE_ID, BUILTIN_ID)
            .putString(KEY_ACTIVE_NAME, "7Б")
            .putString(KEY_ACTIVE_URL, "")
            .putString(KEY_ACTIVE_JSON, raw)
            .putString(KEY_LAST_SYNC, "Офлайн (встроенное 7Б)")
            .apply()
    }

    fun activateCachedOrFetch(entry: ScheduleEntry): Result<ScheduleData> {
        if (entry.isBuiltIn || entry.url.isBlank()) {
            setActiveBuiltIn()
            return Result.success(loadBuiltInSchedule())
        }
        return fetchAndActivateSchedule(entry.url, entry.id, entry.name)
    }

    // --- Lists ---

    fun getAllEntries(): List<ScheduleEntry> {
        val result = mutableListOf<ScheduleEntry>()

        // Always keep built-in 7Б available as fallback
        result.add(
            ScheduleEntry(
                id = BUILTIN_ID,
                name = "7Б (встроенное)",
                shift = "2 смена",
                url = "",
                isBuiltIn = true,
                isCustom = false
            )
        )

        val catalogRaw = prefs.getString(KEY_CATALOG_ENTRIES, null)
        if (!catalogRaw.isNullOrBlank()) {
            try {
                result.addAll(JsonParser.jsonToEntries(catalogRaw))
            } catch (_: Exception) {}
        }

        val customRaw = prefs.getString(KEY_CUSTOM_ENTRIES, null)
        if (!customRaw.isNullOrBlank()) {
            try {
                result.addAll(JsonParser.jsonToEntries(customRaw))
            } catch (_: Exception) {}
        }

        return result
    }

    private fun getCustomEntries(): MutableList<ScheduleEntry> {
        val raw = prefs.getString(KEY_CUSTOM_ENTRIES, null) ?: return mutableListOf()
        return try {
            JsonParser.jsonToEntries(raw).toMutableList()
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    fun addCustomEntry(entry: ScheduleEntry) {
        val list = getCustomEntries()
        list.removeAll { it.url == entry.url }
        list.add(entry.copy(isCustom = true, isBuiltIn = false))
        prefs.edit().putString(KEY_CUSTOM_ENTRIES, JsonParser.entriesToJson(list)).apply()
    }

    fun removeCustomEntry(entry: ScheduleEntry) {
        val list = getCustomEntries()
        list.removeAll { it.id == entry.id && it.url == entry.url }
        prefs.edit().putString(KEY_CUSTOM_ENTRIES, JsonParser.entriesToJson(list)).apply()

        if (getActiveScheduleId() == entry.id && getActiveScheduleUrl() == entry.url) {
            setActiveBuiltIn()
        }
    }

    // --- Network operations (call from background thread!) ---

    fun fetchCatalog(url: String): Result<ScheduleCatalog> {
        return try {
            val cleanUrl = url.trim()
            val body = httpGet(cleanUrl)
            val catalog = JsonParser.parseCatalog(body)
            prefs.edit()
                .putString(KEY_CATALOG_URL, cleanUrl)
                .putString(KEY_CATALOG_TITLE, catalog.title)
                .putString(KEY_CATALOG_ENTRIES, JsonParser.entriesToJson(catalog.schedules))
                .apply()
            Result.success(catalog)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun fetchAndActivateSchedule(
        url: String,
        preferredId: String? = null,
        preferredName: String? = null
    ): Result<ScheduleData> {
        return try {
            val cleanUrl = url.trim()
            val body = httpGet(cleanUrl)
            val data = JsonParser.parseSchedule(body, preferredId ?: "remote")
            val finalId = preferredId ?: data.id
            val finalName = preferredName ?: data.className
            val timeStamp = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

            prefs.edit()
                .putString(KEY_ACTIVE_ID, finalId)
                .putString(KEY_ACTIVE_NAME, finalName)
                .putString(KEY_ACTIVE_URL, cleanUrl)
                .putString(KEY_ACTIVE_JSON, body)
                .putString(KEY_CACHE_PREFIX + finalId, body)
                .putString(KEY_LAST_SYNC, "Обновлено в $timeStamp")
                .apply()

            Result.success(data)
        } catch (e: Exception) {
            // If we have a cached copy for this schedule ID, fall back to it cleanly
            if (!preferredId.isNullOrBlank()) {
                val cached = prefs.getString(KEY_CACHE_PREFIX + preferredId, null)
                if (!cached.isNullOrBlank()) {
                    try {
                        val data = JsonParser.parseSchedule(cached, preferredId)
                        prefs.edit()
                            .putString(KEY_ACTIVE_ID, preferredId)
                            .putString(KEY_ACTIVE_NAME, preferredName ?: data.className)
                            .putString(KEY_ACTIVE_URL, url.trim())
                            .putString(KEY_ACTIVE_JSON, cached)
                            .putString(KEY_LAST_SYNC, "Офлайн-кэш (${data.className})")
                            .apply()
                        return Result.success(data)
                    } catch (_: Exception) {}
                }
            }
            Result.failure(e)
        }
    }

    fun refreshActiveSchedule(): Result<ScheduleData> {
        val url = getActiveScheduleUrl()
        if (url.isBlank()) {
            val data = getActiveSchedule()
            return Result.success(data)
        }
        return fetchAndActivateSchedule(
            url = url,
            preferredId = getActiveScheduleId(),
            preferredName = prefs.getString(KEY_ACTIVE_NAME, null)
        )
    }

    private fun httpGet(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-cache")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Сервер вернул код HTTP $code")
            }
            val reader = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8))
            return reader.use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
