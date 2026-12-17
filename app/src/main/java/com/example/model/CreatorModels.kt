package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class CreatorPlatform(val label: String, val shortTag: String) {
    YOUTUBE_SHORTS("YouTube Shorts", "Shorts"),
    TIKTOK("TikTok", "TikTok"),
    INSTAGRAM_REELS("Instagram Reels", "Reels"),
    LINKEDIN("LinkedIn", "LinkedIn"),
    X_THREAD("X Thread", "X");

    companion object {
        fun fromRaw(raw: String?): CreatorPlatform =
            entries.firstOrNull { it.name == raw } ?: YOUTUBE_SHORTS
    }
}

enum class CreatorTone(val label: String) {
    ENERGETIC("Energetic"),
    EDUCATIONAL("Educational"),
    STORYTELLING("Storytelling"),
    CONTRARIAN("Contrarian"),
    MINIMAL("Minimal");

    companion object {
        fun fromRaw(raw: String?): CreatorTone =
            entries.firstOrNull { it.name == raw } ?: ENERGETIC
    }
}

enum class ProjectStatus(val label: String) {
    IDEA("Idea"),
    SCRIPTING("Scripting"),
    READY("Ready"),
    PUBLISHED("Published");

    companion object {
        fun fromRaw(raw: String?): ProjectStatus =
            entries.firstOrNull { it.name == raw } ?: IDEA
    }
}

@Keep
@IgnoreExtraProperties
data class CreatorProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val topic: String = "",
    val platform: String = CreatorPlatform.YOUTUBE_SHORTS.name,
    val tone: String = CreatorTone.ENERGETIC.name,
    val status: String = ProjectStatus.IDEA.name,
    val hook: String = "",
    val script: String = "",
    val caption: String = "",
    val hashtags: List<String> = emptyList(),
    val cta: String = "",
    val thumbnailFeedback: String = "",
    val pinned: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val platformEnum: CreatorPlatform get() = CreatorPlatform.fromRaw(platform)
    val toneEnum: CreatorTone get() = CreatorTone.fromRaw(tone)
    val statusEnum: ProjectStatus get() = ProjectStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class BrandVoiceProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val niche: String = "Tech & Creator Economy",
    val audience: String = "Creators, builders, and curious learners",
    val voiceStyle: String = "Punchy, practical, visual-first storytelling",
    val defaultPlatform: String = CreatorPlatform.YOUTUBE_SHORTS.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val defaultPlatformEnum: CreatorPlatform get() = CreatorPlatform.fromRaw(defaultPlatform)
}

data class GeneratedContentDraft(
    val title: String,
    val topic: String,
    val platform: CreatorPlatform,
    val tone: CreatorTone,
    val hook: String,
    val script: String,
    val caption: String,
    val hashtags: List<String>,
    val cta: String,
    val pacingTip: String,
)

data class ThumbnailCritiqueResult(
    val hookScore: Int,
    val headlineSummary: String,
    val visualFeedback: String,
    val improvedHooks: List<String>,
    val improvedCaption: String,
    val hashtags: List<String>,
)
