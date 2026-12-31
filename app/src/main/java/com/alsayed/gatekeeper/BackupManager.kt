package com.alsayed.gatekeeper

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.OutputStreamWriter

data class ImportReport(
    val blockedAppsCount: Int,
    val daysCount: Int,
    val sessionsCount: Int,
    val checkInsCount: Int,
    val skippedLiveTimers: Boolean,
    val apiKeyImported: Boolean
)

/**
 * تصدير واستيراد نسخة احتياطية محلية بصيغة JSON عبر SAF
 * (مفيش أي إذن تخزين ومفيش أي سيرفر).
 */
object BackupManager {

    private const val FORMAT_ID = "awareness_backup"
    private const val FORMAT_VERSION = 1
    private const val MAX_BACKUP_BYTES = 10L * 1024L * 1024L

    fun buildBackupJson(context: Context, includeApiKey: Boolean): String {
        val prefsObj = Prefs.exportPrefsJson(context, includeApiKey)
        val (daysObj, sessionsArr, checkInsArr) = HistoryStore.exportToJson(context)
        val root = JSONObject().apply {
            put("format", FORMAT_ID)
            put("version", FORMAT_VERSION)
            put("exported_at", System.currentTimeMillis())
            put("prefs", prefsObj)
            put("days", daysObj)
            put("sessions", sessionsArr)
            put("checkins", checkInsArr)
        }
        return root.toString(2)
    }

    fun exportToUri(context: Context, uri: Uri, includeApiKey: Boolean): Result<Unit> {
        return try {
            val payload = buildBackupJson(context, includeApiKey)
            val cr = context.contentResolver
            val stream = try {
                cr.openOutputStream(uri, "wt")
            } catch (_: Throwable) {
                cr.openOutputStream(uri)
            } ?: return Result.failure(IllegalStateException("Could not open file for writing."))
            stream.use { out ->
                OutputStreamWriter(out, Charsets.UTF_8).use { writer ->
                    writer.write(payload)
                    writer.flush()
                }
            }
            Result.success(Unit)
        } catch (e: Throwable) {
            Result.failure(IllegalStateException(e.message ?: "Export failed."))
        }
    }

    fun importFromUri(context: Context, uri: Uri): Result<ImportReport> {
        return try {
            val declaredSize = try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else -1L
                } ?: -1L
            } catch (_: Throwable) {
                -1L
            }
            if (declaredSize > MAX_BACKUP_BYTES) {
                return Result.failure(IllegalStateException("Backup file is too large (max 10 MB)."))
            }
            val stream = context.contentResolver.openInputStream(uri)
                ?: return Result.failure(IllegalStateException("Could not open selected file."))
            val raw = stream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0L
                while (true) {
                    val read = input.read(buf)
                    if (read < 0) break
                    total += read
                    if (total > MAX_BACKUP_BYTES) {
                        return Result.failure(IllegalStateException("Backup file is too large (max 10 MB)."))
                    }
                    out.write(buf, 0, read)
                }
                String(out.toByteArray(), Charsets.UTF_8)
            }
            if (raw.isBlank()) {
                return Result.failure(IllegalStateException("Backup file is empty."))
            }
            val root = JSONObject(raw)
            if (root.optString("format", "") != FORMAT_ID) {
                return Result.failure(IllegalStateException("Not a valid Awareness backup file."))
            }
            val version = root.optInt("version", 0)
            if (version !in 1..FORMAT_VERSION) {
                return Result.failure(IllegalStateException("Unsupported backup version ($version)."))
            }
            val prefsObj = root.optJSONObject("prefs")
                ?: return Result.failure(IllegalStateException("Backup is missing settings data."))
            val daysObj = root.optJSONObject("days") ?: JSONObject()
            val sessionsArr = root.optJSONArray("sessions") ?: JSONArray()
            val checkInsArr = root.optJSONArray("checkins") ?: JSONArray()

            val liveNow = Prefs.isSessionActive(context) ||
                Prefs.isSessionPaused(context) ||
                Prefs.isFlowActive(context) ||
                Prefs.isFlowPaused(context) ||
                Prefs.isBreakActive(context) ||
                Prefs.hasAnyActiveUnlock(context)

            val apiKeyImported = Prefs.importPrefsJson(context, prefsObj, skipRuntimeTimers = liveNow)
            HistoryStore.restoreFromJson(context, daysObj, sessionsArr, checkInsArr)
            // مفاتيح آخر ٧ أيام مش جزء من الإعدادات، فبنعيد بناءها من الأيام المستعادة
            // عشان رسم الأسبوع في Today و Stats يظهر بدل ما يفضل فاضي.
            Prefs.importDayStatKeys(context, daysObj, skipToday = liveNow)

            // لو اليوم الحالي موجود في أيام النسخة المستعادة ومفيش جلسة شغالة، نضمن مزامنة Prefs.
            if (!liveNow) {
                val today = Prefs.last7Days(context).lastOrNull()
                if (today != null) {
                    val dayObj = daysObj.optJSONObject(today.date)
                    if (dayObj != null) {
                        val safeObj = JSONObject().apply {
                            put("stat_day", today.date)
                            put("stat_focus_minutes", maxOf(today.focusMinutes, dayObj.optInt("f", 0)))
                            put("stat_blocks", maxOf(today.blocks, dayObj.optInt("b", 0)))
                            put("stat_passes", maxOf(today.passes, dayObj.optInt("p", 0)))
                            put("stat_pass_minutes", maxOf(today.passMinutes, dayObj.optInt("pm", 0)))
                        }
                        Prefs.importPrefsJson(context, safeObj, skipRuntimeTimers = false)
                    }
                }
            }

            Result.success(
                ImportReport(
                    blockedAppsCount = Prefs.getBlockedPackages(context).size,
                    daysCount = daysObj.length(),
                    sessionsCount = sessionsArr.length(),
                    checkInsCount = checkInsArr.length(),
                    skippedLiveTimers = liveNow,
                    apiKeyImported = apiKeyImported
                )
            )
        } catch (e: Throwable) {
            Result.failure(IllegalStateException(e.message ?: "Import failed."))
        }
    }
}
