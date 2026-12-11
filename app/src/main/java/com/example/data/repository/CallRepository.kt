package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.local.CallDao
import com.example.data.model.CallRecord
import com.example.data.model.CallType
import com.example.data.model.CloudCallRecord
import com.example.data.model.PeerBeacon
import com.example.data.model.SosAlert
import com.example.data.model.SosDispatchResult
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.model.WebAdminUser
import com.example.data.model.normalizePhoneForBeacon
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.data.telecom.TelecomPrefixLookup
import com.example.device.GpsReading
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.util.UUID

class CallRepository(
    private val callDao: CallDao,
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    constructor(callDao: CallDao, context: Context, auth: FirebaseAuth) : this(
        callDao = callDao,
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        auth = auth
    )

    val localCalls: Flow<List<CallRecord>> = callDao.getAllCalls()

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("کاربر باید با حساب گوگل وارد شده باشد.")
    }

    suspend fun ensureUserProfile(gps: GpsReading?): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val uid = user.uid
        val docPath = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val isBootstrappedAdmin = user.isEmailVerified && user.email == "pouyandh@gmail.com"
                val role = if (isBootstrappedAdmin) UserRole.SUPER_ADMIN.name else UserRole.VIEWER.name
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to (user.displayName?.take(100)?.ifBlank { "کاربر CallGeo" } ?: "کاربر CallGeo"),
                    "email" to (user.email ?: "user@callgeo.ir"),
                    "role" to role,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (gps != null) {
                    payload["lastLat"] = gps.latitude
                    payload["lastLng"] = gps.longitude
                    payload["lastAddress"] = gps.addressLine.take(300)
                }
                docRef.set(payload).await()
            } else if (gps != null) {
                docRef.update(
                    mapOf(
                        "lastLat" to gps.latitude,
                        "lastLng" to gps.longitude,
                        "lastAddress" to gps.addressLine.take(300),
                        "updatedAt" to FieldValue.serverTimestamp()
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

    fun observeCloudCalls(userId: String): Flow<List<CallRecord>> = flow {
        require(userId.isNotBlank()) { "UserId required" }
        val path = "users/$userId/calls"
        emitAll(
            db.collection("users").document(userId).collection("calls")
                .orderBy("timestampMs", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    val cloudList = snapshot.toObjects(
                        CloudCallRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    // Sync into local encrypted SQLCipher DB
                    cloudList.map { cloud ->
                        val existing = callDao.getCallByCloudId(cloud.id)
                        val local = cloud.toLocalRecord(localId = existing?.id ?: 0L)
                        if (existing == null) {
                            val newId = callDao.insertCall(local)
                            local.copy(id = newId)
                        } else {
                            callDao.insertCall(local)
                            local
                        }
                    }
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

    fun observeTeamMembers(userId: String): Flow<List<WebAdminUser>> = flow {
        require(userId.isNotBlank()) { "UserId required" }
        val path = "users/$userId/team_members"
        emitAll(
            db.collection("users").document(userId).collection("team_members")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        WebAdminUser::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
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

    suspend fun publishMyPeerBeacon(
        rawPhoneNumber: String,
        sharingEnabled: Boolean,
        gps: GpsReading?
    ): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val normalized = normalizePhoneForBeacon(rawPhoneNumber)
        if (normalized.length !in 7..20) {
            return Result.failure(IllegalArgumentException("شماره تلفن باید حداقل ۷ رقم باشد"))
        }
        val docPath = "peer_beacons/$normalized"
        return try {
            val docRef = db.collection("peer_beacons").document(normalized)
            val snap = docRef.get().await()
            val lat = (gps?.latitude ?: 0.0).coerceIn(-90.0, 90.0)
            val lng = (gps?.longitude ?: 0.0).coerceIn(-180.0, 180.0)
            val addr = (gps?.addressLine ?: "").take(300)
            val dispName = (user.displayName?.take(120)?.ifBlank { "کاربر CallGeo" } ?: "کاربر CallGeo")

            if (!snap.exists()) {
                val payload = mapOf(
                    "ownerUid" to user.uid,
                    "phoneNumber" to normalized,
                    "displayName" to dispName,
                    "latitude" to lat,
                    "longitude" to lng,
                    "address" to addr,
                    "sharingEnabled" to sharingEnabled,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else if (snap.getString("ownerUid") == user.uid) {
                val updatePayload = mutableMapOf<String, Any>(
                    "displayName" to dispName,
                    "sharingEnabled" to sharingEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (gps != null) {
                    updatePayload["latitude"] = lat
                    updatePayload["longitude"] = lng
                    updatePayload["address"] = addr
                }
                docRef.update(updatePayload).await()
            }
            // Also keep phoneNumber synced in private profile if allowed
            runCatching {
                db.collection("users").document(user.uid).update(
                    mapOf(
                        "phoneNumber" to normalized,
                        "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun lookupPeerBeacon(rawPhoneNumber: String): PeerBeacon? {
        if (auth.currentUser == null) return null
        val normalized = normalizePhoneForBeacon(rawPhoneNumber)
        if (normalized.length !in 7..20) return null
        return try {
            val snap = db.collection("peer_beacons").document(normalized).get().await()
            if (!snap.exists()) return null
            val beacon = snap.toObject(PeerBeacon::class.java) ?: return null
            if (beacon.sharingEnabled && (beacon.latitude != 0.0 || beacon.longitude != 0.0)) beacon else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Permission denied (e.g., peer disabled sharing) or offline
            null
        }
    }

    fun observePeerBeacon(rawPhoneNumber: String): Flow<PeerBeacon?> = flow {
        if (auth.currentUser == null) {
            emit(null)
            return@flow
        }
        val normalized = normalizePhoneForBeacon(rawPhoneNumber)
        if (normalized.length !in 7..20) {
            emit(null)
            return@flow
        }
        emitAll(
            db.collection("peer_beacons").document(normalized)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) return@map null
                    val beacon = snap.toObject(
                        PeerBeacon::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: return@map null
                    if (beacon.sharingEnabled && (beacon.latitude != 0.0 || beacon.longitude != 0.0)) beacon else null
                }
                .catch { error ->
                    if (error is CancellationException) throw error
                    emit(null)
                }
        )
    }

    suspend fun addCall(
        callerName: String,
        phoneNumber: String,
        callType: CallType,
        durationSeconds: Int,
        deviceGps: GpsReading?,
        matchedTeamMember: WebAdminUser? = null,
        matchedPeerBeacon: PeerBeacon? = null,
        notes: String = ""
    ): Result<CallRecord> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/calls"
        return try {
            val uid = requireUserId()
            val cleanNumber = phoneNumber.trim().take(40).ifBlank { "ناشناس" }
            val telecomInfo = TelecomPrefixLookup.lookupNumber(cleanNumber)
            val timestamp = System.currentTimeMillis()

            // Priority: 1. Cross-User Two-Way Live Peer GPS -> 2. Team Member GPS -> 3. Own Device GPS -> 4. Telecom Area Center
            val lat: Double
            val lng: Double
            val locName: String
            val province: String

            if (matchedPeerBeacon != null && (matchedPeerBeacon.latitude != 0.0 || matchedPeerBeacon.longitude != 0.0)) {
                lat = matchedPeerBeacon.latitude
                lng = matchedPeerBeacon.longitude
                locName = "موقعیت زنده طرف مقابل: ${matchedPeerBeacon.address.ifBlank { telecomInfo.city }}"
                province = telecomInfo.province
            } else if (matchedTeamMember != null && matchedTeamMember.lastLat != 0.0 && matchedTeamMember.lastLng != 0.0) {
                lat = matchedTeamMember.lastLat
                lng = matchedTeamMember.lastLng
                locName = matchedTeamMember.lastAddress.ifBlank { "موقعیت زنده عضو تیم (${telecomInfo.city})" }
                province = telecomInfo.province
            } else if (deviceGps != null) {
                lat = deviceGps.latitude
                lng = deviceGps.longitude
                locName = "${deviceGps.addressLine} (${telecomInfo.city})"
                province = deviceGps.province.ifBlank { telecomInfo.province }
            } else {
                lat = telecomInfo.defaultLat
                lng = telecomInfo.defaultLng
                locName = "مرکز مخابراتی ${telecomInfo.city}"
                province = telecomInfo.province
            }

            val rawSignature = "$uid-$cleanNumber-$timestamp-aes256-sqlcipher"
            val hash = MessageDigest.getInstance("SHA-256")
                .digest(rawSignature.toByteArray())
                .joinToString("") { "%02x".format(it) }
                .take(24)

            val docId = "call_${timestamp}_${UUID.randomUUID().toString().take(6)}"
            val docRef = db.collection("users").document(uid).collection("calls").document(docId)
            docPath = docRef.path

            val safeName = callerName.trim().ifBlank { "مخاطب $cleanNumber" }.take(120)
            val safeDuration = durationSeconds.coerceIn(0, 864000)
            val safeNotes = notes.trim().take(500)

            // Save to local encrypted SQLCipher DB first for immediate responsiveness
            val localRecord = CallRecord(
                cloudId = docId,
                callerName = safeName,
                phoneNumber = cleanNumber,
                callType = callType,
                timestamp = timestamp,
                durationSeconds = safeDuration,
                latitude = lat,
                longitude = lng,
                locationName = locName.take(300),
                province = province.take(100),
                operatorName = telecomInfo.operatorName.take(120),
                notes = safeNotes,
                isEncrypted = true,
                securityHash = hash,
                isStarred = false
            )
            val insertedId = callDao.insertCall(localRecord)

            // Sync to Cloud Firestore
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "callerName" to safeName,
                "phoneNumber" to cleanNumber,
                "callType" to callType.name,
                "timestampMs" to timestamp,
                "durationSeconds" to safeDuration,
                "latitude" to lat,
                "longitude" to lng,
                "locationName" to locName.take(300),
                "province" to province.take(100),
                "operatorName" to telecomInfo.operatorName.take(120),
                "securityHash" to hash,
                "starred" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (safeNotes.isNotEmpty()) {
                payload["notes"] = safeNotes
            }

            docRef.set(payload).await()
            Result.success(localRecord.copy(id = insertedId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleStarred(call: CallRecord): Result<Unit> {
        val nextStarred = !call.isStarred
        if (call.id > 0) {
            callDao.setStarred(call.id, nextStarred)
        }
        if (call.cloudId.isBlank()) return Result.success(Unit)
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/calls/${call.cloudId}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("calls").document(call.cloudId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "starred" to nextStarred,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun updateCallNotes(call: CallRecord, newNotes: String): Result<Unit> {
        val cleanNotes = newNotes.trim().take(500)
        if (call.id > 0) {
            callDao.updateNotes(call.id, cleanNotes)
        }
        if (call.cloudId.isBlank()) return Result.success(Unit)
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/calls/${call.cloudId}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("calls").document(call.cloudId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "notes" to cleanNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun deleteCall(call: CallRecord): Result<Unit> {
        if (call.id > 0) callDao.deleteById(call.id)
        if (call.cloudId.isNotBlank()) callDao.deleteByCloudId(call.cloudId)
        if (call.cloudId.isBlank()) return Result.success(Unit)

        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/calls/${call.cloudId}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("calls").document(call.cloudId)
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

    suspend fun addTeamMember(
        fullName: String,
        username: String,
        email: String,
        phoneNumber: String,
        role: UserRole,
        lat: Double,
        lng: Double,
        address: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/team_members"
        return try {
            val uid = requireUserId()
            val docId = "member_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}"
            val docRef = db.collection("users").document(uid).collection("team_members").document(docId)
            docPath = docRef.path

            val safeName = fullName.trim().take(120).ifBlank { "عضو جدید" }
            val safeUser = username.trim().take(60).ifBlank { "user_${System.currentTimeMillis() % 10000}" }
            val safeEmail = email.trim().take(200).ifBlank { "$safeUser@callgeo.ir" }
            val safePhone = phoneNumber.trim().take(40).ifBlank { "09120000000" }

            val payload = mapOf(
                "userId" to uid,
                "fullName" to safeName,
                "username" to safeUser,
                "email" to safeEmail,
                "phoneNumber" to safePhone,
                "role" to role.name,
                "active" to true,
                "canExportExcel" to (role != UserRole.VIEWER),
                "canViewLiveMap" to true,
                "canManageUsers" to (role == UserRole.SUPER_ADMIN),
                "canDeleteRecords" to (role == UserRole.SUPER_ADMIN),
                "lastLat" to lat.coerceIn(-90.0, 90.0),
                "lastLng" to lng.coerceIn(-180.0, 180.0),
                "lastAddress" to address.trim().take(300),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleTeamMemberActive(member: WebAdminUser): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/team_members/${member.id}"
        return try {
            val uid = requireUserId()
            require(member.id.isNotBlank()) { "Member ID required" }
            val docRef = db.collection("users").document(uid).collection("team_members").document(member.id)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "active" to !member.active,
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun updateTeamMemberRole(member: WebAdminUser, newRole: UserRole): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/team_members/${member.id}"
        return try {
            val uid = requireUserId()
            require(member.id.isNotBlank()) { "Member ID required" }
            val docRef = db.collection("users").document(uid).collection("team_members").document(member.id)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "role" to newRole.name,
                    "canExportExcel" to (newRole != UserRole.VIEWER),
                    "canViewLiveMap" to true,
                    "canManageUsers" to (newRole == UserRole.SUPER_ADMIN),
                    "canDeleteRecords" to (newRole == UserRole.SUPER_ADMIN),
                    "updatedAt" to FieldValue.serverTimestamp()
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

    suspend fun deleteTeamMember(memberId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/team_members/$memberId"
        return try {
            val uid = requireUserId()
            require(memberId.isNotBlank()) { "Member ID required" }
            val docRef = db.collection("users").document(uid).collection("team_members").document(memberId)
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

    suspend fun sendSosAlert(
        senderPhone: String,
        guardianPhone: String,
        gps: GpsReading?,
        note: String,
        photoBase64List: List<String>
    ): Result<SosDispatchResult> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("کاربر باید با حساب گوگل وارد شده باشد."))
        val uid = user.uid
        val normGuardian = normalizePhoneForBeacon(guardianPhone)
        if (normGuardian.length !in 7..20) {
            return Result.failure(IllegalArgumentException("شماره سرپرست یا فرد امین باید حداقل ۷ رقم باشد."))
        }
        val safeSenderPhone = normalizePhoneForBeacon(senderPhone).ifBlank { senderPhone.trim().ifBlank { "ناشناس" } }.take(40)
        val safeSenderName = (user.displayName?.take(120)?.ifBlank { "کاربر در خطر" } ?: "کاربر در خطر")
        val nowMs = System.currentTimeMillis()
        val alertId = "sos_${nowMs}_${UUID.randomUUID().toString().take(6)}"
        val lat = (gps?.latitude ?: 0.0).coerceIn(-90.0, 90.0)
        val lng = (gps?.longitude ?: 0.0).coerceIn(-180.0, 180.0)
        val addr = (gps?.addressLine ?: "موقعیت فعلی در دسترس نیست").take(300)
        val speed = (gps?.speedKmh?.toDouble() ?: 0.0).coerceIn(0.0, 500.0)
        val safeNote = note.trim().take(300).ifBlank { "هشدار فوری SOS با ثبت تصویر دوربین" }
        val photos = photoBase64List.take(3).map { it.take(245000) }

        val payload = mutableMapOf<String, Any>(
            "senderUid" to uid,
            "senderName" to safeSenderName,
            "senderPhone" to safeSenderPhone,
            "guardianPhone" to normGuardian,
            "latitude" to lat,
            "longitude" to lng,
            "address" to addr,
            "speedKmh" to speed,
            "note" to safeNote,
            "timestampMs" to nowMs,
            "createdAt" to FieldValue.serverTimestamp()
        )
        if (photos.isNotEmpty()) payload["photo1B64"] = photos[0]
        if (photos.size > 1) payload["photo2B64"] = photos[1]
        if (photos.size > 2) payload["photo3B64"] = photos[2]

        val archivePath = "users/$uid/sos_alerts/$alertId"
        return try {
            db.collection("users").document(uid).collection("sos_alerts")
                .document(alertId).set(payload).await()

            var guardianRegistered = false
            var deliveredToInbox = false
            try {
                val beaconSnap = db.collection("peer_beacons").document(normGuardian).get().await()
                guardianRegistered = beaconSnap.exists()
                if (guardianRegistered) {
                    db.collection("peer_beacons").document(normGuardian)
                        .collection("inbox_alerts").document(alertId)
                        .set(payload).await()
                    deliveredToInbox = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("CallRepository", "Guardian inbox delivery skipped/failed: ${e.message}")
            }

            val model = SosAlert(
                id = alertId,
                senderUid = uid,
                senderName = safeSenderName,
                senderPhone = safeSenderPhone,
                guardianPhone = normGuardian,
                latitude = lat,
                longitude = lng,
                address = addr,
                speedKmh = speed,
                note = safeNote,
                photo1B64 = photos.getOrElse(0) { "" },
                photo2B64 = photos.getOrElse(1) { "" },
                photo3B64 = photos.getOrElse(2) { "" },
                timestampMs = nowMs
            )
            Result.success(
                SosDispatchResult(
                    alert = model,
                    deliveredToGuardianInbox = deliveredToInbox,
                    guardianRegisteredInApp = guardianRegistered
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, archivePath)
            Result.failure(e)
        }
    }

    fun observeMySosAlerts(userId: String): Flow<List<SosAlert>> = flow {
        require(userId.isNotBlank()) { "UserId required" }
        val path = "users/$userId/sos_alerts"
        emitAll(
            db.collection("users").document(userId).collection("sos_alerts")
                .orderBy("timestampMs", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SosAlert::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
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
                    emit(emptyList())
                }
        )
    }

    fun observeGuardianInboxAlerts(rawMyPhone: String): Flow<List<SosAlert>> = flow {
        val uid = auth.currentUser?.uid
        val normPhone = normalizePhoneForBeacon(rawMyPhone)
        if (uid.isNullOrBlank() || normPhone.length !in 7..20) {
            emit(emptyList())
            return@flow
        }
        val path = "peer_beacons/$normPhone/inbox_alerts"
        emitAll(
            db.collection("peer_beacons").document(normPhone)
                .collection("inbox_alerts")
                .orderBy("timestampMs", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SosAlert::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w("CallRepository", "Guardian inbox observer ($path): ${firestoreError?.message ?: error.message}")
                    emit(emptyList())
                }
        )
    }

    suspend fun deleteGuardianInboxAlert(rawMyPhone: String, alertId: String): Result<Unit> {
        val normPhone = normalizePhoneForBeacon(rawMyPhone)
        if (normPhone.length !in 7..20 || alertId.isBlank()) {
            return Result.failure(IllegalArgumentException("شناسه هشدار نامعتبر است"))
        }
        val docPath = "peer_beacons/$normPhone/inbox_alerts/$alertId"
        return try {
            requireUserId()
            db.collection("peer_beacons").document(normPhone)
                .collection("inbox_alerts").document(alertId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
