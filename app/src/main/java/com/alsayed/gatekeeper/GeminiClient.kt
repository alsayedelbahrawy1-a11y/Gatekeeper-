package com.alsayed.gatekeeper

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * الـGatekeeper بيتكلم مع Gemini بالمفتاح اللي المستخدم بيدخله في التطبيق.
 * مفيش أي مفتاح مكتوب في الكود: المفتاح بيتحفظ على الجهاز بس.
 *
 * مفيش قواعد محلية خالص: لو كل الموديلات فشلت، ask() بترجع failure برسالة فيها
 * كود الـHTTP ورسالة الـAPI نفسها، وشاشة الحجب بتعرضها والتطبيق مش بيفتح.
 */
object GeminiClient {

    /** موديل + مستوى تفكيره، بالترتيب اللي المستخدم طلبه بالظبط. */
    private data class Model(val id: String, val thinkingLevel: String)

    private val MODELS = listOf(
        Model("gemini-3.5-flash-lite", "MINIMAL"),
        Model("gemini-3.1-flash-lite", "MINIMAL"),
        Model("gemini-3.8-flash", "LOW"),
        Model("gemini-4-hydrogen", "LOW"),
        Model("gemini-helium", "MINIMAL")
    )

    private const val BASE = "https://generativelanguage.googleapis.com/v1beta/models"

    /** حقائق رقمية محايدة من الجهاز — بتتبعت مع الطلب من غير نصوص أعذار قديمة. */
    data class ContextInfo(
        val timeLabel: String,
        val appBlocksToday: Int,
        val appDenialsToday: Int,
        val appPassesToday: Int,
        val appPassMinutesToday: Int,
        val totalPassesToday: Int,
        val totalPassMinutesToday: Int,
        val focusMinutesToday: Int,
        val dailyGoalMinutes: Int
    )

    /** سطر واحد في المحادثة: رسالة من المستخدم، أو رد من الحارس. */
    data class Turn(val fromUser: Boolean, val text: String)

    /** القرار + الرد المعروض + الرد الخام زي ما الموديل رجّعه (بيتبعت تاني في المحادثة). */
    data class Verdict(
        val decision: String, // "YES" | "NO" | "ASK"
        val minutes: Int,
        val reply: String,
        val raw: String
    )

    /** خطأ راجع من Gemini نفسه: كود الـHTTP + رسالة الـAPI زي ما هي. */
    private class ApiError(val status: Int, val apiMessage: String) :
        Exception("HTTP " + status + " — " + apiMessage) {
        fun readable(): String = "HTTP " + status + " — " + apiMessage
    }

    /** رسالة واحدة متوافقة مع الاستدعاء القديم. */
    fun ask(apiKey: String, appLabel: String, reason: String): Result<Verdict> =
        ask(apiKey, appLabel, listOf(Turn(true, reason)), contextInfo = null, allowClarify = false)

    /** محادثة متعددة الأدوار متوافقة مع الاستدعاء القديم. */
    fun ask(apiKey: String, appLabel: String, messages: List<Turn>): Result<Verdict> =
        ask(apiKey, appLabel, messages, contextInfo = null, allowClarify = false)

    /**
     * محادثة مع سياق رقمي محايد، وإمكانية سؤال توضيح واحد في الجولة الأولى بس (allowClarify = true).
     */
    fun ask(
        apiKey: String,
        appLabel: String,
        messages: List<Turn>,
        contextInfo: ContextInfo?,
        allowClarify: Boolean
    ): Result<Verdict> {
        if (apiKey.isBlank()) {
            return Result.failure(
                IllegalStateException("مفيش مفتاح Gemini محفوظ — الصقه في الشاشة الرئيسية واضغط «حفظ المفتاح».")
            )
        }
        val safeMessages = if (messages.isEmpty()) listOf(Turn(true, "")) else messages
        val contents = buildContents(appLabel, safeMessages, contextInfo, allowClarify)
        var lastError = "مفيش رد من أي موديل"
        for (model in MODELS) {
            try {
                return Result.success(parse(call(model, apiKey, contents), allowClarify))
            } catch (e: ApiError) {
                lastError = e.readable()
                if (e.status == 401 || e.status == 403 || isInvalidKeyError(e)) {
                    return Result.failure(
                        IllegalStateException("مفتاح Gemini مرفوض أو غير صحيح: " + lastError)
                    )
                }
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
            }
        }
        return Result.failure(
            IllegalStateException(
                "كل موديلات Gemini فشلت (" + MODELS.size + " موديل). آخر خطأ: " + lastError
            )
        )
    }

    private fun isInvalidKeyError(e: ApiError): Boolean {
        if (e.status != 400) return false
        val msg = e.apiMessage.lowercase()
        return msg.contains("api_key_invalid") ||
            msg.contains("api key not valid") ||
            msg.contains("invalid api key")
    }

    private fun buildPrompt(
        appLabel: String,
        reason: String,
        contextInfo: ContextInfo?,
        allowClarify: Boolean,
        isMultiTurn: Boolean
    ): String = buildString {
        append("You are Gatekeeper, a strict but fair focus coach inside an Android app. ")
        append("The user blocked the app \"")
        append(appLabel)
        append("\": every time they open it, it locks and they have to ask you for a short unlock window.\n")
        append("Their first message: \"")
        append(reason)
        append("\"\n")

        if (contextInfo != null) {
            append("\nNeutral context from this device:\n")
            append("- Current time: ").append(contextInfo.timeLabel).append('\n')
            append("- This app today: ")
                .append(contextInfo.appBlocksToday).append(" blocked opens, ")
                .append(contextInfo.appDenialsToday).append(" refusals, ")
                .append(contextInfo.appPassesToday).append(" passes (")
                .append(contextInfo.appPassMinutesToday).append(" min)\n")
            append("- All blocked apps today: ")
                .append(contextInfo.totalPassesToday).append(" passes (")
                .append(contextInfo.totalPassMinutesToday).append(" min)\n")
            append("- Daily focus progress: ")
                .append(contextInfo.focusMinutesToday).append(" / ")
                .append(contextInfo.dailyGoalMinutes).append(" min\n")
        }

        append("\nRules:\n")
        append("- Decide YES only if the reason describes something necessary right now ")
        append("(study, work, an urgent message, navigation, a real deadline).\n")
        append("- Decide NO if it is vague, entertainment, scrolling, or just a habit.\n")
        if (allowClarify && !isMultiTurn) {
            append("- You may decide ASK only if the message is short or ambiguous and could plausibly be legitimate ")
            append("(for example \"need to check something\"), to ask ONE brief clarifying question. ")
            append("Do not use ASK for obvious scrolling or entertainment.\n")
        } else {
            append("- Do NOT ask follow-up questions. Decide strictly YES or NO now.\n")
        }

        // تعليمات الصيغة دايمًا في آخر سطر بالظبط عشان الموديل يلتزم بيها.
        append("\nAnswer with exactly these three lines and nothing else:\n")
        if (allowClarify && !isMultiTurn) {
            append("DECISION: YES or NO or ASK\n")
            append("MINUTES: a number from 5 to 15, or 0 if the decision is NO or ASK\n")
            append("REPLY: one or two short sentences in Egyptian Arabic explaining the decision (or the single clarifying question if ASK)")
        } else {
            append("DECISION: YES or NO\n")
            append("MINUTES: a number from 5 to 15, or 0 if the decision is NO\n")
            append("REPLY: one or two short sentences in Egyptian Arabic explaining the decision")
        }
    }

    private fun buildContents(
        appLabel: String,
        messages: List<Turn>,
        contextInfo: ContextInfo?,
        allowClarify: Boolean
    ): JSONArray {
        val contents = JSONArray()
        val first = messages.first()
        val isMultiTurn = messages.size > 1
        contents.put(entry("user", buildPrompt(appLabel, first.text, contextInfo, allowClarify, isMultiTurn)))
        for ((idx, turn) in messages.drop(1).withIndex()) {
            val isLast = idx == messages.size - 2
            val text = if (turn.fromUser && isLast && !allowClarify) {
                turn.text + "\n\n(Final turn — answer strictly with DECISION: YES or NO, MINUTES:, and REPLY: in Egyptian Arabic.)"
            } else {
                turn.text
            }
            contents.put(entry(if (turn.fromUser) "user" else "model", text))
        }
        return contents
    }

    private fun entry(role: String, text: String): JSONObject {
        return JSONObject().apply {
            put("role", role)
            put("parts", JSONArray().put(JSONObject().put("text", text)))
        }
    }

    private fun call(model: Model, apiKey: String, contents: JSONArray): String {
        val body = JSONObject().apply {
            put("contents", contents)
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.4)
                    put("maxOutputTokens", 1024)
                    put(
                        "thinkingConfig",
                        JSONObject().put("thinkingLevel", model.thinkingLevel)
                    )
                }
            )
        }

        val url = URL(BASE + "/" + model.id + ":generateContent")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        conn.setRequestProperty("x-goog-api-key", apiKey)
        conn.connectTimeout = 10000
        conn.readTimeout = 15000
        conn.doOutput = true
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }
            if (code !in 200..299) throw apiError(code, text)

            val json = JSONObject(text)
            val candidates = json.optJSONArray("candidates")
                ?: throw IllegalStateException(
                    json.optJSONObject("promptFeedback")?.optString("blockReason")
                        ?.takeIf { it.isNotBlank() }
                        ?.let { "Gemini blocked prompt: $it" }
                        ?: "رد غير متوقع من Gemini"
                )
            if (candidates.length() == 0) throw IllegalStateException("Gemini رجع رد فاضي")

            val candidate = candidates.getJSONObject(0)
            val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
            if (parts == null) {
                val finishReason = candidate.optString("finishReason", "")
                throw IllegalStateException(
                    if (finishReason.isNotBlank()) "Gemini stopped: $finishReason"
                    else "Gemini رجع رد فاضي"
                )
            }
            val answer = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                val piece = part.optString("text", "")
                if (piece.isNotBlank()) answer.append(piece)
            }
            val textOut = answer.toString().trim()
            if (textOut.isEmpty()) throw IllegalStateException("Gemini رجع رد فاضي")
            return textOut
        } finally {
            conn.disconnect()
        }
    }

    private fun apiError(code: Int, text: String): ApiError {
        if (text.isBlank()) return ApiError(code, "Empty error response")
        val message = try {
            JSONObject(text).optJSONObject("error")?.optString("message")
                ?.takeIf { it.isNotBlank() }
                ?: text.take(200)
        } catch (e: Exception) {
            text.take(200)
        }
        return ApiError(code, message.take(200))
    }

    /**
     * القرار بيتقرا من سطر DECISION بس. الرد (REPLY) نص حر من الموديل، وأي كلمة
     * "yes" جواه مش مسموح إنها تتحوّل لتصريح. لو مفيش سطر DECISION واضح، القرار NO.
     */
    private fun parseDecision(answer: String, allowClarify: Boolean): String {
        val line = answer.lineSequence()
            .map { it.trim().trimStart('*', '-', '_', '>', '#', '`', ' ') }
            .firstOrNull { it.uppercase().startsWith("DECISION") } ?: return "NO"
        val token = Regex("^DECISION\\s*[:\\-]?\\s*(YES|NO|ASK)\\b")
            .find(line.uppercase())?.groupValues?.get(1)
        return when (token) {
            "YES" -> "YES"
            "NO" -> "NO"
            "ASK" -> if (allowClarify) "ASK" else "NO"
            else -> "NO"
        }
    }

    private fun parse(answer: String, allowClarify: Boolean): Verdict {
        val upper = answer.uppercase()
        val decision = parseDecision(answer, allowClarify)
        val minutesMatch = Regex("MINUTES\\s*:?\\s*(\\d{1,3})").find(upper)
        val minutes = if (decision == "YES") {
            (minutesMatch?.groupValues?.get(1)?.toIntOrNull() ?: 5).coerceIn(1, 60)
        } else {
            0
        }
        val replyMatch = Regex("REPLY\\s*:?\\s*(.+)", RegexOption.DOT_MATCHES_ALL).find(answer)
        val reply = replyMatch?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
            ?: answer.trim()
        return Verdict(decision, minutes, reply, answer.trim())
    }
}
