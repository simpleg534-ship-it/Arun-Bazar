package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.NotificationChannelHelper
import com.example.core.ProductShareUtils
import com.example.core.configureAppCheck
import com.example.data.AdminRepository
import com.example.data.AuthRepository
import com.example.data.CloudinaryService
import com.example.data.DeliveryRepository
import com.example.data.MarketplaceRepository
import com.example.data.PaymentRepository
import com.example.data.RazorpayCheckoutBridge
import com.example.data.ShopOwnerRepository
import com.razorpay.ExternalWalletListener
import com.razorpay.PaymentData
import com.razorpay.PaymentResultWithDataListener
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.ui.admin.AdminDashboardScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.auth.AuthViewModel
import com.example.ui.auth.ProfileGateState
import com.example.ui.auth.WelcomeAndAuthFlow
import com.example.ui.components.ErrorBanner
import com.example.ui.components.LoadingView
import com.example.ui.customer.CustomerDashboardScreen
import com.example.ui.customer.CustomerViewModel
import com.example.ui.delivery.DeliveryDashboardScreen
import com.example.ui.delivery.DeliveryViewModel
import com.example.ui.shop.ShopOwnerDashboardScreen
import com.example.ui.shop.ShopOwnerViewModel
import com.example.ui.theme.ArunBazaarTheme
import com.example.ui.theme.StatusClosedRed

class MainActivity : ComponentActivity(), PaymentResultWithDataListener, ExternalWalletListener {
    private var pendingDeepLinkProductId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // App Check MUST be configured before Firebase AI / Firestore / setContent
        configureAppCheck(this, intent)
        // Start fetching Admin Portal visibility immediately so it is ready with the other portals
        AuthRepository.preloadAdminPortalSettings(applicationContext)
        AuthRepository.enforceFcmAutoInitPolicy(applicationContext)
        NotificationChannelHelper.ensureOrderNotificationChannel(this)
        pendingDeepLinkProductId = ProductShareUtils.extractProductIdFromIntent(intent)
        enableEdgeToEdge()
        setContent {
            ArunBazaarTheme {
                ArunBazaarApp(
                    deepLinkProductId = pendingDeepLinkProductId,
                    onDeepLinkHandled = { pendingDeepLinkProductId = null },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AuthRepository.preloadAdminPortalSettings(applicationContext)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ProductShareUtils.extractProductIdFromIntent(intent)?.let { productId ->
            pendingDeepLinkProductId = productId
        }
    }

    override fun onPaymentSuccess(razorpayPaymentId: String?, paymentData: PaymentData?) {
        val paymentId = paymentData?.paymentId?.ifBlank { null } ?: razorpayPaymentId.orEmpty()
        val orderId = paymentData?.orderId.orEmpty()
        val signature = paymentData?.signature.orEmpty()
        RazorpayCheckoutBridge.emitSuccess(
            razorpayPaymentId = paymentId,
            razorpayOrderId = orderId,
            razorpaySignature = signature,
        )
    }

    override fun onPaymentError(errorCode: Int, response: String?, paymentData: PaymentData?) {
        RazorpayCheckoutBridge.emitError(
            errorCode = errorCode,
            description = response?.takeIf { it.isNotBlank() } ?: "Payment could not be completed.",
            razorpayOrderId = paymentData?.orderId,
        )
    }

    override fun onExternalWalletSelected(walletName: String?, paymentData: PaymentData?) {
        // Razorpay handles external wallets inside its Checkout flow.
    }
}

@Composable
private fun ArunBazaarApp(
    deepLinkProductId: String? = null,
    onDeepLinkHandled: () -> Unit = {},
) {
    val context = LocalContext.current
    val appContext = context.applicationContext

    val authRepository = remember { AuthRepository(appContext) }
    val marketplaceRepository = remember { MarketplaceRepository(appContext) }
    val paymentRepository = remember { PaymentRepository(appContext, marketplaceRepository) }
    val shopOwnerRepository = remember { ShopOwnerRepository(appContext) }
    val deliveryRepository = remember { DeliveryRepository(appContext) }
    val adminRepository = remember { AdminRepository(appContext) }
    val cloudinaryService = remember { CloudinaryService(appContext) }
    val credentialsStore = remember { com.example.data.EncryptedPortalCredentialsStore(appContext) }

    val authFactory = remember {
        viewModelFactory {
            initializer {
                AuthViewModel(
                    authRepository = authRepository,
                    shopOwnerRepository = shopOwnerRepository,
                    deliveryRepository = deliveryRepository,
                    adminRepository = adminRepository,
                    credentialsStore = credentialsStore,
                )
            }
        }
    }
    val authViewModel: AuthViewModel = viewModel(factory = authFactory)

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
        authViewModel.attemptSilentAutoSignIn(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val gateState by authViewModel.gateState.collectAsStateWithLifecycle()
    val currentUser by authViewModel.currentUser.collectAsStateWithLifecycle()

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        when (val state = gateState) {
            ProfileGateState.Unauthenticated -> {
                WelcomeAndAuthFlow(
                    authViewModel = authViewModel,
                    currentUser = currentUser,
                    needsRegistration = false,
                )
            }

            ProfileGateState.NeedsRegistration -> {
                WelcomeAndAuthFlow(
                    authViewModel = authViewModel,
                    currentUser = currentUser,
                    needsRegistration = true,
                )
            }

            ProfileGateState.LoadingProfile -> {
                LoadingView("Loading your Arun Bazaar account...")
            }

            is ProfileGateState.Error -> {
                Scaffold { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            modifier = Modifier.widthIn(max = 480.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            ErrorBanner(message = state.message)
                            OutlinedButton(
                                onClick = { authViewModel.signOut(context) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("error_sign_out_button"),
                            ) {
                                Text("Sign Out & Retry")
                            }
                        }
                    }
                }
            }

            is ProfileGateState.Authenticated -> {
                val profile = state.profile
                key(profile.uid) {
                    LaunchedEffect(profile.uid) {
                        authRepository.syncFcmToken(profile.uid)
                    }

                    if (profile.accountStatus == "SUSPENDED") {
                        AccountSuspendedScreen(
                            profile = profile,
                            onSignOut = { authViewModel.signOut(context) },
                        )
                    } else {
                        AuthenticatedRoleRouter(
                            profile = profile,
                            authRepository = authRepository,
                            marketplaceRepository = marketplaceRepository,
                            paymentRepository = paymentRepository,
                            shopOwnerRepository = shopOwnerRepository,
                            deliveryRepository = deliveryRepository,
                            adminRepository = adminRepository,
                            cloudinaryService = cloudinaryService,
                            deepLinkProductId = deepLinkProductId,
                            onDeepLinkHandled = onDeepLinkHandled,
                            onSignOut = { authViewModel.signOut(context) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedRoleRouter(
    profile: UserProfile,
    authRepository: AuthRepository,
    marketplaceRepository: MarketplaceRepository,
    paymentRepository: PaymentRepository,
    shopOwnerRepository: ShopOwnerRepository,
    deliveryRepository: DeliveryRepository,
    adminRepository: AdminRepository,
    cloudinaryService: CloudinaryService,
    deepLinkProductId: String?,
    onDeepLinkHandled: () -> Unit,
    onSignOut: () -> Unit,
) {
    val role = UserRole.fromRaw(profile.role)

    when (role) {
        UserRole.CUSTOMER -> {
            val vm: CustomerViewModel = viewModel(
                key = "customer_${profile.uid}",
                factory = remember(profile.uid) {
                    viewModelFactory {
                        initializer {
                            CustomerViewModel(
                                marketplaceRepository = marketplaceRepository,
                                authRepository = authRepository,
                                currentUserId = profile.uid,
                                paymentGateway = paymentRepository,
                            )
                        }
                    }
                },
            )
            CustomerDashboardScreen(
                profile = profile,
                viewModel = vm,
                onSignOut = onSignOut,
                deepLinkProductId = deepLinkProductId,
                onDeepLinkHandled = onDeepLinkHandled,
            )
        }

        UserRole.SHOP_OWNER -> {
            val vm: ShopOwnerViewModel = viewModel(
                key = "shop_owner_${profile.uid}",
                factory = remember(profile.uid) {
                    viewModelFactory {
                        initializer {
                            ShopOwnerViewModel(
                                shopOwnerRepository = shopOwnerRepository,
                                marketplaceRepository = marketplaceRepository,
                                authRepository = authRepository,
                                cloudinaryService = cloudinaryService,
                                ownerId = profile.uid,
                            )
                        }
                    }
                },
            )
            ShopOwnerDashboardScreen(
                profile = profile,
                viewModel = vm,
                onSignOut = onSignOut,
            )
        }

        UserRole.DELIVERY_PARTNER -> {
            val vm: DeliveryViewModel = viewModel(
                key = "delivery_${profile.uid}",
                factory = remember(profile.uid) {
                    viewModelFactory {
                        initializer {
                            DeliveryViewModel(
                                deliveryRepository = deliveryRepository,
                                marketplaceRepository = marketplaceRepository,
                                authRepository = authRepository,
                                partnerId = profile.uid,
                            )
                        }
                    }
                },
            )
            DeliveryDashboardScreen(
                profile = profile,
                viewModel = vm,
                onSignOut = onSignOut,
            )
        }

        UserRole.ADMIN -> {
            val vm: AdminViewModel = viewModel(
                key = "admin_${profile.uid}",
                factory = remember(profile.uid) {
                    viewModelFactory {
                        initializer {
                            AdminViewModel(
                                adminRepository = adminRepository,
                                marketplaceRepository = marketplaceRepository,
                                adminUid = profile.uid,
                            )
                        }
                    }
                },
            )
            AdminDashboardScreen(
                profile = profile,
                viewModel = vm,
                onSignOut = onSignOut,
            )
        }
    }
}

@Composable
private fun AccountSuspendedScreen(
    profile: UserProfile,
    onSignOut: () -> Unit,
) {
    Scaffold { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Card(
                modifier = Modifier.widthIn(max = 480.dp),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Block,
                        contentDescription = "Account Suspended",
                        tint = StatusClosedRed,
                        modifier = Modifier.size(60.dp),
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Account Suspended",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Your Arun Bazaar account (${profile.role}) has been suspended by an administrator. Contact support to restore access.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("suspended_logout_button"),
                    ) {
                        Text("Logout")
                    }
                }
            }
        }
    }
}
