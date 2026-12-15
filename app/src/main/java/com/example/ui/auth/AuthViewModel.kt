package com.example.ui.auth

import android.app.Activity
import android.content.Context
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AdminPortalSettings
import com.example.data.AdminRepository
import com.example.data.AuthRepository
import com.example.data.DeliveryRepository
import com.example.data.InMemoryPortalCredentialsStore
import com.example.data.PortalCredentialsStore
import com.example.data.SavedPortalCredentials
import com.example.data.ShopOwnerRepository
import com.example.model.UserProfile
import com.example.model.UserRole
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ProfileGateState {
    data object Unauthenticated : ProfileGateState
    data object LoadingProfile : ProfileGateState
    data object NeedsRegistration : ProfileGateState
    data class Authenticated(val profile: UserProfile) : ProfileGateState
    data class Error(val message: String) : ProfileGateState
}

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModel(
    private val authRepository: AuthRepository,
    private val shopOwnerRepository: ShopOwnerRepository,
    private val deliveryRepository: DeliveryRepository,
    private val adminRepository: AdminRepository,
    private val credentialsStore: PortalCredentialsStore = InMemoryPortalCredentialsStore(),
    private val sessionUidFlowProvider: (() -> Flow<String?>)? = null,
    private val userProfileFlowProvider: ((String) -> Flow<UserProfile?>)? = null,
    private val adminAccessVerifier: (suspend (uid: String, user: FirebaseUser?) -> Boolean)? = null,
    private val customerLoginExecutor: (suspend (String, String) -> Result<String>)? = null,
    private val portalLoginExecutor: (suspend (String, String, UserRole) -> Result<String>)? = null,
    private val signOutExecutor: (suspend (Context) -> Unit)? = null,
    private val adminRegistrationEnabledFlowProvider: (() -> Flow<Boolean>)? = null,
    private val adminPortalSettingsFlowProvider: (() -> Flow<AdminPortalSettings>)? = null,
) : ViewModel() {

    private val _selectedPortal = MutableStateFlow(UserRole.CUSTOMER)
    val selectedPortal: StateFlow<UserRole> = _selectedPortal.asStateFlow()

    private val _adminPortalRetryTick = MutableStateFlow(0)

    fun retryAdminPortalSettingsCheck() {
        if (adminPortalSettingsFlowProvider == null) {
            authRepository.refreshAdminPortalSettings()
        } else {
            _adminPortalRetryTick.value += 1
        }
    }

    val adminPortalSettings: StateFlow<AdminPortalSettings> =
        if (adminPortalSettingsFlowProvider == null) {
            authRepository.observeAdminPortalSettingsState()
        } else {
            _adminPortalRetryTick
                .flatMapLatest {
                    adminPortalSettingsFlowProvider.invoke()
                        .catch { err ->
                            if (err is CancellationException) throw err
                            emit(
                                AdminPortalSettings(
                                    adminPortalEnabled = false,
                                    isLoading = false,
                                    loadError = err.localizedMessage ?: "Failed to load appConfigPortal/adminSettings.",
                                    errorCode = err::class.java.simpleName,
                                )
                            )
                        }
                }
                .stateIn(
                    viewModelScope,
                    SharingStarted.WhileSubscribed(5000L),
                    AdminPortalSettings(adminPortalEnabled = false, isLoading = true, loadError = null),
                )
        }

    val isAdminPortalEnabled: StateFlow<Boolean> =
        if (adminPortalSettingsFlowProvider == null) {
            authRepository.observeAdminPortalEnabledState()
        } else {
            adminPortalSettings
                .map { !it.isLoading && it.loadError == null && it.adminPortalEnabled }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)
        }

    val isAdminRegistrationEnabled: StateFlow<Boolean> = (
        adminRegistrationEnabledFlowProvider?.invoke()
            ?: authRepository.observeAdminRegistrationEnabled()
        )
        .catch { err ->
            if (err is CancellationException) throw err
            emit(false)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    private val _portalCredentials = MutableStateFlow(credentialsStore.getAllPortalCredentials())
    val portalCredentials: StateFlow<Map<UserRole, SavedPortalCredentials>> = _portalCredentials.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _authNotice = MutableStateFlow<String?>(null)
    val authNotice: StateFlow<String?> = _authNotice.asStateFlow()

    private val _isEmailRegistrationInFlight = MutableStateFlow(false)
    private val _isPortalLoginInFlight = MutableStateFlow(false)

    private val _phoneVerificationId = MutableStateFlow<String?>(null)
    val phoneVerificationId: StateFlow<String?> = _phoneVerificationId.asStateFlow()

    private val _phoneOtpSentTo = MutableStateFlow<String?>(null)
    val phoneOtpSentTo: StateFlow<String?> = _phoneOtpSentTo.asStateFlow()

    private var phoneResendToken: PhoneAuthProvider.ForceResendingToken? = null

    val currentUser: StateFlow<FirebaseUser?> = authRepository.authStateFlow()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000L),
            if (sessionUidFlowProvider == null) Firebase.auth.currentUser else null,
        )

    private val activeSessionUid: StateFlow<String?> = (
        sessionUidFlowProvider?.invoke()
            ?: currentUser.map { it?.uid }
        ).stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000L),
            if (sessionUidFlowProvider == null) Firebase.auth.currentUser?.uid else null,
        )

    val gateState: StateFlow<ProfileGateState> = combine(
        activeSessionUid,
        _isEmailRegistrationInFlight,
        _isPortalLoginInFlight,
    ) { uid, registrationInFlight, portalLoginInFlight ->
        Triple(uid, registrationInFlight, portalLoginInFlight)
    }.flatMapLatest { (uid, registrationInFlight, portalLoginInFlight) ->
        if (uid.isNullOrBlank() || registrationInFlight || portalLoginInFlight) {
            flowOf(ProfileGateState.Unauthenticated)
        } else {
            (userProfileFlowProvider?.invoke(uid) ?: authRepository.observeUserProfile(uid))
                .map { profile ->
                    when {
                        profile == null -> ProfileGateState.NeedsRegistration
                        UserRole.fromRaw(profile.role) == UserRole.ADMIN -> {
                            val user = currentUser.value
                            val verifiedAdmin = if (adminAccessVerifier != null) {
                                adminAccessVerifier.invoke(uid, user)
                            } else if (user != null) {
                                authRepository.verifyAdminAccess(user)
                            } else {
                                false
                            }
                            if (verifiedAdmin) {
                                clearMismatchedPortalCredentials(UserRole.ADMIN, profile.uid)
                                ProfileGateState.Authenticated(profile)
                            } else {
                                credentialsStore.clearForAccount(uid, UserRole.ADMIN)
                                _portalCredentials.value = credentialsStore.getAllPortalCredentials()
                                authRepository.signOutSilently()
                                ProfileGateState.Error("This account does not have administrator privileges.")
                            }
                        }
                        else -> {
                            clearMismatchedPortalCredentials(UserRole.fromRaw(profile.role), profile.uid)
                            ProfileGateState.Authenticated(profile)
                        }
                    }
                }
                .catch { err ->
                    if (err is CancellationException) throw err
                    emit(ProfileGateState.Error(err.localizedMessage ?: "Failed to load user profile."))
                }
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000L),
        if (sessionUidFlowProvider == null && Firebase.auth.currentUser == null) {
            ProfileGateState.Unauthenticated
        } else {
            ProfileGateState.LoadingProfile
        },
    )

    fun selectPortal(role: UserRole) {
        _selectedPortal.value = role
        _portalCredentials.value = credentialsStore.getAllPortalCredentials()
        _authError.value = null
        _authNotice.value = null
    }

    fun setAuthNotice(notice: String?) {
        _authNotice.value = notice
    }

    fun clearSavedCredentials(role: UserRole) {
        credentialsStore.clearPortalCredentials(role)
        _portalCredentials.value = credentialsStore.getAllPortalCredentials()
    }

    fun clearError() {
        _authError.value = null
        _authNotice.value = null
    }

    fun resetPhoneOtp() {
        _phoneVerificationId.value = null
        _phoneOtpSentTo.value = null
        phoneResendToken = null
        _authError.value = null
    }

    fun attemptSilentAutoSignIn(context: Context) {
        viewModelScope.launch {
            authRepository.attemptAutoSignIn(context)
        }
    }

    fun signInWithGoogle(activity: Activity, onSignedIn: (() -> Unit)? = null) {
        viewModelScope.launch {
            _isBusy.value = true
            _authError.value = null
            val res = authRepository.signInWithGoogle(activity)
            _isBusy.value = false
            res.onSuccess {
                resetPhoneOtp()
                onSignedIn?.invoke()
            }.onFailure { err ->
                if (err !is GetCredentialCancellationException) {
                    _authError.value = err.localizedMessage ?: "Google Sign-In failed."
                }
            }
        }
    }

    fun sendPhoneOtp(activity: Activity, rawPhone: String, isResend: Boolean = false) {
        val e164 = authRepository.normalizePhoneToE164(rawPhone)
        if (e164 == null) {
            _authError.value = "Enter a valid 10-digit mobile number or E.164 number (e.g. +919876543210)."
            return
        }
        _isBusy.value = true
        _authError.value = null
        authRepository.startPhoneVerification(
            activity = activity,
            rawPhone = e164,
            resendToken = if (isResend) phoneResendToken else null,
            onCodeSent = { verificationId, token ->
                _isBusy.value = false
                _phoneVerificationId.value = verificationId
                _phoneOtpSentTo.value = e164
                phoneResendToken = token
            },
            onAutoVerifiedCredential = { credential ->
                viewModelScope.launch {
                    val res = authRepository.signInWithPhoneCredential(credential)
                    _isBusy.value = false
                    res.onSuccess { resetPhoneOtp() }
                        .onFailure { _authError.value = it.localizedMessage ?: "Phone verification failed." }
                }
            },
            onError = { message ->
                _isBusy.value = false
                _authError.value = message
            },
        )
    }

    fun verifyPhoneOtp(smsCode: String) {
        val verificationId = _phoneVerificationId.value
        if (verificationId.isNullOrBlank()) {
            _authError.value = "Please request an OTP first."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _authError.value = null
            val res = authRepository.verifyPhoneOtpCode(verificationId, smsCode)
            _isBusy.value = false
            res.onSuccess {
                resetPhoneOtp()
            }.onFailure { err ->
                _authError.value = err.localizedMessage ?: "Invalid OTP code."
            }
        }
    }

    fun loginCustomerWithEmail(
        email: String,
        password: String,
    ) {
        val emailErr = CustomerAuthValidator.validateEmail(email)
        val passErr = CustomerAuthValidator.validateLoginPassword(password)
        if (emailErr != null) {
            _authError.value = emailErr
            return
        }
        if (passErr != null) {
            _authError.value = passErr
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _isPortalLoginInFlight.value = true
            _authError.value = null
            _authNotice.value = null
            val res = try {
                customerLoginExecutor?.invoke(email, password)
                    ?: authRepository.signInCustomerWithEmail(email, password).map { it.uid }
            } finally {
                _isPortalLoginInFlight.value = false
                _isBusy.value = false
            }
            res.onSuccess { uid ->
                saveCredentialsForLogin(
                    role = UserRole.CUSTOMER,
                    email = email,
                    password = password,
                    uid = uid,
                )
            }.onFailure { err ->
                _authError.value = err.localizedMessage ?: "Login failed. Please try again."
            }
        }
    }

    fun registerCustomerWithEmail(
        fullName: String,
        email: String,
        phone: String,
        password: String,
        confirmPassword: String,
    ) {
        val validationError = CustomerAuthValidator.validateFullName(fullName)
            ?: CustomerAuthValidator.validateEmail(email)
            ?: CustomerAuthValidator.validatePhone(phone)
            ?: CustomerAuthValidator.validateRegistrationPassword(password)
            ?: CustomerAuthValidator.validateConfirmPassword(password, confirmPassword)
        if (validationError != null) {
            _authError.value = validationError
            return
        }

        viewModelScope.launch {
            _isBusy.value = true
            _isEmailRegistrationInFlight.value = true
            _authError.value = null
            _authNotice.value = null
            val res = authRepository.registerCustomerWithEmail(fullName, email, phone, password)
            res.onSuccess { createdUser ->
                saveCredentialsForLogin(
                    role = UserRole.CUSTOMER,
                    email = email,
                    password = password,
                    uid = createdUser.uid,
                )
            }
            _isEmailRegistrationInFlight.value = false
            _isBusy.value = false
            res.onFailure { err ->
                _authError.value = err.localizedMessage ?: "Customer registration failed."
            }
        }
    }

    fun sendCustomerPasswordReset(email: String) {
        val emailErr = CustomerAuthValidator.validateEmail(email)
        if (emailErr != null) {
            _authError.value = emailErr
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _authError.value = null
            _authNotice.value = null
            val res = authRepository.sendPasswordResetEmail(email)
            _isBusy.value = false
            res.onSuccess {
                _authNotice.value = "Password reset link sent to ${email.trim()}. Please check your inbox."
            }.onFailure { err ->
                _authError.value = err.localizedMessage ?: "Could not send password reset email."
            }
        }
    }

    fun loginPortalWithEmail(
        role: UserRole,
        email: String,
        password: String,
    ) {
        val emailErr = CustomerAuthValidator.validateEmail(email)
        val passErr = CustomerAuthValidator.validateLoginPassword(password)
        if (emailErr != null) {
            _authError.value = emailErr
            return
        }
        if (passErr != null) {
            _authError.value = passErr
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _isPortalLoginInFlight.value = true
            _authError.value = null
            _authNotice.value = null
            val res = try {
                portalLoginExecutor?.invoke(email, password, role)
                    ?: authRepository.signInWithEmailForPortal(email, password, role).map { it.uid }
            } finally {
                _isPortalLoginInFlight.value = false
                _isBusy.value = false
            }
            res.onSuccess { uid ->
                saveCredentialsForLogin(
                    role = role,
                    email = email,
                    password = password,
                    uid = uid,
                )
            }.onFailure { err ->
                _authError.value = err.localizedMessage ?: "Login failed. Please try again."
            }
        }
    }

    private fun clearMismatchedPortalCredentials(role: UserRole, activeUid: String) {
        val cleanUid = activeUid.trim()
        if (cleanUid.isEmpty()) return
        val existing = credentialsStore.getPortalCredentials(role)
        if (existing.hasCredentials && existing.uid.isNotBlank() && existing.uid != cleanUid) {
            credentialsStore.clearPortalCredentials(role)
            _portalCredentials.value = credentialsStore.getAllPortalCredentials()
        }
    }

    private fun saveCredentialsForLogin(
        role: UserRole,
        email: String,
        password: String,
        uid: String,
    ) {
        credentialsStore.savePortalCredentials(
            role = role,
            email = email.trim(),
            password = password,
            uid = uid,
        )
        _portalCredentials.value = credentialsStore.getAllPortalCredentials()
    }

    fun registerShopOwnerWithEmail(
        fullName: String,
        shopName: String,
        email: String,
        phone: String,
        shopAddress: String,
        password: String,
        confirmPassword: String,
    ) {
        val validationError = CustomerAuthValidator.validateFullName(fullName)
            ?: CustomerAuthValidator.validateShopName(shopName)
            ?: CustomerAuthValidator.validateEmail(email)
            ?: CustomerAuthValidator.validatePhone(phone)
            ?: CustomerAuthValidator.validateAddress(shopAddress, "Shop address")
            ?: CustomerAuthValidator.validateRegistrationPassword(password)
            ?: CustomerAuthValidator.validateConfirmPassword(password, confirmPassword)
        if (validationError != null) {
            _authError.value = validationError
            return
        }

        viewModelScope.launch {
            _isBusy.value = true
            _isEmailRegistrationInFlight.value = true
            _authError.value = null
            _authNotice.value = null

            val accountRes = authRepository.createEmailPasswordAccount(email, password, fullName)
            val createdUser = accountRes.getOrNull()
            if (createdUser == null) {
                _isEmailRegistrationInFlight.value = false
                _isBusy.value = false
                _authError.value = accountRes.exceptionOrNull()?.localizedMessage ?: "Shop registration failed."
                return@launch
            }

            val regRes = shopOwnerRepository.registerShopOwner(
                ownerFullName = fullName,
                shopName = shopName,
                phone = phone,
                email = email,
                shopAddress = shopAddress,
            )
            if (regRes.isSuccess) {
                saveCredentialsForLogin(
                    role = UserRole.SHOP_OWNER,
                    email = email,
                    password = password,
                    uid = createdUser.uid,
                )
                authRepository.syncFcmToken(createdUser.uid)
            } else {
                authRepository.rollbackUnregisteredUser(createdUser)
                _authError.value = regRes.exceptionOrNull()?.localizedMessage ?: "Shop registration failed."
            }
            _isEmailRegistrationInFlight.value = false
            _isBusy.value = false
        }
    }

    fun registerDeliveryWithEmail(
        fullName: String,
        email: String,
        phone: String,
        address: String,
        vehicleType: String,
        shopId: String,
        password: String,
        confirmPassword: String,
    ) {
        val normalizedShopId = CustomerAuthValidator.normalizeShopId(shopId)
        val validationError = CustomerAuthValidator.validateFullName(fullName)
            ?: CustomerAuthValidator.validateEmail(email)
            ?: CustomerAuthValidator.validatePhone(phone)
            ?: CustomerAuthValidator.validateAddress(address, "Address")
            ?: CustomerAuthValidator.validateVehicleType(vehicleType)
            ?: CustomerAuthValidator.validateShopOwnerUniqueId(normalizedShopId)
            ?: CustomerAuthValidator.validateRegistrationPassword(password)
            ?: CustomerAuthValidator.validateConfirmPassword(password, confirmPassword)
        if (validationError != null) {
            _authError.value = validationError
            return
        }

        viewModelScope.launch {
            _isBusy.value = true
            _isEmailRegistrationInFlight.value = true
            _authError.value = null
            _authNotice.value = null

            val accountRes = authRepository.createEmailPasswordAccount(email, password, fullName)
            val createdUser = accountRes.getOrNull()
            if (createdUser == null) {
                _isEmailRegistrationInFlight.value = false
                _isBusy.value = false
                _authError.value = accountRes.exceptionOrNull()?.localizedMessage ?: "Delivery partner registration failed."
                return@launch
            }

            val regRes = deliveryRepository.registerDeliveryPartner(
                fullName = fullName,
                phone = phone,
                email = email,
                address = address,
                vehicleType = vehicleType,
                shopId = normalizedShopId,
            )
            if (regRes.isSuccess) {
                saveCredentialsForLogin(
                    role = UserRole.DELIVERY_PARTNER,
                    email = email,
                    password = password,
                    uid = createdUser.uid,
                )
                authRepository.syncFcmToken(createdUser.uid)
            } else {
                authRepository.rollbackUnregisteredUser(createdUser)
                _authError.value = regRes.exceptionOrNull()?.localizedMessage ?: "Delivery partner registration failed."
            }
            _isEmailRegistrationInFlight.value = false
            _isBusy.value = false
        }
    }

    fun registerAdminWithEmail(
        registrationCode: String,
        fullName: String,
        email: String,
        phone: String,
        password: String,
        confirmPassword: String,
    ) {
        if (!isAdminRegistrationEnabled.value) {
            _authError.value = "Admin registration is currently disabled."
            return
        }
        val validationError = CustomerAuthValidator.validateAdminCode(registrationCode)
            ?: CustomerAuthValidator.validateFullName(fullName)
            ?: CustomerAuthValidator.validateEmail(email)
            ?: CustomerAuthValidator.validatePhone(phone)
            ?: CustomerAuthValidator.validateRegistrationPassword(password)
            ?: CustomerAuthValidator.validateConfirmPassword(password, confirmPassword)
        if (validationError != null) {
            _authError.value = validationError
            return
        }

        viewModelScope.launch {
            _isBusy.value = true
            _isEmailRegistrationInFlight.value = true
            _authError.value = null
            _authNotice.value = null

            val currentlyEnabled = isAdminRegistrationEnabled.value && (
                adminRegistrationEnabledFlowProvider != null ||
                    authRepository.isAdminRegistrationEnabled()
                )
            if (!currentlyEnabled) {
                _isEmailRegistrationInFlight.value = false
                _isBusy.value = false
                _authError.value = "Admin registration is currently disabled."
                return@launch
            }

            val accountRes = authRepository.createEmailPasswordAccount(email, password, fullName)
            val createdUser = accountRes.getOrNull()
            if (createdUser == null) {
                _isEmailRegistrationInFlight.value = false
                _isBusy.value = false
                _authError.value = accountRes.exceptionOrNull()?.localizedMessage ?: "Admin registration failed."
                return@launch
            }

            val regRes = adminRepository.registerAdmin(
                registrationCode = registrationCode,
                fullName = fullName,
                phone = phone,
                email = email,
            )
            if (regRes.isSuccess) {
                saveCredentialsForLogin(
                    role = UserRole.ADMIN,
                    email = email,
                    password = password,
                    uid = createdUser.uid,
                )
                authRepository.syncFcmToken(createdUser.uid)
            } else {
                authRepository.rollbackUnregisteredUser(createdUser)
                _authError.value = regRes.exceptionOrNull()?.localizedMessage ?: "Admin registration failed."
            }
            _isEmailRegistrationInFlight.value = false
            _isBusy.value = false
        }
    }

    fun registerCustomer(
        fullName: String,
        phone: String,
        email: String,
        address: String,
        pinCode: String,
    ) {
        if (fullName.trim().length < 2 || phone.trim().length < 7 || address.trim().length < 5 || pinCode.trim().length < 4) {
            _authError.value = "Please fill in full name, mobile number, full address, and PIN code."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _authError.value = null
            val res = authRepository.registerCustomerProfile(fullName, phone, email, address, pinCode)
            _isBusy.value = false
            res.onFailure {
                _authError.value = it.localizedMessage ?: "Customer registration failed."
            }
        }
    }

    fun registerShopOwner(
        ownerFullName: String,
        shopName: String,
        phone: String,
        email: String,
        shopAddress: String,
        pinCode: String,
        category: String,
        description: String,
    ) {
        if (ownerFullName.trim().length < 2 || shopName.trim().length < 2 || phone.trim().length < 7 || shopAddress.trim().length < 5) {
            _authError.value = "Please complete all required shop registration fields."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _authError.value = null
            val res = shopOwnerRepository.registerShopOwner(
                ownerFullName, shopName, phone, email, shopAddress, pinCode, category, description
            )
            _isBusy.value = false
            res.onFailure {
                _authError.value = it.localizedMessage ?: "Shop registration failed."
            }
        }
    }

    fun registerDeliveryPartner(
        fullName: String,
        phone: String,
        email: String,
        address: String,
        vehicleType: String,
        vehicleNumber: String = "",
        shopId: String = "",
    ) {
        val normalizedShopId = CustomerAuthValidator.normalizeShopId(shopId)
        val validationError = CustomerAuthValidator.validateFullName(fullName)
            ?: CustomerAuthValidator.validatePhone(phone)
            ?: CustomerAuthValidator.validateAddress(address, "Address")
            ?: CustomerAuthValidator.validateVehicleType(vehicleType)
            ?: CustomerAuthValidator.validateShopOwnerUniqueId(normalizedShopId)
        if (validationError != null) {
            _authError.value = validationError
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _authError.value = null
            val res = deliveryRepository.registerDeliveryPartner(
                fullName = fullName,
                phone = phone,
                email = email,
                address = address,
                vehicleType = vehicleType,
                vehicleNumber = vehicleNumber,
                shopId = normalizedShopId,
            )
            _isBusy.value = false
            res.onFailure { err ->
                _authError.value = err.localizedMessage
                    ?: "Delivery partner registration failed."
            }
        }
    }

    fun registerAdmin(
        registrationCode: String,
        fullName: String,
        phone: String,
        email: String,
    ) {
        if (!isAdminRegistrationEnabled.value) {
            _authError.value = "Admin registration is currently disabled."
            return
        }
        if (registrationCode.isBlank() || fullName.trim().length < 2 || phone.trim().length < 7) {
            _authError.value = "Admin registration code, name, and phone are required."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _authError.value = null
            val currentlyEnabled = isAdminRegistrationEnabled.value && (
                adminRegistrationEnabledFlowProvider != null ||
                    authRepository.isAdminRegistrationEnabled()
                )
            if (!currentlyEnabled) {
                _isBusy.value = false
                _authError.value = "Admin registration is currently disabled."
                return@launch
            }
            val res = adminRepository.registerAdmin(registrationCode, fullName, phone, email)
            _isBusy.value = false
            res.onFailure {
                _authError.value = it.localizedMessage ?: "Admin verification failed."
            }
        }
    }

    fun signOut(context: Context) {
        viewModelScope.launch {
            // Preserve saved login credentials across logout so login fields prefill next time;
            // only terminate the authenticated Firebase session and transient UI/registration state.
            _portalCredentials.value = credentialsStore.getAllPortalCredentials()
            resetPhoneOtp()
            if (signOutExecutor != null) {
                signOutExecutor.invoke(context)
            } else {
                authRepository.signOut(context)
            }
        }
    }
}
