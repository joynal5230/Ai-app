package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.BrandVoiceProfile
import com.example.model.CreatorPlatform
import com.example.model.CreatorProject
import com.example.model.CreatorTone
import com.example.model.ProjectStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class CreatorRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeProjects(userId: String): Flow<List<CreatorProject>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/projects"
        emitAll(
            db.collection("users").document(userId).collection("projects")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CreatorProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<CreatorProject> { it.pinned }
                            .thenByDescending { it.updatedAt?.seconds ?: 0L }
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeBrandVoice(userId: String): Flow<BrandVoiceProfile?> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/brandVoice/default"
        emitAll(
            db.collection("users").document(userId)
                .collection("brandVoice").document("default")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            BrandVoiceProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createProject(
        title: String,
        topic: String,
        platform: CreatorPlatform,
        tone: CreatorTone,
        status: ProjectStatus = ProjectStatus.IDEA,
        hook: String = "",
        script: String = "",
        caption: String = "",
        hashtags: List<String> = emptyList(),
        cta: String = "",
        thumbnailFeedback: String = "",
        pinned: Boolean = false,
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().ifBlank { "Untitled Project" }.take(120)
            val cleanTopic = topic.trim().ifBlank { cleanTitle }.take(300)
            val cleanTags = hashtags.map { it.trim() }.filter { it.isNotBlank() }.take(15)

            val docRef = db.collection("users").document(uid).collection("projects").document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "topic" to cleanTopic,
                "platform" to platform.name,
                "tone" to tone.name,
                "status" to status.name,
                "hook" to hook.trim().take(400),
                "script" to script.trim().take(8000),
                "caption" to caption.trim().take(2200),
                "hashtags" to cleanTags,
                "cta" to cta.trim().take(300),
                "thumbnailFeedback" to thumbnailFeedback.trim().take(4000),
                "pinned" to pinned,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProjectContent(
        projectId: String,
        title: String,
        topic: String,
        platform: CreatorPlatform,
        tone: CreatorTone,
        status: ProjectStatus,
        hook: String,
        script: String,
        caption: String,
        hashtags: List<String>,
        cta: String,
        thumbnailFeedback: String,
        pinned: Boolean,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank()) { "Project ID must not be blank" }
            val cleanTitle = title.trim().ifBlank { "Untitled Project" }.take(120)
            val cleanTopic = topic.trim().ifBlank { cleanTitle }.take(300)
            val cleanTags = hashtags.map { it.trim() }.filter { it.isNotBlank() }.take(15)

            val docRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "title" to cleanTitle,
                    "topic" to cleanTopic,
                    "platform" to platform.name,
                    "tone" to tone.name,
                    "status" to status.name,
                    "hook" to hook.trim().take(400),
                    "script" to script.trim().take(8000),
                    "caption" to caption.trim().take(2200),
                    "hashtags" to cleanTags,
                    "cta" to cta.trim().take(300),
                    "thumbnailFeedback" to thumbnailFeedback.trim().take(4000),
                    "pinned" to pinned,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProjectState(
        projectId: String,
        status: ProjectStatus,
        pinned: Boolean,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank()) { "Project ID must not be blank" }
            val docRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "status" to status.name,
                    "pinned" to pinned,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProject(projectId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank()) { "Project ID must not be blank" }
            val docRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveBrandVoice(
        niche: String,
        audience: String,
        voiceStyle: String,
        defaultPlatform: CreatorPlatform,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/brandVoice/default"
        return try {
            val uid = requireUserId()
            val cleanNiche = niche.trim().ifBlank { "General Creator" }.take(120)
            val cleanAudience = audience.trim().take(200)
            val cleanStyle = voiceStyle.trim().take(300)

            val docRef = db.collection("users").document(uid)
                .collection("brandVoice").document("default")
            docPath = docRef.path

            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "niche" to cleanNiche,
                        "audience" to cleanAudience,
                        "voiceStyle" to cleanStyle,
                        "defaultPlatform" to defaultPlatform.name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "niche" to cleanNiche,
                        "audience" to cleanAudience,
                        "voiceStyle" to cleanStyle,
                        "defaultPlatform" to defaultPlatform.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }
}
