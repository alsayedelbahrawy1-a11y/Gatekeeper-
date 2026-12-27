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
 * من نسخة 1.3 السؤال بقى «أفتحه دلوقتي؟ ولحد امتى؟» مش «أديله دقايق زيادة على حد يومي».
 * لو مفيش مفتاح أو الاتصال فشل، بيرجع لقواعد محلية وبيقول للمستخدم إنها قواعد مش AI.
 */
object GeminiClient {

    /** الموديلات اللي بيجرّبها بالترتيب. الأسماء دي متتغيّرش. */
    val MODELS = listOf(
        "gemini-2.0-flash",
        "gemini-2.0-flash-lite",
        "gemini-1.5-flash"
    )

    private const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models/"

    data class Verdict(val pass: Boolean, val minutes: Int, val message: String, val source: String)

    fun review(
        apiKey: String,
        appLabel: String,
        usedMinutes: Int,
        reason: String
    ): Verdict {
        if (apiKey.isBlank()) {
            return rules(reason, "مفيش مفتاح Gemini محفوظ")
        }
        var lastError = "مفيش رد من الموديل"
        for (model in MODELS) {
            try {
                val answer = call(model, apiKey, buildPrompt(appLabel, usedMinutes, reason))
                return parse(answer)
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
            }
        }
        return rules(reason, lastError)
    }

    private fun buildPrompt(
        appLabel: String,
        usedMinutes: Int,
        reason: String
    ): String = buildString {
        append("You are Gatekeeper, a strict but fair focus coach inside an Android app. ")
        append("The user blocked the app \"")
        append(appLabel)
        append("\": every time they open it, it locks and they have to ask you for a short unlock window. ")
        append("They already got ")
        append(usedMinutes)
        append(" minutes of approved time today.\n")
        append("They are asking to unlock it now. Their reason: \"")
        append(reason)
        append("\"\n\n")
        append("Decide PASS if the reason describes something necessary right now ")
        append("(study, work, an urgent message, navigation, a real deadline). ")
        append("Decide HOLD if it is vague, entertainment, scrolling or just a habit.\n")
        append("Reply in Egyptian Arabic, at most two short sentences, and start with the single word PASS or HOLD. ")
        append("If you decide PASS, add one more line that starts with MINUTES: followed by a number from 5 to 15.")
    }

    private fun call(model: String, apiKey: String, prompt: String): String {
        val body = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.4)
                    put("maxOutputTokens", 256)
                }
            )
        }

        val url = URL(ENDPOINT + model + ":generateContent?key=" + apiKey)
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.doOutput = true
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            if (code !in 200..299) {
                throw IllegalStateException("HTTP " + code + ": " + text.take(140))
            }
            val json = JSONObject(text)
            val candidates = json.optJSONArray("candidates")
                ?: throw IllegalStateException("رد غير متوقع من Gemini")
            if (candidates.length() == 0) throw IllegalStateException("Gemini رجع رد فاضي")
            return candidates.getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
                .trim()
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(answer: String): Verdict {
        val upper = answer.uppercase()
        val startsPass = upper.trimStart().startsWith("PASS")
        val pass = startsPass || (upper.contains("PASS") && !upper.contains("HOLD"))
        val found = Regex("MINUTES\\s*:?\\s*(\\d{1,2})").find(upper)
        val minutes = found?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(5, 15) ?: 5
        return Verdict(pass, minutes, answer, "Gemini")
    }

    /** قواعد محلية بسيطة، وبتقول للمستخدم إنها قواعد مش AI. */
    private fun rules(reason: String, note: String): Verdict {
        val words = reason.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        val pass = words >= 4
        val header = if (pass) "PASS" else "HOLD"
        val body = if (pass) {
            "تمام، خد خمس دقايق وارجع كمّل."
        } else {
            "السبب مش واضح كفاية. اقفل التطبيق وارجع له بعدين."
        }
        val message = header + " — " + body + "\n\n(شغال بقواعد محلية مش Gemini: " + note + ")"
        return Verdict(pass, 5, message, "rules")
    }
}
