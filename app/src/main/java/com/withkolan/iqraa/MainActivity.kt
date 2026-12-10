package com.withkolan.iqraa

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.MimeTypeMap
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import java.io.ByteArrayInputStream
import java.util.Locale
import org.json.JSONObject
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Iqraa als Android-App.
 *
 * Die komplette Web-App (assets/index.html) läuft in einer WebView. Damit sie sich wie im Browser verhält
 * (IndexedDB, sichere Umgebung, Offline-Speicher), wird sie unter einer virtuellen https-Adresse ausgeliefert:
 * https://appassets.androidplatform.net/assets/index.html
 * Alle Dateien dort kommen direkt aus dem App-Paket (assets/) — ohne Netzwerk.
 *
 * Die Seite spricht über das Objekt `IqraaNative` mit dieser Klasse (siehe [NativeBridge]):
 *   saveBegin / saveChunk / saveEnd / saveAbort   → „Speichern unter“-Dialog von Android
 *   setSystemBars                                 → Farben der Status- und Navigationsleiste
 * und Android ruft bei der Zurück-Taste `window.iqraaBack()` der Seite auf.
 */
class MainActivity : Activity() {

    companion object {
        /** Virtuelle Adresse der App-Dateien. Gleicher Ursprung = gleicher Speicher bei jedem Start. */
        const val APP_HOST = "appassets.androidplatform.net"
        const val START_URL = "https://$APP_HOST/assets/index.html"

        private const val REQ_OPEN_FILES = 1001
        private const val REQ_SAVE_FILE = 1002

        /**
         * Diese Audio-Server ruft die App stellvertretend für die Seite ab und erlaubt der Seite den Zugriff
         * (CORS). So kann die Seite Rezitationen speichern, ohne Proxy auf einem eigenen Server.
         */
        private val AUDIO_HOSTS = setOf("everyayah.com", "audio.qurancdn.com")
        private const val DL_MARK = "iqraa_dl"
        private const val REQ_NOTIF = 1003
    }

    private lateinit var root: FrameLayout
    private lateinit var webView: WebView

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    @Volatile private var saveStream: OutputStream? = null
    private var lastBackPress = 0L
    private var backCallback: OnBackInvokedCallback? = null

    // ─────────────────────────────────────────────────────────────────────────────────────────
    // Start
    // ─────────────────────────────────────────────────────────────────────────────────────────

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        root = FrameLayout(this)
        root.setBackgroundColor(Color.parseColor("#F2ECE0"))
        // Platz für Statusleiste, Navigationsleiste und Tastatur lassen
        root.setOnApplyWindowInsetsListener { v, insets -> applyInsets(v, insets) }

        webView = WebView(this)
        webView.setBackgroundColor(Color.TRANSPARENT)
        root.addView(
            webView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        setContentView(root)

        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            // Nur in Debug-Builds: Seite in Chrome unter chrome://inspect untersuchbar
            WebView.setWebContentsDebuggingEnabled(true)
        }

        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true                 // localStorage + IndexedDB
            mediaPlaybackRequiresUserGesture = false // nächster Vers darf automatisch starten
            allowFileAccess = false                  // file:// wird nicht gebraucht
            allowContentAccess = true
            setSupportZoom(false)
            builtInZoomControls = false
            cacheMode = WebSettings.LOAD_DEFAULT
            // „IqraaTV“: die Seite schaltet dann die Bedienung per Fernbedienung ein
            userAgentString = userAgentString + " IqraaApp/" + appVersion() + (if (isTv()) " IqraaTV" else "")
        }

        webView.webViewClient = AppWebViewClient()
        webView.webChromeClient = AppChromeClient()
        webView.addJavascriptInterface(NativeBridge(), "IqraaNative")

        // Android 13+: Zurück-Geste/-Taste über den neuen Mechanismus; ältere Versionen nutzen onBackPressed()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val cb = OnBackInvokedCallback { handleBack() }
            backCallback = cb
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
        }

        if (isTv()) {
            // Fernseher: WebView bekommt die Tasten der Fernbedienung
            webView.isFocusable = true
            webView.isFocusableInTouchMode = true
            webView.requestFocus()
        }

        askNotificationPermission()
        webView.loadUrl(START_URL)
    }

    // ── Sprachausgabe ──
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val ttsQueue = mutableListOf<Array<Any>>()

    private fun ttsEvent(id: String?, type: String) {
        if (id == null) return
        runOnUiThread {
            webView.evaluateJavascript("window.__iqraaTtsEvent && window.__iqraaTtsEvent(${JSONObject.quote(id)}, '$type')", null)
        }
    }

    private fun ttsSpeak(text: String, lang: String, rate: Float, id: String) {
        if (ttsReady) { ttsDo(text, lang, rate, id); return }
        ttsQueue.add(arrayOf(text, lang, rate, id))
        if (tts != null) return
        tts = TextToSpeech(applicationContext) { status ->
            runOnUiThread {
                ttsReady = status == TextToSpeech.SUCCESS
                val queued = ttsQueue.toList(); ttsQueue.clear()
                if (!ttsReady) {
                    Toast.makeText(this, UiText.get(this, "tts_none"), Toast.LENGTH_LONG).show()
                    queued.forEach { ttsEvent(it[3] as String, "error") }
                    tts = null
                    return@runOnUiThread
                }
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) { ttsEvent(utteranceId, "start") }
                    override fun onDone(utteranceId: String?) { ttsEvent(utteranceId, "end") }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { ttsEvent(utteranceId, "error") }
                    override fun onError(utteranceId: String?, errorCode: Int) { ttsEvent(utteranceId, "error") }
                    override fun onStop(utteranceId: String?, interrupted: Boolean) { ttsEvent(utteranceId, "error") }
                })
                queued.forEach { ttsDo(it[0] as String, it[1] as String, it[2] as Float, it[3] as String) }
            }
        }
    }

    private fun ttsDo(text: String, lang: String, rate: Float, id: String) {
        val engine = tts ?: run { ttsEvent(id, "error"); return }
        val locale = Locale.forLanguageTag(lang.ifBlank { "de-DE" })
        val r = engine.setLanguage(locale)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            Toast.makeText(this, UiText.get(this, "tts_missing") + " (" + locale.getDisplayLanguage(locale) + ")", Toast.LENGTH_LONG).show()
            ttsEvent(id, "error")
            return
        }
        engine.setSpeechRate(rate.coerceIn(0.3f, 2.5f))
        val max = TextToSpeech.getMaxSpeechInputLength() - 1
        engine.speak(if (text.length > max) text.substring(0, max) else text, TextToSpeech.QUEUE_FLUSH, null, id)
    }

    /** Android TV / Google TV (oder Gerät ohne Touchscreen). */
    private fun isTv(): Boolean {
        val ui = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        return ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }

    private fun appVersion(): String = try {
        @Suppress("DEPRECATION")
        packageManager.getPackageInfo(packageName, 0).versionName ?: "1"
    } catch (e: Exception) {
        "1"
    }

    private fun applyInsets(v: View, insets: WindowInsets): WindowInsets {
        val left: Int
        val top: Int
        val right: Int
        val bottom: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
            left = bars.left; top = bars.top; right = bars.right; bottom = bars.bottom
        } else {
            @Suppress("DEPRECATION")
            left = insets.systemWindowInsetLeft
            @Suppress("DEPRECATION")
            top = insets.systemWindowInsetTop
            @Suppress("DEPRECATION")
            right = insets.systemWindowInsetRight
            @Suppress("DEPRECATION")
            bottom = insets.systemWindowInsetBottom
        }
        v.setPadding(left, top, right, bottom)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsets.CONSUMED
        } else {
            @Suppress("DEPRECATION")
            insets.consumeSystemWindowInsets()
        }
    }

    // ─────────────────────────────────────────────────────────────────────────────────────────
    // Seiten laden: App-Dateien aus assets/, Audio mit CORS-Freigabe, Links nach außen
    // ─────────────────────────────────────────────────────────────────────────────────────────

    private inner class AppWebViewClient : WebViewClient() {

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val host = request.url.host ?: return null
            if (host == APP_HOST) return serveAsset(request.url)
            // Nur Downloads der Seite (fetch, mit Marker) laufen über den Stellvertreter. Die Wiedergabe lädt die WebView
            // selbst: eigener Puffer, Range-Anfragen, Weiterleitungen — das ruckelt nicht.
            if (host in AUDIO_HOSTS && request.method == "GET" && request.url.getQueryParameter(DL_MARK) != null) {
                return proxyAudio(request)
            }
            return null
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (request.url.host == APP_HOST) return false
            // Fremde Adressen (z. B. API-Key-Seite) im Browser öffnen, nicht in der App
            try {
                startActivity(Intent(Intent.ACTION_VIEW, request.url))
            } catch (e: ActivityNotFoundException) {
                // kein passendes Programm — nichts tun
            }
            return true
        }

        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
            // WebView-Prozess wurde beendet (z. B. zu wenig Speicher): Fenster neu aufbauen statt abzustürzen
            Toast.makeText(this@MainActivity, UiText.get(this@MainActivity, "restart"), Toast.LENGTH_SHORT).show()
            recreate()
            return true
        }
    }

    private fun serveAsset(uri: Uri): WebResourceResponse {
        var path = (uri.path ?: "/").removePrefix("/assets/").removePrefix("/")
        if (path.isEmpty()) path = "index.html"
        if (path.contains("..")) return notFound()
        return try {
            val stream = assets.open(path)
            val ext = path.substringAfterLast('.', "").lowercase()
            val mime = when (ext) {
                "html", "htm" -> "text/html"
                "js", "mjs" -> "text/javascript"
                "css" -> "text/css"
                "json", "webmanifest" -> "application/json"
                "woff2" -> "font/woff2"
                "woff" -> "font/woff"
                "svg" -> "image/svg+xml"
                "png" -> "image/png"
                "mp3" -> "audio/mpeg"
                else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
            }
            val encoding = if (mime.startsWith("text/") || mime == "application/json") "utf-8" else null
            WebResourceResponse(mime, encoding, 200, "OK", mapOf("Cache-Control" to "no-cache"), stream)
        } catch (e: IOException) {
            notFound()
        }
    }

    private fun notFound() = WebResourceResponse(
        "text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0))
    )

    /**
     * Holt eine Audio-Datei stellvertretend und fügt die CORS-Freigabe hinzu. Range-Anfragen (Spulen/Streaming)
     * werden durchgereicht. Schlägt etwas fehl, lädt die WebView selbst (Verhalten wie im Browser).
     */
    private fun proxyAudio(request: WebResourceRequest): WebResourceResponse? {
        var conn: HttpURLConnection? = null
        return try {
            val target = request.url.buildUpon().clearQuery().apply {
                request.url.queryParameterNames.filter { it != DL_MARK }.forEach { k ->
                    request.url.getQueryParameters(k).forEach { v -> appendQueryParameter(k, v) }
                }
            }.build()
            conn = (URL(target.toString()).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false   // Weiterleitungen nicht stellvertretend folgen
                setRequestProperty("User-Agent", "IqraaApp/" + appVersion())
                request.requestHeaders.entries
                    .firstOrNull { it.key.equals("Range", ignoreCase = true) }
                    ?.let { setRequestProperty("Range", it.value) }
            }
            val code = conn.responseCode
            if (code in 300..399) {
                conn.disconnect()
                return null
            }
            val stream = if (code >= 400) conn.errorStream else conn.inputStream
            if (stream == null) {
                conn.disconnect()
                return null
            }
            val headers = HashMap<String, String>()
            headers["Access-Control-Allow-Origin"] = "*"
            headers["Access-Control-Expose-Headers"] = "Content-Length, Content-Range, Accept-Ranges"
            for (name in listOf("Content-Length", "Content-Range", "Accept-Ranges")) {
                conn.getHeaderField(name)?.let { headers[name] = it }
            }
            val type = (conn.contentType ?: "audio/mpeg").substringBefore(';').trim()
            val reason = conn.responseMessage?.takeIf { it.isNotBlank() } ?: "OK"
            WebResourceResponse(type, null, code, reason, headers, stream)
        } catch (e: IOException) {
            conn?.disconnect()
            null
        }
    }

    // ─────────────────────────────────────────────────────────────────────────────────────────
    // Dialoge, Dateiauswahl
    // ─────────────────────────────────────────────────────────────────────────────────────────

    private inner class AppChromeClient : WebChromeClient() {

        override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
            AlertDialog.Builder(this@MainActivity)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok) { _, _ -> result?.confirm() }
                .setOnCancelListener { result?.cancel() }
                .show()
            return true
        }

        override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
            AlertDialog.Builder(this@MainActivity)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok) { _, _ -> result?.confirm() }
                .setNegativeButton(android.R.string.cancel) { _, _ -> result?.cancel() }
                .setOnCancelListener { result?.cancel() }
                .show()
            return true
        }

        /** `<input type="file">` der Seite (Import der Sicherung): Android-Dateiauswahl, auch mehrere Dateien. */
        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?
        ): Boolean {
            fileCallback?.onReceiveValue(null)
            fileCallback = filePathCallback
            val multiple = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
            }
            return try {
                @Suppress("DEPRECATION")
                startActivityForResult(intent, REQ_OPEN_FILES)
                true
            } catch (e: ActivityNotFoundException) {
                fileCallback = null
                filePathCallback?.onReceiveValue(null)
                false
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_OPEN_FILES -> {
                val cb = fileCallback
                fileCallback = null
                cb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            }
            REQ_SAVE_FILE -> {
                val uri = if (resultCode == RESULT_OK) data?.data else null
                if (uri == null) {
                    notifySaveResult(false)
                    return
                }
                try {
                    saveStream = contentResolver.openOutputStream(uri, "w")
                    notifySaveResult(saveStream != null)
                } catch (e: Exception) {
                    saveStream = null
                    notifySaveResult(false)
                }
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────────────────────
    // Schnittstelle zur Seite
    // ─────────────────────────────────────────────────────────────────────────────────────────

    /** Wird der Seite als `window.IqraaNative` bereitgestellt. Aufrufe kommen auf einem Hintergrund-Thread an. */
    private inner class NativeBridge {

        /** Vorlesen über die Android-Sprachausgabe (die WebView hat keine eigene). Ergebnis kommt über __iqraaTtsEvent. */
        @JavascriptInterface
        fun speak(text: String?, lang: String?, rate: Double, id: String?): Boolean {
            val t = text?.trim().orEmpty()
            val uid = id ?: "u"
            if (t.isEmpty()) return false
            runOnUiThread { ttsSpeak(t, lang ?: "de-DE", rate.toFloat(), uid) }
            return true
        }

        @JavascriptInterface
        fun stopSpeaking() {
            runOnUiThread { try { tts?.stop() } catch (e: Exception) {} }
        }

        /** Sprache der Oberfläche (für Benachrichtigungen und Hinweise der App). */
        @JavascriptInterface
        fun setUiLanguage(lang: String?) {
            UiText.setLanguage(applicationContext, lang ?: "de")
        }

        /** Leseplan-Erinnerung stellen oder abschalten. */
        @JavascriptInterface
        fun setReminder(on: Boolean, hour: Int, minute: Int, title: String?, text: String?) {
            ReminderReceiver.save(applicationContext, on, hour, minute, title ?: "", text ?: "")
            if (on) runOnUiThread { askNotificationPermission() }
        }

        /** Datum (JJJJ-MM-TT), an dem das Tagesziel erreicht ist — dann keine Erinnerung an diesem Tag. Leer = offen. */
        @JavascriptInterface
        fun setReminderDone(date: String?) {
            ReminderReceiver.setDone(applicationContext, date ?: "")
        }

        /** Seite meldet Start/Ende der Wiedergabe: Vordergrund-Dienst an/aus, damit der Ton im Hintergrund weiterläuft. */
        @JavascriptInterface
        fun setPlaying(on: Boolean, title: String?) {
            runOnUiThread { updatePlaybackService(on, title) }
        }

        /** Öffnet „Speichern unter“. Ergebnis kommt als window.__iqraaSaveResult(true|false) zurück. */
        @JavascriptInterface
        fun saveBegin(name: String) {
            runOnUiThread { startSave(name) }
        }

        /** Schreibt ein Stück (Base64) in die gewählte Datei. */
        @JavascriptInterface
        fun saveChunk(base64: String): Boolean {
            val out = saveStream ?: return false
            return try {
                out.write(Base64.decode(base64, Base64.DEFAULT))
                true
            } catch (e: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun saveEnd(): Boolean {
            val out = saveStream ?: return false
            saveStream = null
            return try {
                out.flush()
                out.close()
                true
            } catch (e: IOException) {
                false
            }
        }

        @JavascriptInterface
        fun saveAbort() {
            closeSaveStream()
        }

        /** Farbe der Status-/Navigationsleiste passend zum App-Theme; lightBackground = heller Hintergrund → dunkle Symbole. */
        @JavascriptInterface
        fun setSystemBars(color: String, lightBackground: Boolean) {
            runOnUiThread { applyBars(color, lightBackground) }
        }
    }

    private fun startSave(name: String) {
        closeSaveStream()
        val ext = name.substringAfterLast('.', "").lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mime
            putExtra(Intent.EXTRA_TITLE, name)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_SAVE_FILE)
        } catch (e: ActivityNotFoundException) {
            notifySaveResult(false)
        }
    }

    private fun closeSaveStream() {
        val out = saveStream
        saveStream = null
        try {
            out?.close()
        } catch (e: IOException) {
            // ignorieren
        }
    }

    private fun notifySaveResult(ok: Boolean) {
        webView.evaluateJavascript("window.__iqraaSaveResult && window.__iqraaSaveResult($ok)", null)
    }

    @Suppress("DEPRECATION")
    private fun applyBars(color: String, lightBackground: Boolean) {
        val c = try {
            Color.parseColor(color)
        } catch (e: IllegalArgumentException) {
            return
        }
        root.setBackgroundColor(c)          // sichtbar hinter den Leisten (die App zeichnet bis zum Rand)
        window.statusBarColor = c
        window.navigationBarColor = c
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (lightBackground) mask else 0, mask)
        } else {
            var flags = window.decorView.systemUiVisibility
            val light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            flags = if (lightBackground) flags or light else flags and light.inv()
            window.decorView.systemUiVisibility = flags
        }
    }

    // ─────────────────────────────────────────────────────────────────────────────────────────
    // Zurück-Taste, Lebenszyklus
    // ─────────────────────────────────────────────────────────────────────────────────────────

    /** Erst die Seite fragen (offene Fenster schließen); sonst bei zweimaligem Drücken beenden. */
    private fun handleBack() {
        webView.evaluateJavascript(
            "(function(){try{return !!(window.iqraaBack&&window.iqraaBack());}catch(e){return false;}})()"
        ) { result ->
            if (result == "true") return@evaluateJavascript
            val now = System.currentTimeMillis()
            if (now - lastBackPress < 2000) {
                finish()
            } else {
                lastBackPress = now
                Toast.makeText(this, UiText.get(this, "back_exit"), Toast.LENGTH_SHORT).show()
            }
        }
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        handleBack()     // Android 12 und älter
    }

    private fun updatePlaybackService(on: Boolean, title: String?) {
        val i = Intent(this, PlaybackService::class.java)
        try {
            if (on) {
                i.action = PlaybackService.ACTION_START
                i.putExtra(PlaybackService.EXTRA_TITLE, title ?: "")
                PlaybackService.onStopRequested = {
                    runOnUiThread { webView.evaluateJavascript("window.iqraaStopFromNative && window.iqraaStopFromNative()", null) }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i)
            } else {
                stopService(i)
            }
        } catch (e: Exception) {
            // Dienst nicht startbar (z. B. Einschränkung des Herstellers): Wiedergabe läuft weiter wie bisher
        }
    }

    /** Android 13+: ohne diese Erlaubnis bleibt die Wiedergabe-Benachrichtigung unsichtbar (der Dienst läuft trotzdem). */
    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
        }
    }

    override fun onDestroy() {
        try { tts?.stop(); tts?.shutdown() } catch (e: Exception) {}
        tts = null
        PlaybackService.onStopRequested = null
        try { stopService(Intent(this, PlaybackService::class.java)) } catch (e: Exception) {}
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        }
        closeSaveStream()
        fileCallback?.onReceiveValue(null)
        fileCallback = null
        root.removeAllViews()
        webView.destroy()
        super.onDestroy()
    }
}
