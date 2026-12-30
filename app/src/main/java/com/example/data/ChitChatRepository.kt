package com.example.data

import com.example.crypto.E2eeCryptoManager
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ChitChatRepository(
  private val db: FirebaseFirestore,
  private val crypto: E2eeCryptoManager,
) {
  private val auth = Firebase.auth

  private fun requireUserId(): String {
    return auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in before accessing Firestore.")
  }

  fun localKeyFingerprint(uid: String): String {
    val pubKey = crypto.getOrCreatePublicKeyBase64(uid)
    return crypto.computeFingerprint(pubKey)
  }

  fun isOwnerUser(user: FirebaseUser? = auth.currentUser): Boolean {
    return user?.email.equals(OWNER_ADMIN_EMAIL, ignoreCase = true) && user?.isEmailVerified == true
  }

  suspend fun ensureUserProvisioned(user: FirebaseUser): Result<Unit> {
    val uid = user.uid
    val dirPath = "user_directory/$uid"
    val privPath = "user_private/$uid"
    return try {
      val currentUid = requireUserId()
      check(currentUid == uid) { "Authenticated user mismatch." }
      val publicKey = crypto.getOrCreatePublicKeyBase64(uid)
      val displayName = sanitizeDisplayName(user.displayName, user.email)
      val handle = sanitizeHandle(user.email, uid)
      val photoUrl = user.photoUrl?.toString()?.take(500)
      val email = (user.email ?: "").trim().take(254)

      val dirRef = db.collection("user_directory").document(uid)
      val dirSnap = dirRef.get().await()
      if (!dirSnap.exists()) {
        val dirPayload = mutableMapOf<String, Any?>(
          "uid" to uid,
          "displayName" to displayName,
          "handle" to handle,
          "photoUrl" to photoUrl,
          "publicKey" to publicKey,
          "statusText" to "Available",
          "suspended" to false,
          "online" to true,
          "lastSeenAt" to FieldValue.serverTimestamp(),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }
        dirRef.set(dirPayload).await()
      } else {
        val existingPubKey = dirSnap.getString("publicKey")
        val updates = mutableMapOf<String, Any>(
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (existingPubKey != publicKey) {
          updates["publicKey"] = publicKey
        }
        if (updates.size > 1) {
          dirRef.update(updates).await()
        }
      }

      val privRef = db.collection("user_private").document(uid)
      val privSnap = privRef.get().await()
      if (!privSnap.exists() && email.length >= 3) {
        val privPayload = mapOf(
          "uid" to uid,
          "email" to email,
          "displayName" to displayName,
          "suspended" to false,
          "adminPanelEnabled" to false,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        privRef.set(privPayload).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "$dirPath|$privPath")
      Result.failure(e)
    }
  }

  fun observeOwnDirectory(uid: String): Flow<UserDirectory?> = flow {
    val path = "user_directory/$uid"
    emitAll(
      db.collection("user_directory").document(uid)
        .snapshots()
        .map { it.toObject(UserDirectory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error -> logFlowError(error, OperationType.GET, path, uid); throw error }
    )
  }

  fun observeOwnPrivate(uid: String): Flow<UserPrivate?> = flow {
    val path = "user_private/$uid"
    emitAll(
      db.collection("user_private").document(uid)
        .snapshots()
        .map { it.toObject(UserPrivate::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error -> logFlowError(error, OperationType.GET, path, uid); throw error }
    )
  }

  fun observeAppConfig(uid: String): Flow<AppConfig?> = flow {
    val path = "app_config/global"
    emitAll(
      db.collection("app_config").document("global")
        .snapshots()
        .map { it.toObject(AppConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error -> logFlowError(error, OperationType.GET, path, uid); throw error }
    )
  }

  suspend fun updateProfile(
    displayName: String,
    handle: String,
    statusText: String,
  ): Result<Unit> {
    val uid = try {
      requireUserId()
    } catch (e: Exception) {
      return Result.failure(e)
    }
    val dirPath = "user_directory/$uid"
    return try {
      val cleanName = displayName.trim().take(60)
      val cleanHandle = handle.trim().lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9._]"), "")
        .take(40)
      val cleanStatus = statusText.trim().take(120)
      require(cleanName.isNotEmpty()) { "Display name cannot be empty." }
      require(cleanHandle.length >= 2) { "Handle must be at least 2 characters." }

      val batch = db.batch()
      val dirRef = db.collection("user_directory").document(uid)
      val privRef = db.collection("user_private").document(uid)
      batch.update(
        dirRef,
        mapOf(
          "displayName" to cleanName,
          "handle" to cleanHandle,
          "statusText" to cleanStatus,
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      )
      batch.update(
        privRef,
        mapOf(
          "displayName" to cleanName,
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      )
      batch.commit().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, dirPath)
      Result.failure(e)
    }
  }

  suspend fun setPresence(online: Boolean): Result<Unit> {
    val uid = auth.currentUser?.uid ?: return Result.success(Unit)
    return try {
      db.collection("user_directory").document(uid)
        .update(
          mapOf(
            "online" to online,
            "lastSeenAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      Result.success(Unit)
    }
  }

  private fun logFlowError(
    error: Throwable,
    operationType: OperationType,
    path: String,
    uid: String,
  ) {
    val firestoreError = generateSequence(error) { it.cause }
      .filterIsInstance<FirebaseFirestoreException>()
      .firstOrNull()
    if (firestoreError == null && error is CancellationException) return
    val root = firestoreError ?: (error as? Exception) ?: return
    if (auth.currentUser?.uid == uid) {
      handleFirestoreError(root, operationType, path)
    }
  }

  private fun sanitizeDisplayName(displayName: String?, email: String?): String {
    val base = displayName?.trim()?.takeIf { it.isNotEmpty() }
      ?: email?.substringBefore("@")?.takeIf { it.isNotEmpty() }
      ?: "Member"
    return base.take(60)
  }

  private fun sanitizeHandle(email: String?, uid: String): String {
    val raw = email?.substringBefore("@")?.lowercase(Locale.ROOT) ?: uid.take(10).lowercase(Locale.ROOT)
    val cleaned = raw.replace(Regex("[^a-z0-9._]"), "")
    return if (cleaned.length >= 2) cleaned.take(40) else "user${uid.take(6).lowercase(Locale.ROOT)}"
  }
}
