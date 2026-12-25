package com.vayu.aiagent

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.LayoutInflater
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var txtStatus: TextView
    private lateinit var txtLiveHeard: TextView
    private lateinit var btnLangToggle: TextView
    private lateinit var btnVoiceToggle: TextView
    private lateinit var btnSettings: ImageView
    private lateinit var quickChipsRow: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var chatContainer: LinearLayout
    private lateinit var btnVoiceOrb: ImageView
    private lateinit var orbPulseRing: View
    private lateinit var orbGlow: View
    private lateinit var inputCommand: EditText
    private lateinit var btnSendCommand: ImageView

    private lateinit var settingsOverlay: FrameLayout
    private lateinit var inputApiKey: EditText
    private lateinit var splashOverlay: FrameLayout
    private lateinit var splashRing: View
    private lateinit var splashGlow: View
    private lateinit var splashLogo: ImageView
    private lateinit var splashTitle: TextView
    private lateinit var splashSub: TextView

    private lateinit var engine: VayuCommandEngine
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsEnabled = true
    private var isListening = false
    private var pulseAnim: ObjectAnimator? = null
    private val uiHandler = Handler(Looper.getMainLooper())

    private val locales = listOf(
        Pair("EN/HI/MR", "en-IN"),
        Pair("MARATHI", "mr-IN"),
        Pair("HINDI", "hi-IN")
    )
    private var localeIdx = 0

    private val prefs by lazy { getSharedPreferences("vayu_prefs", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        engine = VayuCommandEngine(this)
        tts = TextToSpeech(this, this)

        txtStatus = findViewById(R.id.txtStatus)
        txtLiveHeard = findViewById(R.id.txtLiveHeard)
        btnLangToggle = findViewById(R.id.btnLangToggle)
        btnVoiceToggle = findViewById(R.id.btnVoiceToggle)
        btnSettings = findViewById(R.id.btnSettings)
        quickChipsRow = findViewById(R.id.quickChipsRow)
        chatScroll = findViewById(R.id.chatScroll)
        chatContainer = findViewById(R.id.chatContainer)
        btnVoiceOrb = findViewById(R.id.btnVoiceOrb)
        orbPulseRing = findViewById(R.id.orbPulseRing)
        orbGlow = findViewById(R.id.orbGlow)
        inputCommand = findViewById(R.id.inputCommand)
        btnSendCommand = findViewById(R.id.btnSendCommand)

        settingsOverlay = findViewById(R.id.settingsOverlay)
        inputApiKey = findViewById(R.id.inputApiKey)
        splashOverlay = findViewById(R.id.splashOverlay)
        splashRing = findViewById(R.id.splashRing)
        splashGlow = findViewById(R.id.splashGlow)
        splashLogo = findViewById(R.id.splashLogo)
        splashTitle = findViewById(R.id.splashTitle)
        splashSub = findViewById(R.id.splashSub)

        playSplashAnimation()
        setupQuickChips()
        setupControls()
        requestCorePermissions()

        addVayuMessage(
            "Namaskar! Mi Vayu AI — tuza 0.2s personal voice agent. Apps ughada, call lav, torch on/off, alarm, YouTube, WhatsApp kinva Email sathi orb tap karun bol!",
            "Ready"
        )
    }

    private fun playBootChime() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            val mp = MediaPlayer.create(this, R.raw.vayu_chime) ?: return
            mp.setVolume(0.55f, 0.55f)
            mp.setOnCompletionListener { p -> try { p.release() } catch (_: Exception) {} }
            mp.start()
        } catch (_: Exception) {}
    }

    private fun playSplashAnimation() {
        try {
            playBootChime()
            splashLogo.scaleX = 0.45f
            splashLogo.scaleY = 0.45f
            splashLogo.alpha = 0f
            splashGlow.alpha = 0f
            splashRing.scaleX = 0.55f
            splashRing.scaleY = 0.55f
            splashRing.alpha = 0.9f
            splashTitle.translationY = 24f
            splashTitle.alpha = 0f
            splashSub.translationY = 18f
            splashSub.alpha = 0f

            splashLogo.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(580L).setInterpolator(OvershootInterpolator(1.3f)).start()
            splashGlow.animate().alpha(1f).setDuration(680L).start()
            splashRing.animate().scaleX(1.65f).scaleY(1.65f).alpha(0f)
                .setStartDelay(100L).setDuration(850L).setInterpolator(DecelerateInterpolator()).start()
            splashTitle.animate().alpha(1f).translationY(0f)
                .setStartDelay(200L).setDuration(420L).start()
            splashSub.animate().alpha(1f).translationY(0f)
                .setStartDelay(320L).setDuration(420L).start()

            uiHandler.postDelayed({
                if (!isFinishing) {
                    splashOverlay.animate().alpha(0f).scaleX(1.05f).scaleY(1.05f)
                        .setDuration(320L).withEndAction { splashOverlay.visibility = View.GONE }.start()
                }
            }, 1450L)
        } catch (_: Exception) {
            splashOverlay.visibility = View.GONE
        }
    }

    private fun setupQuickChips() {
        val samples = listOf(
            "Open YouTube",
            "Torch ON",
            "Torch OFF",
            "Battery kiti ahe",
            "Kiti vajle",
            "Set alarm 6:30",
            "Open Settings"
        )
        for (cmd in samples) {
            val chip = TextView(this).apply {
                text = cmd
                setTextColor(0xFFE2E8F0.toInt())
                textSize = 12f
                setBackgroundResource(R.drawable.bg_chip)
                setPadding(30, 14, 30, 14)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.marginEnd = 16
                layoutParams = lp
                setOnClickListener { handleCommand(cmd) }
            }
            quickChipsRow.addView(chip)
        }
    }

    private fun setupControls() {
        btnLangToggle.setOnClickListener {
            localeIdx = (localeIdx + 1) % locales.size
            btnLangToggle.text = locales[localeIdx].first
            Toast.makeText(this, "Voice language: ${locales[localeIdx].first}", Toast.LENGTH_SHORT).show()
        }

        btnVoiceToggle.setOnClickListener {
            ttsEnabled = !ttsEnabled
            btnVoiceToggle.text = if (ttsEnabled) "TTS ON" else "MUTE"
            if (!ttsEnabled) tts?.stop()
        }

        btnSettings.setOnClickListener {
            inputApiKey.setText(prefs.getString("gemini_key", "") ?: "")
            settingsOverlay.visibility = View.VISIBLE
        }

        findViewById<TextView>(R.id.btnCancelSettings).setOnClickListener {
            settingsOverlay.visibility = View.GONE
        }

        findViewById<TextView>(R.id.btnSaveSettings).setOnClickListener {
            val key = inputApiKey.text?.toString()?.trim() ?: ""
            prefs.edit().putString("gemini_key", key).apply()
            settingsOverlay.visibility = View.GONE
            Toast.makeText(this, if (key.isNotEmpty()) "Smart AI Key Saved!" else "API Key Cleared", Toast.LENGTH_SHORT).show()
        }

        findViewById<TextView>(R.id.btnGetFreeKey).setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
            } catch (_: Exception) {}
        }

        btnVoiceOrb.setOnClickListener {
            if (isListening) {
                stopListening()
            } else {
                startVoiceListening()
            }
        }

        btnSendCommand.setOnClickListener { submitTypedCommand() }
        inputCommand.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitTypedCommand()
                true
            } else false
        }
    }

    private fun submitTypedCommand() {
        val text = inputCommand.text?.toString()?.trim() ?: ""
        if (text.isEmpty()) return
        inputCommand.setText("")
        handleCommand(text)
    }

    private fun requestCorePermissions() {
        val needed = arrayOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.CAMERA
        ).filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 2101)
        }
    }

    private fun startVoiceListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 2102)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Speech recognition not available on this device", Toast.LENGTH_SHORT).show()
            return
        }

        tts?.stop()
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListening = true
                txtStatus.text = "LISTENING..."
                txtLiveHeard.text = "Speak now..."
                startOrbPulse()
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                val scale = (1f + (rmsdB.coerceIn(0f, 10f) / 38f))
                btnVoiceOrb.scaleX = scale
                btnVoiceOrb.scaleY = scale
            }

            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                txtStatus.text = "PROCESSING..."
            }

            override fun onError(error: Int) {
                stopListening()
                txtLiveHeard.text = "Didn't catch that. Tap orb and speak again."
            }

            override fun onResults(results: Bundle?) {
                stopListening()
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!heard.isNullOrBlank()) {
                    txtLiveHeard.text = heard
                    handleCommand(heard)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val part = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!part.isNullOrBlank()) txtLiveHeard.text = part
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locales[localeIdx].second)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        speechRecognizer?.startListening(intent)
    }

    private fun stopListening() {
        isListening = false
        txtStatus.text = "INSTANT VOICE AGENT"
        btnVoiceOrb.scaleX = 1f
        btnVoiceOrb.scaleY = 1f
        stopOrbPulse()
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {}
    }

    private fun startOrbPulse() {
        stopOrbPulse()
        pulseAnim = ObjectAnimator.ofPropertyValuesHolder(
            orbPulseRing,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 0.9f, 1.32f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.9f, 1.32f),
            PropertyValuesHolder.ofFloat(View.ALPHA, 0.85f, 0.08f)
        ).apply {
            duration = 850L
            repeatCount = ValueAnimator.INFINITE
            start()
        }
    }

    private fun stopOrbPulse() {
        pulseAnim?.cancel()
        pulseAnim = null
        orbPulseRing.scaleX = 1f
        orbPulseRing.scaleY = 1f
        orbPulseRing.alpha = 0.35f
    }

    private fun handleCommand(text: String) {
        val t0 = System.currentTimeMillis()
        addUserMessage(text)

        val result = engine.execute(text)
        val elapsedSec = String.format(Locale.US, "%.2fs", (System.currentTimeMillis() - t0) / 1000.0)

        if (result.handledOffline) {
            addVayuMessage(result.reply, "$elapsedSec Offline")
            speak(result.reply)
            return
        }

        val apiKey = prefs.getString("gemini_key", "") ?: ""

        // Smart WhatsApp path
        result.needsAiWhatsApp?.let { (phone, instruction) ->
            txtStatus.text = "DRAFTING WHATSAPP..."
            thread {
                val msg = if (apiKey.isNotBlank()) GeminiBrain.draftWhatsApp(apiKey, instruction) else instruction
                val sec = String.format(Locale.US, "%.1fs", (System.currentTimeMillis() - t0) / 1000.0)
                runOnUiThread {
                    txtStatus.text = "INSTANT VOICE AGENT"
                    addVayuMessage("Opening WhatsApp with message:\n\"$msg\"", if (apiKey.isNotBlank()) "$sec AI" else "$sec Fast")
                    speak("WhatsApp message is ready. Tap Send.")
                    engine.openWhatsAppPrefilled(phone, msg)
                }
            }
            return
        }

        // Smart Email path
        result.needsAiEmail?.let { (toEmail, instruction) ->
            txtStatus.text = "DRAFTING EMAIL..."
            thread {
                val (subj, body) = if (apiKey.isNotBlank()) {
                    GeminiBrain.draftEmail(apiKey, instruction)
                } else {
                    Pair("Message from Vayu AI", instruction)
                }
                val sec = String.format(Locale.US, "%.1fs", (System.currentTimeMillis() - t0) / 1000.0)
                runOnUiThread {
                    txtStatus.text = "INSTANT VOICE AGENT"
                    addVayuMessage("Email ready in Gmail:\nSubject: $subj\n\n$body", if (apiKey.isNotBlank()) "$sec AI" else "$sec Fast")
                    speak("Your email is drafted in Gmail.")
                    engine.openEmailPrefilled(toEmail, subj, body)
                }
            }
            return
        }

        // General Smart AI Q&A
        if (apiKey.isBlank()) {
            val hint = "Offline actions (Apps, Calls, Torch, Alarm, YouTube) work instantly! For smart AI answers, tap the gear icon at top-right and add a free Gemini API key."
            addVayuMessage(hint, "Setup AI")
            speak("Tap settings at top right to add your free Gemini API key for smart answers.")
            return
        }

        txtStatus.text = "THINKING..."
        thread {
            val answer = GeminiBrain.ask(
                apiKey,
                "You are Vayu AI, a super-fast personal Indian Android voice assistant. Reply concisely in 1 to 3 clear sentences matching the user's language (Marathi, Hindi, Hinglish, or English). No markdown stars or emojis.",
                text
            )
            val sec = String.format(Locale.US, "%.1fs", (System.currentTimeMillis() - t0) / 1000.0)
            runOnUiThread {
                txtStatus.text = "INSTANT VOICE AGENT"
                val finalAns = answer ?: "Network issue or invalid API key. Please check Settings."
                addVayuMessage(finalAns, "$sec AI")
                speak(finalAns)
            }
        }
    }

    private fun addUserMessage(msg: String) {
        val view = LayoutInflater.from(this).inflate(R.layout.item_chat_user, chatContainer, false)
        view.findViewById<TextView>(R.id.txtUserMsg).text = msg
        chatContainer.addView(view)
        scrollChatToBottom()
    }

    private fun addVayuMessage(msg: String, badge: String) {
        val view = LayoutInflater.from(this).inflate(R.layout.item_chat_vayu, chatContainer, false)
        view.findViewById<TextView>(R.id.txtVayuMsg).text = msg
        view.findViewById<TextView>(R.id.txtVayuBadge).text = badge
        chatContainer.addView(view)
        scrollChatToBottom()
    }

    private fun scrollChatToBottom() {
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun speak(text: String) {
        if (!ttsEnabled) return
        try {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vayu_utterance")
        } catch (_: Exception) {}
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("en", "IN")
            tts?.setSpeechRate(1.08f)
        }
    }

    override fun onDestroy() {
        stopOrbPulse()
        speechRecognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
