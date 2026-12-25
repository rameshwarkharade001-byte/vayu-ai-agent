package com.vayu.aiagent

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ActionResult(
    val handledOffline: Boolean,
    val reply: String,
    val badge: String = "0.1s Offline",
    val needsAiWhatsApp: Pair<String, String>? = null, // (phoneOrEmpty, rawInstruction)
    val needsAiEmail: Pair<String, String>? = null     // (emailOrEmpty, rawInstruction)
)

class VayuCommandEngine(private val context: Context) {

    private var torchEnabled = false

    private val appAliases = mapOf(
        "insta" to "instagram",
        "yt" to "youtube",
        "wp" to "whatsapp",
        "wa" to "whatsapp",
        "cam" to "camera",
        "calc" to "calculator",
        "playstore" to "play store",
        "mail" to "gmail",
        "bgmi" to "battlegrounds",
        "ff" to "free fire",
        "setting" to "settings",
        "gallery" to "photos"
    )

    fun execute(rawInput: String): ActionResult {
        val text = rawInput.trim()
        val low = text.lowercase(Locale.ROOT)

        // 1. Flashlight / Torch
        if (low.contains("torch") || low.contains("flashlight") || low.contains("flash light") || low.contains("टॉर्च")) {
            val turnOff = low.contains("off") || low.contains("band") || low.contains("बंद") || low.contains("close")
            val target = if (turnOff) false else true
            return toggleTorch(target)
        }

        // 2. Time & Date
        if (low.contains("kiti vajle") || low.contains("what time") || low.contains("time kya") ||
            low == "time" || low.contains("किती वाजले") || low.contains("वेळ")
        ) {
            val fmt = SimpleDateFormat("hh:mm a, EEEE dd MMM", Locale.getDefault())
            return ActionResult(true, "Right now it is ${fmt.format(Date())}.")
        }

        // 3. Battery Status
        if (low.contains("battery") || low.contains("बॅटरी")) {
            val pct = getBatteryPercent()
            return ActionResult(true, "Your battery is at $pct%.")
        }

        // 4. WhatsApp command (Marathi / Hindi / English)
        if (low.contains("whatsapp") || low.contains("व्हॉट्सॲप") || low.contains("व्हाट्सएप")) {
            val contactName = extractTargetName(low, listOf("whatsapp", "व्हॉट्सॲप", "व्हाट्सएप"))
            val phone = if (contactName.isNotBlank()) findContactPhone(contactName) ?: "" else ""
            return ActionResult(
                handledOffline = false,
                reply = "Drafting WhatsApp message...",
                needsAiWhatsApp = Pair(phone, text)
            )
        }

        // 5. Email / Gmail command
        if (low.contains("email") || low.contains("gmail") || low.contains("mail") ||
            low.contains("ईमेल") || low.contains("मेल")
        ) {
            if (low.startsWith("open gmail") || low.contains("gmail ughad") || low.contains("gmail khol")) {
                return launchAppByName("gmail")
            }
            val emailAddr = Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""").find(text)?.value ?: ""
            return ActionResult(
                handledOffline = false,
                reply = "Drafting email...",
                needsAiEmail = Pair(emailAddr, text)
            )
        }

        // 6. YouTube Direct Search / Play
        if ((low.contains("youtube") || low.contains("यूट्यूब")) &&
            (low.contains("play") || low.contains("search") || low.contains("var") ||
                low.contains("par") || low.contains("lav") || low.contains("chalao") || low.contains("लाव"))
        ) {
            val q = text.replace(Regex("""(?i)\b(on|in|youtube|var|par|play|search|lav|chalao|chalav|video|यूट्यूब|वर|लाव)\b"""), " ")
                .replace(Regex("""\s+"""), " ").trim()
            if (q.isNotBlank()) {
                return openYouTubeSearch(q)
            }
        }

        // 7. Alarm & Timer
        if (low.contains("alarm") || low.contains("अलार्म")) {
            return setQuickAlarm(low)
        }
        if (low.contains("timer") || low.contains("टायमर")) {
            return setQuickTimer(low)
        }

        // 8. Direct Call (Phone number or Contact)
        if (low.startsWith("call ") || low.contains(" call ") || low.endsWith(" call") ||
            low.contains("call lav") || low.contains("phone kar") || low.contains("phone lav") ||
            low.contains("कॉल") || low.contains("फोन कर") || low.startsWith("dial ")
        ) {
            return handleCallCommand(text, low)
        }

        // 9. Open / Launch any App
        if (low.startsWith("open ") || low.startsWith("launch ") || low.startsWith("start ") ||
            low.contains("ughad") || low.contains("khol") || low.contains("chalav") ||
            low.contains("उघड") || low.contains("ओपन") || low.contains("खोल")
        ) {
            val appQuery = text.replace(
                Regex("""(?i)\b(open|launch|start|app|kar|karo|ughad|khol|chalav|chalao|उघड|ओपन|कर|खोल|ॲप)\b"""),
                " "
            ).replace(Regex("""\s+"""), " ").trim()
            if (appQuery.isNotBlank()) {
                return launchAppByName(appQuery)
            }
        }

        // 10. Google Search explicit
        if (low.startsWith("google ") || low.startsWith("search ") || low.contains("google kar")) {
            val q = text.replace(Regex("""(?i)\b(google|search|kar|karo|for)\b"""), " ")
                .replace(Regex("""\s+"""), " ").trim()
            if (q.isNotBlank()) {
                return openGoogleSearch(q)
            }
        }

        // Fallback to Layer 2 Smart AI
        return ActionResult(handledOffline = false, reply = "")
    }

    private fun toggleTorch(enable: Boolean): ActionResult {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val camId = cm.cameraIdList.firstOrNull() ?: return ActionResult(true, "No flashlight found on this phone.")
            cm.setTorchMode(camId, enable)
            torchEnabled = enable
            ActionResult(true, if (enable) "Flashlight turned ON." else "Flashlight turned OFF.")
        } catch (_: Exception) {
            ActionResult(true, "Could not toggle flashlight. Check camera permission.")
        }
    }

    private fun getBatteryPercent(): Int {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        return if (level >= 0 && scale > 0) (level * 100) / scale else 0
    }

    private fun handleCallCommand(raw: String, low: String): ActionResult {
        val digits = Regex("""\+?\d[\d\s-]{6,}""").find(raw)?.value?.replace(Regex("""[\s-]"""), "")
        if (!digits.isNullOrBlank()) {
            return placeCall(digits, digits)
        }
        val name = extractTargetName(low, listOf("call", "phone", "dial", "कॉल", "फोन"))
        if (name.isBlank()) {
            return ActionResult(true, "Tell me who to call — for example, 'Call Rahul' or 'Aai la call lav'.")
        }
        val phone = findContactPhone(name)
        return if (phone != null) {
            placeCall(phone, name.replaceFirstChar { it.uppercase() })
        } else {
            ActionResult(true, "Contact '$name' not found. Make sure Contacts permission is allowed.")
        }
    }

    private fun placeCall(number: String, displayName: String): ActionResult {
        val hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
        return try {
            val intent = Intent(action, Uri.parse("tel:$number")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            val verb = if (hasCallPerm) "Calling" else "Opening dialer for"
            ActionResult(true, "$verb $displayName ($number).")
        } catch (_: Exception) {
            ActionResult(true, "Unable to place call right now.")
        }
    }

    private fun findContactPhone(queryName: String): String? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        ) return null
        val target = queryName.trim().lowercase(Locale.ROOT)
        var bestPhone: String? = null
        try {
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                null
            )
            cursor?.use { c ->
                val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (c.moveToNext()) {
                    val cname = c.getString(nameIdx)?.lowercase(Locale.ROOT) ?: continue
                    val num = c.getString(numIdx)?.replace(Regex("""[\s()-]"""), "") ?: continue
                    if (cname == target) return num
                    if (cname.contains(target) && bestPhone == null) bestPhone = num
                }
            }
        } catch (_: Exception) {}
        return bestPhone
    }

    private fun extractTargetName(low: String, triggerWords: List<String>): String {
        var cleaned = low
        for (w in triggerWords) cleaned = cleaned.replace(w, " ")
        cleaned = cleaned.replace(
            Regex("""\b(la|ko|to|kar|karo|lav|lagao|message|msg|send|ki|that|bol|sang|please|plz|ला|को|कर|लाव|मेसेज|पाठव)\b"""),
            " "
        )
        val firstChunk = cleaned.split(Regex("""\s+(ki|that|saying|bol|sang)\s+""")).firstOrNull() ?: cleaned
        val tokens = firstChunk.trim().split(Regex("""\s+""")).filter { it.length >= 2 }
        return tokens.take(2).joinToString(" ")
    }

    fun launchAppByName(query: String): ActionResult {
        val rawQ = query.trim().lowercase(Locale.ROOT)
        val q = appAliases[rawQ] ?: rawQ
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = pm.queryIntentActivities(mainIntent, 0)

        var exactPkg: String? = null
        var exactLabel: String? = null
        var partialPkg: String? = null
        var partialLabel: String? = null

        for (ri in apps) {
            val label = ri.loadLabel(pm).toString()
            val labelLow = label.lowercase(Locale.ROOT)
            val pkg = ri.activityInfo.packageName
            if (labelLow == q) {
                exactPkg = pkg
                exactLabel = label
                break
            }
            if ((labelLow.contains(q) || q.contains(labelLow)) && partialPkg == null) {
                partialPkg = pkg
                partialLabel = label
            }
        }

        val targetPkg = exactPkg ?: partialPkg
        val targetLabel = exactLabel ?: partialLabel
        if (targetPkg != null) {
            val launch = pm.getLaunchIntentForPackage(targetPkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return ActionResult(true, "Opening $targetLabel.")
            }
        }
        return ActionResult(true, "I couldn't find '$query' installed on your phone.")
    }

    private fun setQuickAlarm(low: String): ActionResult {
        val m = Regex("""(\d{1,2})(?::(\d{2}))?""").find(low)
        var hour = m?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 7
        val min = m?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
        if ((low.contains("pm") || low.contains("sandhyakal") || low.contains("rat")) && hour < 12) {
            hour += 12
        }
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
                putExtra(AlarmClock.EXTRA_MINUTES, min.coerceIn(0, 59))
                putExtra(AlarmClock.EXTRA_MESSAGE, "Vayu AI Alarm")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ActionResult(true, "Setting alarm for %02d:%02d.".format(hour.coerceIn(0, 23), min.coerceIn(0, 59)))
        } catch (_: Exception) {
            ActionResult(true, "Unable to open Clock app for alarm.")
        }
    }

    private fun setQuickTimer(low: String): ActionResult {
        val num = Regex("""(\d+)""").find(low)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 5
        val seconds = if (low.contains("sec")) num else num * 60
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                putExtra(AlarmClock.EXTRA_MESSAGE, "Vayu AI Timer")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            val label = if (low.contains("sec")) "$num seconds" else "$num minutes"
            ActionResult(true, "Starting a $label timer.")
        } catch (_: Exception) {
            ActionResult(true, "Unable to start timer.")
        }
    }

    private fun openYouTubeSearch(query: String): ActionResult {
        return try {
            val enc = URLEncoder.encode(query, "UTF-8")
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$enc")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ActionResult(true, "Opening YouTube for '$query'.")
        } catch (_: Exception) {
            ActionResult(true, "Unable to open YouTube.")
        }
    }

    private fun openGoogleSearch(query: String): ActionResult {
        return try {
            val enc = URLEncoder.encode(query, "UTF-8")
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$enc")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ActionResult(true, "Searching Google for '$query'.")
        } catch (_: Exception) {
            ActionResult(true, "Unable to open browser.")
        }
    }

    fun openWhatsAppPrefilled(phone: String, message: String) {
        val cleanPhone = phone.replace(Regex("""[^\d]"""), "").let {
            if (it.length == 10) "91$it" else it
        }
        val encMsg = URLEncoder.encode(message, "UTF-8")
        val url = if (cleanPhone.isNotBlank()) {
            "https://api.whatsapp.com/send?phone=$cleanPhone&text=$encMsg"
        } else {
            "https://api.whatsapp.com/send?text=$encMsg"
        }
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }

    fun openEmailPrefilled(toEmail: String, subject: String, body: String) {
        try {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:$toEmail")
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }
}
