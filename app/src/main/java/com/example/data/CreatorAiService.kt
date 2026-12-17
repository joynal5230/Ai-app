package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.model.BrandVoiceProfile
import com.example.model.CreatorPlatform
import com.example.model.CreatorTone
import com.example.model.GeneratedContentDraft
import com.example.model.ThumbnailCritiqueResult
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "CreatorAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class CreatorAiService {

    private val contentKitSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Catchy working project title (max 80 chars)"),
            "hook" to Schema.string(description = "Scroll-stopping opening 3-second hook"),
            "script" to Schema.string(description = "Structured beat-by-beat script or thread body"),
            "caption" to Schema.string(description = "Engaging post caption tailored to the platform"),
            "hashtags" to Schema.array(
                items = Schema.string(),
                description = "5 to 10 high-relevance hashtags starting with #"
            ),
            "cta" to Schema.string(description = "Clear call-to-action"),
            "pacingTip" to Schema.string(description = "One concrete visual, framing, or editing tip"),
        )
    )

    private val critiqueSchema = Schema.obj(
        properties = mapOf(
            "hookScore" to Schema.integer(description = "Engagement score from 1 to 100"),
            "headlineSummary" to Schema.string(description = "One-sentence verdict on stopping power"),
            "visualFeedback" to Schema.string(description = "Detailed visual/copy critique and fixes"),
            "improvedHooks" to Schema.array(
                items = Schema.string(),
                description = "3 stronger hook rewrites"
            ),
            "improvedCaption" to Schema.string(description = "Polished caption ready to post"),
            "hashtags" to Schema.array(
                items = Schema.string(),
                description = "5 to 8 relevant hashtags starting with #"
            ),
        )
    )

    private val systemPrompt = content {
        text(
            "You are CreatorMate AI, an elite short-form video strategist, scriptwriter, " +
                "and visual director for modern digital creators. Always write punchy, authentic, " +
                "platform-native copy with zero fluff or generic AI clichés."
        )
    }

    private fun structuredConfig(schema: Schema, level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = schema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryKitModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = structuredConfig(contentKitSchema, ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackKitModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = structuredConfig(contentKitSchema, ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private val primaryCritiqueModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = structuredConfig(critiqueSchema, ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackCritiqueModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = structuredConfig(critiqueSchema, ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun generateContentKit(
        topic: String,
        platform: CreatorPlatform,
        tone: CreatorTone,
        brandVoice: BrandVoiceProfile?,
        onProgressChars: (Int) -> Unit = {},
    ): GeneratedContentDraft {
        val voiceContext = if (brandVoice != null) {
            """
            Creator Niche: ${brandVoice.niche}
            Target Audience: ${brandVoice.audience}
            Brand Voice Style: ${brandVoice.voiceStyle}
            """.trimIndent()
        } else {
            "Creator Niche: General digital creator\nBrand Voice Style: Clear, engaging, practical"
        }

        val promptText = """
            Generate a complete creator content kit for:
            - Topic: $topic
            - Platform: ${platform.label}
            - Tone: ${tone.label}
            $voiceContext

            Requirements:
            - Make the hook immediately stop scrolling in the first 2-3 seconds.
            - Format the script with clear pacing markers (e.g., [0-3s Hook], [3-15s Setup], [15-35s Payoff], [CTA]) or numbered thread beats for X/LinkedIn.
            - Keep hashtags relevant, formatted with '#', max 10 items.
        """.trimIndent()

        val jsonString = runWithFallback(primaryKitModel, fallbackKitModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptText).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onProgressChars(buffer.length)
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }

        val json = JSONObject(jsonString)
        val tagsArray = json.optJSONArray("hashtags")
        val tags = if (tagsArray != null) {
            (0 until tagsArray.length())
                .map { tagsArray.optString(it).trim() }
                .filter { it.isNotBlank() }
                .map { if (it.startsWith("#")) it else "#$it" }
                .take(15)
        } else {
            emptyList()
        }

        return GeneratedContentDraft(
            title = json.optString("title").ifBlank { topic.take(60) },
            topic = topic,
            platform = platform,
            tone = tone,
            hook = json.optString("hook"),
            script = json.optString("script"),
            caption = json.optString("caption"),
            hashtags = tags,
            cta = json.optString("cta"),
            pacingTip = json.optString("pacingTip"),
        )
    }

    suspend fun analyzeThumbnailAndCopy(
        bitmap: Bitmap?,
        draftText: String,
        platform: CreatorPlatform,
        brandVoice: BrandVoiceProfile?,
    ): ThumbnailCritiqueResult {
        val voiceHint = brandVoice?.let {
            "Creator Niche: ${it.niche}. Voice: ${it.voiceStyle}."
        } ?: ""

        val prompt = content {
            if (bitmap != null) {
                image(bitmap)
            }
            text(
                """
                Analyze this creator content for ${platform.label}.
                $voiceHint
                Draft hook/caption provided: "${draftText.ifBlank { "No text provided — critique the visual thumbnail/frame only." }}"

                Score the scroll-stopping hook potential from 1 to 100, give specific visual & framing feedback,
                provide 3 stronger hook rewrites, an improved caption, and 5-8 hashtags.
                """.trimIndent()
            )
        }

        val jsonString = runWithFallback(primaryCritiqueModel, fallbackCritiqueModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Gemini returned an empty critique.")
        }

        val json = JSONObject(jsonString)
        val hooksArray = json.optJSONArray("improvedHooks")
        val hooks = if (hooksArray != null) {
            (0 until hooksArray.length())
                .map { hooksArray.optString(it).trim() }
                .filter { it.isNotBlank() }
        } else {
            emptyList()
        }

        val tagsArray = json.optJSONArray("hashtags")
        val tags = if (tagsArray != null) {
            (0 until tagsArray.length())
                .map { tagsArray.optString(it).trim() }
                .filter { it.isNotBlank() }
                .map { if (it.startsWith("#")) it else "#$it" }
                .take(15)
        } else {
            emptyList()
        }

        return ThumbnailCritiqueResult(
            hookScore = json.optInt("hookScore", 75).coerceIn(1, 100),
            headlineSummary = json.optString("headlineSummary"),
            visualFeedback = json.optString("visualFeedback"),
            improvedHooks = hooks,
            improvedCaption = json.optString("improvedCaption"),
            hashtags = tags,
        )
    }
}
