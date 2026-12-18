package com.jarvis.ai.ai

import com.jarvis.ai.data.SecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class AiException(message: String) : Exception(message)
data class AiReply(val text: String, val provider: String)

class AiClient(private val store: SecureStore) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json".toMediaType()

    private fun errMsg(body: String): String =
        try { JSONObject(body).optJSONObject("error")?.optString("message").orEmpty().ifBlank { body.take(150) } }
        catch (e: Exception) { body.take(150) }

    private fun gemini(system: String, history: List<Pair<String, String>>): String {
        val key = store.geminiKey
        if (key.isBlank()) throw AiException("Gemini API key set nahi hai")
        val contents = JSONArray()
        history.forEach { (role, text) ->
            contents.put(
                JSONObject()
                    .put("role", if (role == "user") "user" else "model")
                    .put("parts", JSONArray().put(JSONObject().put("text", text)))
            )
        }
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", contents)
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/${store.geminiModel}:generateContent")
            .header("x-goog-api-key", key)
            .post(body.toString().toRequestBody(jsonType))
            .build()
        return http.newCall(req).execute().use { r ->
            val s = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw AiException("Gemini error ${r.code}: ${errMsg(s)}")
            try {
                val parts = JSONObject(s).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts")
                val sb = StringBuilder()
                for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
                sb.toString().trim().ifBlank { throw AiException("Gemini ne khaali jawab diya") }
            } catch (e: AiException) {
                throw e
            } catch (e: Exception) {
                throw AiException("Gemini ka jawab samajh nahi aaya")
            }
        }
    }

    private fun openai(system: String, history: List<Pair<String, String>>): String {
        val key = store.openaiKey
        if (key.isBlank()) throw AiException("OpenAI API key set nahi hai")
        val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", system))
        history.forEach { (role, text) ->
            msgs.put(JSONObject().put("role", if (role == "user") "user" else "assistant").put("content", text))
        }
        val body = JSONObject().put("model", store.openaiModel).put("messages", msgs)
        val req = Request.Builder()
            .url("https://api.openai.com/v1/chat/completions")
            .header("Authorization", "Bearer $key")
            .post(body.toString().toRequestBody(jsonType))
            .build()
        return http.newCall(req).execute().use { r ->
            val s = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw AiException("OpenAI error ${r.code}: ${errMsg(s)}")
            try {
                JSONObject(s).getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").getString("content").trim()
                    .ifBlank { throw AiException("OpenAI ne khaali jawab diya") }
            } catch (e: AiException) {
                throw e
            } catch (e: Exception) {
                throw AiException("OpenAI ka jawab samajh nahi aaya")
            }
        }
    }

    /** Router: task dekh kar provider chunta hai, fail hone par doosre par fallback. */
    suspend fun chat(system: String, history: List<Pair<String, String>>): AiReply = withContext(Dispatchers.IO) {
        val last = history.lastOrNull()?.second.orEmpty().lowercase()
        val complex = last.length > 180 || listOf(
            "code", "kotlin", "python", "java", "plan", "explain", "solve", "compare",
            "calculate", "reason", "debug", "samjhao", "strategy", "kaise banau"
        ).any { last.contains(it) }
        val order = when (store.mode) {
            "GEMINI" -> listOf("Gemini", "ChatGPT")
            "OPENAI" -> listOf("ChatGPT", "Gemini")
            else -> if (complex) listOf("ChatGPT", "Gemini") else listOf("Gemini", "ChatGPT")
        }
        val errors = mutableListOf<String>()
        for (p in order) {
            try {
                val text = if (p == "Gemini") gemini(system, history) else openai(system, history)
                return@withContext AiReply(text, p)
            } catch (e: Exception) {
                errors.add(e.message ?: "$p fail ho gaya")
            }
        }
        throw AiException(errors.joinToString(" | "))
    }
}
