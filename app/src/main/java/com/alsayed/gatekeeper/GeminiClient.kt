package com.alsayed.gatekeeper

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * الـGatekeeper بيتكلم مع Gemini بالمفتاح اللي المستخدم بيدخله في التطبيق.
 * مفيش أي مفتاح مكتوب في الكود: المفتاح بيتحفظ على الجهاز بس.
 * السؤال «أفتحه دلوقتي؟ ولحد امتى؟» مش «أديله دقايق زيادة على حد يومي».
 *
 * من نسخة 1.4 قائمة الموديلات مش مصدر الثقة الوحيد:
 *  - بنجرّب الموديل المحفوظ (لو فيه) وبعده القائمة الثابتة.
 *  - لو كلهم رجعوا «الموديل مش موجود» (404/400)، بنسأل models endpoint عن موديلات
 *    المفتاح ده، بنختار أول موديل بيدعم generateContent (بنفضّل flash)، بنحفظه في
 *    الـPrefs ونستخدمه من بعد كده. فلو Google قفلت موديل تاني، الحارس مش هيتكسر.
 *  - لو لسه فاشل، الرسالة بتقول كود الـHTTP ورسالة الـAPI نفسها، عشان يبان الفرق
 *    بين مفتاح غلط وموديل مقفول.
 */
object GeminiClient {

    /**
     * الموديلات اللي بنجرّبها بالترتيب، الأحدث الشغال الأول.
     * (gemini-1.5-flash اتقفل، و2.0-flash و2.0-flash-lite اتقفلوا 1 يونيو 2026،
     * و2.5-flash بقى deprecated وبيتحوّل لموديل تاني من 1 ديسمبر 2026.)
     */
    val MODELS = listOf(
        "gemini-3.8-flash",
        "gemini-3.5-flash-lite",
        "gemini-3.6-flash"
    )

    private const val BASE = "https://generativelanguage.googleapis.com/v1beta/models"

    data class Verdict(val pass: Boolean, val minutes: Int, val message: String, val source: String)

    /** خطأ راجع من Gemini نفسه: كود الـHTTP + رسالة الـAPI زي ما هي. */
    private class ApiError(val status: Int, val apiMessage: String) :
        Exception("HTTP " + status + ": " + apiMessage) {

        /** هل المشكلة في اسم الموديل (مش في المفتاح ولا في الشبكة)؟ */
        fun isModelProblem(): Boolean {
            if (status == 404) return true
            if (status != 400) return false
            val text = apiMessage.lowercase()
            val mentionsModel = text.contains("model")
            val missing = text.contains("not found") || text.contains("not supported") ||
                text.contains("unsupported") || text.contains("does not exist")
            return mentionsModel && missing
        }

        fun readable(): String = "HTTP " + status + " — " + apiMessage
    }

    fun review(
        context: Context,
        apiKey: String,
        appLabel: String,
        usedMinutes: Int,
        reason: String
    ): Verdict {
        if (apiKey.isBlank()) {
            return rules(reason, "مفيش مفتاح Gemini محفوظ")
        }
        val prompt = buildPrompt(appLabel, usedMinutes, reason)

        // الموديل المحفوظ من نسخة سابقة الأول، وبعده القائمة الثابتة.
        val order = LinkedHashSet<String>()
        val cached = Prefs.modelCache(context)
        if (cached.isNotBlank()) order.add(cached)
        order.addAll(MODELS)

        var lastError = "مفيش رد من الموديل"
        var allModelProblems = true
        var attempts = 0
        for (model in order) {
            attempts++
            try {
                return parse(call(model, apiKey, prompt))
            } catch (e: ApiError) {
                lastError = e.readable()
                if (!e.isModelProblem()) allModelProblems = false
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
                allModelProblems = false
            }
        }

        // كل الموديلات مش موجودة؟ نسأل Google عن موديلات المفتاح ده ونحفظ واحد شغال.
        if (attempts > 0 && allModelProblems) {
            try {
                val discovered = discoverModel(apiKey)
                val answer = call(discovered, apiKey, prompt)
                Prefs.setModelCache(context, discovered)
                return parse(answer)
            } catch (e: ApiError) {
                lastError = e.readable()
            } catch (e: Exception) {
                lastError = "قائمة الموديلات: " + (e.message ?: e.javaClass.simpleName)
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
                    // 1024 مش 256: موديلات Gemini 3 بتفكر قبل ما ترد، والتوكينات دي
                    // بتتحسب من نفس الحد، فحد صغير كان ممكن يقطع الرد نفسه.
                    put("maxOutputTokens", 1024)
                }
            )
        }

        val url = URL(BASE + "/" + model + ":generateContent?key=" + apiKey)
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
            if (code !in 200..299) throw apiError(code, text)
            val json = JSONObject(text)
            val candidates = json.optJSONArray("candidates")
                ?: throw IllegalStateException("رد غير متوقع من Gemini")
            if (candidates.length() == 0) throw IllegalStateException("Gemini رجع رد فاضي")
            // بنجمع كل الأجزاء ما عدا أجزاء التفكير (thought) اللي بعض الموديلات بترجّعها.
            val parts = candidates.getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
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

    /**
     * بيسأل models endpoint عن موديلات المفتاح ده، وبيرجّع أول موديل بيدعم
     * generateContent (بنفضّل flash العادي على lite وعلى موديلات الصور والصوت).
     */
    private fun discoverModel(apiKey: String): String {
        val url = URL(BASE + "?pageSize=1000&key=" + apiKey)
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 15000
        conn.readTimeout = 20000
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            if (code !in 200..299) throw apiError(code, text)

            val models = JSONObject(text).optJSONArray("models")
                ?: throw IllegalStateException("قائمة الموديلات رجعت فاضية")
            val usable = ArrayList<String>()
            for (i in 0 until models.length()) {
                val item = models.optJSONObject(i) ?: continue
                val name = item.optString("name").removePrefix("models/")
                if (name.isBlank()) continue
                val methods = item.optJSONArray("supportedGenerationMethods")
                var supports = false
                if (methods != null) {
                    for (j in 0 until methods.length()) {
                        if (methods.optString(j) == "generateContent") supports = true
                    }
                }
                if (supports) usable.add(name)
            }
            if (usable.isEmpty()) throw IllegalStateException("مفيش موديل بيدعم generateContent")

            // مش عايزين موديلات الصور والصوت والـembedding: دول مش للشات.
            val notForChat = listOf(
                "image", "tts", "thinking", "live", "computer-use",
                "native-audio", "transcribe", "embedding", "aqa", "learnlm"
            )
            fun chatFlash(name: String): Boolean =
                name.contains("flash") && notForChat.none { name.contains(it) }

            val stable = usable.filter { chatFlash(it) && !it.contains("preview") && !it.contains("exp") }
            val anyFlash = usable.filter { chatFlash(it) }
            val plainFlash = Regex("^gemini-[0-9.]+-flash$")
            return stable.firstOrNull { plainFlash.matches(it) }
                ?: stable.firstOrNull()
                ?: anyFlash.firstOrNull { plainFlash.matches(it) }
                ?: anyFlash.firstOrNull()
                ?: usable.first()
        } finally {
            conn.disconnect()
        }
    }

    private fun apiError(code: Int, text: String): ApiError {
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
        val startsPass = upper.trimStart().startsWith("PASS")
        val pass = startsPass || (upper.contains("PASS") && !upper.contains("HOLD"))
        val found = Regex("MINUTES\\s*:?\\s*(\\d{1,2})").find(upper)
        val minutes = found?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(5, 15) ?: 5
        return Verdict(pass, minutes, answer, "Gemini")
    }

    /** قواعد محلية بسيطة، وبتقول للمستخدم إنها قواعد مش AI وكمان سبب الفشل الحقيقي. */
    private fun rules(reason: String, note: String): Verdict {
        val words = reason.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        val pass = words >= 4
        val header = if (pass) "PASS" else "HOLD"
        val body = if (pass) {
            "تمام، خد خمس دقايق وارجع كمّل."
        } else {
            "السبب مش واضح كفاية. اقفل التطبيق وارجع له بعدين."
        }
        val message = header + " — " + body + "\n\n(شغال بقواعد محلية مش Gemini — " + note + ")"
        return Verdict(pass, 5, message, "rules")
    }
}
