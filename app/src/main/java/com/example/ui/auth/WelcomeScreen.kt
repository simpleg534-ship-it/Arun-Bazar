package com.example.ui.auth

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.UserRole
import com.example.ui.components.ErrorBanner
import com.example.ui.theme.StatusOpenGreen
import com.google.firebase.auth.FirebaseUser

@Composable
fun WelcomeAndAuthFlow(
    authViewModel: AuthViewModel,
    currentUser: FirebaseUser?,
    needsRegistration: Boolean,
) {
    val selectedPortal by authViewModel.selectedPortal.collectAsStateWithLifecycle()
    val adminPortalEnabled by authViewModel.isAdminPortalEnabled.collectAsStateWithLifecycle()
    val adminRegistrationEnabled by authViewModel.isAdminRegistrationEnabled.collectAsStateWithLifecycle()
    val isBusy by authViewModel.isBusy.collectAsStateWithLifecycle()
    val authError by authViewModel.authError.collectAsStateWithLifecycle()
    val phoneVerificationId by authViewModel.phoneVerificationId.collectAsStateWithLifecycle()
    val phoneOtpSentTo by authViewModel.phoneOtpSentTo.collectAsStateWithLifecycle()

    var showPortalForm by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(needsRegistration, selectedPortal, adminPortalEnabled, adminRegistrationEnabled) {
        if (!needsRegistration && selectedPortal == UserRole.ADMIN && !adminPortalEnabled) {
            showPortalForm = false
            authViewModel.selectPortal(UserRole.CUSTOMER)
        } else if (needsRegistration && selectedPortal == UserRole.ADMIN && !adminRegistrationEnabled) {
            authViewModel.selectPortal(UserRole.CUSTOMER)
        }
    }

    val context = LocalContext.current
    val activity = context as? Activity

    if (showPortalForm && !needsRegistration && (selectedPortal != UserRole.ADMIN || adminPortalEnabled)) {
        PortalAuthFormOverlay(
            authViewModel = authViewModel,
            onBackToPortals = {
                showPortalForm = false
                authViewModel.clearError()
            },
        )
        return
    }

    if (showPortalForm || needsRegistration) {
        BackHandler(enabled = !needsRegistration) {
            showPortalForm = false
            authViewModel.clearError()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                if (!showPortalForm && !needsRegistration) {
                    PortalSelectionContent(
                        onSelectPortal = { role ->
                            if (role == UserRole.ADMIN && !adminPortalEnabled) return@PortalSelectionContent
                            authViewModel.selectPortal(role)
                            showPortalForm = true
                        },
                        adminPortalEnabled = adminPortalEnabled,
                        adminRegistrationEnabled = adminRegistrationEnabled,
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!needsRegistration) {
                            IconButton(
                                onClick = {
                                    showPortalForm = false
                                    authViewModel.clearError()
                                },
                                modifier = Modifier.testTag("back_to_portals_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                )
                            }
                        }
                        Text(
                            text = when (selectedPortal) {
                                UserRole.CUSTOMER -> "Customer Portal"
                                UserRole.SHOP_OWNER -> "Shop Owner Portal"
                                UserRole.DELIVERY_PARTNER -> "Delivery Partner Portal"
                                UserRole.ADMIN -> "Admin Portal"
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    if (needsRegistration && currentUser != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Signed in as ${currentUser.email?.ifBlank { null } ?: currentUser.phoneNumber?.ifBlank { null } ?: currentUser.uid}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { authViewModel.signOut(context) }) {
                                Text("Switch Account")
                            }
                        }
                    }

                    if (!authError.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        ErrorBanner(
                            message = authError.orEmpty(),
                            onDismiss = { authViewModel.clearError() },
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    if (currentUser == null) {
                        var usePhoneOtp by rememberSaveable { mutableStateOf(false) }
                        var phoneInput by rememberSaveable { mutableStateOf("") }
                        var otpInput by rememberSaveable { mutableStateOf("") }

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(modifier = Modifier.padding(20.dp)) {
                                Text(
                                    text = "Step 1: Verify Your Account",
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Authenticate securely with Google or Mobile OTP. Existing accounts open their dashboard immediately; new accounts complete role registration next.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(modifier = Modifier.height(14.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("auth_method_google")
                                            .clickable {
                                                usePhoneOtp = false
                                                authViewModel.clearError()
                                            },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (!usePhoneOtp) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = "Google",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (!usePhoneOtp) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("auth_method_phone_otp")
                                            .clickable {
                                                usePhoneOtp = true
                                                authViewModel.clearError()
                                            },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (usePhoneOtp) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = "Phone OTP",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (usePhoneOtp) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                if (!usePhoneOtp) {
                                    Button(
                                        onClick = {
                                            if (activity != null) {
                                                authViewModel.signInWithGoogle(activity)
                                            }
                                        },
                                        enabled = !isBusy,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                            .testTag("google_sign_in_button"),
                                    ) {
                                        if (isBusy) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(22.dp),
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                strokeWidth = 2.dp,
                                            )
                                        } else {
                                            Text("Sign in with Google")
                                        }
                                    }
                                } else if (phoneVerificationId == null) {
                                    OutlinedTextField(
                                        value = phoneInput,
                                        onValueChange = { phoneInput = it },
                                        label = { Text("Mobile Number (e.g. 9876543210 or +91...)") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("phone_otp_number_input"),
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(
                                        onClick = {
                                            if (activity != null) {
                                                authViewModel.sendPhoneOtp(activity, phoneInput)
                                            }
                                        },
                                        enabled = !isBusy,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                            .testTag("send_otp_button"),
                                    ) {
                                        if (isBusy) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(22.dp),
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                strokeWidth = 2.dp,
                                            )
                                        } else {
                                            Text("Send OTP")
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "Enter the 6-digit OTP sent to ${phoneOtpSentTo.orEmpty()}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    OutlinedTextField(
                                        value = otpInput,
                                        onValueChange = { otpInput = it.filter { ch -> ch.isDigit() }.take(6) },
                                        label = { Text("6-Digit OTP Code") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("otp_code_input"),
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(
                                        onClick = { authViewModel.verifyPhoneOtp(otpInput) },
                                        enabled = !isBusy && otpInput.length >= 6,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                            .testTag("verify_otp_button"),
                                    ) {
                                        if (isBusy) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(22.dp),
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                strokeWidth = 2.dp,
                                            )
                                        } else {
                                            Text("Verify & Sign In")
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        TextButton(
                                            onClick = {
                                                otpInput = ""
                                                authViewModel.resetPhoneOtp()
                                            },
                                            enabled = !isBusy,
                                        ) {
                                            Text("Change Number")
                                        }
                                        TextButton(
                                            onClick = {
                                                if (activity != null) {
                                                    authViewModel.sendPhoneOtp(
                                                        activity = activity,
                                                        rawPhone = phoneOtpSentTo ?: phoneInput,
                                                        isResend = true,
                                                    )
                                                }
                                            },
                                            enabled = !isBusy,
                                        ) {
                                            Text("Resend OTP")
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // Role switcher chips in case user picked a different portal after signing in
                        RoleSelectorRow(
                            selectedRole = selectedPortal,
                            adminRegistrationEnabled = adminRegistrationEnabled,
                            onSelect = { authViewModel.selectPortal(it) },
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        when (selectedPortal) {
                            UserRole.CUSTOMER -> CustomerRegistrationForm(
                                defaultName = currentUser.displayName.orEmpty(),
                                defaultPhone = currentUser.phoneNumber.orEmpty(),
                                defaultEmail = currentUser.email.orEmpty(),
                                isBusy = isBusy,
                                onSubmit = authViewModel::registerCustomer,
                            )
                            UserRole.SHOP_OWNER -> ShopOwnerRegistrationForm(
                                defaultName = currentUser.displayName.orEmpty(),
                                defaultPhone = currentUser.phoneNumber.orEmpty(),
                                defaultEmail = currentUser.email.orEmpty(),
                                isBusy = isBusy,
                                onSubmit = authViewModel::registerShopOwner,
                            )
                            UserRole.DELIVERY_PARTNER -> DeliveryRegistrationForm(
                                defaultName = currentUser.displayName.orEmpty(),
                                defaultPhone = currentUser.phoneNumber.orEmpty(),
                                defaultEmail = currentUser.email.orEmpty(),
                                isBusy = isBusy,
                                onSubmit = authViewModel::registerDeliveryPartner,
                            )
                            UserRole.ADMIN -> {
                                if (adminRegistrationEnabled) {
                                    AdminRegistrationForm(
                                        defaultName = currentUser.displayName.orEmpty(),
                                        defaultPhone = currentUser.phoneNumber.orEmpty(),
                                        defaultEmail = currentUser.email.orEmpty(),
                                        isBusy = isBusy,
                                        onSubmit = authViewModel::registerAdmin,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PortalSelectionContent(
    onSelectPortal: (UserRole) -> Unit,
    modifier: Modifier = Modifier,
    adminPortalEnabled: Boolean = false,
    adminRegistrationEnabled: Boolean = false,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        WelcomeHeroSection()
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = "Choose Your Portal",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Sign in or register with your dedicated role workspace",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(14.dp))

        PortalOptionCard(
            title = "Customer Login / Register",
            subtitle = "Browse verified shops, add to cart & track orders",
            icon = Icons.Filled.ShoppingBag,
            accent = MaterialTheme.colorScheme.primary,
            tag = "portal_customer",
            onClick = { onSelectPortal(UserRole.CUSTOMER) },
        )
        Spacer(modifier = Modifier.height(12.dp))
        PortalOptionCard(
            title = "Shop Owner Login / Register",
            subtitle = "Submit shop for approval, upload products & manage hours",
            icon = Icons.Filled.Storefront,
            accent = MaterialTheme.colorScheme.secondary,
            tag = "portal_shop_owner",
            onClick = { onSelectPortal(UserRole.SHOP_OWNER) },
        )
        Spacer(modifier = Modifier.height(12.dp))
        PortalOptionCard(
            title = "Delivery Partner Login / Register",
            subtitle = "Register for approval & deliver assigned orders",
            icon = Icons.Filled.LocalShipping,
            accent = MaterialTheme.colorScheme.tertiary,
            tag = "portal_delivery_partner",
            onClick = { onSelectPortal(UserRole.DELIVERY_PARTNER) },
        )
        if (adminPortalEnabled) {
            Spacer(modifier = Modifier.height(12.dp))
            PortalOptionCard(
                title = if (adminRegistrationEnabled) "Admin Login / Register" else "Admin Login",
                subtitle = "Approve shops & partners, manage marketplace",
                icon = Icons.Filled.AdminPanelSettings,
                accent = Color(0xFF1E293B),
                tag = "portal_admin",
                onClick = { onSelectPortal(UserRole.ADMIN) },
            )
        }
    }
}

@Composable
fun PortalAuthFormOverlay(
    authViewModel: AuthViewModel,
    onBackToPortals: () -> Unit,
    initialRegisterMode: Boolean = false,
) {
    val selectedPortal by authViewModel.selectedPortal.collectAsStateWithLifecycle()
    val adminPortalEnabled by authViewModel.isAdminPortalEnabled.collectAsStateWithLifecycle()
    val adminRegistrationEnabled by authViewModel.isAdminRegistrationEnabled.collectAsStateWithLifecycle()
    val isBusy by authViewModel.isBusy.collectAsStateWithLifecycle()
    val authError by authViewModel.authError.collectAsStateWithLifecycle()
    val authNotice by authViewModel.authNotice.collectAsStateWithLifecycle()
    val portalCredentials by authViewModel.portalCredentials.collectAsStateWithLifecycle()

    var isPortalRegisterMode by rememberSaveable(selectedPortal, initialRegisterMode) {
        mutableStateOf(
            initialRegisterMode && (selectedPortal != UserRole.ADMIN || adminRegistrationEnabled)
        )
    }

    LaunchedEffect(selectedPortal, adminPortalEnabled, adminRegistrationEnabled, isPortalRegisterMode) {
        if (selectedPortal == UserRole.ADMIN && !adminPortalEnabled) {
            isPortalRegisterMode = false
            authViewModel.selectPortal(UserRole.CUSTOMER)
            onBackToPortals()
        } else if (selectedPortal == UserRole.ADMIN && !adminRegistrationEnabled && isPortalRegisterMode) {
            isPortalRegisterMode = false
            authViewModel.clearError()
        }
    }

    BackHandler {
        if (isPortalRegisterMode) {
            isPortalRegisterMode = false
            authViewModel.clearError()
        } else {
            onBackToPortals()
        }
    }

    val navigateBackToPortals = {
        isPortalRegisterMode = false
        authViewModel.clearError()
        onBackToPortals()
    }
    val switchToLogin = {
        isPortalRegisterMode = false
        authViewModel.clearError()
    }
    val switchToRegister = {
        isPortalRegisterMode = true
        authViewModel.clearError()
    }

    key(selectedPortal) {
        when (selectedPortal) {
            UserRole.CUSTOMER -> {
                val saved = portalCredentials[UserRole.CUSTOMER]
                if (isPortalRegisterMode) {
                    CustomerRegistrationScreen(
                        isBusy = isBusy,
                        authError = authError,
                        onBack = switchToLogin,
                        onCreateAccount = authViewModel::registerCustomerWithEmail,
                        onNavigateToLogin = switchToLogin,
                        onClearFeedback = authViewModel::clearError,
                    )
                } else {
                    CustomerLoginScreen(
                        isBusy = isBusy,
                        authError = authError,
                        authNotice = authNotice,
                        initialEmail = saved?.email.orEmpty(),
                        initialPassword = saved?.password.orEmpty(),
                        onBack = navigateBackToPortals,
                        onLogin = { email, password ->
                            authViewModel.loginCustomerWithEmail(email, password)
                        },
                        onClearSavedCredentials = {
                            authViewModel.clearSavedCredentials(UserRole.CUSTOMER)
                        },
                        onForgotPassword = authViewModel::sendCustomerPasswordReset,
                        onNavigateToRegister = switchToRegister,
                        onClearFeedback = authViewModel::clearError,
                    )
                }
            }

            UserRole.SHOP_OWNER -> {
                val saved = portalCredentials[UserRole.SHOP_OWNER]
                if (isPortalRegisterMode) {
                    ShopOwnerRegistrationScreen(
                        isBusy = isBusy,
                        authError = authError,
                        onBack = switchToLogin,
                        onCreateAccount = authViewModel::registerShopOwnerWithEmail,
                        onNavigateToLogin = switchToLogin,
                        onClearFeedback = authViewModel::clearError,
                    )
                } else {
                    ShopOwnerLoginScreen(
                        isBusy = isBusy,
                        authError = authError,
                        authNotice = authNotice,
                        initialEmail = saved?.email.orEmpty(),
                        initialPassword = saved?.password.orEmpty(),
                        onBack = navigateBackToPortals,
                        onLogin = { email, password ->
                            authViewModel.loginPortalWithEmail(UserRole.SHOP_OWNER, email, password)
                        },
                        onClearSavedCredentials = {
                            authViewModel.clearSavedCredentials(UserRole.SHOP_OWNER)
                        },
                        onForgotPassword = authViewModel::sendCustomerPasswordReset,
                        onNavigateToRegister = switchToRegister,
                        onClearFeedback = authViewModel::clearError,
                    )
                }
            }

            UserRole.DELIVERY_PARTNER -> {
                val saved = portalCredentials[UserRole.DELIVERY_PARTNER]
                if (isPortalRegisterMode) {
                    DeliveryRegistrationScreen(
                        isBusy = isBusy,
                        authError = authError,
                        onBack = switchToLogin,
                        onCreateAccount = authViewModel::registerDeliveryWithEmail,
                        onNavigateToLogin = switchToLogin,
                        onClearFeedback = authViewModel::clearError,
                    )
                } else {
                    DeliveryLoginScreen(
                        isBusy = isBusy,
                        authError = authError,
                        authNotice = authNotice,
                        initialEmail = saved?.email.orEmpty(),
                        initialPassword = saved?.password.orEmpty(),
                        onBack = navigateBackToPortals,
                        onLogin = { email, password ->
                            authViewModel.loginPortalWithEmail(UserRole.DELIVERY_PARTNER, email, password)
                        },
                        onClearSavedCredentials = {
                            authViewModel.clearSavedCredentials(UserRole.DELIVERY_PARTNER)
                        },
                        onForgotPassword = authViewModel::sendCustomerPasswordReset,
                        onNavigateToRegister = switchToRegister,
                        onClearFeedback = authViewModel::clearError,
                    )
                }
            }

            UserRole.ADMIN -> {
                if (!adminPortalEnabled) {
                    return
                }
                val saved = portalCredentials[UserRole.ADMIN]
                if (isPortalRegisterMode && adminRegistrationEnabled) {
                    AdminRegistrationScreen(
                        isBusy = isBusy,
                        authError = authError,
                        onBack = switchToLogin,
                        onCreateAccount = authViewModel::registerAdminWithEmail,
                        onNavigateToLogin = switchToLogin,
                        onClearFeedback = authViewModel::clearError,
                    )
                } else {
                    AdminLoginScreen(
                        isBusy = isBusy,
                        authError = authError,
                        authNotice = authNotice,
                        initialEmail = saved?.email.orEmpty(),
                        initialPassword = saved?.password.orEmpty(),
                        registrationEnabled = adminRegistrationEnabled,
                        onBack = navigateBackToPortals,
                        onLogin = { email, password ->
                            authViewModel.loginPortalWithEmail(UserRole.ADMIN, email, password)
                        },
                        onClearSavedCredentials = {
                            authViewModel.clearSavedCredentials(UserRole.ADMIN)
                        },
                        onForgotPassword = authViewModel::sendCustomerPasswordReset,
                        onNavigateToRegister = {
                            if (adminRegistrationEnabled) {
                                switchToRegister()
                            }
                        },
                        onClearFeedback = authViewModel::clearError,
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeHeroSection() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
    ) {
        Box(modifier = Modifier.height(210.dp)) {
            Image(
                painter = painterResource(id = R.drawable.img_welcome_hero),
                contentDescription = "Arun Bazaar Marketplace",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xCC111827))
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(20.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        text = "ARUN BAZAAR",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Local Verified Shops, Direct to Your Door",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun PortalOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    tag: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(26.dp))
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun RoleSelectorRow(
    selectedRole: UserRole,
    adminRegistrationEnabled: Boolean,
    onSelect: (UserRole) -> Unit,
) {
    val roleItems = buildList {
        add(UserRole.CUSTOMER to "Customer")
        add(UserRole.SHOP_OWNER to "Shop")
        add(UserRole.DELIVERY_PARTNER to "Delivery")
        if (adminRegistrationEnabled) {
            add(UserRole.ADMIN to "Admin")
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        roleItems.forEach { (role, label) ->
            val selected = role == selectedRole
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("role_chip_${role.name.lowercase()}")
                    .clickable { onSelect(role) },
                shape = RoundedCornerShape(12.dp),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomerRegistrationForm(
    defaultName: String,
    defaultPhone: String,
    defaultEmail: String,
    isBusy: Boolean,
    onSubmit: (String, String, String, String, String) -> Unit,
) {
    var fullName by rememberSaveable { mutableStateOf(defaultName) }
    var phone by rememberSaveable { mutableStateOf(defaultPhone) }
    var email by rememberSaveable { mutableStateOf(defaultEmail) }
    var address by rememberSaveable { mutableStateOf("") }
    var pinCode by rememberSaveable { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Complete Customer Registration", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(value = fullName, onValueChange = { fullName = it }, label = { Text("Full Name *") }, modifier = Modifier.fillMaxWidth().testTag("customer_name_input"))
        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Mobile Number *") }, modifier = Modifier.fillMaxWidth().testTag("customer_phone_input"))
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email Address") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Delivery Address *") }, modifier = Modifier.fillMaxWidth().testTag("customer_address_input"))
        OutlinedTextField(value = pinCode, onValueChange = { pinCode = it }, label = { Text("PIN Code *") }, modifier = Modifier.fillMaxWidth().testTag("customer_pincode_input"))
        Button(
            onClick = { onSubmit(fullName, phone, email, address, pinCode) },
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("customer_register_submit"),
        ) {
            Text(if (isBusy) "Creating Account..." else "Create Customer Account")
        }
    }
}

@Composable
private fun ShopOwnerRegistrationForm(
    defaultName: String,
    defaultPhone: String,
    defaultEmail: String,
    isBusy: Boolean,
    onSubmit: (String, String, String, String, String, String, String, String) -> Unit,
) {
    var ownerName by rememberSaveable { mutableStateOf(defaultName) }
    var shopName by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf(defaultPhone) }
    var email by rememberSaveable { mutableStateOf(defaultEmail) }
    var shopAddress by rememberSaveable { mutableStateOf("") }
    var pinCode by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("Fashion") }
    var description by rememberSaveable { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Shop Owner Registration", style = MaterialTheme.typography.titleLarge)
        Text(
            "After submission, your shop starts as PENDING_APPROVAL until verified by Admin.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(value = ownerName, onValueChange = { ownerName = it }, label = { Text("Owner Full Name *") }, modifier = Modifier.fillMaxWidth().testTag("shop_owner_name_input"))
        OutlinedTextField(value = shopName, onValueChange = { shopName = it }, label = { Text("Shop Name *") }, modifier = Modifier.fillMaxWidth().testTag("shop_name_input"))
        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Mobile Number *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email Address *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = shopAddress, onValueChange = { shopAddress = it }, label = { Text("Shop Address *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = pinCode, onValueChange = { pinCode = it }, label = { Text("Shop PIN Code *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Shop Category *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Shop Description") }, minLines = 2, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = { onSubmit(ownerName, shopName, phone, email, shopAddress, pinCode, category, description) },
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("shop_register_submit"),
        ) {
            Text(if (isBusy) "Submitting..." else "Submit Shop for Approval")
        }
    }
}

@Composable
private fun DeliveryRegistrationForm(
    defaultName: String,
    defaultPhone: String,
    defaultEmail: String,
    isBusy: Boolean,
    onSubmit: (String, String, String, String, String, String, String) -> Unit,
) {
    var fullName by rememberSaveable { mutableStateOf(defaultName) }
    var phone by rememberSaveable { mutableStateOf(defaultPhone) }
    var email by rememberSaveable { mutableStateOf(defaultEmail) }
    var address by rememberSaveable { mutableStateOf("") }
    var vehicleType by rememberSaveable { mutableStateOf("Bike") }
    var vehicleNumber by rememberSaveable { mutableStateOf("") }
    var shopId by rememberSaveable { mutableStateOf("") }
    var shopIdLocalError by rememberSaveable { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Delivery Partner Registration", style = MaterialTheme.typography.titleLarge)
        Text(
            "Enter your Shop Owner Unique ID to associate your account for deliveries. Your partner account starts as PENDING_APPROVAL until verified by Admin.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(value = fullName, onValueChange = { fullName = it }, label = { Text("Full Name *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Mobile Number *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email Address") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = vehicleType, onValueChange = { vehicleType = it }, label = { Text("Vehicle Type *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = vehicleNumber, onValueChange = { vehicleNumber = it }, label = { Text("Vehicle Number (Optional)") }, modifier = Modifier.fillMaxWidth())
        ShopOwnerUniqueIdSection(
            shopId = shopId,
            localError = shopIdLocalError,
            onShopIdChange = { next ->
                shopId = next
                if (shopIdLocalError != null) shopIdLocalError = null
            },
        )
        Button(
            onClick = {
                val err = CustomerAuthValidator.validateShopOwnerUniqueId(shopId)
                if (err != null) {
                    shopIdLocalError = err
                } else {
                    shopIdLocalError = null
                    onSubmit(
                        fullName,
                        phone,
                        email,
                        address,
                        vehicleType,
                        vehicleNumber,
                        CustomerAuthValidator.normalizeShopId(shopId),
                    )
                }
            },
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("delivery_register_submit"),
        ) {
            Text(if (isBusy) "Registering..." else "Register as Delivery Partner")
        }
    }
}

@Composable
private fun AdminRegistrationForm(
    defaultName: String,
    defaultPhone: String,
    defaultEmail: String,
    isBusy: Boolean,
    onSubmit: (String, String, String, String) -> Unit,
) {
    var registrationCode by rememberSaveable { mutableStateOf("") }
    var fullName by rememberSaveable { mutableStateOf(defaultName) }
    var phone by rememberSaveable { mutableStateOf(defaultPhone) }
    var email by rememberSaveable { mutableStateOf(defaultEmail) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Admin Registration", style = MaterialTheme.typography.titleLarge)
        Text(
            "Admin access requires the server-configured secret code validated via Firebase Cloud Functions.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = registrationCode,
            onValueChange = { registrationCode = it },
            label = { Text("Secret Admin Registration Code *") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().testTag("admin_code_input"),
        )
        OutlinedTextField(value = fullName, onValueChange = { fullName = it }, label = { Text("Full Name *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Mobile Number *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email Address") }, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = { onSubmit(registrationCode, fullName, phone, email) },
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("admin_register_submit"),
        ) {
            Text(if (isBusy) "Verifying Code..." else "Verify & Register Admin")
        }
    }
}
