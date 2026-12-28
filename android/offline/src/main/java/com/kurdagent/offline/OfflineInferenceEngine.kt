package com.kurdagent.offline

import com.thalzeronlabs.llama.ChatMessage
import com.thalzeronlabs.llama.LlamaModel
import com.thalzeronlabs.llama.SessionParams
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.concurrent.Executors

internal data class OfflineTurn(val role: String, val content: String)

/** All inference stays on-device; this module has no network permission or provider API. */
internal class OfflineInferenceEngine {
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var model: LlamaModel? = null
    @Volatile private var loadedFile: String? = null

    fun load(file: File, callback: (Result<Unit>) -> Unit) {
        worker.execute {
            try {
                require(file.isFile && file.extension.equals("gguf", ignoreCase = true)) {
                    "فایلێکی GGUF هەڵبژێرە."
                }
                if (loadedFile != file.canonicalPath) {
                    model?.close()
                    model = runBlocking { LlamaModel.load(file) }
                    loadedFile = file.canonicalPath
                }
                callback(Result.success(Unit))
            } catch (error: Throwable) {
                callback(Result.failure(error))
            }
        }
    }

    fun reply(
        conversation: List<OfflineTurn>,
        onToken: (String) -> Unit,
        callback: (Result<String>) -> Unit,
    ) {
        worker.execute {
            try {
                val activeModel = checkNotNull(model) { "سەرەتا مۆدێل باربکە." }
                val messages = buildList {
                    add(ChatMessage.system(
                        "You are Kurd Offline, a helpful Kurdish-speaking assistant running fully offline on a phone. " +
                            "Answer in the same language as the user, especially Sorani Kurdish. " +
                            "You cannot access the internet, external APIs, or modify the phone's files. Never claim otherwise."
                    ))
                    conversation.takeLast(12).forEach { turn ->
                        val content = turn.content.take(6000)
                        add(if (turn.role == "assistant") ChatMessage.assistant(content) else ChatMessage.user(content))
                    }
                }
                val answer = StringBuilder()
                runBlocking {
                    withTimeout(5 * 60 * 1000L) {
                        activeModel.newSession(SessionParams(contextSize = 2048, batchSize = 128, threads = 2)).use { session ->
                            session.chat(messages, maxTokens = 160, temperature = 0.55f).collect { token ->
                                answer.append(token)
                                onToken(token)
                            }
                        }
                    }
                }
                callback(Result.success(answer.toString()))
            } catch (error: Throwable) {
                val message = if (error is TimeoutCancellationException)
                    "وەڵامدانەوە زۆر خاو بوو؛ مۆدێلێکی بچووکتر بەکاربهێنە."
                else error.message ?: "نەتوانرا وەڵامێک دروست بکرێت."
                callback(Result.failure(IllegalStateException(message, error)))
            }
        }
    }

    fun close() {
        worker.execute { model?.close(); model = null; loadedFile = null }
        worker.shutdown()
    }
}
