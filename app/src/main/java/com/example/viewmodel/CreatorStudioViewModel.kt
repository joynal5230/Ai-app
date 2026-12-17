package com.example.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CreatorAiService
import com.example.data.CreatorRepository
import com.example.model.BrandVoiceProfile
import com.example.model.CreatorPlatform
import com.example.model.CreatorProject
import com.example.model.CreatorTone
import com.example.model.GeneratedContentDraft
import com.example.model.ProjectStatus
import com.example.model.ThumbnailCritiqueResult
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface GenerationUiState {
    data object Idle : GenerationUiState
    data object Loading : GenerationUiState
    data class Streaming(val charsReceived: Int) : GenerationUiState
    data class Success(val draft: GeneratedContentDraft) : GenerationUiState
    data class Error(val message: String) : GenerationUiState
}

sealed interface CritiqueUiState {
    data object Idle : CritiqueUiState
    data object Loading : CritiqueUiState
    data class Success(val result: ThumbnailCritiqueResult) : CritiqueUiState
    data class Error(val message: String) : CritiqueUiState
}

class CreatorStudioViewModel(
    private val repository: CreatorRepository,
    private val aiService: CreatorAiService,
    private val currentUserId: String,
) : ViewModel() {

    val projectsState: StateFlow<UiState<List<CreatorProject>>> =
        repository.observeProjects(currentUserId)
            .map<List<CreatorProject>, UiState<List<CreatorProject>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing projects", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load saved projects."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    val brandVoiceState: StateFlow<BrandVoiceProfile?> =
        repository.observeBrandVoice(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing brand voice", firestoreError ?: error)
                emit(null)
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = null
            )

    private val _generationState = MutableStateFlow<GenerationUiState>(GenerationUiState.Idle)
    val generationState: StateFlow<GenerationUiState> = _generationState.asStateFlow()

    private val _critiqueState = MutableStateFlow<CritiqueUiState>(CritiqueUiState.Idle)
    val critiqueState: StateFlow<CritiqueUiState> = _critiqueState.asStateFlow()

    private val _actionMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val actionMessages: SharedFlow<String> = _actionMessages.asSharedFlow()

    fun generateContentKit(
        topic: String,
        platform: CreatorPlatform,
        tone: CreatorTone,
    ) {
        val cleanTopic = topic.trim()
        if (cleanTopic.isEmpty()) {
            _generationState.value = GenerationUiState.Error("Enter a topic or idea first.")
            return
        }
        viewModelScope.launch {
            _generationState.value = GenerationUiState.Loading
            try {
                val draft = aiService.generateContentKit(
                    topic = cleanTopic,
                    platform = platform,
                    tone = tone,
                    brandVoice = brandVoiceState.value,
                    onProgressChars = { count ->
                        _generationState.value = GenerationUiState.Streaming(count)
                    }
                )
                _generationState.value = GenerationUiState.Success(draft)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Content kit generation timed out", e)
                _generationState.value = GenerationUiState.Error(
                    "Generation timed out. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Content kit generation failed", e)
                _generationState.value = GenerationUiState.Error(
                    e.localizedMessage ?: "Could not generate content kit."
                )
            }
        }
    }

    fun analyzeContent(
        bitmap: Bitmap?,
        draftText: String,
        platform: CreatorPlatform,
    ) {
        if (bitmap == null && draftText.isBlank()) {
            _critiqueState.value = CritiqueUiState.Error(
                "Pick a thumbnail image or enter a hook/caption to analyze."
            )
            return
        }
        viewModelScope.launch {
            _critiqueState.value = CritiqueUiState.Loading
            try {
                val result = aiService.analyzeThumbnailAndCopy(
                    bitmap = bitmap,
                    draftText = draftText.trim(),
                    platform = platform,
                    brandVoice = brandVoiceState.value,
                )
                _critiqueState.value = CritiqueUiState.Success(result)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Thumbnail analysis timed out", e)
                _critiqueState.value = CritiqueUiState.Error(
                    "Analysis timed out. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Thumbnail analysis failed", e)
                _critiqueState.value = CritiqueUiState.Error(
                    e.localizedMessage ?: "Could not analyze content."
                )
            }
        }
    }

    fun saveDraftToVault(draft: GeneratedContentDraft) {
        viewModelScope.launch {
            val result = repository.createProject(
                title = draft.title,
                topic = draft.topic,
                platform = draft.platform,
                tone = draft.tone,
                status = ProjectStatus.SCRIPTING,
                hook = draft.hook,
                script = draft.script,
                caption = draft.caption,
                hashtags = draft.hashtags,
                cta = draft.cta,
                thumbnailFeedback = draft.pacingTip,
                pinned = false,
            )
            result.onSuccess {
                _actionMessages.tryEmit("Saved to Creator Vault")
            }.onFailure { err ->
                _actionMessages.tryEmit(err.localizedMessage ?: "Failed to save project")
            }
        }
    }

    fun saveCritiqueToVault(
        critique: ThumbnailCritiqueResult,
        originalTopic: String,
        platform: CreatorPlatform,
    ) {
        viewModelScope.launch {
            val title = originalTopic.trim().ifBlank { "Thumbnail & Hook Audit" }.take(80)
            val result = repository.createProject(
                title = title,
                topic = originalTopic.trim().ifBlank { "Visual & Copy Critique" },
                platform = platform,
                tone = CreatorTone.ENERGETIC,
                status = ProjectStatus.IDEA,
                hook = critique.improvedHooks.firstOrNull().orEmpty(),
                script = critique.improvedHooks.mapIndexed { idx, h -> "${idx + 1}. $h" }
                    .joinToString("\n\n"),
                caption = critique.improvedCaption,
                hashtags = critique.hashtags,
                cta = "",
                thumbnailFeedback = "Score: ${critique.hookScore}/100 — ${critique.headlineSummary}\n\n${critique.visualFeedback}",
                pinned = false,
            )
            result.onSuccess {
                _actionMessages.tryEmit("Critique saved to Vault")
            }.onFailure { err ->
                _actionMessages.tryEmit(err.localizedMessage ?: "Failed to save critique")
            }
        }
    }

    fun createBlankProject(
        title: String,
        topic: String,
        platform: CreatorPlatform,
        tone: CreatorTone,
    ) {
        viewModelScope.launch {
            val result = repository.createProject(
                title = title,
                topic = topic,
                platform = platform,
                tone = tone,
                status = ProjectStatus.IDEA,
            )
            result.onSuccess {
                _actionMessages.tryEmit("Project created")
            }.onFailure { err ->
                _actionMessages.tryEmit(err.localizedMessage ?: "Could not create project")
            }
        }
    }

    fun updateProject(project: CreatorProject) {
        viewModelScope.launch {
            val result = repository.updateProjectContent(
                projectId = project.id,
                title = project.title,
                topic = project.topic,
                platform = project.platformEnum,
                tone = project.toneEnum,
                status = project.statusEnum,
                hook = project.hook,
                script = project.script,
                caption = project.caption,
                hashtags = project.hashtags,
                cta = project.cta,
                thumbnailFeedback = project.thumbnailFeedback,
                pinned = project.pinned,
            )
            result.onSuccess {
                _actionMessages.tryEmit("Project updated")
            }.onFailure { err ->
                _actionMessages.tryEmit(err.localizedMessage ?: "Update failed")
            }
        }
    }

    fun togglePin(project: CreatorProject) {
        viewModelScope.launch {
            val result = repository.updateProjectState(
                projectId = project.id,
                status = project.statusEnum,
                pinned = !project.pinned,
            )
            result.onFailure { err ->
                _actionMessages.tryEmit(err.localizedMessage ?: "Could not update pin")
            }
        }
    }

    fun updateStatus(project: CreatorProject, newStatus: ProjectStatus) {
        viewModelScope.launch {
            val result = repository.updateProjectState(
                projectId = project.id,
                status = newStatus,
                pinned = project.pinned,
            )
            result.onFailure { err ->
                _actionMessages.tryEmit(err.localizedMessage ?: "Could not update status")
            }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            val result = repository.deleteProject(projectId)
            result.onSuccess {
                _actionMessages.tryEmit("Project deleted")
            }.onFailure { err ->
                _actionMessages.tryEmit(err.localizedMessage ?: "Delete failed")
            }
        }
    }

    fun saveBrandVoice(
        niche: String,
        audience: String,
        voiceStyle: String,
        defaultPlatform: CreatorPlatform,
    ) {
        viewModelScope.launch {
            val result = repository.saveBrandVoice(
                niche = niche,
                audience = audience,
                voiceStyle = voiceStyle,
                defaultPlatform = defaultPlatform,
            )
            result.onSuccess {
                _actionMessages.tryEmit("Brand Voice saved")
            }.onFailure { err ->
                _actionMessages.tryEmit(err.localizedMessage ?: "Could not save Brand Voice")
            }
        }
    }

    fun notifyMessage(msg: String) {
        _actionMessages.tryEmit(msg)
    }

    private companion object {
        const val TAG = "CreatorStudioVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
