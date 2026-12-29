package com.maclean.camera

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class SavedPerson(
    val name: String,
    val role: String,
    val staffId: String
)

data class SavedSite(
    val name: String,
    val job: String
)

/** Keeps the profile, watermark positions and recent people/sites on the phone. */
object WatermarkStore {

    const val PREFS_NAME = "maclean_camera_preferences"

    private const val KEY_PROFILE = "profile_json"
    private const val KEY_PEOPLE = "saved_people"
    private const val KEY_SITES = "saved_sites"
    private const val MAX_SAVED = 8

    // Keys written by version 1.0
    private const val OLD_USER_NAME = "user_name"
    private const val OLD_WORK_AREA = "work_area"
    private const val OLD_BACKGROUND = "watermark_background"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadProfile(context: Context): WatermarkProfile {
        val preferences = prefs(context)
        val saved = preferences.getString(KEY_PROFILE, null)

        if (saved != null) {
            runCatching { WatermarkProfile.fromJson(saved) }
                .getOrNull()
                ?.let { return it }
        }

        // First start after updating from 1.0: keep the name and work area.
        return WatermarkProfile(
            person = preferences.getString(OLD_USER_NAME, "").orEmpty().trim(),
            site = preferences.getString(OLD_WORK_AREA, "").orEmpty().trim(),
            glassBackground = preferences.getBoolean(OLD_BACKGROUND, true)
        )
    }

    fun saveProfile(context: Context, profile: WatermarkProfile) {
        prefs(context).edit()
            .putString(KEY_PROFILE, profile.toJson())
            .apply()
    }

    fun loadSettings(
        context: Context,
        template: WatermarkTemplate
    ): WatermarkSettings {
        val preferences = prefs(context)
        val base = WatermarkSettings.defaultFor(template)
        val key = "position_${template.name}"

        return WatermarkSettings(
            scale = preferences.getFloat("${key}_scale", base.scale)
                .coerceIn(
                    WatermarkSettings.MIN_SCALE,
                    WatermarkSettings.maxScale(template)
                ),
            centerX = preferences.getFloat("${key}_x", base.centerX)
                .coerceIn(0f, 1f),
            centerY = preferences.getFloat("${key}_y", base.centerY)
                .coerceIn(0f, CaptureAreaConfig.BOTTOM_FRACTION)
        )
    }

    fun saveSettings(
        context: Context,
        template: WatermarkTemplate,
        settings: WatermarkSettings
    ) {
        val key = "position_${template.name}"

        prefs(context).edit()
            .putFloat("${key}_scale", settings.scale)
            .putFloat("${key}_x", settings.centerX)
            .putFloat("${key}_y", settings.centerY)
            .apply()
    }

    fun loadPeople(context: Context): List<SavedPerson> =
        readList(context, KEY_PEOPLE) {
            SavedPerson(
                it.optString("name"),
                it.optString("role"),
                it.optString("staffId")
            )
        }

    fun loadSites(context: Context): List<SavedSite> =
        readList(context, KEY_SITES) {
            SavedSite(it.optString("name"), it.optString("job"))
        }

    /** Moves the person to the front, so the latest one is the first choice. */
    fun rememberPerson(context: Context, person: SavedPerson) {
        if (person.name.isBlank()) return

        savePeople(
            context,
            listOf(person) + loadPeople(context).filterNot {
                it.name.equals(person.name, ignoreCase = true)
            }
        )
    }

    fun rememberSite(context: Context, site: SavedSite) {
        if (site.name.isBlank()) return

        saveSites(
            context,
            listOf(site) + loadSites(context).filterNot {
                it.name.equals(site.name, ignoreCase = true)
            }
        )
    }

    fun removePerson(context: Context, person: SavedPerson) =
        savePeople(context, loadPeople(context) - person)

    fun removeSite(context: Context, site: SavedSite) =
        saveSites(context, loadSites(context) - site)

    private fun savePeople(context: Context, people: List<SavedPerson>) =
        writeList(context, KEY_PEOPLE, people) {
            JSONObject()
                .put("name", it.name)
                .put("role", it.role)
                .put("staffId", it.staffId)
        }

    private fun saveSites(context: Context, sites: List<SavedSite>) =
        writeList(context, KEY_SITES, sites) {
            JSONObject().put("name", it.name).put("job", it.job)
        }

    private fun <T> readList(
        context: Context,
        key: String,
        read: (JSONObject) -> T
    ): List<T> {
        val text = prefs(context).getString(key, null) ?: return emptyList()

        return runCatching {
            val array = JSONArray(text)
            List(array.length()) { read(array.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    private fun <T> writeList(
        context: Context,
        key: String,
        items: List<T>,
        write: (T) -> JSONObject
    ) {
        val array = JSONArray()
        items.take(MAX_SAVED).forEach { array.put(write(it)) }
        prefs(context).edit().putString(key, array.toString()).apply()
    }
}
