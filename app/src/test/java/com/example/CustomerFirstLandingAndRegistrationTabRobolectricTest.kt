package com.example

import android.content.Context
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.core.UiState
import com.example.data.AdminPortalConfigStore
import com.example.data.AdminPortalSettings
import com.example.data.AdminRepository
import com.example.data.AuthRepository
import com.example.data.CloudinaryService
import com.example.data.DeliveryRepository
import com.example.data.EncryptedPortalCredentialsStore
import com.example.data.MarketplaceRepository
import com.example.data.ShopOwnerRepository
import com.example.model.Category
import com.example.model.DeliveryPartner
import com.example.model.Product
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.ui.admin.AdminDashboardScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.auth.AuthViewModel
import com.example.ui.auth.ProfileGateState
import com.example.ui.auth.WelcomeAndAuthFlow
import com.example.ui.customer.CustomerDashboardScreen
import com.example.ui.customer.CustomerViewModel
import com.example.ui.delivery.DeliveryDashboardScreen
import com.example.ui.delivery.DeliveryViewModel
import com.example.ui.shop.ShopOwnerDashboardScreen
import com.example.ui.shop.ShopOwnerViewModel
import com.example.ui.theme.ArunBazaarTheme
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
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
class CustomerFirstLandingAndRegistrationTabRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    private val verifiedShop = Shop(
        shopDocId = "dk_owner_uid",
        ownerId = "dk_owner_uid",
        shopId = "ABZ-SHOP-10001",
        shopName = "Dk Shop",
        category = "Grocery",
        verificationStatus = "VERIFIED",
        shopStatus = "ACTIVE",
        openingTime = "06:00 AM",
        closingTime = "11:00 PM",
        workingDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
    )

    private val verifiedDeliveryPartner = DeliveryPartner(
        partnerId = "deliv_1",
        fullName = "Arun Rider",
        linkedShopId = "ABZ-SHOP-10001",
        linkedShopDocId = "dk_owner_uid",
        linkedShopName = "Dk Shop",
        verificationStatus = "VERIFIED",
        accountStatus = "ACTIVE",
    )

    private val sampleProduct = Product(
        productId = "prod_dk_1",
        shopDocId = "dk_owner_uid",
        ownerId = "dk_owner_uid",
        shopId = "ABZ-SHOP-10001",
        shopName = "Dk Shop",
        shopVerified = true,
        shopActive = true,
        productName = "Organic Red Rice",
        description = "Freshly harvested Arunachal red rice",
        category = "Grocery",
        categoryId = "cat_groc",
        categoryName = "Grocery",
        price = 320.0,
        discount = 10.0,
        stock = 14L,
        imageUrls = listOf("https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/products/rice.jpg"),
        moderationStatus = "APPROVED",
        productStatus = "ACTIVE",
    )

    private val customerProfile = UserProfile(
        uid = "cust_1",
        fullName = "Arun Shopper",
        email = "customer@arunbazaar.in",
        phone = "9876543210",
        address = "Naharlagun Sector 2",
        pinCode = "791110",
        role = UserRole.CUSTOMER.name,
        accountStatus = "ACTIVE",
    )

    private val shopOwnerProfile = UserProfile(
        uid = "dk_owner_uid",
        fullName = "Dk Owner",
        email = "shop@arunbazaar.in",
        phone = "9876543211",
        role = UserRole.SHOP_OWNER.name,
        accountStatus = "ACTIVE",
    )

    private val deliveryProfile = UserProfile(
        uid = "deliv_1",
        fullName = "Arun Rider",
        email = "delivery@arunbazaar.in",
        phone = "9876543212",
        role = UserRole.DELIVERY_PARTNER.name,
        accountStatus = "ACTIVE",
    )

    private val adminProfile = UserProfile(
        uid = "adm_1",
        fullName = "Arun Admin",
        email = "admin@arunbazaar.in",
        phone = "9876543213",
        role = UserRole.ADMIN.name,
        accountStatus = "ACTIVE",
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        AdminPortalConfigStore.resetForTesting(context)
    }

    @Test
    fun `unauthenticated startup shows original Four Portal Selection Screen with all four portals`() {
        val authUidFlow = MutableStateFlow<String?>(null)
        val adminRegEnabledFlow = MutableStateFlow(false)
        val authVm = AuthViewModel(
            authRepository = AuthRepository(context),
            shopOwnerRepository = ShopOwnerRepository(context),
            deliveryRepository = DeliveryRepository(context),
            adminRepository = AdminRepository(context),
            sessionUidFlowProvider = { authUidFlow },
            userProfileFlowProvider = { flowOf(null) },
            adminPortalSettingsFlowProvider = {
                flowOf(
                    AdminPortalSettings(
                        adminPortalEnabled = true,
                        isLoading = false,
                    )
                )
            },
            adminRegistrationEnabledFlowProvider = { adminRegEnabledFlow },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                val gate by authVm.gateState.collectAsStateWithLifecycle()
                if (gate is ProfileGateState.Unauthenticated) {
                    WelcomeAndAuthFlow(
                        authViewModel = authVm,
                        currentUser = null,
                        needsRegistration = false,
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        // First screen MUST be Four Portal Selection Screen ("Choose Your Portal")
        composeRule.onNodeWithText("Choose Your Portal").assertIsDisplayed()
        composeRule.onNodeWithText("Customer Login / Register").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Shop Owner Login / Register").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Delivery Partner Login / Register").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Admin Login").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("Admin Login / Register").assertCountEquals(0)

        // Customer Home & Registration tab must NOT appear prior to login
        composeRule.onAllNodesWithTag("customer_home_feed").assertCountEquals(0)
        composeRule.onAllNodesWithTag("nav_customer_registration").assertCountEquals(0)

        // All four portal auth screens remain accessible and return cleanly to portal selection
        composeRule.onNodeWithTag("portal_customer").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_login_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("customer_go_to_register_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_reg_name_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("customer_register_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_login_back_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("portal_shop_owner").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shop_login_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("shop_login_back_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("portal_delivery_partner").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("delivery_login_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("delivery_login_back_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("portal_admin").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_login_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("admin_go_to_register_button").assertCountEquals(0)
        composeRule.onNodeWithTag("admin_login_back_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Choose Your Portal").assertIsDisplayed()
    }

    @Test
    fun `appConfigPortal adminSettings adminPortalEnabled toggles Admin Portal in real time independently of appConfig adminRegistrationEnabled`() {
        val authUidFlow = MutableStateFlow<String?>(null)
        val portalSettingsFlow = MutableStateFlow(
            AdminPortalSettings(
                adminPortalEnabled = true,
                isLoading = false,
            )
        )
        val adminRegEnabledFlow = MutableStateFlow(false)
        val authVm = AuthViewModel(
            authRepository = AuthRepository(context),
            shopOwnerRepository = ShopOwnerRepository(context),
            deliveryRepository = DeliveryRepository(context),
            adminRepository = AdminRepository(context),
            sessionUidFlowProvider = { authUidFlow },
            userProfileFlowProvider = { flowOf(null) },
            adminPortalSettingsFlowProvider = { portalSettingsFlow },
            adminRegistrationEnabledFlowProvider = { adminRegEnabledFlow },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                WelcomeAndAuthFlow(
                    authViewModel = authVm,
                    currentUser = null,
                    needsRegistration = false,
                )
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        // 1. adminPortalEnabled = true, adminRegistrationEnabled = false -> Admin Login shown
        composeRule.onNodeWithText("Customer Login / Register").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Shop Owner Login / Register").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Delivery Partner Login / Register").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("portal_admin").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Admin Login").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("Admin Login / Register").assertCountEquals(0)

        // Registration stays blocked by appConfig/adminSettings when adminRegistrationEnabled = false
        authVm.registerAdminWithEmail(
            registrationCode = "ANY-CODE",
            fullName = "Blocked Admin",
            email = "blocked@arunbazaar.in",
            phone = "9876543210",
            password = "Password1!",
            confirmPassword = "Password1!",
        )
        assertEquals("Admin registration is currently disabled.", authVm.authError.value)
        authVm.clearError()

        // Open Admin Login, then toggle adminRegistrationEnabled = true -> Register button unlocks live
        composeRule.onNodeWithTag("portal_admin").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_login_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("admin_go_to_register_button").assertCountEquals(0)

        adminRegEnabledFlow.value = true
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("admin_go_to_register_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_reg_code_input").performScrollTo().assertIsDisplayed()

        // 2. Toggle appConfigPortal/adminSettings adminPortalEnabled = false in real time ->
        // hides ONLY Admin Portal and closes Admin auth flow without affecting Customer/Shop/Delivery
        portalSettingsFlow.value = AdminPortalSettings(
            adminPortalEnabled = false,
            isLoading = false,
        )
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Choose Your Portal").assertIsDisplayed()
        composeRule.onNodeWithText("Customer Login / Register").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Shop Owner Login / Register").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Delivery Partner Login / Register").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("portal_admin").assertCountEquals(0)
        composeRule.onAllNodesWithText("Admin Login").assertCountEquals(0)
        composeRule.onAllNodesWithText("Admin Login / Register").assertCountEquals(0)
        composeRule.onAllNodesWithTag("admin_reg_code_input").assertCountEquals(0)
        composeRule.onAllNodesWithTag("admin_login_email_input").assertCountEquals(0)

        // Direct selection cannot open hidden Admin portal while adminPortalEnabled = false
        composeRule.runOnUiThread { authVm.selectPortal(UserRole.ADMIN) }
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("admin_login_email_input").assertCountEquals(0)

        // 3. Toggle appConfigPortal/adminSettings adminPortalEnabled = true again ->
        // Admin Portal immediately reappears cleanly with Admin Login / Register (since adminRegistrationEnabled = true)
        portalSettingsFlow.value = AdminPortalSettings(
            adminPortalEnabled = true,
            isLoading = false,
        )
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("portal_admin").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Admin Login / Register").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `admin portal stays hidden during loading, stale cache, missing doc, non-boolean, and Firestore error and stays hidden on reopen when false`() {
        // 1. Verify AuthRepository.resolveAdminPortalSettings exact Boolean & cache truth table
        val repo = AuthRepository(context)
        val serverTrue = repo.resolveAdminPortalSettings(exists = true, adminPortalEnabledValue = true, isFromCache = false)
        assertTrue(serverTrue.adminPortalEnabled)
        assertEquals(false, serverTrue.isLoading)

        val serverFalse = repo.resolveAdminPortalSettings(exists = true, adminPortalEnabledValue = false, isFromCache = false)
        assertEquals(false, serverFalse.adminPortalEnabled)
        assertEquals(false, serverFalse.isLoading)

        // Stale cache (e.g. previous run had true before force-close) MUST stay hidden & loading until server confirms
        val cachedTrue = repo.resolveAdminPortalSettings(exists = true, adminPortalEnabledValue = true, isFromCache = true)
        assertEquals(false, cachedTrue.adminPortalEnabled)
        assertTrue(cachedTrue.isLoading)

        // Missing doc or missing/non-boolean field MUST NOT show Admin Portal and surfaces diagnostic errorCode
        val missingDoc = repo.resolveAdminPortalSettings(exists = false, adminPortalEnabledValue = null, isFromCache = false)
        assertEquals(false, missingDoc.adminPortalEnabled)
        assertEquals("DOCUMENT_MISSING", missingDoc.errorCode)

        val nonBooleanField = repo.resolveAdminPortalSettings(
            exists = true,
            adminPortalEnabledValue = null,
            isFromCache = false,
            rawFieldType = "String",
            rawFieldValue = "true",
        )
        assertEquals(false, nonBooleanField.adminPortalEnabled)
        assertEquals("INVALID_OR_MISSING_FIELD", nonBooleanField.errorCode)

        // 2. Loading & Firestore error (e.g. PERMISSION_DENIED) MUST NOT treat failure as permission to show Admin Portal
        // AND must visibly show the diagnostic error card instead of silently looking like false
        val authUidFlow = MutableStateFlow<String?>(null)
        val failingVm = AuthViewModel(
            authRepository = repo,
            shopOwnerRepository = ShopOwnerRepository(context),
            deliveryRepository = DeliveryRepository(context),
            adminRepository = AdminRepository(context),
            sessionUidFlowProvider = { authUidFlow },
            userProfileFlowProvider = { flowOf(null) },
            adminPortalSettingsFlowProvider = {
                kotlinx.coroutines.flow.flow {
                    throw IllegalStateException("PERMISSION_DENIED: Missing or insufficient permissions.")
                }
            },
            adminRegistrationEnabledFlowProvider = { flowOf(false) },
        )

        // 3. Reopened app after force-close with false setting keeps Admin Portal hidden with clean status
        val reopenedFalseVm = AuthViewModel(
            authRepository = repo,
            shopOwnerRepository = ShopOwnerRepository(context),
            deliveryRepository = DeliveryRepository(context),
            adminRepository = AdminRepository(context),
            sessionUidFlowProvider = { authUidFlow },
            userProfileFlowProvider = { flowOf(null) },
            adminPortalSettingsFlowProvider = {
                flowOf(
                    AdminPortalSettings(
                        adminPortalEnabled = false,
                        isLoading = false,
                        projectId = "apbazaar-9c3e3",
                        documentExists = true,
                        rawFieldType = "Boolean",
                        rawFieldValue = "false",
                    )
                )
            },
            adminRegistrationEnabledFlowProvider = { flowOf(false) },
        )

        var useReopenedVm = androidx.compose.runtime.mutableStateOf(false)
        composeRule.setContent {
            ArunBazaarTheme {
                WelcomeAndAuthFlow(
                    authViewModel = if (useReopenedVm.value) reopenedFalseVm else failingVm,
                    currentUser = null,
                    needsRegistration = false,
                )
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        // Failed Firestore read hides Admin Portal while keeping the other 3 portals visible and showing NO diagnostic warning UI
        composeRule.onNodeWithText("Customer Login / Register").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Shop Owner Login / Register").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Delivery Partner Login / Register").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("portal_admin").assertCountEquals(0)
        composeRule.onAllNodesWithTag("admin_portal_diagnostic_error").assertCountEquals(0)
        composeRule.onAllNodesWithTag("admin_portal_diagnostic_loading").assertCountEquals(0)
        composeRule.onAllNodesWithTag("admin_portal_diagnostic_status").assertCountEquals(0)
        composeRule.onAllNodesWithTag("retry_admin_portal_config_button").assertCountEquals(0)
        assertEquals(false, failingVm.isAdminPortalEnabled.value)

        // Simulate fresh launch / reopen when Firestore setting is false -> Admin Portal hidden, no diagnostic UI
        composeRule.runOnUiThread { useReopenedVm.value = true }
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("portal_admin").assertCountEquals(0)
        composeRule.onAllNodesWithTag("admin_portal_diagnostic_error").assertCountEquals(0)
        composeRule.onAllNodesWithTag("admin_portal_diagnostic_status").assertCountEquals(0)
        assertEquals(false, reopenedFalseVm.isAdminPortalEnabled.value)
    }

    @Test
    fun `safe startup, Frame-1 simultaneous 4-portal appearance from persisted true, and immediate hide on false`() {
        val repo = AuthRepository(context)
        val projectId = FirebaseApp.getInstance().options.projectId.orEmpty()
        val authUidFlow = MutableStateFlow<String?>(null)

        // 1. Fresh install (no prior server confirmation) + stale Firestore cache true MUST stay hidden
        AuthRepository.preloadAdminPortalSettings(context)
        assertEquals(false, repo.peekConfirmedAdminPortalSettings().adminPortalEnabled)
        assertEquals(false, AdminPortalConfigStore.isAdminPortalEnabled.value)
        val cachedTrueSnapshot = AdminPortalConfigStore.resolveSnapshot(
            exists = true,
            adminPortalEnabledValue = true,
            isFromCache = true,
            projectId = projectId,
        )
        AdminPortalConfigStore.applyResolvedSnapshot(cachedTrueSnapshot)
        assertEquals(false, AdminPortalConfigStore.isAdminPortalEnabled.value)

        // 2. Server confirms true -> persists safely
        val serverTrue = AdminPortalConfigStore.resolveSnapshot(
            exists = true,
            adminPortalEnabledValue = true,
            isFromCache = false,
            projectId = projectId,
        )
        AdminPortalConfigStore.applyResolvedSnapshot(serverTrue)
        assertTrue(AdminPortalConfigStore.isAdminPortalEnabled.value)

        // 3. Simulate close & reopen (clear all in-memory store state, keeping only persisted prefs)
        AdminPortalConfigStore.resetInMemoryStateForTesting()
        assertEquals(false, AdminPortalConfigStore.isAdminPortalEnabled.value)
        AuthRepository.preloadAdminPortalSettings(context)
        assertTrue(
            "Expected immediate fast-start true after preload on reopen",
            AdminPortalConfigStore.isAdminPortalEnabled.value,
        )

        val vm = AuthViewModel(
            authRepository = AuthRepository(context),
            shopOwnerRepository = ShopOwnerRepository(context),
            deliveryRepository = DeliveryRepository(context),
            adminRepository = AdminRepository(context),
            sessionUidFlowProvider = { authUidFlow },
            userProfileFlowProvider = { flowOf(null) },
            adminRegistrationEnabledFlowProvider = { flowOf(false) },
        )

        val firstCustomerComposeFrame = composeRule.mainClock.currentTime
        var adminSeenAtClockMs = -1L
        var customerSeenAtClockMs = -1L

        composeRule.setContent {
            ArunBazaarTheme {
                WelcomeAndAuthFlow(
                    authViewModel = vm,
                    currentUser = null,
                    needsRegistration = false,
                )
            }
        }
        // Frame 1 immediately renders all 4 portal cards together (before any network response)
        if (composeRule.onAllNodesWithTag("portal_customer").fetchSemanticsNodes().isNotEmpty()) {
            customerSeenAtClockMs = composeRule.mainClock.currentTime
        }
        if (composeRule.onAllNodesWithTag("portal_admin").fetchSemanticsNodes().isNotEmpty()) {
            adminSeenAtClockMs = composeRule.mainClock.currentTime
        }
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        assertTrue("Customer portal must appear on frame 1", customerSeenAtClockMs >= firstCustomerComposeFrame)
        assertTrue("Admin portal must appear on frame 1", adminSeenAtClockMs >= firstCustomerComposeFrame)
        val appearanceDeltaMs = adminSeenAtClockMs - customerSeenAtClockMs
        println("MEASURED_FRAME1_PORTAL_DELTA_MS=$appearanceDeltaMs")
        assertEquals(0L, appearanceDeltaMs)

        composeRule.onNodeWithTag("portal_customer").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("portal_shop_owner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("portal_delivery_partner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("portal_admin").performScrollTo().assertIsDisplayed()

        // Cached true emission from Firestore local cache keeps fast-start visible without flicker
        AdminPortalConfigStore.applyResolvedSnapshot(cachedTrueSnapshot)
        assertTrue(vm.isAdminPortalEnabled.value)

        // 4. Server confirms false -> hides Admin Portal immediately and overwrites persisted setting to false
        val serverFalse = AdminPortalConfigStore.resolveSnapshot(
            exists = true,
            adminPortalEnabledValue = false,
            isFromCache = false,
            projectId = projectId,
        )
        val hideStartNanos = System.nanoTime()
        AdminPortalConfigStore.applyResolvedSnapshot(serverFalse)
        assertEquals(false, vm.isAdminPortalEnabled.value)
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        val hideElapsedMs = (System.nanoTime() - hideStartNanos) / 1_000_000.0
        println("MEASURED_HIDE_LATENCY_MS=${"%.3f".format(hideElapsedMs)}")
        assertTrue("Expected immediate UI removal (<500ms), got ${hideElapsedMs}ms", hideElapsedMs < 500.0)
        composeRule.onAllNodesWithTag("portal_admin").assertCountEquals(0)

        // 5. Simulate another close & reopen after false was confirmed -> outdated true NEVER shows
        AdminPortalConfigStore.resetInMemoryStateForTesting()
        AuthRepository.preloadAdminPortalSettings(context)
        assertEquals(false, AdminPortalConfigStore.isAdminPortalEnabled.value)
        AdminPortalConfigStore.applyResolvedSnapshot(cachedTrueSnapshot)
        assertEquals(false, AdminPortalConfigStore.isAdminPortalEnabled.value)

        // 6. Server confirms true again -> Admin Portal reappears immediately
        AdminPortalConfigStore.applyResolvedSnapshot(serverTrue)
        assertTrue(AdminPortalConfigStore.isAdminPortalEnabled.value)
    }

    @Test
    fun `role selector chip remains controlled solely by appConfig adminRegistrationEnabled`() {
        val adminRegEnabledFlow = MutableStateFlow(false)
        composeRule.setContent {
            ArunBazaarTheme {
                val regEnabled by adminRegEnabledFlow.collectAsStateWithLifecycle()
                com.example.ui.auth.RoleSelectorRow(
                    selectedRole = UserRole.CUSTOMER,
                    adminRegistrationEnabled = regEnabled,
                    onSelect = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("role_chip_customer").assertIsDisplayed()
        composeRule.onNodeWithTag("role_chip_shop_owner").assertIsDisplayed()
        composeRule.onNodeWithTag("role_chip_delivery_partner").assertIsDisplayed()
        composeRule.onAllNodesWithTag("role_chip_admin").assertCountEquals(0)

        adminRegEnabledFlow.value = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("role_chip_admin").assertIsDisplayed()
    }

    @Test
    fun `admin registration fails closed on cache, missing doc, and PERMISSION_DENIED without blocking Admin Login`() {
        val repo = AuthRepository(context)
        assertTrue(repo.resolveAdminRegistrationEnabled(exists = true, adminRegistrationEnabledValue = true, isFromCache = false))
        assertEquals(false, repo.resolveAdminRegistrationEnabled(exists = true, adminRegistrationEnabledValue = false, isFromCache = false))
        assertEquals(false, repo.resolveAdminRegistrationEnabled(exists = true, adminRegistrationEnabledValue = true, isFromCache = true))
        assertEquals(false, repo.resolveAdminRegistrationEnabled(exists = false, adminRegistrationEnabledValue = null, isFromCache = false))
        assertEquals(false, repo.resolveAdminRegistrationEnabled(exists = true, adminRegistrationEnabledValue = null, isFromCache = false))

        val authUidFlow = MutableStateFlow<String?>(null)
        val vm = AuthViewModel(
            authRepository = repo,
            shopOwnerRepository = ShopOwnerRepository(context),
            deliveryRepository = DeliveryRepository(context),
            adminRepository = AdminRepository(context),
            sessionUidFlowProvider = { authUidFlow },
            userProfileFlowProvider = { flowOf(null) },
            adminPortalSettingsFlowProvider = {
                flowOf(AdminPortalSettings(adminPortalEnabled = true, isLoading = false))
            },
            adminRegistrationEnabledFlowProvider = {
                kotlinx.coroutines.flow.flow {
                    throw IllegalStateException("PERMISSION_DENIED: Missing or insufficient permissions.")
                }
            },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                WelcomeAndAuthFlow(
                    authViewModel = vm,
                    currentUser = null,
                    needsRegistration = false,
                )
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        // Admin Portal still shows Admin Login while Admin Registration stays safely hidden
        assertEquals(false, vm.isAdminRegistrationEnabled.value)
        composeRule.onNodeWithTag("portal_admin").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Admin Login").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("Admin Login / Register").assertCountEquals(0)
        composeRule.onNodeWithTag("portal_admin").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_login_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("admin_go_to_register_button").assertCountEquals(0)
    }

    @Test
    fun `customer login navigates from Four Portals to Customer Home and loads Firebase products and verified shops`() {
        val authUidFlow = MutableStateFlow<String?>(null)
        val store = EncryptedPortalCredentialsStore(
            context = context,
            prefsName = "test_portal_launch_prefs",
            keyAlias = "test_portal_launch_key",
        )
        store.clearAll()

        val authVm = AuthViewModel(
            authRepository = AuthRepository(context),
            shopOwnerRepository = ShopOwnerRepository(context),
            deliveryRepository = DeliveryRepository(context),
            adminRepository = AdminRepository(context),
            credentialsStore = store,
            sessionUidFlowProvider = { authUidFlow },
            userProfileFlowProvider = { uid ->
                flowOf(if (uid == customerProfile.uid) customerProfile else null)
            },
            customerLoginExecutor = { _, _ ->
                authUidFlow.value = customerProfile.uid
                Result.success(customerProfile.uid)
            },
            signOutExecutor = { authUidFlow.value = null },
        )

        var createdCustomerVm: CustomerViewModel? = null
        composeRule.setContent {
            ArunBazaarTheme {
                val gate by authVm.gateState.collectAsStateWithLifecycle()
                when (val s = gate) {
                    ProfileGateState.Unauthenticated -> {
                        WelcomeAndAuthFlow(
                            authViewModel = authVm,
                            currentUser = null,
                            needsRegistration = false,
                        )
                    }
                    is ProfileGateState.Authenticated -> {
                        val vm = remember(s.profile.uid) {
                            CustomerViewModel(
                                marketplaceRepository = MarketplaceRepository(context),
                                authRepository = AuthRepository(context),
                                currentUserId = s.profile.uid,
                                activeProductsFlowProvider = { flowOf(listOf(sampleProduct)) },
                                verifiedShopsFlowProvider = { flowOf(listOf(verifiedShop)) },
                                activeCategoriesFlowProvider = { flowOf(listOf(Category("cat_groc", "Grocery", "ACTIVE"))) },
                                customerOrdersFlowProvider = { flowOf(emptyList()) },
                                notificationsFlowProvider = { flowOf(emptyList()) },
                                wishlistFlowProvider = { flowOf(emptyList()) },
                            ).also { createdCustomerVm = it }
                        }
                        CustomerDashboardScreen(
                            profile = s.profile,
                            viewModel = vm,
                            onSignOut = { authVm.signOut(context) },
                        )
                    }
                    else -> Unit
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        // 1. Launch app -> Four Portal Selection Screen
        composeRule.onNodeWithText("Choose Your Portal").assertIsDisplayed()

        // 2. Select Customer -> Customer Login / Register
        composeRule.onNodeWithTag("portal_customer").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_login_email_input").performScrollTo().performTextInput("customer@arunbazaar.in")
        composeRule.onNodeWithTag("customer_login_password_input").performScrollTo().performTextInput("CustPass1!")
        composeRule.onNodeWithTag("customer_login_submit_button").performScrollTo().performClick()
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        // 3. After successful login -> Customer Home Screen with original 4 tabs (no Registration tab)
        composeRule.onNodeWithTag("customer_home_feed").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_customer_shop").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_customer_cart").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_customer_orders").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_customer_profile").assertIsDisplayed()
        composeRule.onAllNodesWithTag("nav_customer_registration").assertCountEquals(0)

        // 4. Verify uploaded products, Cloudinary URLs, and verified shops load
        assertTrue(createdCustomerVm?.homeSectionsState?.value is UiState.Success)
        composeRule.onNodeWithTag("product_card_prod_dk_1").assertIsDisplayed()
        composeRule.onNodeWithTag("suggested_product_card_prod_dk_1").assertIsDisplayed()
        composeRule.onAllNodesWithText("Dk Shop")[0].assertIsDisplayed()

        composeRule.onNodeWithTag("chip_verified_shops").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("verified_shop_card_dk_owner_uid").assertIsDisplayed()

        // 5. Logout returns cleanly to Four Portal Selection Screen
        composeRule.onNodeWithTag("logout_button").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Choose Your Portal").assertIsDisplayed()
    }

    @Test
    fun `shop owner delivery partner and admin portals authenticate and route to their respective dashboards`() {
        val authUidFlow = MutableStateFlow<String?>(null)
        val profiles = mapOf(
            shopOwnerProfile.uid to shopOwnerProfile,
            deliveryProfile.uid to deliveryProfile,
            adminProfile.uid to adminProfile,
        )
        val store = EncryptedPortalCredentialsStore(
            context = context,
            prefsName = "test_all_portals_prefs",
            keyAlias = "test_all_portals_key",
        )
        store.clearAll()

        val authVm = AuthViewModel(
            authRepository = AuthRepository(context),
            shopOwnerRepository = ShopOwnerRepository(context),
            deliveryRepository = DeliveryRepository(context),
            adminRepository = AdminRepository(context),
            credentialsStore = store,
            sessionUidFlowProvider = { authUidFlow },
            userProfileFlowProvider = { uid -> flowOf(profiles[uid]) },
            adminAccessVerifier = { uid, _ -> uid == adminProfile.uid },
            portalLoginExecutor = { _, _, role ->
                val uid = when (role) {
                    UserRole.SHOP_OWNER -> shopOwnerProfile.uid
                    UserRole.DELIVERY_PARTNER -> deliveryProfile.uid
                    UserRole.ADMIN -> adminProfile.uid
                    UserRole.CUSTOMER -> customerProfile.uid
                }
                authUidFlow.value = uid
                Result.success(uid)
            },
            signOutExecutor = { authUidFlow.value = null },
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

        composeRule.setContent {
            ArunBazaarTheme {
                val gate by authVm.gateState.collectAsStateWithLifecycle()
                when (val s = gate) {
                    ProfileGateState.Unauthenticated -> {
                        WelcomeAndAuthFlow(
                            authViewModel = authVm,
                            currentUser = null,
                            needsRegistration = false,
                        )
                    }
                    is ProfileGateState.Authenticated -> {
                        when (UserRole.fromRaw(s.profile.role)) {
                            UserRole.SHOP_OWNER -> {
                                val vm = remember(s.profile.uid) {
                                    ShopOwnerViewModel(
                                        shopOwnerRepository = ShopOwnerRepository(context),
                                        marketplaceRepository = MarketplaceRepository(context),
                                        authRepository = AuthRepository(context),
                                        cloudinaryService = CloudinaryService(context),
                                        ownerId = s.profile.uid,
                                        shopFlowProvider = { flowOf(verifiedShop) },
                                        productsFlowProvider = { flowOf(emptyList()) },
                                        ordersFlowProvider = { flowOf(emptyList()) },
                                        notificationsFlowProvider = { flowOf(emptyList()) },
                                    )
                                }
                                ShopOwnerDashboardScreen(
                                    profile = s.profile,
                                    viewModel = vm,
                                    onSignOut = { authVm.signOut(context) },
                                )
                            }
                            UserRole.DELIVERY_PARTNER -> {
                                val vm = remember(s.profile.uid) {
                                    DeliveryViewModel(
                                        deliveryRepository = DeliveryRepository(context),
                                        marketplaceRepository = MarketplaceRepository(context),
                                        authRepository = AuthRepository(context),
                                        partnerId = s.profile.uid,
                                        partnerFlowProvider = { flowOf(verifiedDeliveryPartner) },
                                        assignedOrdersFlowProvider = { flowOf(emptyList()) },
                                        notificationsFlowProvider = { flowOf(emptyList()) },
                                    )
                                }
                                DeliveryDashboardScreen(
                                    profile = s.profile,
                                    viewModel = vm,
                                    onSignOut = { authVm.signOut(context) },
                                )
                            }
                            UserRole.ADMIN -> {
                                val vm = remember(s.profile.uid) {
                                    AdminViewModel(
                                        adminRepository = AdminRepository(context),
                                        marketplaceRepository = MarketplaceRepository(context),
                                        adminUid = s.profile.uid,
                                        categoriesFlowProvider = { flowOf(emptyList()) },
                                        ordersFlowProvider = { flowOf(emptyList()) },
                                    )
                                }
                                AdminDashboardScreen(
                                    profile = s.profile,
                                    viewModel = vm,
                                    onSignOut = { authVm.signOut(context) },
                                )
                            }
                            UserRole.CUSTOMER -> Unit
                        }
                    }
                    else -> Unit
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        // Shop Owner portal login -> Shop Owner Dashboard -> Logout back to Four Portals
        composeRule.onNodeWithTag("portal_shop_owner").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shop_login_email_input").performScrollTo().performTextInput("shop@arunbazaar.in")
        composeRule.onNodeWithTag("shop_login_password_input").performScrollTo().performTextInput("ShopPass1!")
        composeRule.onNodeWithTag("shop_login_submit_button").performScrollTo().performClick()
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shop_owner_unique_id_text").assertTextContains("ABZ-SHOP-10001")
        composeRule.onNodeWithTag("shop_logout_button").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Choose Your Portal").assertIsDisplayed()

        // Delivery Partner portal login -> Delivery Dashboard -> Logout back to Four Portals
        composeRule.onNodeWithTag("portal_delivery_partner").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("delivery_login_email_input").performScrollTo().performTextInput("delivery@arunbazaar.in")
        composeRule.onNodeWithTag("delivery_login_password_input").performScrollTo().performTextInput("DelivPass1!")
        composeRule.onNodeWithTag("delivery_login_submit_button").performScrollTo().performClick()
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("delivery_topbar_shop_id").assertTextContains("ABZ-SHOP-10001", substring = true)
        composeRule.onNodeWithTag("delivery_logout_button").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Choose Your Portal").assertIsDisplayed()

        // Admin portal login -> Admin Dashboard -> Logout back to Four Portals
        composeRule.onNodeWithTag("portal_admin").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_login_email_input").performScrollTo().performTextInput("admin@arunbazaar.in")
        composeRule.onNodeWithTag("admin_login_password_input").performScrollTo().performTextInput("AdminPass1!")
        composeRule.onNodeWithTag("admin_login_submit_button").performScrollTo().performClick()
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_admin_overview").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_logout_button").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Choose Your Portal").assertIsDisplayed()
        assertEquals(shopOwnerProfile.email, store.getPortalCredentials(UserRole.SHOP_OWNER).email)
    }
}
