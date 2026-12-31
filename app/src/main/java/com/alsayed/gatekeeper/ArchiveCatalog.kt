package com.alsayed.gatekeeper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.LruCache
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

data class ArchiveSeries(
    val id: String,
    val title: String,
    val season: Int,
    val active: Boolean,
    val source: String,
    val secretItemId: String
)

data class ArchiveItem(
    val id: String,
    val series: String,
    val number: Int,
    val title: String,
    val date: String,
    val culture: String,
    val source: String,
    val objectId: Int,
    val objectUrl: String,
    val rarityPool: ArchiveRarity,
    val image: String,
    val width: Int,
    val height: Int,
    val bytes: Int,
    val is3d: Boolean,
    val model: String?
)

data class ArchiveCatalogData(
    val schemaVersion: Int,
    val series: List<ArchiveSeries>,
    val items: List<ArchiveItem>,
    val paperGrainPath: String,
    val brassGrainPath: String,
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

    private val plateCache = object : LruCache<String, Bitmap>(20 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun hadithItemId(hadithId: Int): String = "$HADITH_PREFIX${hadithId.toString().padStart(3, '0')}"

    fun isHadithItemId(itemId: String): Boolean = itemId.startsWith(HADITH_PREFIX)

    fun parseHadithId(itemId: String): Int? =
        if (isHadithItemId(itemId)) itemId.removePrefix(HADITH_PREFIX).toIntOrNull() else null

    fun totalCollectibles(context: Context): Int {
        val cat = loadCatalog(context)
        return cat.items.size + Hadith.entries(context).size.coerceAtLeast(TOTAL_HADITH_COUNT)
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

    fun itemById(context: Context, id: String): ArchiveItem? =
        loadCatalog(context).items.firstOrNull { it.id == id }

    fun itemsInSeries(context: Context, seriesId: String): List<ArchiveItem> =
        loadCatalog(context).items.filter { it.series == seriesId }.sortedBy { it.number }

    fun activeSeries(context: Context): ArchiveSeries? =
        loadCatalog(context).series.firstOrNull { it.active } ?: loadCatalog(context).series.firstOrNull()

    fun hasModelAsset(context: Context, modelPath: String?): Boolean {
        if (modelPath.isNullOrBlank()) return false
        return try {
            context.applicationContext.assets.open(modelPath).use { true }
        } catch (_: Throwable) {
            false
        }
    }

    fun loadPlateBitmap(context: Context, assetPath: String, maxDimensionPx: Int = 960): Bitmap? {
        if (assetPath.isBlank()) return null
        val cacheKey = "$assetPath@$maxDimensionPx"
        plateCache.get(cacheKey)?.let { if (!it.isRecycled) return it }
        val app = context.applicationContext
        val decoded = try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            app.assets.open(assetPath).use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            if (maxDimensionPx > 0 && longest > maxDimensionPx) {
                while (longest / (sample * 2) >= maxDimensionPx) {
                    sample *= 2
                }
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            app.assets.open(assetPath).use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (_: Throwable) {
            null
        } ?: return null
        plateCache.put(cacheKey, decoded)
        return decoded
    }

    private fun parseCatalog(app: Context): ArchiveCatalogData {
        return try {
            val raw = app.assets.open(CATALOG_ASSET).use { String(it.readBytes(), Charsets.UTF_8) }
            val root = JSONObject(raw)
            val seriesArr = root.optJSONArray("series")
            val series = ArrayList<ArchiveSeries>()
            if (seriesArr != null) {
                for (i in 0 until seriesArr.length()) {
                    val o = seriesArr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "").trim()
                    if (id.isEmpty()) continue
                    series.add(
                        ArchiveSeries(
                            id = id,
                            title = o.optString("title", id),
                            season = o.optInt("season", i + 1),
                            active = o.optBoolean("active", false),
                            source = o.optString("source", "The Met Open Access (CC0)"),
                            secretItemId = o.optString("secretItemId", "")
                        )
                    )
                }
            }

            val itemsArr = root.optJSONArray("items")
            val items = ArrayList<ArchiveItem>()
            if (itemsArr != null) {
                for (i in 0 until itemsArr.length()) {
                    val o = itemsArr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "").trim()
                    if (id.isEmpty()) continue
                    val modelRaw = if (o.isNull("model")) null else o.optString("model", "").takeIf { it.isNotBlank() }
                    items.add(
                        ArchiveItem(
                            id = id,
                            series = o.optString("series", ""),
                            number = o.optInt("number", i + 1),
                            title = o.optString("title", id),
                            date = o.optString("date", ""),
                            culture = o.optString("culture", ""),
                            source = o.optString("source", "The Met Open Access (CC0)"),
                            objectId = o.optInt("objectId", 0),
                            objectUrl = o.optString("objectUrl", ""),
                            rarityPool = ArchiveRarity.fromKey(o.optString("rarityPool", "INK")),
                            image = o.optString("image", ""),
                            width = o.optInt("width", 720),
                            height = o.optInt("height", 960),
                            bytes = o.optInt("bytes", 0),
                            is3d = o.optBoolean("is3d", false) && modelRaw != null,
                            model = modelRaw
                        )
                    )
                }
            }

            val tex = root.optJSONObject("textures")
            val paperPath = tex?.optJSONObject("paperGrain")?.optString("path", "") ?: ""
            val brassPath = tex?.optJSONObject("brassGrain")?.optString("path", "") ?: ""
            val sfx = root.optJSONObject("sfx")
            ArchiveCatalogData(
                schemaVersion = root.optInt("schemaVersion", 1),
                series = series,
                items = items,
                paperGrainPath = paperPath,
                brassGrainPath = brassPath,
                sfxStampThud = sfx?.optString("stampThud", "sfx_stamp_thud") ?: "sfx_stamp_thud",
                sfxWaxCrack = sfx?.optString("waxCrack", "sfx_wax_crack") ?: "sfx_wax_crack",
                sfxBrassChime = sfx?.optString("brassChime", "sfx_brass_chime") ?: "sfx_brass_chime"
            )
        } catch (_: Throwable) {
            ArchiveCatalogData(
                schemaVersion = 1,
                series = emptyList(),
                items = emptyList(),
                paperGrainPath = "",
                brassGrainPath = "",
                sfxStampThud = "sfx_stamp_thud",
                sfxWaxCrack = "sfx_wax_crack",
                sfxBrassChime = "sfx_brass_chime"
            )
        }
    }
}
