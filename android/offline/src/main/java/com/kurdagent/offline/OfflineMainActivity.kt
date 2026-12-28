package com.kurdagent.offline

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class OfflineMainActivity : Activity() {
    private val engine = OfflineInferenceEngine()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val conversation = mutableListOf<OfflineTurn>()
    private lateinit var modelDirectory: File
    private lateinit var conversationView: LinearLayout
    private lateinit var conversationScroll: ScrollView
    private lateinit var modelStatus: TextView
    private lateinit var statusText: TextView
    private lateinit var prompt: EditText
    private lateinit var sendButton: Button
    private var selectedModel: File? = null
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(11, 16, 22)
        window.navigationBarColor = Color.rgb(11, 16, 22)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        modelDirectory = File(filesDir, "models").apply { mkdirs() }
        selectedModel = getPreferences(MODE_PRIVATE).getString("selected_model", null)?.let(::File)?.takeIf { it.isFile }
        buildUi()
        refreshModelLabel()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(18), dp(18), dp(12))
            setBackgroundColor(Color.rgb(11, 16, 22))
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        header.addView(TextView(this).apply {
            text = "یاریدەدەری کوردی"
            setTextColor(Color.rgb(236, 245, 239))
            textSize = 24f
            setTypeface(typeface, Typeface.BOLD)
        })
        header.addView(TextView(this).apply {
            text = "ئۆفلاین · مۆدێلی ناوخۆ · بێ API و بێ کرێ"
            setTextColor(Color.rgb(161, 181, 171))
            textSize = 14f
            setPadding(0, dp(3), 0, dp(14))
        })
        root.addView(header)

        val modelCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(Color.rgb(22, 34, 30), dp(18), Color.rgb(58, 90, 72), dp(1))
        }
        modelStatus = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.rgb(207, 230, 215))
        }
        modelCard.addView(modelStatus)
        val modelButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(0, dp(10), 0, 0)
        }
        val importButton = button("هێنانی مۆدێلی GGUF", Color.rgb(43, 76, 59), Color.WHITE)
        importButton.setOnClickListener { openModelPicker() }
        val loadButton = button("بارکردنی مۆدێل", Color.rgb(155, 231, 181), Color.rgb(15, 31, 22))
        loadButton.setOnClickListener { loadSelectedModel() }
        modelButtons.addView(importButton, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(8) })
        modelButtons.addView(loadButton, LinearLayout.LayoutParams(0, dp(46), 1f))
        modelCard.addView(modelButtons)
        root.addView(modelCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        conversationScroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setPadding(0, dp(2), 0, dp(8))
        }
        conversationView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        conversationScroll.addView(conversationView, FrameLayout.LayoutParams(-1, -2))
        addMessage("assistant", "سڵاو! ئەمە مۆدێلێکی ناوخۆیە. یەکەم جار فایلێکی GGUF هێنە و باریکە؛ دوای ئەوە گفتوگۆکان لەسەر مۆبایلەکەت دەچنە پێش. ئەم وەشانە ئینتەرنێت، API key یان پارەدان بەکارناهێنێت.")
        root.addView(conversationScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        statusText = TextView(this).apply {
            text = "مۆدێل هێشتا بارنەکراوە."
            textSize = 12f
            setTextColor(Color.rgb(143, 166, 154))
            setPadding(dp(4), dp(3), dp(4), dp(5))
        }
        root.addView(statusText)
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.BOTTOM
        }
        prompt = EditText(this).apply {
            hint = "پەیامەکەت بنووسە..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(133, 149, 142))
            textSize = 16f
            minLines = 1
            maxLines = 4
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = rounded(Color.rgb(25, 33, 42), dp(17), Color.rgb(55, 68, 78), dp(1))
        }
        prompt.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) { sendMessage(); true } else false
        }
        sendButton = button("ناردن", Color.rgb(155, 231, 181), Color.rgb(15, 31, 22)).apply {
            setOnClickListener { sendMessage() }
        }
        inputRow.addView(prompt, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        inputRow.addView(sendButton, LinearLayout.LayoutParams(dp(76), dp(52)))
        root.addView(inputRow)
        setContentView(root)
    }

    private fun refreshModelLabel() {
        val model = selectedModel
        modelStatus.text = if (model == null) {
            "مۆدێل هەڵنەبژێردراوە\nفایلێکی GGUF لە storage هێنە؛ model weights لە APK دانانراون."
        } else {
            "مۆدێل: ${model.name}\nپاشەکەوتکراوە لە storage ـی تایبەتی ئەپ."
        }
    }

    private fun openModelPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/octet-stream", "application/x-gguf", "*/*"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_MODEL)
    }

    @Deprecated("Deprecated by Android; retained for the document picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_MODEL || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        statusText.text = "فایلی مۆدێل کۆپی دەکرێتە ناو storage ـی ئەپ..."
        Thread {
            var temp: File? = null
            try {
                var name = ""
                var expectedSize = -1L
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIndex >= 0) name = cursor.getString(nameIndex).orEmpty()
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) expectedSize = cursor.getLong(sizeIndex)
                    }
                }
                name = name.substringAfterLast('/').substringAfterLast('\\').trim()
                require(name.endsWith(".gguf", true)) { "فایلی هەڵبژێرە کە کۆتایی بە .gguf دێت." }
                require(expectedSize != 0L) { "فایلەکە بەتاڵە." }
                val reserve = 64L * 1024 * 1024
                require(StatFs(modelDirectory.absolutePath).availableBytes > reserve + maxOf(0, expectedSize)) {
                    "شوێنی بەتاڵی مۆبایل بەس نییە بۆ کۆپیکردنی مۆدێل."
                }
                temp = File(modelDirectory, ".${UUID.randomUUID()}.part")
                var copied = 0L
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(temp!!).buffered().use { output ->
                        val header = ByteArray(4)
                        var read = 0
                        while (read < header.size) {
                            val count = input.read(header, read, header.size - read)
                            if (count < 0) break
                            read += count
                        }
                        require(read == 4 && String(header, Charsets.US_ASCII) == "GGUF") { "ئەم فایلە GGUFی دروست نییە." }
                        output.write(header)
                        copied = 4
                        val buffer = ByteArray(1024 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            require(StatFs(modelDirectory.absolutePath).availableBytes > count + reserve) { "شوێنی بەتاڵی مۆبایل تەواو بوو." }
                            output.write(buffer, 0, count)
                            copied += count
                        }
                    }
                } ?: throw IllegalStateException("نەتوانرا فایلەکە بخوێندرێتەوە.")
                require(expectedSize < 0 || copied == expectedSize) { "کۆپیکردنی فایلەکە تەواو نەبوو." }
                val destination = File(modelDirectory, "model_${UUID.randomUUID().toString().replace("-", "")}.gguf")
                check(temp!!.renameTo(destination)) { "نەتوانرا مۆدێلەکە پاشەکەوت بکرێت." }
                temp = null
                selectedModel = destination
                getPreferences(MODE_PRIVATE).edit().putString("selected_model", destination.absolutePath).apply()
                mainHandler.post {
                    refreshModelLabel()
                    statusText.text = "مۆدێل هێنرا؛ ئێستا دوگمەی بارکردن دابگرە."
                }
            } catch (error: Throwable) {
                temp?.delete()
                mainHandler.post { statusText.text = error.message ?: "هێنانەناو سەرکەوتوو نەبوو." }
            }
        }.start()
    }

    private fun loadSelectedModel() {
        val file = selectedModel
        if (file == null || !file.isFile) {
            statusText.text = "سەرەتا فایلێکی GGUF هێنە."
            return
        }
        statusText.text = "مۆدێل بار دەکرێت؛ لەوانەیە چەند چرکە بخایەنێت..."
        sendButton.isEnabled = false
        engine.load(file) { result -> mainHandler.post {
            sendButton.isEnabled = true
            result.onSuccess { statusText.text = "مۆدێل ئامادەیە؛ inference لەسەر مۆبایلەکەت دەچێت." }
                .onFailure { statusText.text = it.message ?: "مۆدێل بارنەکرا." }
        } }
    }

    private fun sendMessage() {
        val text = prompt.text.toString().trim()
        if (text.isEmpty() || busy) return
        if (selectedModel == null) {
            statusText.text = "مۆدێل هێنە و باریکە پێش چاتکردن."
            return
        }
        prompt.text.clear()
        conversation += OfflineTurn("user", text)
        addMessage("user", text)
        val answerView = addMessage("assistant", "...")
        val answer = StringBuilder()
        busy = true
        sendButton.isEnabled = false
        statusText.text = "AIی ناوخۆ وەڵام ئامادە دەکات..."
        engine.reply(conversation.toList(), onToken = { token -> mainHandler.post {
            answer.append(token)
            answerView.text = answer.toString()
            conversationScroll.post { conversationScroll.fullScroll(View.FOCUS_DOWN) }
        } }) { result -> mainHandler.post {
            busy = false
            sendButton.isEnabled = true
            result.onSuccess { reply ->
                if (answer.isEmpty()) answerView.text = reply
                conversation += OfflineTurn("assistant", reply)
                statusText.text = "ئۆفلاین چالاکە · هیچ داواکارییەک بۆ دەرەوە نەنێردرا."
            }.onFailure { error ->
                answerView.text = error.message ?: "هەڵەیەک ڕوویدا."
                statusText.text = "هەوڵ بدە مۆدێلێکی بچووکتر باربکەیت."
            }
            conversationScroll.post { conversationScroll.fullScroll(View.FOCUS_DOWN) }
        } }
    }

    private fun addMessage(role: String, content: String): TextView {
        val user = role == "user"
        val bubble = TextView(this).apply {
            text = content
            textSize = 15f
            setTextColor(if (user) Color.rgb(228, 249, 236) else Color.rgb(225, 233, 229))
            setPadding(dp(14), dp(11), dp(14), dp(11))
            gravity = if (user) Gravity.RIGHT else Gravity.RIGHT
            background = rounded(if (user) Color.rgb(35, 71, 51) else Color.rgb(24, 32, 40), dp(16), if (user) Color.rgb(58, 103, 73) else Color.rgb(43, 56, 65), dp(1))
        }
        conversationView.addView(bubble, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(5)
            bottomMargin = dp(5)
        })
        conversationScroll.post { conversationScroll.fullScroll(View.FOCUS_DOWN) }
        return bubble
    }

    private fun button(label: String, fill: Int, text: Int) = Button(this).apply {
        this.text = label
        textSize = 13f
        setTextColor(text)
        isAllCaps = false
        background = rounded(fill, dp(14), fill, 0)
        minHeight = dp(44)
        setPadding(dp(8), 0, dp(8), 0)
    }

    private fun rounded(fill: Int, radius: Int, stroke: Int, width: Int): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = radius.toFloat()
        if (width > 0) setStroke(width, stroke)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        engine.close()
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_MODEL = 7401
    }
}
