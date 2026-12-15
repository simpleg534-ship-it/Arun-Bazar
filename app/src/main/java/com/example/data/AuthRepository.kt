package com.example.data

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.core.unwrapFirestoreStreamError
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.ui.auth.CustomerAuthValidator
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import com.google.firebase.messaging.messaging
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class AdminPortalSettings(
    val adminPortalEnabled: Boolean = false,
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val projectId: String = "",
    val documentPath: String = "appConfigPortal/adminSettings",
    val documentExists: Boolean? = null,
    val rawFieldType: String? = null,
    val rawFieldValue: String? = null,
    val isFromCache: Boolean = false,
    val errorCode: String? = null,
)

class AuthRepository(
    private val db: FirebaseFirestore,
    private val cloudinaryService: CloudinaryService? = null,
    private val auth: FirebaseAuth = Firebase.auth,
    private val appContext: Context? = null,
    private val fcmTokenFetcher: (suspend () -> String?)? = null,
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        cloudinaryService = CloudinaryService(context.applicationContext),
        appContext = context.applicationContext,
    )

    fun authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser)
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    fun observeUserProfile(uid: String): Flow<UserProfile?> =
        db.collection("users").document(uid)
            .snapshots()
            .map { snapshot ->
                if (!snapshot.exists()) null
                else snapshot.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(root, OperationType.GET, "users/$uid")
                }
                throw root
            }

    private fun currentProjectId(): String = AdminPortalConfigStore.projectIdOf(db)

    internal fun peekConfirmedAdminPortalSettings(): AdminPortalSettings =
        AdminPortalConfigStore.peekConfirmedSettings(appContext, currentProjectId())

    internal fun resolveAdminPortalSettings(
        exists: Boolean,
        adminPortalEnabledValue: Boolean?,
        isFromCache: Boolean = false,
        projectId: String = currentProjectId(),
        rawFieldType: String? = when {
            !exists -> "DOCUMENT_MISSING"
            adminPortalEnabledValue != null -> "Boolean"
            else -> "MISSING_OR_NON_BOOLEAN"
        },
        rawFieldValue: String? = adminPortalEnabledValue?.toString(),
    ): AdminPortalSettings = AdminPortalConfigStore.resolveSnapshot(
        exists = exists,
        adminPortalEnabledValue = adminPortalEnabledValue,
        isFromCache = isFromCache,
        projectId = projectId,
        rawFieldType = rawFieldType,
        rawFieldValue = rawFieldValue,
    )

    internal fun resolveAdminPortalSettings(snapshot: DocumentSnapshot): AdminPortalSettings =
        AdminPortalConfigStore.resolveSnapshot(snapshot, currentProjectId())

    fun observeAdminPortalSettingsState(): StateFlow<AdminPortalSettings> =
        AdminPortalConfigStore.ensureStarted(db, auth, appContext)

    fun observeAdminPortalEnabledState(): StateFlow<Boolean> {
        AdminPortalConfigStore.ensureStarted(db, auth, appContext)
        return AdminPortalConfigStore.isAdminPortalEnabled
    }

    fun observeAdminPortalSettings(): Flow<AdminPortalSettings> =
        observeAdminPortalSettingsState()

    fun refreshAdminPortalSettings() {
        AdminPortalConfigStore.forceRefresh(db, auth, appContext)
    }

    suspend fun getAdminPortalSettings(): AdminPortalSettings {
        val projectId = currentProjectId()
        return try {
            val snapshot = db.collection("appConfigPortal").document("adminSettings")
                .get(Source.SERVER)
                .await()
            val resolved = AdminPortalConfigStore.resolveSnapshot(snapshot, projectId)
            if (!resolved.isFromCache) {
                AdminPortalConfigStore.persistConfirmedState(
                    context = appContext,
                    projectId = projectId,
                    enabled = resolved.loadError == null && resolved.adminPortalEnabled,
                )
            }
            resolved
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val root = unwrapFirestoreStreamError(e)
            if (root is CancellationException) throw root
            val isUnauthenticatedPermissionDenied =
                root is FirebaseFirestoreException &&
                    root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                    auth.currentUser == null
            if (!isUnauthenticatedPermissionDenied) {
                handleFirestoreError(root, OperationType.GET, "appConfigPortal/adminSettings")
            }
            if (root is FirebaseFirestoreException &&
                root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
            ) {
                AdminPortalConfigStore.persistConfirmedState(appContext, projectId, enabled = false)
            }
            AdminPortalConfigStore.buildErrorSettings(root, projectId, auth)
        }
    }

    internal fun resolveAdminRegistrationEnabled(
        exists: Boolean,
        adminRegistrationEnabledValue: Boolean?,
        isFromCache: Boolean = false,
    ): Boolean {
        if (isFromCache) return false
        return exists && adminRegistrationEnabledValue == true
    }

    internal fun resolveAdminRegistrationEnabled(snapshot: DocumentSnapshot): Boolean {
        val explicitValue = if (snapshot.exists()) {
            runCatching { snapshot.getBoolean("adminRegistrationEnabled") }.getOrNull()
        } else {
            null
        }
        return resolveAdminRegistrationEnabled(
            exists = snapshot.exists(),
            adminRegistrationEnabledValue = explicitValue,
            isFromCache = snapshot.metadata.isFromCache,
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeAdminRegistrationEnabled(): Flow<Boolean> =
        authStateFlow()
            .onStart { emit(auth.currentUser) }
            .map { it?.uid }
            .distinctUntilChanged()
            .flatMapLatest { _ ->
                flow {
                    while (currentCoroutineContext()[Job]?.isActive != false) {
                        var shouldRetry = false
                        try {
                            db.collection("appConfig").document("adminSettings")
                                .snapshots(MetadataChanges.INCLUDE)
                                .collect { snapshot ->
                                    emit(resolveAdminRegistrationEnabled(snapshot))
                                }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (error: Throwable) {
                            val root = unwrapFirestoreStreamError(error)
                            if (root is CancellationException) throw root
                            val isPermissionDenied =
                                root is FirebaseFirestoreException &&
                                    root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                            if (isPermissionDenied) {
                                Log.w(
                                    "AuthRepository",
                                    "appConfig/adminSettings read denied (signedIn=${auth.currentUser != null}); keeping admin registration disabled.",
                                    root,
                                )
                                emit(false)
                                // Wait for auth state change instead of polling PERMISSION_DENIED.
                                break
                            }
                            Log.w(
                                "AuthRepository",
                                "Failed reading appConfig/adminSettings; keeping admin registration disabled until retry.",
                                root,
                            )
                            emit(false)
                            shouldRetry = true
                        }
                        if (!shouldRetry) break
                        delay(15_000L)
                    }
                }
            }

    suspend fun isAdminRegistrationEnabled(): Boolean {
        return try {
            val snapshot = db.collection("appConfig").document("adminSettings")
                .get(Source.SERVER)
                .await()
            resolveAdminRegistrationEnabled(snapshot)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val root = unwrapFirestoreStreamError(e)
            if (root is CancellationException) throw root
            if (root is FirebaseFirestoreException &&
                root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
            ) {
                Log.w(
                    "AuthRepository",
                    "appConfig/adminSettings read denied during registration check; treating admin registration as disabled.",
                    root,
                )
            } else {
                Log.w(
                    "AuthRepository",
                    "Failed checking appConfig/adminSettings; treating admin registration as disabled.",
                    root,
                )
            }
            false
        }
    }

    suspend fun attemptAutoSignIn(context: Context): Boolean {
        if (auth.currentUser != null) return true
        val clientId = runCatching { context.getString(R.string.default_web_client_id) }.getOrNull()
            ?: return false
        val credentialManager = CredentialManager.create(context)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()
        return try {
            val cred = credentialManager.getCredential(context, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                true
            } else {
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    suspend fun signInWithGoogle(activity: Activity): Result<FirebaseUser> {
        return try {
            val clientId = activity.getString(R.string.default_web_client_id)
            val credentialManager = CredentialManager.create(activity)
            val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()

            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                val user = authResult.user
                    ?: return Result.failure(IllegalStateException("Google Sign-In returned no user."))
                Result.success(user)
            } else {
                Result.failure(IllegalStateException("Unexpected credential type returned."))
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In cancelled or dismissed: ${e.message}", e)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            Result.failure(e)
        }
    }

    fun normalizePhoneToE164(rawPhone: String): String? {
        val trimmed = rawPhone.trim()
        val digitsOnly = trimmed.filter { it.isDigit() }
        val normalized = when {
            trimmed.startsWith("+") -> "+$digitsOnly"
            digitsOnly.length == 10 -> "+91$digitsOnly"
            digitsOnly.length in 11..15 -> "+$digitsOnly"
            else -> return null
        }
        return if (Regex("^\\+[1-9]\\d{7,14}$").matches(normalized)) normalized else null
    }

    fun startPhoneVerification(
        activity: Activity,
        rawPhone: String,
        resendToken: PhoneAuthProvider.ForceResendingToken? = null,
        onCodeSent: (verificationId: String, token: PhoneAuthProvider.ForceResendingToken) -> Unit,
        onAutoVerifiedCredential: (PhoneAuthCredential) -> Unit,
        onError: (String) -> Unit,
    ) {
        val e164Phone = normalizePhoneToE164(rawPhone)
        if (e164Phone == null) {
            onError("Enter a valid 10-digit mobile number or E.164 number (e.g. +919876543210).")
            return
        }

        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                onAutoVerifiedCredential(credential)
            }

            override fun onVerificationFailed(e: FirebaseException) {
                Log.w("Auth", "Phone OTP verification failed: ${e.message}", e)
                onError(e.localizedMessage ?: "Phone verification failed.")
            }

            override fun onCodeSent(
                verificationId: String,
                token: PhoneAuthProvider.ForceResendingToken,
            ) {
                onCodeSent(verificationId, token)
            }
        }

        val builder = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(e164Phone)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)
        if (resendToken != null) {
            builder.setForceResendingToken(resendToken)
        }
        PhoneAuthProvider.verifyPhoneNumber(builder.build())
    }

    suspend fun signInWithPhoneCredential(credential: PhoneAuthCredential): Result<FirebaseUser> {
        return try {
            val authResult = auth.signInWithCredential(credential).await()
            val user = authResult.user
                ?: return Result.failure(IllegalStateException("Phone sign-in returned no user."))
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Phone OTP sign-in failed", e)
            Result.failure(e)
        }
    }

    suspend fun verifyPhoneOtpCode(verificationId: String, smsCode: String): Result<FirebaseUser> {
        val cleaned = smsCode.trim()
        if (cleaned.length < 6) {
            return Result.failure(IllegalArgumentException("Enter the 6-digit OTP code."))
        }
        return signInWithPhoneCredential(PhoneAuthProvider.getCredential(verificationId, cleaned))
    }

    suspend fun signInCustomerWithEmail(email: String, password: String): Result<FirebaseUser> =
        signInWithEmailForPortal(email, password, UserRole.CUSTOMER)

    suspend fun signInWithEmailForPortal(
        email: String,
        password: String,
        expectedRole: UserRole,
    ): Result<FirebaseUser> {
        return try {
            val authResult = auth.signInWithEmailAndPassword(email.trim(), password).await()
            val user = authResult.user
                ?: return Result.failure(IllegalStateException("Sign-in returned no user."))

            val tokenClaimsRole = runCatching {
                user.getIdToken(expectedRole == UserRole.ADMIN).await().claims["role"] as? String
            }.getOrNull()

            val userDoc = runCatching {
                db.collection("users").document(user.uid).get().await()
            }.getOrNull()

            val storedRole = userDoc?.takeIf { it.exists() }?.getString("role")

            if (expectedRole == UserRole.ADMIN) {
                val hasAdminDoc = runCatching {
                    db.collection("admins").document(user.uid).get().await().exists()
                }.getOrDefault(false)
                val isAuthorizedAdmin = (tokenClaimsRole == UserRole.ADMIN.name || hasAdminDoc) &&
                    (storedRole == null || storedRole == UserRole.ADMIN.name)
                if (!isAuthorizedAdmin) {
                    auth.signOut()
                    return Result.failure(
                        IllegalStateException("This account does not have administrator privileges.")
                    )
                }
                if (hasAdminDoc && (userDoc == null || !userDoc.exists())) {
                    val adminName = user.displayName?.trim()?.takeIf { it.length >= 2 } ?: "Administrator"
                    val adminPhone = user.phoneNumber?.trim()?.takeIf { it.length >= 7 } ?: "0000000000"
                    runCatching {
                        db.collection("users").document(user.uid).set(
                            mapOf(
                                "uid" to user.uid,
                                "fullName" to adminName,
                                "email" to user.email.orEmpty().trim(),
                                "phone" to adminPhone,
                                "role" to UserRole.ADMIN.name,
                                "accountStatus" to "ACTIVE",
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        ).await()
                    }
                }
            } else {
                val effectiveRole = when {
                    storedRole != null -> storedRole
                    tokenClaimsRole == UserRole.ADMIN.name -> UserRole.ADMIN.name
                    else -> {
                        val hasAdminDoc = runCatching {
                            db.collection("admins").document(user.uid).get().await().exists()
                        }.getOrDefault(false)
                        if (hasAdminDoc) UserRole.ADMIN.name else null
                    }
                }
                if (effectiveRole != null && effectiveRole != expectedRole.name) {
                    auth.signOut()
                    val roleLabel = formatPortalLabel(effectiveRole)
                    return Result.failure(
                        IllegalStateException(
                            "This email is registered as a $roleLabel account. Please sign in through the $roleLabel portal."
                        )
                    )
                }
            }

            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Portal email sign-in failed for $expectedRole", e)
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    suspend fun verifyAdminAccess(user: FirebaseUser): Boolean {
        val tokenClaimsRole = runCatching {
            user.getIdToken(false).await().claims["role"] as? String
        }.getOrNull()
        if (tokenClaimsRole == UserRole.ADMIN.name) return true

        val refreshedClaimsRole = runCatching {
            user.getIdToken(true).await().claims["role"] as? String
        }.getOrNull()
        if (refreshedClaimsRole == UserRole.ADMIN.name) return true

        val hasAdminDoc = runCatching {
            db.collection("admins").document(user.uid).get().await().exists()
        }.getOrDefault(false)
        if (hasAdminDoc) return true

        val userRole = runCatching {
            db.collection("users").document(user.uid).get().await().getString("role")
        }.getOrNull()
        return false.also {
            Log.w("Auth", "Admin verification denied for uid=${user.uid}, storedRole=$userRole")
        }
    }

    suspend fun createEmailPasswordAccount(
        email: String,
        password: String,
        fullName: String,
    ): Result<FirebaseUser> {
        return try {
            val authResult = auth.createUserWithEmailAndPassword(email.trim(), password).await()
            val user = authResult.user
                ?: return Result.failure(IllegalStateException("Account creation returned no user."))
            runCatching {
                user.updateProfile(
                    userProfileChangeRequest {
                        displayName = fullName.trim()
                    }
                ).await()
            }.onFailure { err ->
                Log.w("Auth", "Display name update skipped: ${err.message}")
            }
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Email account creation failed", e)
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    suspend fun rollbackUnregisteredUser(user: FirebaseUser?) {
        withContext(NonCancellable) {
            if (user != null) {
                runCatching { user.delete().await() }
            }
            runCatching { auth.signOut() }
        }
    }

    private fun formatPortalLabel(role: String): String = when (role) {
        UserRole.CUSTOMER.name -> "Customer"
        UserRole.SHOP_OWNER.name -> "Shop Owner"
        UserRole.DELIVERY_PARTNER.name -> "Delivery Partner"
        UserRole.ADMIN.name -> "Admin"
        else -> role
    }

    suspend fun registerCustomerWithEmail(
        fullName: String,
        email: String,
        phone: String,
        password: String,
    ): Result<FirebaseUser> {
        val cleanName = fullName.trim()
        val cleanEmail = email.trim()
        val cleanPhone = phone.trim()

        var createdUser: FirebaseUser? = null
        return try {
            val authResult = auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val user = authResult.user
                ?: return Result.failure(IllegalStateException("Account creation returned no user."))
            createdUser = user

            runCatching {
                user.updateProfile(
                    userProfileChangeRequest {
                        displayName = cleanName
                    }
                ).await()
            }.onFailure { err ->
                Log.w("Auth", "Display name update skipped: ${err.message}")
            }

            val payload = mapOf(
                "uid" to user.uid,
                "fullName" to cleanName,
                "email" to cleanEmail,
                "phone" to cleanPhone,
                "role" to UserRole.CUSTOMER.name,
                "accountStatus" to "ACTIVE",
                "address" to "",
                "pinCode" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection("users").document(user.uid).set(payload).await()
            syncFcmToken(user.uid)
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (createdUser != null) {
                runCatching { createdUser.delete().await() }
            }
            Log.w("Auth", "Email registration failed", e)
            val message = if (e is FirebaseException && e.cause == null) {
                CustomerAuthValidator.mapFirebaseException(e)
            } else {
                CustomerAuthValidator.mapFirebaseException(e)
            }
            Result.failure(IllegalStateException(message, e))
        }
    }

    suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
        return try {
            auth.sendPasswordResetEmail(email.trim()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Password reset failed", e)
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    suspend fun registerCustomerProfile(
        fullName: String,
        phone: String,
        email: String,
        address: String,
        pinCode: String,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Please sign in first."))
        val path = "users/$uid"
        return try {
            val payload = mapOf(
                "uid" to uid,
                "fullName" to fullName.trim(),
                "email" to email.trim().ifBlank { auth.currentUser?.email.orEmpty() },
                "phone" to phone.trim(),
                "role" to UserRole.CUSTOMER.name,
                "accountStatus" to "ACTIVE",
                "address" to address.trim(),
                "pinCode" to pinCode.trim(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection("users").document(uid).set(payload).await()
            syncFcmToken(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCustomerProfile(
        fullName: String,
        phone: String,
        address: String,
        pinCode: String,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not signed in."))
        val path = "users/$uid"
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "fullName" to fullName.trim(),
                    "phone" to phone.trim(),
                    "address" to address.trim(),
                    "pinCode" to pinCode.trim(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun uploadProfilePhoto(
        uri: Uri,
        onProgress: (Float) -> Unit = {},
    ): Result<String> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not signed in."))
        val uploader = cloudinaryService
            ?: return Result.failure(IllegalStateException("Cloudinary upload service is unavailable."))
        var currentPath = "users/$uid"
        return try {
            val uploadRes = uploader.uploadProfileImage(uri, onProgress)
            val downloadUrl = uploadRes.getOrElse { return Result.failure(it) }

            val userRef = db.collection("users").document(uid)
            val userSnap = userRef.get().await()
            val userRole = userSnap.getString("role").orEmpty()

            val directShopSnap = db.collection("shops").document(uid).get().await()
            val resolvedShopRef = if (directShopSnap.exists()) {
                directShopSnap.reference
            } else {
                db.collection("shops")
                    .whereEqualTo("ownerId", uid)
                    .limit(1)
                    .get()
                    .await()
                    .documents
                    .firstOrNull()
                    ?.reference
            }

            if (userRole == UserRole.SHOP_OWNER.name && resolvedShopRef == null) {
                return Result.failure(
                    IllegalStateException("Shop record not found to save logo. Please try again after registration.")
                )
            }
            if (!userSnap.exists() && resolvedShopRef == null) {
                return Result.failure(
                    IllegalStateException("User profile not found to save photo.")
                )
            }

            if (resolvedShopRef != null) {
                currentPath = resolvedShopRef.path
            }

            db.runBatch { batch ->
                if (userSnap.exists()) {
                    batch.update(
                        userRef,
                        mapOf(
                            "photoUrl" to downloadUrl,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
                if (resolvedShopRef != null) {
                    batch.update(
                        resolvedShopRef,
                        mapOf(
                            "logoUrl" to downloadUrl,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
            }.await()
            Result.success(downloadUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, currentPath)
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    private fun hasActiveFcmCooldown(): Boolean {
        val ctx = appContext
        val prefs = ctx?.getSharedPreferences(FCM_PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs != null) {
            val cooldownUntil = prefs.getLong(KEY_FCM_COOLDOWN_UNTIL_MS, 0L)
            if (cooldownUntil > System.currentTimeMillis()) {
                fcmRegistrationBlockedInSession = true
                return true
            }
            // If preferences have no active cooldown (e.g., cleared in tests or expired), clear stale in-memory block.
            if (fcmRegistrationBlockedInSession) {
                fcmRegistrationBlockedInSession = false
            }
            return false
        }
        return fcmRegistrationBlockedInSession
    }

    private fun markFcmTooManyRegistrationsCooldown() {
        fcmRegistrationBlockedInSession = true
        runCatching { Firebase.messaging.isAutoInitEnabled = false }
        appContext?.getSharedPreferences(FCM_PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putLong(
                KEY_FCM_COOLDOWN_UNTIL_MS,
                System.currentTimeMillis() + TOO_MANY_REGISTRATIONS_COOLDOWN_MS,
            )
            ?.apply()
    }

    private fun isPlayServicesReady(): Boolean {
        val ctx = appContext ?: return true
        if (fcmTokenFetcher != null) return true
        val playServicesStatus = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(ctx)
        }.getOrDefault(ConnectionResult.SERVICE_MISSING)
        if (playServicesStatus != ConnectionResult.SUCCESS) {
            Log.w("Auth", "FCM token sync skipped: Google Play Services unavailable ($playServicesStatus)")
            return false
        }
        return true
    }

    suspend fun syncFcmToken(uid: String) {
        if (uid.isBlank() || hasActiveFcmCooldown()) return
        fcmSyncMutex.withLock {
            if (hasActiveFcmCooldown()) return
            if (!isPlayServicesReady()) return
            val prefs = appContext?.getSharedPreferences(FCM_PREFS_NAME, Context.MODE_PRIVATE)
            try {
                val token = (fcmTokenFetcher?.invoke() ?: Firebase.messaging.token.await())?.trim().orEmpty()
                if (token.isNotBlank()) {
                    if (fcmTokenFetcher == null) {
                        runCatching { Firebase.messaging.isAutoInitEnabled = true }
                    }
                    if (lastSyncedUidAndToken == (uid to token)) {
                        return
                    }
                    db.collection("users").document(uid).update(
                        mapOf(
                            "fcmToken" to token,
                            "fcmTokens" to FieldValue.arrayUnion(token),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                    lastSyncedUidAndToken = uid to token
                    prefs?.edit()?.remove(KEY_FCM_COOLDOWN_UNTIL_MS)?.apply()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isTooManyRegistrationsError(e)) {
                    markFcmTooManyRegistrationsCooldown()
                    Log.w("Auth", "FCM unavailable on this device (TOO_MANY_REGISTRATIONS); continuing with in-app notifications.")
                } else {
                    Log.w("Auth", "FCM token sync skipped: ${e.message}")
                }
            }
        }
    }

    private fun isTooManyRegistrationsError(throwable: Throwable): Boolean {
        var current: Throwable? = throwable
        while (current != null) {
            if (current.message?.contains("TOO_MANY_REGISTRATIONS", ignoreCase = true) == true) {
                return true
            }
            current = current.cause
        }
        return false
    }

    companion object {
        private const val FCM_PREFS_NAME = "arun_bazaar_fcm_prefs"
        private const val KEY_FCM_COOLDOWN_UNTIL_MS = "fcm_cooldown_until_ms"
        private const val TOO_MANY_REGISTRATIONS_COOLDOWN_MS = 24L * 60L * 60L * 1000L

        private val fcmSyncMutex = Mutex()
        @Volatile
        private var fcmRegistrationBlockedInSession: Boolean = false
        @Volatile
        private var lastSyncedUidAndToken: Pair<String, String>? = null

        fun isFcmCooldownActive(context: Context): Boolean {
            val prefs = context.applicationContext.getSharedPreferences(FCM_PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getLong(KEY_FCM_COOLDOWN_UNTIL_MS, 0L) > System.currentTimeMillis()
        }

        fun enforceFcmAutoInitPolicy(context: Context) {
            if (isFcmCooldownActive(context)) {
                fcmRegistrationBlockedInSession = true
            }
            // Keep auto-init disabled until an authenticated user successfully retrieves a token.
            runCatching { Firebase.messaging.isAutoInitEnabled = false }
        }

        fun preloadAdminPortalSettings(context: Context) {
            val appCtx = context.applicationContext
            val db = FirebaseFirestore.getInstance(
                appCtx.getString(R.string.firestore_database_id)
            )
            AdminPortalConfigStore.ensureStarted(db, Firebase.auth, appCtx)
        }
    }

    private suspend fun removeActiveDeviceFcmToken() {
        val activeUid = runCatching { auth.currentUser?.uid }.getOrNull()?.trim().orEmpty()
        if (activeUid.isBlank()) {
            lastSyncedUidAndToken = null
            return
        }
        val cachedToken = lastSyncedUidAndToken?.takeIf { it.first == activeUid }?.second.orEmpty()
        val fetchedToken = if (hasActiveFcmCooldown() || !isPlayServicesReady()) {
            ""
        } else {
            try {
                withTimeoutOrNull(1_000L) {
                    fcmTokenFetcher?.invoke() ?: Firebase.messaging.token.await()
                }?.trim().orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isTooManyRegistrationsError(e)) {
                    markFcmTooManyRegistrationsCooldown()
                }
                ""
            }
        }
        val tokenToRemove = fetchedToken.ifBlank { cachedToken }
        if (tokenToRemove.isNotBlank()) {
            runCatching {
                withTimeoutOrNull(1_500L) {
                    db.collection("users").document(activeUid).update(
                        mapOf(
                            "fcmTokens" to FieldValue.arrayRemove(tokenToRemove),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
            }
        }
        lastSyncedUidAndToken = null
    }

    suspend fun signOutSilently() {
        withContext(NonCancellable) {
            runCatching { removeActiveDeviceFcmToken() }
            runCatching { auth.signOut() }
        }
    }

    suspend fun signOut(context: Context) {
        withContext(NonCancellable) {
            try {
                removeActiveDeviceFcmToken()
                CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                auth.signOut()
            }
        }
    }
}
