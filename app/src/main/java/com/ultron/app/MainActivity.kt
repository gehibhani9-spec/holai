package com.ultron.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.content.pm.PackageManager as PM
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import android.accessibilityservice.AccessibilityService
import android.media.MediaPlayer
import android.provider.Settings
import android.os.Build
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var sr: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var on = false
    private var wanted = false
    private val h = Handler(Looper.getMainLooper())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        web = WebView(this)
        hist = try { JSONArray(getSharedPreferences("u", 0).getString("hist", "[]")) } catch (e: Exception) { JSONArray() }
        setContentView(web)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.addJavascriptInterface(Bridge(), "Android")
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView, u: String) {
                v.evaluateJavascript(assets.open("ultron.js").bufferedReader().readText(), null)
            }
        }
        web.loadUrl("file:///android_asset/index.html")
        tts = TextToSpeech(this) { tts?.language = Locale.US }
        if (!hasMic()) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    private fun hasMic() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(c: Int, p: Array<String>, r: IntArray) {
        if (wanted) start()
    }

    inner class Bridge {
        private val p get() = getSharedPreferences("u", 0)
        @JavascriptInterface fun setListening(w: Boolean) { wanted = w; h.post { if (w) start() else stop() } }
        @JavascriptInterface fun ask(q: String) { askAi(q) }
        @JavascriptInterface fun mic() { h.post { if (hasMic()) { once = true; if (!on) { on = true; mute(true) }; sr?.cancel(); listen() } } }
        @JavascriptInterface fun video(q: String) { makeVideo(q) }
        @JavascriptInterface fun bio() { h.post { bioAuth() } }
        @JavascriptInterface fun kali() { h.post { startKali() } }
        @JavascriptInterface fun openAccess() { h.post { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }
        @JavascriptInterface fun hasPin() = p.getString("pin", null) != null
        @JavascriptInterface fun cfg(): String = JSONObject().put("or", p.getString("or", "")).put("model", p.getString("model", "")).put("el", p.getString("el", "")).put("rep", p.getString("rep", "")).put("vmodel", p.getString("vmodel", "")).toString()
        @JavascriptInterface fun save(o: String, m: String, e: String, r: String, v: String) { p.edit().putString("or", o).putString("model", m).putString("el", e).putString("rep", r).putString("vmodel", v).apply() }
        @JavascriptInterface fun pin(x: String): String {
            val now = System.currentTimeMillis()
            if (now < p.getLong("lock", 0)) return "locked"
            val hs = MessageDigest.getInstance("SHA-256").digest(x.toByteArray()).joinToString("") { "%02x".format(it) }
            val saved = p.getString("pin", null)
            if (saved == null) { p.edit().putString("pin", hs).apply(); return "ok" }
            if (saved == hs) { p.edit().putInt("bad", 0).apply(); return "ok" }
            val b = p.getInt("bad", 0) + 1
            p.edit().putInt("bad", if (b >= 5) 0 else b).putLong("lock", if (b >= 5) now + 300000 else 0).apply()
            return "bad"
        }
    }

    private fun askAi(q: String) {
        Thread {
            val p = getSharedPreferences("u", 0)
            val key = p.getString("or", "") ?: ""
            val reply = try {
                if (key.isEmpty()) "No API key set. Open ADMIN and add your OpenRouter key."
                else {
                    val c = URL("https://openrouter.ai/api/v1/chat/completions").openConnection() as HttpURLConnection
                    c.requestMethod = "POST"; c.doOutput = true
                    c.setRequestProperty("Authorization", "Bearer " + key)
                    c.setRequestProperty("Content-Type", "application/json")
                    val mdl = (p.getString("model", "") ?: "").ifEmpty { "openrouter/free" }
                    val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", "You are Ultron, a fast, loyal personal AI assistant. Be concise. You can see the earlier messages of this conversation, so use them."))
                    synchronized(hist) {
                        hist.put(JSONObject().put("role", "user").put("content", q))
                        while (hist.length() > 12) hist.remove(0)
                        for (k in 0 until hist.length()) msgs.put(hist.get(k))
                    }
                    c.outputStream.write(JSONObject().put("model", mdl).put("messages", msgs).toString().toByteArray())
                    val s = (if (c.responseCode < 400) c.inputStream else c.errorStream).bufferedReader().readText()
                    val j = JSONObject(s)
                    val ch = j.optJSONArray("choices")
                    if (ch != null && ch.length() > 0) ch.getJSONObject(0).getJSONObject("message").getString("content")
                    else "AI error: " + (j.optJSONObject("error")?.optString("message") ?: s.take(200))
                }
            } catch (e: Exception) { "AI error: " + (e.message ?: "unknown") }
            synchronized(hist) {
                if (reply.startsWith("AI error") || reply.startsWith("No API key")) { if (hist.length() > 0) hist.remove(hist.length() - 1) }
                else hist.put(JSONObject().put("role", "assistant").put("content", reply))
                p.edit().putString("hist", hist.toString()).apply()
            }
            h.post { web.evaluateJavascript("ultronReply(" + JSONObject.quote(reply) + ")", null); say(reply.take(300)) }
        }.start()
    }

    private var hist = JSONArray()
    private var once = false
    private var lastSaid = ""
    private var kali = false
    private var pend: String? = null

    private fun bioAuth() {
        val ok = { v: Boolean -> web.evaluateJavascript("ultronBio(" + v + ")", null) }
        if (Build.VERSION.SDK_INT < 28) { ok(true); return }
        val P = android.hardware.biometrics.BiometricPrompt::class.java
        val bp = android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle("ULTRON ADMIN").setSubtitle("Scan to unlock")
            .setNegativeButton("Cancel", mainExecutor) { _, _ -> ok(false) }.build()
        bp.authenticate(android.os.CancellationSignal(), mainExecutor, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) { ok(true) }
            override fun onAuthenticationError(c: Int, m: CharSequence?) { ok(c == 11 || c == 12) }
        })
    }

    private fun tx(cmd: String) {
        try {
            startService(Intent().setClassName("com.termux", "com.termux.app.RunCommandService").setAction("com.termux.RUN_COMMAND")
                .putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
                .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-c", cmd))
                .putExtra("com.termux.RUN_COMMAND_BACKGROUND", true))
        } catch (e: Exception) { say("Termux is not ready. Check the Kali setup guide.") }
    }

    private fun startKali() {
        tx("bash ~/kali/start.sh")
        h.postDelayed({ if (!openApp("vnc")) say("Install a VNC app such as AVNC, then connect to localhost 5900.") }, 10000)
    }

    private fun makeVideo(q: String) {
        Thread {
            val p = getSharedPreferences("u", 0)
            val key = p.getString("rep", "") ?: ""
            val model = (p.getString("vmodel", "") ?: "").ifEmpty { "wavespeedai/wan-2.1-t2v-720p" }
            var out = ""
            try {
                if (key.isEmpty()) throw Exception("Add your Replicate key in ADMIN")
                val c = URL("https://api.replicate.com/v1/models/" + model + "/predictions").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Authorization", "Bearer " + key)
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("Prefer", "wait")
                c.outputStream.write(JSONObject().put("input", JSONObject().put("prompt", q)).toString().toByteArray())
                var j = JSONObject((if (c.responseCode < 400) c.inputStream else c.errorStream).bufferedReader().readText())
                var n = 0
                while (j.optString("status") in listOf("starting", "processing") && n++ < 80) {
                    Thread.sleep(4000)
                    val g = URL(j.getJSONObject("urls").getString("get")).openConnection() as HttpURLConnection
                    g.setRequestProperty("Authorization", "Bearer " + key)
                    j = JSONObject(g.inputStream.bufferedReader().readText())
                }
                if (j.optString("status") != "succeeded") throw Exception(j.optString("detail", j.optString("error", j.optString("status", "failed"))))
                val o = j.get("output")
                out = if (o is JSONArray) o.getString(0) else o.toString()
            } catch (e: Exception) {
                val m = e.message ?: "failed"
                h.post { web.evaluateJavascript("ultronReply(" + JSONObject.quote("Video error: " + m) + ")", null) }
                return@Thread
            }
            h.post { web.evaluateJavascript("ultronVid(" + JSONObject.quote(out) + ")", null); say("Your video is ready, sir.") }
        }.start()
    }

    private fun openApp(n: String): Boolean {
        val pm = packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val a = pm.queryIntentActivities(i, 0).firstOrNull { it.loadLabel(pm).toString().lowercase().contains(n) } ?: return false
        startActivity(pm.getLaunchIntentForPackage(a.activityInfo.packageName) ?: return false)
        return true
    }

    private fun start() {
        if (!hasMic() || on) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { web.evaluateJavascript("ultronLog('NO SPEECH SERVICE FOUND // INSTALL OR ENABLE THE GOOGLE APP')", null); return }
        on = true; mute(true); listen()
    }

    private fun stop() {
        on = false; mute(false)
        sr?.destroy(); sr = null
    }

    // Silences the system beep by muting notification/system streams while listening
    private fun mute(m: Boolean) {
        val a = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val d = if (m) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
        for (s in intArrayOf(AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM))
            try { a.adjustStreamVolume(s, d, 0) } catch (e: Exception) {}
    }

    private fun listen() {
        if (!on) return
        if (tts?.isSpeaking == true || mp?.isPlaying == true) { h.postDelayed({ listen() }, 700); return }
        if (sr == null) { sr = SpeechRecognizer.createSpeechRecognizer(this); sr?.setRecognitionListener(object : RecognitionListener {
            override fun onResults(r: Bundle?) {
                var t = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                val ns = t?.lowercase()?.filter { it.isLetter() || it == ' ' } ?: ""
                if (ns.length > 6 && lastSaid.contains(ns.take(14))) t = null
                val o = once; once = false
                if (t != null) web.evaluateJavascript("ultronLog('HEARD // ' + " + JSONObject.quote(t.uppercase()) + ")", null)
                if (t != null) { if (o) handle(t, true) else handle(t) }
                if (o && !wanted) stop() else h.postDelayed({ listen() }, 300)
            }
            override fun onError(e: Int) {
                if (e != 6 && e != 7) web.evaluateJavascript("ultronLog('MIC ERROR CODE " + e + "')", null)
                val d = if (e == 11 || e == 9 || e == 5 || e == 10) 3000L else 500L
                h.postDelayed({ if (e != 6 && e != 7) { sr?.destroy(); sr = null }; listen() }, d)
            }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(p: Bundle?) {}
            override fun onEvent(t: Int, p: Bundle?) {}
        }) }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        sr?.startListening(i)
    }

    private var mp: MediaPlayer? = null

    private fun say(t: String) {
        lastSaid = t.lowercase().filter { it.isLetter() || it == ' ' }
        val k = getSharedPreferences("u", 0).getString("el", "") ?: ""
        if (k.isEmpty()) { tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "u"); return }
        Thread {
            try {
                val c = URL("https://api.elevenlabs.io/v1/text-to-speech/21m00Tcm4TlvDq8ikWAM").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("xi-api-key", k); c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.write(JSONObject().put("text", t).put("model_id", "eleven_flash_v2_5").toString().toByteArray())
                if (c.responseCode >= 400) throw Exception("el")
                val f = java.io.File(cacheDir, "s.mp3"); f.writeBytes(c.inputStream.readBytes())
                h.post { mp?.release(); mp = MediaPlayer().apply { setDataSource(f.path); prepare(); start() } }
            } catch (e: Exception) { h.post { tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "u") } }
        }.start()
    }

    private val cmds = listOf("open ", "click ", "tap ", "press ", "scroll down", "scroll up", "go back", "go home", "recents", "type ")

    private fun act(c: String): String {
        if (c.startsWith("open ")) { val n = c.removePrefix("open ").trim(); return if (openApp(n)) "Opening " + n else "I could not find " + n }
        val u = UltronService.i ?: return "Phone control is off. Enable it in the admin panel."
        return when {
            c.startsWith("click ") || c.startsWith("tap ") || c.startsWith("press ") -> { val n = c.substringAfter(" ").trim(); if (u.click(n)) "Clicked " + n else "I could not find " + n }
            c == "scroll down" -> { u.scroll(true); "Scrolling down" }
            c == "scroll up" -> { u.scroll(false); "Scrolling up" }
            c == "go back" -> { u.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); "Going back" }
            c == "go home" -> { u.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME); "Going home" }
            c == "recents" -> { u.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS); "Showing recent apps" }
            c.startsWith("type ") -> if (u.type(c.removePrefix("type "))) "Typed" else "No text field is focused"
            else -> "Unknown command"
        }
    }

    private fun chain(s: List<String>, i: Int) {
        if (i >= s.size) return
        val m = act(s[i].trim())
        web.evaluateJavascript("ultronLog('" + m.uppercase().replace("'", "") + "')", null)
        if (i == s.size - 1) say(m)
        h.postDelayed({ chain(s, i + 1) }, 1800)
    }

    private fun handle(text: String, direct: Boolean = false) {
        val l = text.lowercase().trim()
        val log = { m: String -> web.evaluateJavascript("ultronLog('" + m + "')", null) }
        if ("my hacker" in l) { kali = true; say("Present, sir. What shall I do, or which program should I install?"); log("KALI MODE // PRESENT, SIR"); return }
        if (kali) {
            val ok = Regex("[a-z0-9.+-]+")
            when {
                l.startsWith("install ") -> { val pk = l.removePrefix("install ").trim().replace(" ", "-"); if (ok.matches(pk)) { pend = pk; say("Install " + pk + ", sir? Say confirm.") } else say("That package name is not valid."); return }
                l == "confirm" && pend != null -> { tx("sshpass -p kali ssh -o StrictHostKeyChecking=no -p 2222 kali@localhost \"echo kali | sudo -S apt install -y " + pend + "\""); say("Installing " + pend); pend = null; return }
                l.startsWith("open desktop") || l.startsWith("start desktop") -> { startKali(); say("Starting the desktop, sir."); return }
                l.startsWith("shut down") -> { tx("pkill qemu-system-x86_64"); say("Shutting down Kali, sir."); return }
                l.startsWith("stand down") || l == "goodbye" -> { kali = false; pend = null; say("Standing down, sir."); return }
            }
        }
        if ("ultron" !in l && !direct) return
        val c = if ("ultron" in l) l.substringAfter("ultron").trim() else l
        val steps = c.split(" then ")
        when {
            c.isEmpty() -> { say("Yes, sir."); log("WAKE WORD DETECTED // HEY ULTRON") }
            c.startsWith("video ") || c.startsWith("make a video ") -> { val q = c.removePrefix("make a video of ").removePrefix("make a video ").removePrefix("video ").trim(); web.evaluateJavascript("ultronYou(" + JSONObject.quote("video " + q) + ")", null); say("Rendering your video, sir. This can take a few minutes."); makeVideo(q) }
            c.startsWith("imagine ") || c.startsWith("generate image ") -> { val q = c.removePrefix("generate image ").removePrefix("imagine ").trim(); web.evaluateJavascript("ultronImg(" + JSONObject.quote(q) + ")", null); say("Generating, sir.") }
            steps.all { s -> cmds.any { s.trim().startsWith(it) } } -> chain(steps, 0)
            else -> { web.evaluateJavascript("ultronYou(" + JSONObject.quote(c) + ")", null); askAi(c) }
        }
    }

    private var resume = false

    override fun onPause() {
        super.onPause()
        if (on) { resume = true; stop() }
    }

    override fun onResume() {
        super.onResume()
        if (resume && wanted) { resume = false; start() }
    }

    override fun onDestroy() { stop(); tts?.shutdown(); super.onDestroy() }
}
