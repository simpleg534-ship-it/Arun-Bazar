package com.example.data

import android.content.Context
import android.util.Log
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.core.unwrapFirestoreStreamError
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Single process-wide manager for `appConfigPortal/adminSettings`.
 *
 * - Starts early in `MainActivity.onCreate()` before `setContent {}` with a single shared
 *   `addSnapshotListener(MetadataChanges.INCLUDE)` (no duplicate listeners, no sequential `get()`).
 * - Seeds initial state from the safely persisted last server-confirmed value so all four portal
 *   cards render together on Frame 1 when `true`, while live-syncing with Firestore in the background.
 * - Immediately updates `_isAdminPortalEnabled` and overwrites persisted state on any server
 *   confirmation (`true` or `false`), ensuring an outdated `true` is never reused once `false`
 *   has been confirmed.
 */
internal object AdminPortalConfigStore {
    private const val TAG = "AdminPortalConfig"
    private const val PREFS_NAME = "arun_bazaar_admin_portal_cfg"
    private const val KEY_CONFIRMED_ENABLED = "confirmed_enabled"
    private const val KEY_CONFIRMED_AT_MS = "confirmed_at_ms"
    private const val KEY_CONFIRMED_PROJECT_ID = "confirmed_project_id"

    private val RETRY_DELAYS_MS = longArrayOf(1_500L, 3_000L, 5_000L, 15_000L)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Any()

    private val _state = MutableStateFlow(AdminPortalSettings(adminPortalEnabled = false, isLoading = true))
    val state: StateFlow<AdminPortalSettings> = _state.asStateFlow()

    private val _isAdminPortalEnabled = MutableStateFlow(false)
    val isAdminPortalEnabled: StateFlow<Boolean> = _isAdminPortalEnabled.asStateFlow()

    @Volatile
    internal var lastServerSnapshotReceivedNanos: Long = 0L
        private set

    private var boundDbIdentity: Int = 0
    private var boundDb: FirebaseFirestore? = null
    private var boundAuth: FirebaseAuth? = null
    private var boundContext: Context? = null
    private var lastAuthUid: String? = null
    private var listenerRegistration: ListenerRegistration? = null
    private var authListener: FirebaseAuth.AuthStateListener? = null
    private var retryJob: Job? = null
    private var consecutiveFailures: Int = 0
    private var serverConfirmedInSession: Boolean = false
    private var fastStartedFromConfirmedTrue: Boolean = false
    private var lastFailedWithPermissionDenied: Boolean = false

    fun projectIdOf(db: FirebaseFirestore): String =
        runCatching { db.app.options.projectId.orEmpty() }.getOrDefault("")

    fun resolveSnapshot(
        exists: Boolean,
        adminPortalEnabledValue: Boolean?,
        isFromCache: Boolean,
        projectId: String,
        rawFieldType: String? = when {
            !exists -> "DOCUMENT_MISSING"
            adminPortalEnabledValue != null -> "Boolean"
            else -> "MISSING_OR_NON_BOOLEAN"
        },
        rawFieldValue: String? = adminPortalEnabledValue?.toString(),
    ): AdminPortalSettings {
        if (isFromCache) {
            return AdminPortalSettings(
                adminPortalEnabled = false,
                isLoading = true,
                loadError = null,
                projectId = projectId,
                documentExists = exists,
                rawFieldType = rawFieldType,
                rawFieldValue = rawFieldValue,
                isFromCache = true,
            )
        }
        val loadError: String?
        val errorCode: String?
        val enabled: Boolean
        when {
            !exists -> {
                enabled = false
                errorCode = "DOCUMENT_MISSING"
                loadError = "Document appConfigPortal/adminSettings does not exist in project '${projectId.ifBlank { "unknown" }}'."
            }
            adminPortalEnabledValue == null -> {
                enabled = false
                errorCode = "INVALID_OR_MISSING_FIELD"
                loadError = if (rawFieldType == "MISSING_OR_NULL") {
                    "Field 'adminPortalEnabled' is missing or null in appConfigPortal/adminSettings (expected Boolean)."
                } else {
                    "Field 'adminPortalEnabled' in appConfigPortal/adminSettings has type $rawFieldType (value='$rawFieldValue'), expected Boolean."
                }
            }
            else -> {
                enabled = adminPortalEnabledValue
                errorCode = null
                loadError = null
            }
        }
        return AdminPortalSettings(
            adminPortalEnabled = enabled,
            isLoading = false,
            loadError = loadError,
            projectId = projectId,
            documentExists = exists,
            rawFieldType = rawFieldType,
            rawFieldValue = rawFieldValue,
            isFromCache = false,
            errorCode = errorCode,
        )
    }

    fun resolveSnapshot(snapshot: DocumentSnapshot, projectId: String): AdminPortalSettings {
        val exists = snapshot.exists()
        val rawValue: Any? = if (exists) snapshot.data?.get("adminPortalEnabled") else null
        val rawFieldType = when {
            !exists -> "DOCUMENT_MISSING"
            rawValue == null -> "MISSING_OR_NULL"
            rawValue is Boolean -> "Boolean"
            else -> rawValue::class.java.simpleName
        }
        val explicitValue = rawValue as? Boolean
        val rawFieldValue = rawValue?.toString() ?: "null"
        val resolved = resolveSnapshot(
            exists = exists,
            adminPortalEnabledValue = explicitValue,
            isFromCache = snapshot.metadata.isFromCache,
            projectId = projectId,
            rawFieldType = rawFieldType,
            rawFieldValue = rawFieldValue,
        )
        Log.i(
            TAG,
            "Snapshot project=${resolved.projectId} path=${resolved.documentPath} exists=$exists " +
                "isFromCache=${resolved.isFromCache} fieldType=$rawFieldType rawValue=$rawFieldValue " +
                "adminPortalEnabled=${resolved.adminPortalEnabled} errorCode=${resolved.errorCode}",
        )
        return resolved
    }

    fun buildErrorSettings(
        error: Throwable,
        projectId: String,
        auth: FirebaseAuth,
    ): AdminPortalSettings {
        val root = unwrapFirestoreStreamError(error)
        val fsCode = (root as? FirebaseFirestoreException)?.code
        val codeLabel = fsCode?.name ?: root::class.java.simpleName
        val message = when (fsCode) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "PERMISSION_DENIED on project '${projectId.ifBlank { "unknown" }}' at appConfigPortal/adminSettings: " +
                    "Firestore rules blocked reading this document (${root.localizedMessage ?: "Missing or insufficient permissions."})."
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                "NETWORK_ERROR ($codeLabel) reading appConfigPortal/adminSettings in project '${projectId.ifBlank { "unknown" }}': " +
                    "${root.localizedMessage ?: "Unable to reach Firestore server."}"
            else ->
                "Firestore error ($codeLabel) reading appConfigPortal/adminSettings in project '${projectId.ifBlank { "unknown" }}': " +
                    "${root.localizedMessage ?: root.toString()}"
        }
        Log.e(
            TAG,
            "Read failed project=$projectId path=appConfigPortal/adminSettings signedIn=${auth.currentUser != null} code=$codeLabel error=$message",
            root,
        )
        return AdminPortalSettings(
            adminPortalEnabled = false,
            isLoading = false,
            loadError = message,
            projectId = projectId,
            documentExists = null,
            rawFieldType = "UNREADABLE",
            rawFieldValue = null,
            isFromCache = false,
            errorCode = codeLabel,
        )
    }

    fun peekConfirmedSettings(
        context: Context?,
        projectId: String,
    ): AdminPortalSettings {
        val current = _state.value
        if (serverConfirmedInSession && (current.projectId.isBlank() || current.projectId == projectId)) {
            return current
        }
        val appCtx = context?.applicationContext ?: boundContext ?: return AdminPortalSettings(
            adminPortalEnabled = false,
            isLoading = true,
            projectId = projectId,
        )
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val confirmedEnabled = prefs.getBoolean(KEY_CONFIRMED_ENABLED, false)
        val confirmedAtMs = prefs.getLong(KEY_CONFIRMED_AT_MS, 0L)
        val confirmedProject = prefs.getString(KEY_CONFIRMED_PROJECT_ID, "").orEmpty()
        val hasConfirmedTrue = confirmedEnabled && confirmedProject == projectId && confirmedAtMs > 0L

        return if (hasConfirmedTrue) {
            AdminPortalSettings(
                adminPortalEnabled = true,
                isLoading = false,
                loadError = null,
                projectId = projectId,
                documentExists = true,
                rawFieldType = "Boolean",
                rawFieldValue = "true",
                isFromCache = true,
            )
        } else {
            AdminPortalSettings(
                adminPortalEnabled = false,
                isLoading = true,
                loadError = null,
                projectId = projectId,
            )
        }
    }

    fun persistConfirmedState(
        context: Context?,
        projectId: String,
        enabled: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val appCtx = context?.applicationContext ?: boundContext ?: return
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_CONFIRMED_ENABLED, enabled)
            .putLong(KEY_CONFIRMED_AT_MS, nowMs)
            .putString(KEY_CONFIRMED_PROJECT_ID, projectId)
            .apply()
    }

    fun clearConfirmedState(context: Context?) {
        val appCtx = context?.applicationContext ?: boundContext ?: return
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    fun ensureStarted(
        db: FirebaseFirestore,
        auth: FirebaseAuth,
        context: Context? = null,
    ): StateFlow<AdminPortalSettings> {
        synchronized(lock) {
            val dbIdentity = System.identityHashCode(db)
            val appCtx = context?.applicationContext ?: boundContext
            if (appCtx != null) {
                boundContext = appCtx
            }
            val projectId = projectIdOf(db)
            if (boundDbIdentity == dbIdentity) {
                if (listenerRegistration == null) {
                    attachListenerLocked()
                }
                return state
            }

            tearDownLocked()
            boundDbIdentity = dbIdentity
            boundDb = db
            boundAuth = auth
            lastAuthUid = auth.currentUser?.uid
            consecutiveFailures = 0
            serverConfirmedInSession = false

            val initialSettings = peekConfirmedSettings(appCtx, projectId)
            fastStartedFromConfirmedTrue = initialSettings.adminPortalEnabled
            _state.value = initialSettings
            _isAdminPortalEnabled.value = initialSettings.adminPortalEnabled

            val newAuthListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                synchronized(lock) {
                    val uid = firebaseAuth.currentUser?.uid
                    if (uid != lastAuthUid) {
                        lastAuthUid = uid
                        if (lastFailedWithPermissionDenied || listenerRegistration == null) {
                            attachListenerLocked()
                        }
                    }
                }
            }
            authListener = newAuthListener
            auth.addAuthStateListener(newAuthListener)
            attachListenerLocked()
        }
        return state
    }

    fun forceRefresh(
        db: FirebaseFirestore,
        auth: FirebaseAuth,
        context: Context? = null,
    ) {
        synchronized(lock) {
            val dbIdentity = System.identityHashCode(db)
            if (context != null) boundContext = context.applicationContext
            if (boundDbIdentity != dbIdentity) {
                ensureStarted(db, auth, context)
            } else {
                attachListenerLocked()
            }
        }
    }

    private fun attachListenerLocked() {
        listenerRegistration?.remove()
        listenerRegistration = null
        retryJob?.cancel()
        retryJob = null
        lastFailedWithPermissionDenied = false

        val db = boundDb ?: return
        val auth = boundAuth ?: return
        val projectId = projectIdOf(db)
        Log.i(TAG, "Attaching snapshot listener project=$projectId path=appConfigPortal/adminSettings")

        listenerRegistration = db.collection("appConfigPortal").document("adminSettings")
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    synchronized(lock) {
                        listenerRegistration?.remove()
                        listenerRegistration = null
                        lastFailedWithPermissionDenied =
                            error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                    }
                    val isUnauthPermDenied =
                        error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                            auth.currentUser == null
                    if (!isUnauthPermDenied) {
                        handleFirestoreError(error, OperationType.GET, "appConfigPortal/adminSettings")
                    }
                    if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        fastStartedFromConfirmedTrue = false
                        persistConfirmedState(boundContext, projectId, enabled = false)
                        _isAdminPortalEnabled.value = false
                    } else if (!fastStartedFromConfirmedTrue && !serverConfirmedInSession) {
                        _isAdminPortalEnabled.value = false
                    }
                    _state.value = buildErrorSettings(error, projectId, auth)
                    scheduleRetryLocked()
                    return@addSnapshotListener
                }

                if (snapshot != null) {
                    handleSnapshot(snapshot, projectId)
                }
            }
    }

    internal fun handleSnapshot(snapshot: DocumentSnapshot, projectId: String) {
        val resolved = resolveSnapshot(snapshot, projectId)
        val cachedExistsAndFalseOrInvalid = resolved.isFromCache &&
            snapshot.exists() &&
            (snapshot.data?.get("adminPortalEnabled") as? Boolean) != true
        val cachedDocMissing = resolved.isFromCache && !snapshot.exists()
        applyResolvedSnapshot(
            resolved = resolved,
            cachedExplicitNonTrue = cachedExistsAndFalseOrInvalid,
            cachedDocMissing = cachedDocMissing,
        )
    }

    internal fun applyResolvedSnapshot(
        resolved: AdminPortalSettings,
        cachedExplicitNonTrue: Boolean = false,
        cachedDocMissing: Boolean = false,
    ) {
        if (!resolved.isFromCache) {
            lastServerSnapshotReceivedNanos = System.nanoTime()
            val nextEnabled = resolved.loadError == null && resolved.adminPortalEnabled
            synchronized(lock) {
                serverConfirmedInSession = true
                fastStartedFromConfirmedTrue = nextEnabled
                consecutiveFailures = 0
                lastFailedWithPermissionDenied = false
            }
            persistConfirmedState(
                context = boundContext,
                projectId = resolved.projectId,
                enabled = nextEnabled,
            )
            _isAdminPortalEnabled.value = nextEnabled
            _state.value = resolved
        } else if (cachedExplicitNonTrue) {
            synchronized(lock) {
                fastStartedFromConfirmedTrue = false
            }
            persistConfirmedState(boundContext, resolved.projectId, enabled = false)
            _isAdminPortalEnabled.value = false
            _state.value = resolved
        } else if (!cachedDocMissing && !fastStartedFromConfirmedTrue && !serverConfirmedInSession) {
            // Safe startup: never enable Admin Portal from an unconfirmed cached true when there is no
            // valid last-confirmed true setting for this project.
            _isAdminPortalEnabled.value = false
            _state.value = resolved
        }
    }

    private fun scheduleRetryLocked() {
        retryJob?.cancel()
        val delayMs = RETRY_DELAYS_MS[consecutiveFailures.coerceAtMost(RETRY_DELAYS_MS.lastIndex)]
        consecutiveFailures += 1
        retryJob = scope.launch {
            delay(delayMs)
            synchronized(lock) {
                attachListenerLocked()
            }
        }
    }

    private fun tearDownLocked() {
        listenerRegistration?.remove()
        listenerRegistration = null
        retryJob?.cancel()
        retryJob = null
        authListener?.let { listener ->
            runCatching { boundAuth?.removeAuthStateListener(listener) }
        }
        authListener = null
    }

    internal fun resetInMemoryStateForTesting() {
        synchronized(lock) {
            tearDownLocked()
            boundDbIdentity = 0
            boundDb = null
            boundAuth = null
            lastAuthUid = null
            consecutiveFailures = 0
            serverConfirmedInSession = false
            fastStartedFromConfirmedTrue = false
            lastFailedWithPermissionDenied = false
            lastServerSnapshotReceivedNanos = 0L
            _isAdminPortalEnabled.value = false
            _state.value = AdminPortalSettings(adminPortalEnabled = false, isLoading = true)
        }
    }

    internal fun resetForTesting(context: Context? = null) {
        resetInMemoryStateForTesting()
        clearConfirmedState(context)
    }
}
