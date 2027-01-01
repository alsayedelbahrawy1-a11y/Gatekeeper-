package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import org.json.JSONObject

enum class ArchiveRarity(val key: String, val label: String, val rank: Int) {
    INK("INK", "Ink", 0),
    SAGE("SAGE", "Sage", 1),
    BRASS("BRASS", "Brass", 2),
    GILDED("GILDED", "Gilded", 3),
    SECRET("SECRET", "Secret", 4);

    fun nextUpgrade(): ArchiveRarity? = when (this) {
        INK -> SAGE
        SAGE -> BRASS
        BRASS -> GILDED
        GILDED -> null
        SECRET -> null
    }

    fun accentColor(light: Boolean = Ui.isLight): Int = when (this) {
        INK -> if (light) Color.parseColor("#3E4438") else Color.parseColor("#CFD5C8")
        SAGE -> if (light) Color.parseColor("#446437") else Color.parseColor("#9EC97C")
        BRASS -> if (light) Color.parseColor("#B0652E") else Color.parseColor("#E2A977")
        GILDED -> if (light) Color.parseColor("#B08120") else Color.parseColor("#E2BE78")
        SECRET -> if (light) Color.parseColor("#9E3E35") else Color.parseColor("#EA897F")
    }

    fun softBgColor(light: Boolean = Ui.isLight): Int = when (this) {
        INK -> if (light) Color.parseColor("#E9E5D8") else Color.parseColor("#1A1F18")
        SAGE -> if (light) Color.parseColor("#DFE7D4") else Color.parseColor("#1D281B")
        BRASS -> if (light) Color.parseColor("#F2E4D4") else Color.parseColor("#2A2016")
        GILDED -> if (light) Color.parseColor("#F4ECD4") else Color.parseColor("#282315")
        SECRET -> if (light) Color.parseColor("#F4E1DE") else Color.parseColor("#2A1817")
    }

    companion object {
        fun fromKey(raw: String?): ArchiveRarity =
            values().firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: INK
    }
}

data class Trophy3DItem(
    val id: String,
    val title: String,
    val description: String,
    val model: String,
    val milestone: String
)

data class ArchiveCatalogData(
    val schemaVersion: Int,
    val models: List<Trophy3DItem>,
    val sfxStampThud: String,
    val sfxWaxCrack: String,
    val sfxBrassChime: String
)

object ArchiveCatalog {
    private const val CATALOG_ASSET = "archive/catalog.json"
    private const val HADITH_PREFIX = "had_"
    const val TOTAL_HADITH_COUNT = 100

    @Volatile
    private var cachedCatalog: ArchiveCatalogData? = null
    private val loadLock = Any()

    fun hadithItemId(hadithId: Int): String = "$HADITH_PREFIX${hadithId.toString().padStart(3, '0')}"

    fun isHadithItemId(itemId: String): Boolean = itemId.startsWith(HADITH_PREFIX)

    fun parseHadithId(itemId: String): Int? =
        if (isHadithItemId(itemId)) itemId.removePrefix(HADITH_PREFIX).toIntOrNull() else null

    fun totalCollectibles(context: Context): Int {
        val hadithCount = Hadith.entries(context).size.coerceAtLeast(TOTAL_HADITH_COUNT)
        val trophies = loadTrophies(context).size
        val stamps = 6
        return hadithCount + trophies + stamps
    }

    fun loadCatalog(context: Context): ArchiveCatalogData {
        cachedCatalog?.let { return it }
        synchronized(loadLock) {
            cachedCatalog?.let { return it }
            val loaded = parseCatalog(context.applicationContext)
            cachedCatalog = loaded
            return loaded
        }
    }

    fun loadTrophies(context: Context): List<Trophy3DItem> = loadCatalog(context).models

    fun trophyById(context: Context, id: String): Trophy3DItem? =
        loadTrophies(context).firstOrNull { it.id == id }

    fun hasModelAsset(context: Context, modelPath: String?): Boolean {
        if (modelPath.isNullOrBlank()) return false
        return try {
            context.applicationContext.assets.open(modelPath).use { true }
        } catch (_: Throwable) {
            false
        }
    }

    fun loadPlateBitmap(context: Context, assetPath: String, maxDimensionPx: Int = 960): Bitmap? = null

    private fun parseCatalog(app: Context): ArchiveCatalogData {
        return try {
            val raw = app.assets.open(CATALOG_ASSET).use { String(it.readBytes(), Charsets.UTF_8) }
            val root = JSONObject(raw)
            val modelsArr = root.optJSONArray("models")
            val models = ArrayList<Trophy3DItem>()
            if (modelsArr != null) {
                for (i in 0 until modelsArr.length()) {
                    val o = modelsArr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "").trim()
                    if (id.isEmpty()) continue
                    models.add(
                        Trophy3DItem(
                            id = id,
                            title = o.optString("title", id),
                            description = o.optString("description", ""),
                            model = o.optString("model", ""),
                            milestone = o.optString("milestone", "")
                        )
                    )
                }
            }
            val sfx = root.optJSONObject("sfx")
            ArchiveCatalogData(
                schemaVersion = root.optInt("schemaVersion", 2),
                models = models,
                sfxStampThud = sfx?.optString("stampThud", "sfx_stamp_thud") ?: "sfx_stamp_thud",
                sfxWaxCrack = sfx?.optString("waxCrack", "sfx_wax_crack") ?: "sfx_wax_crack",
                sfxBrassChime = sfx?.optString("brassChime", "sfx_brass_chime") ?: "sfx_brass_chime"
            )
        } catch (_: Throwable) {
            ArchiveCatalogData(
                schemaVersion = 2,
                models = emptyList(),
                sfxStampThud = "sfx_stamp_thud",
                sfxWaxCrack = "sfx_wax_crack",
                sfxBrassChime = "sfx_brass_chime"
            )
        }
    }
}
