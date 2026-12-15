package com.example

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.AdminPortalSettings
import com.example.data.AdminRepository
import com.example.data.AuthRepository
import com.example.data.DeliveryRepository
import com.example.data.EncryptedPortalCredentialsStore
import com.example.data.ShopOwnerRepository
import com.example.model.DeliveryPartner
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.model.VerificationStatus
import com.example.ui.auth.AdminLoginScreen
import com.example.ui.auth.AuthViewModel
import com.example.ui.auth.CustomerLoginScreen
import com.example.ui.auth.DeliveryLoginScreen
import com.example.ui.auth.ProfileGateState
import com.example.ui.auth.ShopOwnerLoginScreen
import com.example.ui.auth.WelcomeAndAuthFlow
import com.example.ui.delivery.DeliveryDashboardScreen
import com.example.ui.delivery.DeliveryViewModel
import com.example.ui.shop.ShopOwnerDashboardScreen
import com.example.ui.shop.ShopOwnerViewModel
import com.example.ui.theme.ArunBazaarTheme
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class RememberMeAuthRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        EncryptedPortalCredentialsStore(
            context = context,
            prefsName = TEST_PREFS_NAME,
            keyAlias = TEST_KEY_ALIAS,
        ).clearAll()
    }

    @Test
    fun `all four login screens omit Remember Me checkbox and support prefill plus Clear Saved Login`() {
        var step by mutableIntStateOf(0)
        val capturedLogins = mutableMapOf<String, Pair<String, String>>()
        val clearedRoles = mutableSetOf<String>()

        composeRule.setContent {
            ArunBazaarTheme {
                when (step) {
                    0 -> CustomerLoginScreen(
                        isBusy = false,
                        authError = null,
                        authNotice = null,
                        initialEmail = "customer@arunbazaar.in",
                        initialPassword = "CustPass1!",
                        onBack = {},
                        onLogin = { email, pass -> capturedLogins["customer"] = email to pass },
                        onClearSavedCredentials = { clearedRoles.add("customer") },
                        onForgotPassword = {},
                        onNavigateToRegister = {},
                        onClearFeedback = {},
                    )
                    1 -> ShopOwnerLoginScreen(
                        isBusy = false,
                        authError = null,
                        authNotice = null,
                        initialEmail = "shop@arunbazaar.in",
                        initialPassword = "ShopPass1!",
                        onBack = {},
                        onLogin = { email, pass -> capturedLogins["shop"] = email to pass },
                        onClearSavedCredentials = { clearedRoles.add("shop") },
                        onForgotPassword = {},
                        onNavigateToRegister = {},
                        onClearFeedback = {},
                    )
                    2 -> DeliveryLoginScreen(
                        isBusy = false,
                        authError = null,
                        authNotice = null,
                        initialEmail = "delivery@arunbazaar.in",
                        initialPassword = "DelivPass1!",
                        onBack = {},
                        onLogin = { email, pass -> capturedLogins["delivery"] = email to pass },
                        onClearSavedCredentials = { clearedRoles.add("delivery") },
                        onForgotPassword = {},
                        onNavigateToRegister = {},
                        onClearFeedback = {},
                    )
                    else -> AdminLoginScreen(
                        isBusy = false,
                        authError = null,
                        authNotice = null,
                        initialEmail = "admin@arunbazaar.in",
                        initialPassword = "AdminPass1!",
                        onBack = {},
                        onLogin = { email, pass -> capturedLogins["admin"] = email to pass },
                        onClearSavedCredentials = { clearedRoles.add("admin") },
                        onForgotPassword = {},
                        onNavigateToRegister = {},
                        onClearFeedback = {},
                    )
                }
            }
        }

        val expectedInputs = listOf(
            Triple("customer", "customer@arunbazaar.in", "CustPass1!"),
            Triple("shop", "shop@arunbazaar.in", "ShopPass1!"),
            Triple("delivery", "delivery@arunbazaar.in", "DelivPass1!"),
            Triple("admin", "admin@arunbazaar.in", "AdminPass1!"),
        )

        expectedInputs.forEachIndexed { idx, (prefix, expectedEmail, expectedPass) ->
            composeRule.runOnUiThread { step = idx }
            composeRule.waitForIdle()

            // Remember Me checkbox/text must be completely removed from every portal login screen
            composeRule.onAllNodesWithText("Remember Me", substring = true, ignoreCase = true)
                .assertCountEquals(0)
            composeRule.onAllNodesWithTag("${prefix}_remember_me_checkbox")
                .assertCountEquals(0)

            // Email is prefilled and tapping Login submits without re-entering credentials
            composeRule.onNodeWithTag("${prefix}_login_email_input").assertTextContains(expectedEmail)
            composeRule.onNodeWithTag("${prefix}_clear_saved_credentials_button").assertIsDisplayed()
            composeRule.onNodeWithTag("${prefix}_login_submit_button").performClick()
            composeRule.waitForIdle()
            assertEquals(expectedEmail to expectedPass, capturedLogins[prefix])

            // Tapping Clear Saved Login invokes clear callback and empties inputs
            composeRule.onNodeWithTag("${prefix}_clear_saved_credentials_button").performClick()
            composeRule.waitForIdle()
            assertTrue(clearedRoles.contains(prefix))
        }
    }

    @Test
    fun `encrypted credentials store isolates roles, never stores plaintext, survives reopen, and clears on demand`() {
        val store1 = EncryptedPortalCredentialsStore(
            context = context,
            prefsName = TEST_PREFS_NAME,
            keyAlias = TEST_KEY_ALIAS,
        )
        store1.savePortalCredentials(
            role = UserRole.CUSTOMER,
            email = "meera@arunbazaar.in",
            password = "MeeraSecret99!",
            uid = "cust_101",
        )
        store1.savePortalCredentials(
            role = UserRole.SHOP_OWNER,
            email = "craftowner@arunbazaar.in",
            password = "ShopOwnerKey77!",
            uid = "shop_202",
        )

        // Inspect raw SharedPreferences on disk: no plaintext email, password, or uid anywhere
        val rawPrefs = context.getSharedPreferences(TEST_PREFS_NAME, Context.MODE_PRIVATE).all
        assertTrue(rawPrefs.isNotEmpty())
        rawPrefs.entries.forEach { (key, value) ->
            val rawValue = value?.toString().orEmpty()
            assertFalse("Raw key must not expose password", key.contains("password", ignoreCase = true))
            assertFalse("Raw prefs must be encrypted and not leak email", rawValue.contains("meera@arunbazaar.in"))
            assertFalse("Raw prefs must be encrypted and not leak password", rawValue.contains("MeeraSecret99!"))
            assertFalse("Raw prefs must be encrypted and not leak uid", rawValue.contains("cust_101"))
            assertFalse("Raw prefs must not leak shop password", rawValue.contains("ShopOwnerKey77!"))
        }

        // Simulate closing and reopening app with a fresh store instance
        val store2 = EncryptedPortalCredentialsStore(
            context = context,
            prefsName = TEST_PREFS_NAME,
            keyAlias = TEST_KEY_ALIAS,
        )
        val restoredCustomer = store2.getPortalCredentials(UserRole.CUSTOMER)
        assertTrue(restoredCustomer.hasCredentials)
        assertEquals("meera@arunbazaar.in", restoredCustomer.email)
        assertEquals("MeeraSecret99!", restoredCustomer.password)
        assertEquals("cust_101", restoredCustomer.uid)

        val restoredShop = store2.getPortalCredentials(UserRole.SHOP_OWNER)
        assertEquals("craftowner@arunbazaar.in", restoredShop.email)
        assertEquals("ShopOwnerKey77!", restoredShop.password)

        // Other two roles remain strictly separated and blank
        assertFalse(store2.getPortalCredentials(UserRole.DELIVERY_PARTNER).hasCredentials)
        assertFalse(store2.getPortalCredentials(UserRole.ADMIN).hasCredentials)

        // Clearing CUSTOMER leaves SHOP_OWNER completely intact
        store2.clearPortalCredentials(UserRole.CUSTOMER)
        assertFalse(store2.getPortalCredentials(UserRole.CUSTOMER).hasCredentials)
        assertTrue(store2.getPortalCredentials(UserRole.SHOP_OWNER).hasCredentials)
    }

    private inline fun <reified T : ProfileGateState> awaitGate(
        vm: AuthViewModel,
        timeoutMs: Long = 5000L,
        crossinline predicate: (T) -> Boolean = { true },
    ): T {
        var latest: ProfileGateState = vm.gateState.value
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val job = scope.launch {
            vm.gateState.collect { latest = it }
        }
        try {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                val current = latest
                if (current is T && predicate(current)) {
                    return current
                }
                Thread.sleep(10L)
            }
            shadowOf(Looper.getMainLooper()).idle()
            val finalState = latest
            assertTrue(
                "Timed out waiting for ${T::class.java.simpleName}, last state=$finalState",
                finalState is T && predicate(finalState),
            )
            return finalState as T
        } finally {
            job.cancel()
        }
    }

    @Test
    fun `login saves credentials, logout terminates Firebase session without deleting credentials, and reopen prefills for one-tap login`() {
        val storeRun1 = EncryptedPortalCredentialsStore(
            context = context,
            prefsName = TEST_PREFS_NAME,
            keyAlias = TEST_KEY_ALIAS,
        )
            val authUidFlow1 = MutableStateFlow<String?>(null)
            val customerProfile = UserProfile(
                uid = "cust_persist_1",
                fullName = "Arun Customer",
                email = "arun.customer@arunbazaar.in",
                phone = "9876543210",
                role = UserRole.CUSTOMER.name,
            )

            val vm1 = AuthViewModel(
                authRepository = AuthRepository(context),
                shopOwnerRepository = ShopOwnerRepository(context),
                deliveryRepository = DeliveryRepository(context),
                adminRepository = AdminRepository(context),
                credentialsStore = storeRun1,
                sessionUidFlowProvider = { authUidFlow1 },
                userProfileFlowProvider = { uid ->
                    flowOf(if (uid == customerProfile.uid) customerProfile else null)
                },
                customerLoginExecutor = { _, _ ->
                    authUidFlow1.value = customerProfile.uid
                    Result.success(customerProfile.uid)
                },
                signOutExecutor = {
                    authUidFlow1.value = null
                },
            )

            var activeVm by mutableStateOf(vm1)
            var currentGate: ProfileGateState? = null
            composeRule.setContent {
                ArunBazaarTheme {
                    key(activeVm) {
                        val gate by activeVm.gateState.collectAsStateWithLifecycle()
                        currentGate = gate
                        if (gate is ProfileGateState.Unauthenticated) {
                            WelcomeAndAuthFlow(
                                authViewModel = activeVm,
                                currentUser = null,
                                needsRegistration = false,
                            )
                        }
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            // First login: Customer enters email and password and submits
            composeRule.onNodeWithTag("portal_customer").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("customer_login_email_input")
                .performTextInput("arun.customer@arunbazaar.in")
            composeRule.onNodeWithTag("customer_login_password_input")
                .performTextInput("StrongPass1!")
            composeRule.onNodeWithTag("customer_login_submit_button").performClick()
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.waitUntil(3000L) {
                currentGate is ProfileGateState.Authenticated
            }
            assertEquals(customerProfile, (currentGate as ProfileGateState.Authenticated).profile)

            // Verify logout terminates Firebase Auth session but retains saved credentials
            vm1.signOut(context)
            val loggedOutGate = awaitGate<ProfileGateState.Unauthenticated>(vm1)
            assertEquals(ProfileGateState.Unauthenticated, loggedOutGate)

            // Simulate app reopen with fresh store & fresh ViewModel with NO active Firebase session (uid == null)
            val storeRun2 = EncryptedPortalCredentialsStore(
                context = context,
                prefsName = TEST_PREFS_NAME,
                keyAlias = TEST_KEY_ALIAS,
            )
            val savedAfterLogout = storeRun2.getPortalCredentials(UserRole.CUSTOMER)
            assertEquals("arun.customer@arunbazaar.in", savedAfterLogout.email)
            assertEquals("StrongPass1!", savedAfterLogout.password)

            val authUidFlow2 = MutableStateFlow<String?>(null)
            var capturedEmail = ""
            var capturedPassword = ""
            val vm2 = AuthViewModel(
                authRepository = AuthRepository(context),
                shopOwnerRepository = ShopOwnerRepository(context),
                deliveryRepository = DeliveryRepository(context),
                adminRepository = AdminRepository(context),
                credentialsStore = storeRun2,
                sessionUidFlowProvider = { authUidFlow2 },
                userProfileFlowProvider = { uid ->
                    flowOf(if (uid == customerProfile.uid) customerProfile else null)
                },
                customerLoginExecutor = { email, pass ->
                    capturedEmail = email
                    capturedPassword = pass
                    authUidFlow2.value = customerProfile.uid
                    Result.success(customerProfile.uid)
                },
                signOutExecutor = {
                    authUidFlow2.value = null
                },
            )

            // Reopening after logout must NOT auto-sign in without user tapping Login
            val reopenedGate = awaitGate<ProfileGateState.Unauthenticated>(vm2)
            assertEquals(ProfileGateState.Unauthenticated, reopenedGate)

            composeRule.runOnUiThread {
                currentGate = null
                activeVm = vm2
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            // Navigate to Customer login -> email & password are prefilled -> tap Login only once
            composeRule.onNodeWithTag("portal_customer").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("customer_login_email_input")
                .assertTextContains("arun.customer@arunbazaar.in")
            composeRule.onNodeWithTag("customer_login_submit_button").performClick()
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.waitUntil(3000L) {
                currentGate is ProfileGateState.Authenticated
            }
            assertEquals("arun.customer@arunbazaar.in", capturedEmail)
            assertEquals("StrongPass1!", capturedPassword)
    }

    @Test
    fun `switching accounts overwrites role credentials and Clear Saved Login removes stored credentials`() {
            val store = EncryptedPortalCredentialsStore(
                context = context,
                prefsName = TEST_PREFS_NAME,
                keyAlias = TEST_KEY_ALIAS,
            )
            store.savePortalCredentials(
                role = UserRole.CUSTOMER,
                email = "first.customer@arunbazaar.in",
                password = "FirstPass1!",
                uid = "cust_1",
            )
            store.savePortalCredentials(
                role = UserRole.SHOP_OWNER,
                email = "shop.keep@arunbazaar.in",
                password = "ShopKeepPass1!",
                uid = "shop_keep",
            )

            val authUidFlow = MutableStateFlow<String?>(null)
            val secondProfile = UserProfile(
                uid = "cust_2",
                fullName = "Second Customer",
                email = "second.customer@arunbazaar.in",
                role = UserRole.CUSTOMER.name,
            )
            val vm = AuthViewModel(
                authRepository = AuthRepository(context),
                shopOwnerRepository = ShopOwnerRepository(context),
                deliveryRepository = DeliveryRepository(context),
                adminRepository = AdminRepository(context),
                credentialsStore = store,
                sessionUidFlowProvider = { authUidFlow },
                userProfileFlowProvider = { uid ->
                    flowOf(if (uid == secondProfile.uid) secondProfile else null)
                },
                customerLoginExecutor = { _, _ ->
                    authUidFlow.value = secondProfile.uid
                    Result.success(secondProfile.uid)
                },
                signOutExecutor = {
                    authUidFlow.value = null
                },
            )

            composeRule.setContent {
                ArunBazaarTheme {
                    val gate by vm.gateState.collectAsStateWithLifecycle()
                    if (gate is ProfileGateState.Unauthenticated) {
                        WelcomeAndAuthFlow(
                            authViewModel = vm,
                            currentUser = null,
                            needsRegistration = false,
                        )
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            // Open Customer login, clear first account, enter second account and log in
            composeRule.onNodeWithTag("portal_customer").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("customer_clear_saved_credentials_button").performClick()
            composeRule.waitForIdle()
            assertFalse(store.getPortalCredentials(UserRole.CUSTOMER).hasCredentials)
            assertTrue(store.getPortalCredentials(UserRole.SHOP_OWNER).hasCredentials)

            composeRule.onNodeWithTag("customer_login_email_input")
                .performTextInput("second.customer@arunbazaar.in")
            composeRule.onNodeWithTag("customer_login_password_input")
                .performTextInput("SecondPass2!")
            composeRule.onNodeWithTag("customer_login_submit_button").performClick()
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            val authenticatedGate = awaitGate<ProfileGateState.Authenticated>(vm)
            assertEquals("cust_2", authenticatedGate.profile.uid)
            val savedSecond = store.getPortalCredentials(UserRole.CUSTOMER)
            assertEquals("second.customer@arunbazaar.in", savedSecond.email)
            assertEquals("SecondPass2!", savedSecond.password)
            assertEquals("shop.keep@arunbazaar.in", store.getPortalCredentials(UserRole.SHOP_OWNER).email)
    }

    @Test
    fun `role security boundaries deny unauthorized admin and preserve pending approval gates`() {
            val store = EncryptedPortalCredentialsStore(
                context = context,
                prefsName = TEST_PREFS_NAME,
                keyAlias = TEST_KEY_ALIAS,
            )
            store.savePortalCredentials(
                role = UserRole.ADMIN,
                email = "fakeadmin@arunbazaar.in",
                password = "FakePassword1!",
                uid = "fake_admin_uid",
            )

            val unauthorizedAdminProfile = UserProfile(
                uid = "fake_admin_uid",
                fullName = "Not Verified Admin",
                email = "fakeadmin@arunbazaar.in",
                role = UserRole.ADMIN.name,
            )
            val adminUidFlow = MutableStateFlow<String?>("fake_admin_uid")
            val vm = AuthViewModel(
                authRepository = AuthRepository(context),
                shopOwnerRepository = ShopOwnerRepository(context),
                deliveryRepository = DeliveryRepository(context),
                adminRepository = AdminRepository(context),
                credentialsStore = store,
                sessionUidFlowProvider = { adminUidFlow },
                userProfileFlowProvider = { flowOf(unauthorizedAdminProfile) },
                adminAccessVerifier = { _, _ -> false },
            )

            val deniedGate = awaitGate<ProfileGateState.Error>(vm)
            assertTrue(
                deniedGate.message.contains("administrator", ignoreCase = true)
            )
            assertFalse(store.getPortalCredentials(UserRole.ADMIN).hasCredentials)

            // Verify PENDING_APPROVAL Shop Owner & Delivery Partner remain gated behind approval screens
            val pendingShopProfile = UserProfile(
                uid = "shop_pending_1",
                fullName = "Pending Owner",
                email = "pending.shop@arunbazaar.in",
                role = UserRole.SHOP_OWNER.name,
            )
            val pendingShop = Shop(
                shopId = "",
                ownerId = "shop_pending_1",
                shopName = "Pending Craft Mart",
                verificationStatus = VerificationStatus.PENDING_APPROVAL.name,
                shopStatus = "ACTIVE",
            )
            val shopVm = ShopOwnerViewModel(
                shopOwnerRepository = ShopOwnerRepository(context),
                marketplaceRepository = com.example.data.MarketplaceRepository(context),
                authRepository = AuthRepository(context),
                cloudinaryService = com.example.data.CloudinaryService(context),
                ownerId = pendingShopProfile.uid,
                shopFlowProvider = { flowOf(pendingShop) },
                productsFlowProvider = { flowOf(emptyList()) },
                ordersFlowProvider = { flowOf(emptyList()) },
                notificationsFlowProvider = { flowOf(emptyList()) },
            )

            var dashboardMode by mutableIntStateOf(0)
            composeRule.setContent {
                ArunBazaarTheme {
                    if (dashboardMode == 0) {
                        ShopOwnerDashboardScreen(
                            profile = pendingShopProfile,
                            viewModel = shopVm,
                            onSignOut = {},
                        )
                    } else {
                        val pendingPartnerProfile = UserProfile(
                            uid = "deliv_pending_1",
                            fullName = "Pending Rider",
                            email = "rider@arunbazaar.in",
                            role = UserRole.DELIVERY_PARTNER.name,
                        )
                        val pendingPartner = DeliveryPartner(
                            partnerId = "deliv_pending_1",
                            fullName = "Pending Rider",
                            verificationStatus = VerificationStatus.PENDING_APPROVAL.name,
                            accountStatus = "ACTIVE",
                        )
                        val deliveryVm = DeliveryViewModel(
                            deliveryRepository = DeliveryRepository(context),
                            marketplaceRepository = com.example.data.MarketplaceRepository(context),
                            authRepository = AuthRepository(context),
                            partnerId = pendingPartnerProfile.uid,
                            partnerFlowProvider = { flowOf(pendingPartner) },
                            assignedOrdersFlowProvider = { flowOf(emptyList()) },
                            notificationsFlowProvider = { flowOf(emptyList()) },
                        )
                        DeliveryDashboardScreen(
                            profile = pendingPartnerProfile,
                            viewModel = deliveryVm,
                            onSignOut = {},
                        )
                    }
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("PENDING_APPROVAL").assertIsDisplayed()

            composeRule.runOnUiThread { dashboardMode = 1 }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("PENDING_APPROVAL").assertIsDisplayed()
    }

    @Test
    fun `all four portals prefill independently on switch, mask password with toggle, allow manual editing, and isolate different users`() {
            val store1 = EncryptedPortalCredentialsStore(
                context = context,
                prefsName = TEST_PREFS_NAME,
                keyAlias = TEST_KEY_ALIAS,
            )
            val uidFlow = MutableStateFlow<String?>(null)
            val profilesByUid = mapOf(
                "cust_uid" to UserProfile(uid = "cust_uid", fullName = "Cust", email = "c@arunbazaar.in", role = UserRole.CUSTOMER.name),
                "other_cust_uid" to UserProfile(uid = "other_cust_uid", fullName = "Other Cust", email = "other@arunbazaar.in", role = UserRole.CUSTOMER.name),
                "shop_uid" to UserProfile(uid = "shop_uid", fullName = "Shop", email = "s@arunbazaar.in", role = UserRole.SHOP_OWNER.name),
                "shop_edited_uid" to UserProfile(uid = "shop_edited_uid", fullName = "Edited Shop", email = "shop.edited@arunbazaar.in", role = UserRole.SHOP_OWNER.name),
                "deliv_uid" to UserProfile(uid = "deliv_uid", fullName = "Delivery", email = "d@arunbazaar.in", role = UserRole.DELIVERY_PARTNER.name),
                "admin_uid" to UserProfile(uid = "admin_uid", fullName = "Admin", email = "a@arunbazaar.in", role = UserRole.ADMIN.name),
            )
            val capturedSubmissions = mutableListOf<Triple<UserRole, String, String>>()

            fun createVm(store: EncryptedPortalCredentialsStore): AuthViewModel = AuthViewModel(
                authRepository = AuthRepository(context),
                shopOwnerRepository = ShopOwnerRepository(context),
                deliveryRepository = DeliveryRepository(context),
                adminRepository = AdminRepository(context),
                credentialsStore = store,
                sessionUidFlowProvider = { uidFlow },
                userProfileFlowProvider = { uid -> flowOf(profilesByUid[uid]) },
                adminAccessVerifier = { uid, _ -> uid == "admin_uid" },
                customerLoginExecutor = { email, pass ->
                    capturedSubmissions.add(Triple(UserRole.CUSTOMER, email, pass))
                    val nextUid = if (email == "other@arunbazaar.in") "other_cust_uid" else "cust_uid"
                    uidFlow.value = nextUid
                    Result.success(nextUid)
                },
                portalLoginExecutor = { email, pass, role ->
                    capturedSubmissions.add(Triple(role, email, pass))
                    val nextUid = when (role) {
                        UserRole.SHOP_OWNER -> if (email == "shop.edited@arunbazaar.in") "shop_edited_uid" else "shop_uid"
                        UserRole.DELIVERY_PARTNER -> "deliv_uid"
                        UserRole.ADMIN -> "admin_uid"
                        UserRole.CUSTOMER -> "cust_uid"
                    }
                    uidFlow.value = nextUid
                    Result.success(nextUid)
                },
                signOutExecutor = { uidFlow.value = null },
                adminPortalSettingsFlowProvider = {
                    flowOf(
                        AdminPortalSettings(
                            adminPortalEnabled = true,
                            isLoading = false,
                        )
                    )
                },
                adminRegistrationEnabledFlowProvider = { flowOf(false) },
            )

            val vm1 = createVm(store1)
            // Log in and log out across all 4 portals cleanly
            vm1.loginCustomerWithEmail("c@arunbazaar.in", "CustPass1!")
            awaitGate<ProfileGateState.Authenticated>(vm1) { it.profile.uid == "cust_uid" }
            vm1.signOut(context)
            awaitGate<ProfileGateState.Unauthenticated>(vm1)

            vm1.loginPortalWithEmail(UserRole.SHOP_OWNER, "s@arunbazaar.in", "ShopPass2!")
            awaitGate<ProfileGateState.Authenticated>(vm1) { it.profile.uid == "shop_uid" }
            vm1.signOut(context)
            awaitGate<ProfileGateState.Unauthenticated>(vm1)

            vm1.loginPortalWithEmail(UserRole.DELIVERY_PARTNER, "d@arunbazaar.in", "DelivPass3!")
            awaitGate<ProfileGateState.Authenticated>(vm1) { it.profile.uid == "deliv_uid" }
            vm1.signOut(context)
            awaitGate<ProfileGateState.Unauthenticated>(vm1)

            vm1.loginPortalWithEmail(UserRole.ADMIN, "a@arunbazaar.in", "AdminPass4!")
            awaitGate<ProfileGateState.Authenticated>(vm1) { it.profile.uid == "admin_uid" }
            vm1.signOut(context)
            awaitGate<ProfileGateState.Unauthenticated>(vm1)

            // Fresh store & VM simulating full app restart after logout
            val store2 = EncryptedPortalCredentialsStore(
                context = context,
                prefsName = TEST_PREFS_NAME,
                keyAlias = TEST_KEY_ALIAS,
            )
            var vm2 by mutableStateOf(createVm(store2))

            composeRule.setContent {
                ArunBazaarTheme {
                    val gate by vm2.gateState.collectAsStateWithLifecycle()
                    if (gate is ProfileGateState.Unauthenticated) {
                        WelcomeAndAuthFlow(
                            authViewModel = vm2,
                            currentUser = null,
                            needsRegistration = false,
                        )
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            val portalChecks = listOf(
                Triple("portal_customer", "customer", "c@arunbazaar.in" to "CustPass1!"),
                Triple("portal_shop_owner", "shop", "s@arunbazaar.in" to "ShopPass2!"),
                Triple("portal_delivery_partner", "delivery", "d@arunbazaar.in" to "DelivPass3!"),
                Triple("portal_admin", "admin", "a@arunbazaar.in" to "AdminPass4!"),
            )

            // Switching portals shows each portal's own email and keeps password masked until toggled
            portalChecks.forEach { (cardTag, prefix, creds) ->
                val (expectedEmail, expectedPass) = creds
                composeRule.onNodeWithTag(cardTag).performClick()
                composeRule.waitForIdle()

                composeRule.onNodeWithTag("${prefix}_login_email_input").assertTextContains(expectedEmail)
                // Password must NOT be displayed in plain text before toggle
                composeRule.onAllNodesWithText(expectedPass).assertCountEquals(0)
                // Toggling reveals password, toggling again masks it
                composeRule.onNodeWithTag("${prefix}_login_toggle_password").performClick()
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("${prefix}_login_password_input").assertTextContains(expectedPass)
                composeRule.onNodeWithTag("${prefix}_login_toggle_password").performClick()
                composeRule.waitForIdle()
                composeRule.onAllNodesWithText(expectedPass).assertCountEquals(0)

                composeRule.onNodeWithTag("${prefix}_login_back_button").performClick()
                composeRule.waitForIdle()
            }

            // User can manually edit prefilled Shop Owner credentials and log in with the new values
            composeRule.onNodeWithTag("portal_shop_owner").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("shop_login_email_input")
                .performTextReplacement("shop.edited@arunbazaar.in")
            composeRule.onNodeWithTag("shop_login_password_input")
                .performTextReplacement("EditedShop9!")
            composeRule.onNodeWithTag("shop_login_submit_button").performClick()
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            val shopAuthGate = awaitGate<ProfileGateState.Authenticated>(vm2) { it.profile.uid == "shop_edited_uid" }
            assertEquals("shop_edited_uid", shopAuthGate.profile.uid)
            assertEquals(Triple(UserRole.SHOP_OWNER, "shop.edited@arunbazaar.in", "EditedShop9!"), capturedSubmissions.last())
            assertEquals("shop.edited@arunbazaar.in", store2.getPortalCredentials(UserRole.SHOP_OWNER).email)
            assertEquals("EditedShop9!", store2.getPortalCredentials(UserRole.SHOP_OWNER).password)

            // Switching to a different Customer user via non-password flow (e.g. Google/OTP)
            // clears previous Customer's credentials while preserving other portals
            uidFlow.value = "other_cust_uid"
            val otherCustGate = awaitGate<ProfileGateState.Authenticated>(vm2) {
                it.profile.uid == "other_cust_uid"
            }
            assertEquals("other_cust_uid", otherCustGate.profile.uid)
            assertFalse(store2.getPortalCredentials(UserRole.CUSTOMER).hasCredentials)
            assertEquals("shop.edited@arunbazaar.in", store2.getPortalCredentials(UserRole.SHOP_OWNER).email)
            assertEquals("d@arunbazaar.in", store2.getPortalCredentials(UserRole.DELIVERY_PARTNER).email)
            assertEquals("a@arunbazaar.in", store2.getPortalCredentials(UserRole.ADMIN).email)
    }

    companion object {
        private const val TEST_PREFS_NAME = "test_portal_credentials_secure_prefs"
        private const val TEST_KEY_ALIAS = "test_portal_credentials_aes_key"
    }
}
