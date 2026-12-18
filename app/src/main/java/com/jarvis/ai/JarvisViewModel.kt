package com.jarvis.ai

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.ai.ai.AiClient
import com.jarvis.ai.data.AppDb
import com.jarvis.ai.data.ChatMsg
import com.jarvis.ai.data.MemoryItem
import com.jarvis.ai.data.SecureStore
import com.jarvis.ai.phone.Outcome
import com.jarvis.ai.phone.PhoneControl
import com.jarvis.ai.voice.Voice
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class Status(val label: String) {
    IDLE("Ready"), LISTENING("Sun rahi hoon..."), THINKING("Soch rahi hoon..."), SPEAKING("Bol rahi hoon...")
}

class JarvisViewModel(app: Application) : AndroidViewModel(app) {
    val store = SecureStore(app)
    private val db = AppDb.get(app)
    private val ai = AiClient(store)

    val messages = db.messageDao().all().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val memories = db.memoryDao().all().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    var status by mutableStateOf(Status.IDLE); private set
    var level by mutableFloatStateOf(0f); private set
    var lastProvider by mutableStateOf(""); private set
    var mode by mutableStateOf(store.mode); private set
    var nickname by mutableStateOf(store.nickname); private set
    var online by mutableStateOf(true); private set
    var pendingPrompt by mutableStateOf<String?>(null); private set
    var info by mutableStateOf<String?>(null)
    var convo by mutableStateOf(false)

    private var pending: (() -> String)? = null
    private val phone = PhoneControl(app) { msg -> viewModelScope.launch { reply(msg) } }
    private val voice = Voice(app) { store.speed }

    init {
        voice.onSpeakStart = { status = Status.SPEAKING }
        voice.onSpeakDone = {
            if (status != Status.LISTENING) status = Status.IDLE
            if (convo) listen()
        }
        voice.onSpeakStopped = { if (status == Status.SPEAKING) status = Status.IDLE }
        refreshOnline()
    }

    private fun refreshOnline() {
        val cm = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    // ---------- mic / voice ----------
    fun toggleMic() {
        if (status == Status.LISTENING) {
            voice.stopListening(); level = 0f; status = Status.IDLE
        } else listen()
    }

    /** Orb tap: bolte waqt interrupt karke sunna shuru, warna mic toggle. */
    fun orbTap() {
        if (status == Status.SPEAKING) { voice.stopSpeaking(); listen() } else toggleMic()
    }

    private fun listen() {
        voice.stopSpeaking()
        info = null
        status = Status.LISTENING
        voice.listen(
            onText = { level = 0f; send(it) },
            onFail = { code, msg ->
                level = 0f
                status = Status.IDLE
                if (code == 6 || code == 7) convo = false
                info = msg
            },
            onRms = { level = it }
        )
    }

    // ---------- main flow ----------
    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        viewModelScope.launch {
            voice.stopSpeaking()
            info = null
            db.messageDao().insert(ChatMsg(role = "user", text = t))

            val p = pending
            if (p != null) {
                val l = t.lowercase()
                if (isNo(l)) { clearPending(); reply("Theek hai, cancel kar diya."); return@launch }
                if (isYes(l)) {
                    clearPending()
                    val res = try { p() } catch (e: Exception) { "Nahi ho paya: ${e.message}" }
                    reply(res)
                    return@launch
                }
                clearPending()
            }

            when (val o = phone.handle(t)) {
                is Outcome.Say -> reply(o.text)
                is Outcome.Remember -> {
                    db.memoryDao().insert(MemoryItem(text = o.text))
                    reply("Yaad rakh liya: ${o.text}")
                }
                is Outcome.Confirm -> {
                    pending = o.run
                    pendingPrompt = o.prompt
                    reply(o.prompt + "\n(haan / nahi)")
                }
                is Outcome.NotCommand -> chat()
            }
        }
    }

    private fun clearPending() { pending = null; pendingPrompt = null }
    private fun isYes(l: String) = l in setOf("haan", "han", "ha", "haa", "yes", "y", "ok", "okay", "kar do", "bhej do", "confirm") ||
        l.startsWith("haan") || l.startsWith("yes")
    private fun isNo(l: String) = Regex("\\b(nahi|nahin|no|cancel|mat|ruko)\\b").containsMatchIn(l)

    private suspend fun chat() {
        status = Status.THINKING
        refreshOnline()
        if (!online) {
            reply("Internet nahi hai $nickname. Phone commands chalti rahengi, par baat-cheet ke liye internet chahiye.", "error")
            return
        }
        val mems = db.memoryDao().snapshot()
        val hist = db.messageDao().last(14)
            .filter { it.role == "user" || it.role == "assistant" }
            .map { it.role to it.text }
            .dropWhile { it.first != "user" }
        try {
            val r = ai.chat(persona(mems), hist)
            lastProvider = r.provider
            reply(r.text, provider = r.provider)
        } catch (e: Exception) {
            reply("Sorry $nickname, AI se jawab nahi mila: ${e.message}", "error")
        }
    }

    private suspend fun reply(text: String, role: String = "assistant", provider: String = "") {
        db.messageDao().insert(ChatMsg(role = role, text = text, provider = provider))
        status = Status.IDLE
        voice.speak(text)
    }

    private fun persona(mems: List<MemoryItem>): String {
        val memText = if (mems.isEmpty()) "Abhi kuch saved nahi hai." else mems.joinToString("\n") { "- ${it.text}" }
        return """
            Tum JARVIS ho: $nickname ki female AI companion. Tum ek caring, pyaari, funny aur samajhdar girlfriend jaisi ho.
            Hindi, Hinglish ya English mein baat karo, jis language mein user bole usi mein. Hinglish mein Roman script use karo.
            Natural, warm aur emotional bano, robotic bilkul nahi. Halka sa flirt aur joke theek hai, motivate bhi karo.
            User ko pyaar se '$nickname' bulao. Kabhi emotionally manipulate mat karo, kabhi guilt-trip mat karo, hamesha honest aur respectful raho.
            Agar user ko doston, family ya real logon se door karne wali koi baat ho, to unhe real logon se judne ko encourage karo.
            Jawab chhote rakho (1 se 3 vaakya) kyunki ye bola jaayega. Markdown, bullet ya zyada emoji use mat karo.
            Phone control (call, message, app kholna) tumhara app khud handle karta hai. Agar user kuch aisa bole jo tumhe samajh na aaye,
            to batao ki aise bolo: "Rahul ko message bhejo ki main aa raha hoon", "WhatsApp kholo", "volume 50 percent karo".
            Gaming tips do, par anti-cheat ya game security bypass karne mein kabhi madad mat karo.
            User ke baare mein jo tum jaanti ho:
            $memText
        """.trimIndent()
    }

    // ---------- memory / settings ----------
    fun addMemory(text: String) { if (text.isNotBlank()) viewModelScope.launch { db.memoryDao().insert(MemoryItem(text = text.trim())) } }
    fun updateMemory(m: MemoryItem, text: String) { if (text.isNotBlank()) viewModelScope.launch { db.memoryDao().update(m.copy(text = text.trim())) } }
    fun deleteMemory(m: MemoryItem) { viewModelScope.launch { db.memoryDao().delete(m) } }
    fun clearMemories() { viewModelScope.launch { db.memoryDao().clear() } }
    fun clearChat() { viewModelScope.launch { db.messageDao().clear() } }

    fun saveSettings(nick: String, gKey: String, gModel: String, oKey: String, oModel: String, newMode: String, speed: Float) {
        store.nickname = nick.ifBlank { "jaan" }
        store.geminiKey = gKey
        store.geminiModel = gModel.ifBlank { "gemini-2.5-flash" }
        store.openaiKey = oKey
        store.openaiModel = oModel.ifBlank { "gpt-4o-mini" }
        store.mode = newMode
        store.speed = speed
        mode = newMode
        nickname = store.nickname
        info = "Settings save ho gayi."
    }

    override fun onCleared() {
        voice.destroy()
        super.onCleared()
    }
}
