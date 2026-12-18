package com.jarvis.ai.phone

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.MediaStore
import android.provider.Settings

sealed class Outcome {
    data class Say(val text: String) : Outcome()
    data class Remember(val text: String) : Outcome()
    data class Confirm(val prompt: String, val run: () -> String) : Outcome()
    object NotCommand : Outcome()
}

private sealed class ContactResult {
    data class Found(val name: String, val number: String) : ContactResult()
    data class Many(val labels: List<String>) : ContactResult()
    object None : ContactResult()
    object NoPermission : ContactResult()
}

class PhoneControl(private val ctx: Context, private val onTimerDone: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val ic = RegexOption.IGNORE_CASE

    fun handle(raw: String): Outcome {
        val t = raw.trim()
            .replace(Regex("^(hey |hi |ok |okay )?jarvis[, ]*", ic), "")
            .trim().trimEnd('.', '!', '?')
        val l = t.lowercase()
        if (l.isEmpty()) return Outcome.Say("Haan, boliye?")

        // Memory: "yaad rakhna ki ..."
        Regex("^(?:yaad rakh(?:na|o)?|remember(?: that)?)\\s+(?:ki\\s+)?(.+)$", ic).find(t)?.let {
            return Outcome.Remember(it.groupValues[1].trim())
        }

        // Message: "Rahul ko (whatsapp) message bhejo ki ..."
        Regex(
            "^(.+?)\\s+ko\\s+(whatsapp\\s+)?(?:message|msg|sms|text)\\s+(?:bhejo|bhej do|bhej de|karo|kar do|send karo|send kar do|send)\\s*(?:ki\\s+|ke\\s+)?(.+)$",
            ic
        ).find(t)?.let { m ->
            return composeMessage(
                m.groupValues[1].trim(),
                m.groupValues[3].trim(),
                m.groupValues[2].isNotBlank() || l.contains("whatsapp")
            )
        }

        // Call: "Mummy ko call lagao" / "call Rahul"
        if (Regex("\\bcall\\b").containsMatchIn(l)) {
            val name = Regex("^(.+?)\\s+ko\\s+(?:phone\\s+)?call", ic).find(t)?.groupValues?.get(1)
                ?: Regex("^call\\s+(.+?)(?:\\s+(?:karo|kar do|lagao|laga do))?$", ic).find(t)?.groupValues?.get(1)
            if (name != null) return callContact(name.trim())
        }

        if (l.contains("flashlight") || l.contains("torch")) {
            val on = !(l.contains("off") || l.contains("band") || l.contains("bund"))
            return Outcome.Say(flashlight(on))
        }

        if (l.contains("battery")) return Outcome.Say(batteryInfo())

        if (l.contains("volume") || l.contains("awaaz") || l.contains("awaz")) {
            val n = Regex("(\\d{1,3})").find(l)?.groupValues?.get(1)?.toIntOrNull()
            return Outcome.Say(
                when {
                    n != null -> setVolume(n.coerceIn(0, 100))
                    Regex("badha|increase|\\bup\\b|zyada|tez|\\bhigh\\b").containsMatchIn(l) -> changeVolume(true)
                    Regex("kam|ghata|decrease|\\bdown\\b|\\blow\\b|dheema").containsMatchIn(l) -> changeVolume(false)
                    else -> "Volume kitna rakhoon? Jaise bolo: volume 50 percent karo."
                }
            )
        }

        if (l.contains("alarm")) return Outcome.Say(setAlarm(l))

        if (l.contains("timer")) {
            val n = Regex("(\\d+)").find(l)?.groupValues?.get(1)?.toIntOrNull()
                ?: return Outcome.Say("Kitne minute ka timer? Jaise: 30 minute ka gaming timer.")
            val minutes = if (l.contains("ghant") || l.contains("hour")) n * 60 else n
            return Outcome.Say(startTimer(minutes))
        }

        if (l.contains("camera")) {
            return Outcome.Say(launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "Camera khol diya."))
        }
        if (l.contains("gallery")) {
            return Outcome.Say(
                launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY), "Gallery khol di.")
            )
        }
        if (l.contains("settings")) {
            return Outcome.Say(launch(Intent(Settings.ACTION_SETTINGS), "Settings khol di."))
        }

        val open = Regex("^(?:open|launch|start)\\s+(.+)$", ic).find(t)?.groupValues?.get(1)
            ?: Regex(
                "^(.+?)\\s+(?:kholo|khol do|kholiye|open karo|open kar do|chalao|chala do|chalu karo|launch karo|start karo)$",
                ic
            ).find(t)?.groupValues?.get(1)
        if (open != null) {
            return Outcome.Say(openApp(open.replace(Regex("\\b(app|ko)\\b", ic), "").trim()))
        }

        return Outcome.NotCommand
    }

    // ---------- helpers ----------
    private fun launch(i: Intent, ok: String): String = try {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        ok
    } catch (e: ActivityNotFoundException) {
        "Is kaam ke liye phone mein koi app nahi mila."
    } catch (e: Exception) {
        "Nahi ho paya: ${e.message}"
    }

    private fun installedApps(): List<Pair<String, String>> {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, 0).map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
    }

    private fun openApp(query: String): String {
        val q = query.lowercase().trim()
        if (q.isEmpty()) return "Kaunsa app kholun?"
        val apps = installedApps()
        val alias = mapOf(
            "bgmi" to "com.pubg.imobile",
            "whatsapp" to "com.whatsapp",
            "youtube" to "com.google.android.youtube"
        )
        val hit = alias[q]?.let { p -> apps.firstOrNull { it.second == p } }
            ?: apps.firstOrNull { it.first.lowercase() == q }
            ?: apps.firstOrNull { it.first.lowercase().contains(q) }
            ?: apps.firstOrNull { it.first.length > 2 && q.contains(it.first.lowercase()) }
            ?: return "'$query' naam ka app mujhe phone mein nahi mila."
        val intent = ctx.packageManager.getLaunchIntentForPackage(hit.second)
            ?: return "${hit.first} ko launch nahi kar paayi."
        return launch(intent, "${hit.first} khol rahi hoon.")
    }

    private fun findContact(query: String): ContactResult {
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return ContactResult.NoPermission
        }
        val rows = mutableListOf<Pair<String, String>>()
        ctx.contentResolver.query(
            Phone.CONTENT_URI,
            arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER),
            "${Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$query%"),
            null
        )?.use { c ->
            while (c.moveToNext()) rows.add((c.getString(0) ?: "") to (c.getString(1) ?: ""))
        }
        if (rows.isEmpty()) return ContactResult.None
        val exact = rows.filter { it.first.equals(query, ignoreCase = true) }
        val pool = if (exact.isNotEmpty()) exact else rows
        val unique = pool.distinctBy { it.second.filter(Char::isDigit).takeLast(10) }
        return if (unique.size == 1) ContactResult.Found(unique[0].first, unique[0].second)
        else ContactResult.Many(unique.map { "${it.first} (${it.second})" })
    }

    private fun contactProblem(r: ContactResult, name: String): Outcome? = when (r) {
        is ContactResult.NoPermission ->
            Outcome.Say("Contacts ki permission nahi hai, isliye '$name' ka number nahi dhundh sakti. Settings tab se permission do.")
        is ContactResult.None ->
            Outcome.Say("'$name' naam ka contact nahi mila. Contact mein jis naam se saved hai, wahi bolo.")
        is ContactResult.Many ->
            Outcome.Say("'$name' ke naam se kai contacts mile: ${r.labels.joinToString(", ")}. Poora naam bolo, main galat insaan ko nahi bhejungi.")
        is ContactResult.Found -> null
    }

    private fun callContact(name: String): Outcome {
        val r = findContact(name)
        contactProblem(r, name)?.let { return it }
        r as ContactResult.Found
        return Outcome.Confirm("${r.name} (${r.number}) ko call lagaun?") { startCall(r.number) }
    }

    private fun startCall(number: String): String {
        val granted = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val uri = Uri.fromParts("tel", number, null)
        return launch(
            Intent(if (granted) Intent.ACTION_CALL else Intent.ACTION_DIAL, uri),
            if (granted) "Call laga rahi hoon." else "Dialer khol diya. Call button dabao (Call permission nahi di gayi)."
        )
    }

    private fun composeMessage(name: String, msg: String, wa: Boolean): Outcome {
        val r = findContact(name)
        contactProblem(r, name)?.let { return it }
        r as ContactResult.Found
        val via = if (wa) "WhatsApp" else "SMS"
        val prompt = "To: ${r.name} (${r.number})\nMessage: \"$msg\"\n$via se bhejun?"
        return Outcome.Confirm(prompt) {
            if (wa) {
                var d = r.number.filter(Char::isDigit)
                if (d.length == 11 && d.startsWith("0")) d = d.drop(1)
                if (d.length == 10) d = "91$d"
                launch(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$d?text=${Uri.encode(msg)}")),
                    "WhatsApp chat khul gaya, message likha hua hai. Send button aap dabao."
                )
            } else {
                launch(
                    Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(r.number)}")).putExtra("sms_body", msg),
                    "SMS app khul gaya, message likha hua hai. Send button aap dabao."
                )
            }
        }
    }

    private fun flashlight(on: Boolean): String = try {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        if (id == null) "Is phone mein flashlight nahi mili." else {
            cm.setTorchMode(id, on)
            if (on) "Flashlight on kar di." else "Flashlight off kar di."
        }
    } catch (e: Exception) {
        "Flashlight control nahi ho paayi: ${e.message}"
    }

    private fun batteryInfo(): String {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return "Battery ki jaankari nahi mili."
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        val sb = StringBuilder("Battery $pct% hai")
        sb.append(if (charging) ", charging ho rahi hai." else ".")
        if (temp != Int.MIN_VALUE) sb.append(" Temperature ${temp / 10f} degree Celsius.")
        return sb.toString()
    }

    private fun setVolume(pct: Int): String {
        val am = ctx.getSystemService(AudioManager::class.java)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, max * pct / 100, 0)
        return "Volume $pct percent kar diya."
    }

    private fun changeVolume(up: Boolean): String {
        val am = ctx.getSystemService(AudioManager::class.java)
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val now = am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
        return "Volume ab $now percent hai."
    }

    private fun setAlarm(l: String): String {
        val m = Regex("(\\d{1,2})(?::(\\d{2}))?").find(l) ?: return "Alarm kitne baje ka lagaun? Jaise: subah 6 baje alarm laga do."
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifBlank { "0" }.toInt()
        val pm = l.contains("pm") || l.contains("shaam") || l.contains("dopahar") || l.contains("raat")
        if (pm && h < 12) h += 12
        if (l.contains("raat") && h == 12) h = 0
        if ((l.contains("subah") || Regex("\\bam\\b").containsMatchIn(l)) && h == 12) h = 0
        if (h !in 0..23 || min !in 0..59) return "Ye time sahi nahi lag raha. Dobara bolo."
        val i = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, h)
            .putExtra(AlarmClock.EXTRA_MINUTES, min)
            .putExtra(AlarmClock.EXTRA_MESSAGE, "JARVIS")
        return launch(i, "Clock app mein ${"%02d:%02d".format(h, min)} ka alarm khul gaya. Ek baar check kar lena.")
    }

    private fun startTimer(minutes: Int): String {
        if (minutes <= 0) return "Timer ka time sahi nahi hai."
        main.postDelayed({ onTimerDone("$minutes minute ka timer khatam ho gaya. Thoda break le lo!") }, minutes * 60_000L)
        return "$minutes minute ka timer shuru. App khula rakhna, band hone par timer bhi ruk jayega."
    }
}
