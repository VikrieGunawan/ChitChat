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

  fun conversationIdFor(uidA: String, uidB: String): String {
    val pair = listOf(uidA, uidB).sorted()
    return "${pair[0]}_${pair[1]}"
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

  fun observeDirectory(uid: String): Flow<List<UserDirectory>> = flow {
    val path = "user_directory"
    emitAll(
      db.collection(path)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(UserDirectory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedBy { it.displayName.lowercase(Locale.ROOT) }
        }
        .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
    )
  }

  fun observeConversations(uid: String): Flow<List<Conversation>> = flow {
    val path = "conversations"
    emitAll(
      db.collection(path)
        .whereArrayContains("participantIds", uid)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.lastMessageAt?.toDate()?.time ?: 0L }
        }
        .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
    )
  }

  fun observeMessages(uid: String, conversationId: String): Flow<List<EncryptedMessage>> = flow {
    val path = "conversations/$conversationId/messages"
    emitAll(
      db.collection("conversations").document(conversationId)
        .collection("messages")
        .whereArrayContains("participantIds", uid)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(EncryptedMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
        }
        .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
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

  fun observeAdmins(uid: String): Flow<List<AdminMember>> = flow {
    val path = "admins"
    emitAll(
      db.collection(path)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(AdminMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedBy { it.displayName.lowercase(Locale.ROOT) }
        }
        .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
    )
  }

  fun observeAllPrivateUsers(uid: String): Flow<List<UserPrivate>> = flow {
    val path = "user_private"
    emitAll(
      db.collection(path)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(UserPrivate::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedBy { it.displayName.lowercase(Locale.ROOT) }
        }
        .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
    )
  }

  fun observeAllConversationsForAdmin(uid: String): Flow<List<Conversation>> = flow {
    val path = "conversations"
    emitAll(
      db.collection(path)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
        .catch { error -> logFlowError(error, OperationType.LIST, path, uid); throw error }
    )
  }

  suspend fun checkAdminStatus(uid: String): Boolean {
    if (isOwnerUser()) return true
    return try {
      db.collection("admins").document(uid).get().await().exists()
    } catch (_: Exception) {
      false
    }
  }

  suspend fun getPeerDirectory(peerUid: String): UserDirectory? {
    return try {
      db.collection("user_directory").document(peerUid).get().await()
        .toObject(UserDirectory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    } catch (_: Exception) {
      null
    }
  }

  fun decryptMessage(myUid: String, message: EncryptedMessage): DecryptedMessage {
    val peerKey = if (message.senderId == myUid) message.recipientPublicKey else message.senderPublicKey
    val result = crypto.decryptMessage(
      myUid = myUid,
      peerPublicKeyBase64 = peerKey,
      ciphertextBase64 = message.ciphertext,
      ivBase64 = message.iv,
      associatedData = message.conversationId,
    )
    return DecryptedMessage(
      id = message.id,
      senderId = message.senderId,
      recipientId = message.recipientId,
      text = result.getOrElse { "" },
      createdAt = message.createdAt,
      replyToId = message.replyToId,
      replyToSenderId = message.replyToSenderId,
      reactions = message.reactions,
      decryptionFailed = result.isFailure,
    )
  }

  fun decryptConversationPreview(
    myUid: String,
    conversation: Conversation,
    peerPublicKey: String?,
  ): Pair<String, Boolean> {
    if (conversation.lastCiphertext.isBlank() || conversation.lastIv.isBlank()) {
      return "" to false
    }
    if (peerPublicKey.isNullOrBlank()) {
      return "" to true
    }
    val result = crypto.decryptMessage(
      myUid = myUid,
      peerPublicKeyBase64 = peerPublicKey,
      ciphertextBase64 = conversation.lastCiphertext,
      ivBase64 = conversation.lastIv,
      associatedData = conversation.id,
    )
    return if (result.isSuccess) {
      result.getOrDefault("") to false
    } else {
      "" to true
    }
  }

  suspend fun getOrCreateConversation(peerUid: String): Result<String> {
    var path = "conversations"
    return try {
      val uid = requireUserId()
      require(peerUid.isNotBlank() && peerUid != uid) { "Invalid peer user." }
      val conversationId = conversationIdFor(uid, peerUid)
      val ref = db.collection("conversations").document(conversationId)
      path = ref.path
      val snap = ref.get().await()
      if (!snap.exists()) {
        val payload = mapOf(
          "participantIds" to listOf(uid, peerUid).sorted(),
          "lastCiphertext" to "",
          "lastIv" to "",
          "lastSenderId" to "",
          "lastSenderName" to "",
          "readAtMap" to mapOf(uid to FieldValue.serverTimestamp()),
          "unreadCountMap" to mapOf(uid to 0L, peerUid to 0L),
          "pinnedBy" to emptyList<String>(),
          "archivedBy" to emptyList<String>(),
          "mutedBy" to emptyList<String>(),
          "lastMessageAt" to FieldValue.serverTimestamp(),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        ref.set(payload).await()
      }
      Result.success(conversationId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun sendMessage(
    conversationId: String,
    peer: UserDirectory,
    senderDisplayName: String,
    plaintext: String,
    replyToId: String? = null,
    replyToSenderId: String? = null,
  ): Result<Unit> {
    val trimmed = plaintext.trim()
    if (trimmed.isEmpty()) return Result.success(Unit)
    var path = "conversations/$conversationId/messages"
    return try {
      val uid = requireUserId()
      require(trimmed.length <= 2000) { "Message exceeds maximum length." }
      require(peer.uid.isNotBlank() && peer.uid != uid) { "Invalid recipient." }
      require(peer.publicKey.isNotBlank()) { "Recipient encryption key unavailable." }
      val myPublicKey = crypto.getOrCreatePublicKeyBase64(uid)
      val encrypted = crypto.encryptMessage(
        myUid = uid,
        peerPublicKeyBase64 = peer.publicKey,
        plaintext = trimmed,
        associatedData = conversationId,
      )
      val participants = listOf(uid, peer.uid).sorted()
      val convRef = db.collection("conversations").document(conversationId)
      val convSnap = convRef.get().await()
      val msgRef = convRef.collection("messages").document()
      path = msgRef.path

      val batch = db.batch()
      if (!convSnap.exists()) {
        batch.set(
          convRef,
          mapOf(
            "participantIds" to participants,
            "lastCiphertext" to encrypted.ciphertext,
            "lastIv" to encrypted.iv,
            "lastSenderId" to uid,
            "lastSenderName" to senderDisplayName.take(60).ifBlank { "Member" },
            "readAtMap" to mapOf(uid to FieldValue.serverTimestamp()),
            "unreadCountMap" to mapOf(uid to 0L, peer.uid to 1L),
            "pinnedBy" to emptyList<String>(),
            "archivedBy" to emptyList<String>(),
            "mutedBy" to emptyList<String>(),
            "lastMessageAt" to FieldValue.serverTimestamp(),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
      } else {
        batch.update(
          convRef,
          mapOf(
            "lastCiphertext" to encrypted.ciphertext,
            "lastIv" to encrypted.iv,
            "lastSenderId" to uid,
            "lastSenderName" to senderDisplayName.take(60).ifBlank { "Member" },
            "lastMessageAt" to FieldValue.serverTimestamp(),
            "readAtMap.$uid" to FieldValue.serverTimestamp(),
            "typingMap.$uid" to FieldValue.delete(),
            "unreadCountMap.${peer.uid}" to FieldValue.increment(1L),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
      }

      val messagePayload = mutableMapOf<String, Any?>(
        "conversationId" to conversationId,
        "participantIds" to participants,
        "senderId" to uid,
        "recipientId" to peer.uid,
        "ciphertext" to encrypted.ciphertext,
        "iv" to encrypted.iv,
        "senderPublicKey" to myPublicKey,
        "recipientPublicKey" to peer.publicKey,
        "replyToId" to replyToId?.take(160),
        "replyToSenderId" to replyToSenderId?.take(128),
        "createdAt" to FieldValue.serverTimestamp(),
      ).filterValues { it != null }

      batch.set(msgRef, messagePayload)
      batch.commit().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun markConversationRead(
    conversationId: String,
    sendReadReceipt: Boolean,
  ): Result<Unit> {
    val path = "conversations/$conversationId"
    return try {
      val uid = requireUserId()
      val updates = mutableMapOf<String, Any>(
        "unreadCountMap.$uid" to 0L,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      if (sendReadReceipt) {
        updates["readAtMap.$uid"] = FieldValue.serverTimestamp()
      }
      db.collection("conversations").document(conversationId)
        .update(updates)
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun setTypingStatus(conversationId: String, isTyping: Boolean): Result<Unit> {
    val path = "conversations/$conversationId"
    return try {
      val uid = requireUserId()
      val value = if (isTyping) FieldValue.serverTimestamp() else FieldValue.delete()
      db.collection("conversations").document(conversationId)
        .update(
          mapOf(
            "typingMap.$uid" to value,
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

  suspend fun setConversationFlag(
    conversationId: String,
    flag: ConversationFlag,
    enabled: Boolean,
  ): Result<Unit> {
    val path = "conversations/$conversationId"
    return try {
      val uid = requireUserId()
      val mutation = if (enabled) FieldValue.arrayUnion(uid) else FieldValue.arrayRemove(uid)
      db.collection("conversations").document(conversationId)
        .update(
          mapOf(
            flag.fieldName to mutation,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun toggleReaction(
    conversationId: String,
    messageId: String,
    emoji: String?,
  ): Result<Unit> {
    val path = "conversations/$conversationId/messages/$messageId"
    return try {
      val uid = requireUserId()
      val value = if (emoji.isNullOrBlank()) FieldValue.delete() else emoji.take(16)
      db.collection("conversations").document(conversationId)
        .collection("messages").document(messageId)
        .update("reactions.$uid", value)
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteMessage(conversationId: String, messageId: String): Result<Unit> {
    val path = "conversations/$conversationId/messages/$messageId"
    return try {
      requireUserId()
      db.collection("conversations").document(conversationId)
        .collection("messages").document(messageId)
        .delete()
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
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

  suspend fun publishStory(text: String, colorKey: String): Result<Unit> {
    val uid = try {
      requireUserId()
    } catch (e: Exception) {
      return Result.failure(e)
    }
    val path = "user_directory/$uid"
    return try {
      val cleanText = text.trim().take(200)
      require(cleanText.isNotEmpty()) { "Status update cannot be empty." }
      db.collection("user_directory").document(uid)
        .update(
          mapOf(
            "storyText" to cleanText,
            "storyColor" to colorKey.take(24),
            "storyUpdatedAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun clearStory(): Result<Unit> {
    val uid = try {
      requireUserId()
    } catch (e: Exception) {
      return Result.failure(e)
    }
    val path = "user_directory/$uid"
    return try {
      db.collection("user_directory").document(uid)
        .update(
          mapOf(
            "storyText" to null,
            "storyColor" to null,
            "storyUpdatedAt" to null,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun setAdminPanelEnabled(enabled: Boolean): Result<Unit> {
    val uid = try {
      requireUserId()
    } catch (e: Exception) {
      return Result.failure(e)
    }
    val path = "user_private/$uid"
    return try {
      db.collection("user_private").document(uid)
        .update(
          mapOf(
            "adminPanelEnabled" to enabled,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun addAdmin(target: UserPrivate): Result<Unit> {
    val path = "admins/${target.uid}"
    return try {
      val uid = requireUserId()
      require(isOwnerUser()) { "Only the app owner can promote admins." }
      require(target.uid.isNotBlank() && !target.email.equals(OWNER_ADMIN_EMAIL, ignoreCase = true)) {
        "Cannot promote this account."
      }
      db.collection("admins").document(target.uid)
        .set(
          mapOf(
            "uid" to target.uid,
            "email" to target.email.take(254),
            "displayName" to target.displayName.take(60).ifBlank { "Admin" },
            "addedBy" to uid,
            "createdAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun removeAdmin(targetUid: String): Result<Unit> {
    val path = "admins/$targetUid"
    return try {
      requireUserId()
      require(isOwnerUser()) { "Only the app owner can remove admins." }
      require(targetUid.isNotBlank()) { "Invalid admin account." }
      db.collection("admins").document(targetUid).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  suspend fun setUserSuspended(targetUid: String, suspended: Boolean): Result<Unit> {
    val path = "user_directory/$targetUid"
    return try {
      requireUserId()
      require(targetUid.isNotBlank()) { "Invalid target user." }
      val batch = db.batch()
      batch.update(
        db.collection("user_directory").document(targetUid),
        mapOf(
          "suspended" to suspended,
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      )
      batch.update(
        db.collection("user_private").document(targetUid),
        mapOf(
          "suspended" to suspended,
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      )
      batch.commit().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateAppConfig(announcement: String, maintenanceMode: Boolean): Result<Unit> {
    val path = "app_config/global"
    return try {
      val uid = requireUserId()
      val cleanAnnouncement = announcement.trim().take(300)
      db.collection("app_config").document("global")
        .set(
          mapOf(
            "announcement" to cleanAnnouncement,
            "maintenanceMode" to maintenanceMode,
            "updatedBy" to uid,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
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
