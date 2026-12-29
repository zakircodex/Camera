package com.maclean.camera

import android.graphics.Color
import org.json.JSONObject

enum class WatermarkTemplate(val label: String) {
    CARD("Card"),
    STRIP("Strip"),
    CLASSIC("Classic");

    companion object {
        fun from(name: String?): WatermarkTemplate =
            entries.firstOrNull { it.name == name } ?: CARD
    }
}

/** Everything the user can customise about the watermark. */
data class WatermarkProfile(
    val company: String = DEFAULT_COMPANY,
    /** File name inside [LogoStore]; empty means the built-in logo. */
    val logoFile: String = "",
    val logoPlate: Boolean = true,
    val person: String = "",
    val role: String = "",
    val staffId: String = "",
    val site: String = "",
    val job: String = "",
    val purpose: String = "",
    val note: String = "",
    val template: WatermarkTemplate = WatermarkTemplate.CARD,
    val accent: Int = DEFAULT_ACCENT,
    /** Glass panel behind the Classic layout. */
    val glassBackground: Boolean = true,
    val showLogo: Boolean = true,
    val showRole: Boolean = true,
    val showTime: Boolean = true,
    val showAddress: Boolean = true,
    val showGps: Boolean = false,
    val showNote: Boolean = true,
    /** Also keep the untouched camera file, without the watermark. */
    val keepOriginal: Boolean = false
) {

    fun toJson(): String =
        JSONObject()
            .put("company", company)
            .put("logoFile", logoFile)
            .put("logoPlate", logoPlate)
            .put("person", person)
            .put("role", role)
            .put("staffId", staffId)
            .put("site", site)
            .put("job", job)
            .put("purpose", purpose)
            .put("note", note)
            .put("template", template.name)
            .put("accent", accent)
            .put("glassBackground", glassBackground)
            .put("showLogo", showLogo)
            .put("showRole", showRole)
            .put("showTime", showTime)
            .put("showAddress", showAddress)
            .put("showGps", showGps)
            .put("showNote", showNote)
            .put("keepOriginal", keepOriginal)
            .toString()

    companion object {
        const val DEFAULT_COMPANY = "Maclean"
        val DEFAULT_ACCENT: Int = Color.rgb(3, 82, 139)

        fun fromJson(text: String): WatermarkProfile {
            val json = JSONObject(text)
            val base = WatermarkProfile()

            return WatermarkProfile(
                company = json.optString("company", base.company),
                logoFile = json.optString("logoFile"),
                logoPlate = json.optBoolean("logoPlate", base.logoPlate),
                person = json.optString("person"),
                role = json.optString("role"),
                staffId = json.optString("staffId"),
                site = json.optString("site"),
                job = json.optString("job"),
                purpose = json.optString("purpose"),
                note = json.optString("note"),
                template = WatermarkTemplate.from(json.optString("template")),
                accent = json.optInt("accent", base.accent),
                glassBackground =
                    json.optBoolean("glassBackground", base.glassBackground),
                showLogo = json.optBoolean("showLogo", base.showLogo),
                showRole = json.optBoolean("showRole", base.showRole),
                showTime = json.optBoolean("showTime", base.showTime),
                showAddress = json.optBoolean("showAddress", base.showAddress),
                showGps = json.optBoolean("showGps", base.showGps),
                showNote = json.optBoolean("showNote", base.showNote),
                keepOriginal =
                    json.optBoolean("keepOriginal", base.keepOriginal)
            )
        }
    }
}
