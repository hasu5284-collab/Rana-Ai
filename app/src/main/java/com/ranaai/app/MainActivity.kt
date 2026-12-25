package com.ranaai.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.widget.*
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.text.InputType
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var messages: LinearLayout
    private lateinit var input: EditText
    private lateinit var scroll: ScrollView
    private lateinit var sendButton: Button
    private var tts: TextToSpeech? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val history = mutableListOf<Pair<String, String>>()
    private val prefs by lazy { getSharedPreferences("rana_settings", MODE_PRIVATE) }
    private val serverUrl: String get() = prefs.getString("server_url", "") ?: ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(10, 20, 40)
        window.navigationBarColor = Color.rgb(10, 20, 40)
        tts = TextToSpeech(this, this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 24, 20, 16)
            setBackgroundColor(Color.rgb(10, 20, 40))
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "✦  Rana AI"
            textSize = 28f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(8, 12, 8, 18)
        }
        val settings = Button(this).apply {
            text = "⚙"
            setOnClickListener { showServerSettings() }
        }
        titleRow.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        titleRow.addView(settings)
        val subtitle = TextView(this).apply {
            text = "আপনার ব্যক্তিগত AI সহকারী"
            textSize = 14f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(4, 0, 4, 18)
        }
        messages = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 14, 14, 14)
            setBackgroundColor(Color.rgb(20, 35, 60))
        }
        scroll = ScrollView(this).apply { addView(messages) }
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        input = EditText(this).apply {
            hint = "এখানে লিখুন…"
            setHintTextColor(Color.LTGRAY)
            setTextColor(Color.WHITE)
            textSize = 16f
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
            setPadding(14, 10, 14, 10)
            setBackgroundColor(Color.rgb(35, 52, 78))
        }
        sendButton = Button(this).apply { text = "পাঠান" }
        val mic = Button(this).apply { text = "🎙" }
        inputRow.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        inputRow.addView(mic)
        inputRow.addView(sendButton)
        root.addView(titleRow)
        root.addView(subtitle)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(inputRow)
        setContentView(root)
        addMessage("Rana AI", "আসসালামু আলাইকুম! আমি Rana AI। লিখে অথবা মাইক্রোফোন চেপে কথা বলুন।")
        sendButton.setOnClickListener { submitText() }
        input.setOnEditorActionListener { _, _, _ -> submitText(); true }
        mic.setOnClickListener { startVoiceInput() }
    }

    private fun addMessage(who: String, text: String) {
        val view = TextView(this).apply {
            this.text = "$who\n$text"
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(12, 10, 12, 10)
            setBackgroundColor(if (who == "আপনি") Color.rgb(38, 75, 110) else Color.rgb(28, 48, 76))
        }
        val lp = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = 12
        messages.addView(view, lp)
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun showServerSettings() {
        val field = EditText(this).apply {
            hint = "https://your-project.pages.dev"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(serverUrl)
        }
        AlertDialog.Builder(this)
            .setTitle("Rana AI সার্ভার সংযোগ")
            .setMessage("Cloudflare Pages সাইটের ঠিকানা দিন। ঠিকানাটি https:// দিয়ে শুরু হতে হবে।")
            .setView(field)
            .setPositiveButton("সংরক্ষণ") { _, _ ->
                val value = field.text.toString().trim().trimEnd('/')
                if (value.startsWith("https://") && !value.contains(" ")) {
                    prefs.edit().putString("server_url", value).apply()
                    addMessage("Rana AI", "সার্ভার ঠিকানা সংরক্ষণ হয়েছে। এখন একটি প্রশ্ন পাঠিয়ে পরীক্ষা করুন।")
                } else {
                    addMessage("Rana AI", "সঠিক HTTPS সার্ভার ঠিকানা দিন।")
                }
            }
            .setNegativeButton("বাতিল", null)
            .show()
    }

    private fun submitText() {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        if (serverUrl.isBlank()) {
            showServerSettings()
            addMessage("Rana AI", "AI চালাতে Cloudflare Pages সার্ভারের ঠিকানা একবার সেট করতে হবে।")
            return
        }
        input.setText("")
        addMessage("আপনি", text)
        sendButton.isEnabled = false
        addMessage("Rana AI", "উত্তর তৈরি হচ্ছে…")
        val loadingIndex = messages.childCount - 1

        thread {
            var reply: String
            try {
                val url = URL("$serverUrl/api/chat")
                val connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 30000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                val payload = JSONObject().apply {
                    put("message", text)
                    val items = JSONArray()
                    history.takeLast(12).forEach { (role, content) ->
                        items.put(JSONObject().put("role", role).put("text", content))
                    }
                    put("history", items)
                }
                connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "{}"
                val result = JSONObject(body)
                if (code in 200..299) {
                    reply = result.optString("answer", "উত্তর পাওয়া যায়নি।")
                    history.add("user" to text)
                    history.add("model" to reply)
                    while (history.size > 12) history.removeAt(0)
                } else {
                    reply = result.optString("error", "সার্ভার থেকে উত্তর পাওয়া যায়নি (HTTP $code)।")
                }
                connection.disconnect()
            } catch (_: Exception) {
                reply = "ইন্টারনেট বা সার্ভারের সঙ্গে সংযোগ হচ্ছে না। নেটওয়ার্ক ও সার্ভার ঠিকানা পরীক্ষা করুন।"
            }
            mainHandler.post {
                if (loadingIndex < messages.childCount) messages.removeViewAt(loadingIndex)
                addMessage("Rana AI", reply)
                tts?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "rana_reply")
                sendButton.isEnabled = true
            }
        }
    }

    private fun startVoiceInput() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            addMessage("Rana AI", "এই ফোনে speech recognition সুবিধা পাওয়া যাচ্ছে না।")
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 41)
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "বলুন…")
        }
        try {
            startActivityForResult(intent, 42)
        } catch (_: Exception) {
            addMessage("Rana AI", "ভয়েস ইনপুট চালু করা যায়নি।")
        }
    }

    @Deprecated("Legacy activity result for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 42 && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                input.setText(spoken)
                submitText()
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("bn", "BD"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.language = Locale.getDefault()
            }
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
