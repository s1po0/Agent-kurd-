package com.kurdagent.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.io.File

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar
    private var localAiBridge: LocalAiBridge? = null
    private var pendingGgufCallbackId: String? = null
    private var pendingHermesApiKey: String? = null
    private var pendingHermesCallbackId: String? = null
    private var awaitingHermesPermissionSettings = false

    override fun onResume() {
        super.onResume()
        val prefs = getSharedPreferences("kurd_agent_background", MODE_PRIVATE)
        val downloadActive = prefs.getBoolean("model_download_active", false)
        val hermesPrefs = getSharedPreferences("kurd_agent_hermes", MODE_PRIVATE)
        val hermesActive = hermesPrefs.getBoolean("runtime_active", false)
        if (!downloadActive && !hermesActive) stopService(Intent(this, OAuthKeepAliveService::class.java))
        if (hermesActive) {
            val service = Intent(this, OAuthKeepAliveService::class.java)
                .putExtra(OAuthKeepAliveService.EXTRA_HERMES_RUNTIME, true)
            try { startForegroundService(service) } catch (_: Exception) { }
            hermesPrefs.getString("api_key", null)?.let { key ->
                localAiBridge?.runTermuxHermesScript("start", key)
            }
        }
        if (awaitingHermesPermissionSettings) {
            awaitingHermesPermissionSettings = false
            val key = pendingHermesApiKey
            val callbackId = pendingHermesCallbackId
            pendingHermesApiKey = null
            pendingHermesCallbackId = null
            if (key != null && callbackId != null) {
                if (checkSelfPermission("com.termux.permission.RUN_COMMAND") == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    localAiBridge?.runTermuxHermesScript("install", key, callbackId)
                } else {
                    reportHermesPermissionError(callbackId, "مۆڵەتی RUN_COMMAND هێشتا چالاک نەکراوە. App info ـی Kurd Agent → Permissions → Additional permissions بپشکنە؛ هەروەها لە Termux → Settings → Allow external apps چالاک بکە.")
                }
            }
        }
    }

    fun setupHermesRuntime(apiKey: String, callbackId: String) {
        val bridge = localAiBridge
        if (bridge == null) {
            window.decorView.post { webView.evaluateJavascript("window.onKurdLocalAiResult('$callbackId',${org.json.JSONObject.quote(org.json.JSONObject().put("ok", false).put("error", "Android bridge ئامادە نییە.").toString())})", null) }
            return
        }
        try {
            packageManager.getPackageInfo("com.termux", 0)
        } catch (_: Exception) {
            bridge.openTermuxInstallPage(callbackId)
            return
        }
        val permission = "com.termux.permission.RUN_COMMAND"
        if (checkSelfPermission(permission) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingHermesApiKey = apiKey
            pendingHermesCallbackId = callbackId
            requestPermissions(arrayOf(permission), REQUEST_TERMUX_RUN_COMMAND)
            return
        }
        bridge.runTermuxHermesScript("install", apiKey, callbackId)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_TERMUX_RUN_COMMAND) return
        val key = pendingHermesApiKey
        val callbackId = pendingHermesCallbackId
        if (key == null || callbackId == null) return
        if (grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingHermesApiKey = null
            pendingHermesCallbackId = null
            localAiBridge?.runTermuxHermesScript("install", key, callbackId)
        } else {
            showHermesPermissionHelp()
        }
    }

    private fun showHermesPermissionHelp() {
        val message = "Android لە هەندێک ئامێر داوای مۆڵەت نیشان نادات. لە App info ـی Kurd Agent → Permissions → Additional permissions، مۆڵەتی Run commands in Termux environment چالاک بکە. هەروەها لە Termux → Settings → Allow external apps چالاک بێت.\n\nئەگەر مۆڵەتەکە لە لیستدا نەبوو، لە کۆمپیوتەرەکەت بە ADB ئەم فرمانە جێبەجێ بکە:\nadb shell pm grant com.kurdagent.app com.termux.permission.RUN_COMMAND"
        AlertDialog.Builder(this)
            .setTitle("مۆڵەتی Termux پێویستە")
            .setMessage(message)
            .setPositiveButton("کردنەوەی App settings") { _, _ ->
                awaitingHermesPermissionSettings = true
                try {
                    startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:$packageName")
                    })
                } catch (_: Exception) {
                    awaitingHermesPermissionSettings = false
                    pendingHermesCallbackId?.let { callbackId ->
                        pendingHermesApiKey = null
                        pendingHermesCallbackId = null
                        reportHermesPermissionError(callbackId, message)
                    }
                }
            }
            .setNegativeButton("دواتر") { _, _ ->
                val callbackId = pendingHermesCallbackId
                pendingHermesApiKey = null
                pendingHermesCallbackId = null
                if (callbackId != null) reportHermesPermissionError(callbackId, "مۆڵەتی RUN_COMMAND پێویستە بۆ بەردەوامبوونی دامەزراندنی runtime.")
            }
            .show()
    }

    private fun reportHermesPermissionError(callbackId: String, message: String) {
        val error = org.json.JSONObject().put("ok", false).put("error", message).toString()
        webView.evaluateJavascript("window.onKurdLocalAiResult('$callbackId',${org.json.JSONObject.quote(error)})", null)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.statusBarColor = Color.rgb(10, 14, 20)
        window.navigationBarColor = Color.rgb(10, 14, 20)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.rgb(10, 14, 20)) }
        webView = WebView(this).apply {
            setBackgroundColor(Color.rgb(10, 14, 20))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val uri = request.url
                    if (uri.host == "127.0.0.1" && uri.port == 8000) return false
                    return openExternal(uri)
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    this@MainActivity.progress.progress = newProgress
                    this@MainActivity.progress.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
                }
            }
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(169, 229, 191))
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(31, 42, 52))
        }
        root.addView(webView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.addView(progress, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 3))
        setContentView(root)

        try {
            val modelDirectory = File(filesDir, "kurd-agent/data/models").apply { mkdirs() }
            localAiBridge = LocalAiBridge(this, webView, modelDirectory)
            webView.addJavascriptInterface(localAiBridge!!, "KurdLocalAI")
            copyWebAssets()
            if (!Python.isStarted()) Python.start(AndroidPlatform(applicationContext))
            Python.getInstance().getModule("android_server").callAttr(
                "start_server", filesDir.absolutePath, BuildConfig.HF_OAUTH_CLIENT_ID
            )
            webView.postDelayed({ webView.loadUrl("http://127.0.0.1:8000/") }, 250)
        } catch (error: Exception) {
            Toast.makeText(this, "Kurd Agent startup failed: ${error.message}", Toast.LENGTH_LONG).show()
            setContentView(TextView(this).apply {
                text = "Kurd Agent could not start\\n\\n${error.message}\\n\\nTap to retry"
                setTextColor(Color.WHITE)
                textSize = 16f
                gravity = Gravity.CENTER
                setPadding(28, 28, 28, 28)
                setBackgroundColor(Color.rgb(10, 14, 20))
                setOnClickListener { recreate() }
            })
        }
    }

    fun openGgufPicker(callbackId: String) {
        if (pendingGgufCallbackId != null) {
            localAiBridge?.finishGgufImport(callbackId, "A file picker is already open.")
            return
        }
        pendingGgufCallbackId = callbackId
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/octet-stream", "application/x-gguf", "*/*"))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivityForResult(intent, REQUEST_GGUF)
        } catch (error: Exception) {
            pendingGgufCallbackId = null
            localAiBridge?.finishGgufImport(callbackId, error.message ?: "Could not open phone storage.")
        }
    }

    private fun copyWebAssets() {
        val target = File(filesDir, "kurd-agent/www")
        target.mkdirs()
        assets.list("www").orEmpty().forEach { name ->
            val output = File(target, name).outputStream()
            assets.open("www/$name").use { input -> output.use { input.copyTo(it) } }
        }
    }

    private fun openExternal(uri: Uri): Boolean {
        return try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
            true
        } catch (_: Exception) {
            true
        }
    }

    @Deprecated("Deprecated by Android; retained for document-picker compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_GGUF) return
        val callbackId = pendingGgufCallbackId ?: return
        pendingGgufCallbackId = null
        val uri = if (resultCode == RESULT_OK) data?.data else null
        if (uri == null) localAiBridge?.cancelGgufImport(callbackId)
        else localAiBridge?.importGguf(uri, callbackId)
    }

    @Deprecated("Deprecated by Android; retained for back navigation compatibility")
    override fun onBackPressed() {
        if (this::webView.isInitialized && webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        localAiBridge?.close()
        if (this::webView.isInitialized) webView.destroy()
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_GGUF = 8201
        private const val REQUEST_TERMUX_RUN_COMMAND = 8202
    }
}
