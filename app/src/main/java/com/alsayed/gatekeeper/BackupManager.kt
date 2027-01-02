package com.alsayed.gatekeeper

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ImportReport(
    val blockedAppsCount: Int,
    val daysCount: Int,
    val sessionsCount: Int,
    val checkInsCount: Int,
    val skippedLiveTimers: Boolean,
    val apiKeyImported: Boolean
)

data class GuardDowngrade(
    val removedPackages: List<String>,
    val disablesBreathPause: Boolean,
    val lowersBaseHold: Boolean
) {
    val hasAny: Boolean
        get() = removedPackages.isNotEmpty() || disablesBreathPause || lowersBaseHold
}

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
            put("archive", ArchiveStore.exportToJson(context))
        }
        return root.toString(2)
    }

    private fun csvCell(raw: String): String {
        val safe = if (raw.isNotEmpty() && raw[0] in charArrayOf('=', '+', '-', '@')) "'$raw" else raw
        val escaped = safe.replace("\"", "\"\"").replace("\n", " ").replace("\r", " ")
        return "\"$escaped\""
    }

    fun exportSessionsCsvToUri(context: Context, uri: Uri): Result<Unit> = writeTextToUri(context, uri, "CSV export failed.") {
        val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
        val sessions = HistoryStore.allSessions(context).sortedBy { it.timestamp }
        buildString {
            appendLine("date,time_end,minutes,planned_minutes,partial,task,task_done")
            for (s in sessions) {
                append(csvCell(s.date)).append(',')
                append(csvCell(timeFmt.format(Date(s.timestamp)))).append(',')
                append(s.minutes).append(',')
                append(s.plannedMinutes).append(',')
                append(s.partial).append(',')
                append(csvCell(s.task)).append(',')
                append(s.taskDone).append('\n')
            }
        }
    }

    fun exportSessionsMarkdownToUri(context: Context, uri: Uri): Result<Unit> = writeTextToUri(context, uri, "Markdown export failed.") {
        val life = HistoryStore.lifetimeStats(context)
        val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
        val sessions = HistoryStore.allSessions(context).sortedByDescending { it.timestamp }
        buildString {
            appendLine("# Awareness Focus Log")
            appendLine()
            appendLine("- Total focus: ${Ui.formatDuration(life.totalFocusMinutes)}")
            appendLine("- Sessions: ${life.totalSessions} · Active days: ${life.activeDays} · Best streak: ${life.bestStreak}d")
            appendLine()
            appendLine("| Date | End | Actual | Planned | Status | Task |")
            appendLine("| --- | --- | --- | --- | --- | --- |")
            for (s in sessions) {
                val status = if (s.partial) "Partial" else if (s.taskDone) "Done" else "Complete"
                val task = s.task.replace("|", "/").replace("\n", " ").ifBlank { "—" }
                appendLine("| ${s.date} | ${timeFmt.format(Date(s.timestamp))} | ${s.minutes}m | ${s.plannedMinutes}m | $status | $task |")
            }
        }
    }

    private fun writeTextToUri(context: Context, uri: Uri, fallback: String, build: () -> String): Result<Unit> {
        return try {
            val payload = build()
            val cr = context.contentResolver
            val stream = try { cr.openOutputStream(uri, "wt") } catch (_: Throwable) { cr.openOutputStream(uri) }
                ?: return Result.failure(IllegalStateException("Could not open file for writing."))
            stream.use { out -> OutputStreamWriter(out, Charsets.UTF_8).use { w -> w.write(payload); w.flush() } }
            Result.success(Unit)
        } catch (e: Throwable) {
            Result.failure(IllegalStateException(e.message ?: fallback))
        }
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

    private fun readAndValidateBackup(context: Context, uri: Uri): Result<JSONObject> {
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
            if (root.optJSONObject("prefs") == null) {
                return Result.failure(IllegalStateException("Backup is missing settings data."))
            }
            Result.success(root)
        } catch (e: Throwable) {
            Result.failure(IllegalStateException(e.message ?: "Could not read backup file."))
        }
    }

    fun inspectGuardDowngrade(context: Context, uri: Uri): Result<GuardDowngrade> {
        val root = readAndValidateBackup(context, uri).getOrElse { return Result.failure(it) }
        val prefsObj = root.optJSONObject("prefs") ?: return Result.failure(
            IllegalStateException("Backup is missing settings data.")
        )
        val currentBlocked = Prefs.getBlockedPackages(context)
        val removed = if (prefsObj.has("blocked_packages")) {
            val arr = prefsObj.optJSONArray("blocked_packages")
            val incoming = HashSet<String>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val p = arr.optString(i, "").trim()
                    if (p.isNotEmpty()) incoming.add(p)
                }
            }
            (currentBlocked - incoming).sorted()
        } else {
            emptyList()
        }
        val disablesBreath = prefsObj.has("breath_pause_enabled") &&
            Prefs.isBreathPauseEnabled(context) &&
            !prefsObj.optBoolean("breath_pause_enabled", true)
        val lowersHold = prefsObj.has("base_hold_minutes") &&
            prefsObj.optInt("base_hold_minutes", Prefs.baseHoldMinutes(context)).coerceIn(1, 15) <
            Prefs.baseHoldMinutes(context)
        return Result.success(GuardDowngrade(removed, disablesBreath, lowersHold))
    }

    fun importFromUri(context: Context, uri: Uri): Result<ImportReport> {
        return try {
            val root = readAndValidateBackup(context, uri).getOrElse { return Result.failure(it) }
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
            root.optJSONObject("archive")?.let { ArchiveStore.restoreFromJson(context, it) }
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
