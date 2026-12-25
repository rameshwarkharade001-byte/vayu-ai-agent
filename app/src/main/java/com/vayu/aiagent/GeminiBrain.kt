package com.vayu.aiagent

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object GeminiBrain {

    fun ask(apiKey: String, systemHint: String, userPrompt: String): String? {
        if (apiKey.isBlank()) return null
        return try {
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=$apiKey"
            val conn = URL(endpoint).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 8000
            conn.readTimeout = 10000
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.doOutput = true

            val body = JSONObject().apply {
                put("contents", JSONArray().put(
                    JSONObject().put("parts", JSONArray().put(
                        JSONObject().put("text", "$systemHint\n\nUser: $userPrompt")
                    ))
                ))
            }

            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val resp = stream?.bufferedReader()?.use { it.readText() } ?: return null
            conn.disconnect()

            if (code !in 200..299) return null
            val json = JSONObject(resp)
            val candidates = json.optJSONArray("candidates") ?: return null
            if (candidates.length() == 0) return null
            val parts = candidates.getJSONObject(0)
                .optJSONObject("content")
                ?.optJSONArray("parts") ?: return null
            if (parts.length() == 0) return null
            parts.getJSONObject(0).optString("text", "").trim().ifBlank { null }
        } catch (_: Exception) {
            null
        }
    }

    fun draftEmail(apiKey: String, instruction: String): Pair<String, String> {
        val prompt = """
            Write a short, clear, polite email based on the user's request.
            Match the language the user asked for (English, Marathi, or Hindi).
            Respond strictly in this exact 2-part format:
            SUBJECT: <concise subject line>
            BODY: <ready-to-send email body without placeholders>
        """.trimIndent()
        val raw = ask(apiKey, prompt, instruction)
        if (raw != null) {
            val subj = Regex("""SUBJECT:\s*(.+)""").find(raw)?.groupValues?.getOrNull(1)?.trim()
                ?: "Quick Update"
            val bodyIdx = raw.indexOf("BODY:")
            val body = if (bodyIdx >= 0) raw.substring(bodyIdx + 5).trim() else raw
            return Pair(subj, body)
        }
        return Pair("Message via Vayu AI", instruction)
    }

    fun draftWhatsApp(apiKey: String, instruction: String): String {
        val prompt = """
            Turn the user's voice request into one natural, ready-to-send WhatsApp message.
            Keep it concise (1-2 sentences), match Marathi/Hindi/English as spoken, and return ONLY the message text with no quotes or labels.
        """.trimIndent()
        return ask(apiKey, prompt, instruction) ?: instruction
    }
}
