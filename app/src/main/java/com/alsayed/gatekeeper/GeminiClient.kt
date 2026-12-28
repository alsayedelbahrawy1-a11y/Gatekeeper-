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
 *
 * كل موديل ليه مستوى تفكير بيتبعت في generationConfig.thinkingConfig.thinkingLevel
 * (الاسم بالكافيتال جوه thinkingConfig، والقيم MINIMAL/LOW).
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

    /** سطر واحد في المحادثة: رسالة من المستخدم، أو رد من الحارس. */
    data class Turn(val fromUser: Boolean, val text: String)

    /** القرار + الرد المعروض + الرد الخام زي ما الموديل رجّعه (بيتبعت تاني في المحادثة). */
    data class Verdict(
        val decision: String,
        val minutes: Int,
        val reply: String,
        val raw: String
    )

    /** خطأ راجع من Gemini نفسه: كود الـHTTP + رسالة الـAPI زي ما هي. */
    private class ApiError(val status: Int, val apiMessage: String) :
        Exception("HTTP " + status + " — " + apiMessage) {
        fun readable(): String = "HTTP " + status + " — " + apiMessage
    }

    /** رسالة واحدة (زي 1.6 بالظبط) — بتتحول لمحادثة من دور واحد. */
    fun ask(apiKey: String, appLabel: String, reason: String): Result<Verdict> =
        ask(apiKey, appLabel, listOf(Turn(true, reason)))

    /**
     * محادثة كاملة: أول رسالة بتتحط جوه نفس تعليمات الحارس (buildPrompt) زي ما كانت،
     * وبعدها باقي المحادثة بتروح كأدوار user/model عشان الموديل يشوف اللي اتقال قبل كده.
     */
    fun ask(apiKey: String, appLabel: String, messages: List<Turn>): Result<Verdict> {
        if (apiKey.isBlank()) {
            return Result.failure(
                IllegalStateException("مفيش مفتاح Gemini محفوظ — الصقه في الشاشة الرئيسية واضغط «حفظ المفتاح».")
            )
        }
        val safeMessages = if (messages.isEmpty()) listOf(Turn(true, "")) else messages
        val contents = buildContents(appLabel, safeMessages)
        var lastError = "مفيش رد من أي موديل"
        for (model in MODELS) {
            try {
                return Result.success(parse(call(model, apiKey, contents)))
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

    private fun buildPrompt(appLabel: String, reason: String): String = buildString {
        append("You are Gatekeeper, a strict but fair focus coach inside an Android app. ")
        append("The user blocked the app \"")
        append(appLabel)
        append("\": every time they open it, it locks and they have to ask you for a short unlock window.\n")
        append("They are asking to unlock it now. Their reason: \"")
        append(reason)
        append("\"\n\n")
        append("Decide YES only if the reason describes something necessary right now ")
        append("(study, work, an urgent message, navigation, a real deadline). ")
        append("Decide NO if it is vague, entertainment, scrolling or just a habit.\n")
        append("Answer with exactly these three lines and nothing else:\n")
        append("DECISION: YES or NO\n")
        append("MINUTES: a number from 5 to 15, or 0 if the decision is NO\n")
        append("REPLY: one or two short sentences in Egyptian Arabic explaining the decision")
    }

    private fun buildContents(appLabel: String, messages: List<Turn>): JSONArray {
        val contents = JSONArray()
        val first = messages.first()
        contents.put(entry("user", buildPrompt(appLabel, first.text)))
        for (turn in messages.drop(1)) {
            contents.put(entry(if (turn.fromUser) "user" else "model", turn.text))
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
                    // موديلات Gemini 3/4 بتفكر قبل ما ترد، والتفكير بيتحسب من نفس الحد.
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

            // بنجمع كل الأجزاء ما عدا أجزاء التفكير (thought) اللي بعض الموديلات بترجّعها.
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

    private fun parse(answer: String): Verdict {
        val upper = answer.uppercase()
        val decision = when {
            Regex("DECISION\\s*:?\\s*YES").containsMatchIn(upper) -> "YES"
            Regex("DECISION\\s*:?\\s*NO").containsMatchIn(upper) -> "NO"
            Regex("^\\s*YES\\b").containsMatchIn(upper) -> "YES"
            Regex("^\\s*NO\\b").containsMatchIn(upper) -> "NO"
            Regex("\\bYES\\b").containsMatchIn(upper) && !Regex("\\bNO\\b").containsMatchIn(upper) -> "YES"
            else -> "NO"
        }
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
