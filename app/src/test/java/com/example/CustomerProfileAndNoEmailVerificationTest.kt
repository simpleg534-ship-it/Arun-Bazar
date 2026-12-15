package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.AdminRepository
import com.example.data.AuthRepository
import com.example.data.CloudinaryService
import com.example.data.DeliveryRepository
import com.example.data.MarketplaceRepository
import com.example.data.ShopOwnerRepository
import com.example.model.DeliveryPartner
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.model.VerificationStatus
import com.example.ui.admin.AdminDashboardScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.auth.AdminLoginScreen
import com.example.ui.auth.AdminRegistrationScreen
import com.example.ui.auth.CustomerLoginScreen
import com.example.ui.auth.CustomerRegistrationScreen
import com.example.ui.auth.DeliveryLoginScreen
import com.example.ui.auth.DeliveryRegistrationScreen
import com.example.ui.auth.ShopOwnerLoginScreen
import com.example.ui.auth.ShopOwnerRegistrationScreen
import com.example.ui.customer.CustomerDashboardScreen
import com.example.ui.customer.CustomerViewModel
import com.example.ui.delivery.DeliveryDashboardScreen
import com.example.ui.delivery.DeliveryViewModel
import com.example.ui.shop.ShopOwnerDashboardScreen
import com.example.ui.shop.ShopOwnerViewModel
import com.example.ui.theme.ArunBazaarTheme
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomerProfileAndNoEmailVerificationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context

    private val customerProfile = UserProfile(
        uid = "cust_1",
        fullName = "Meera Shopper",
        email = "meera@arunbazaar.in",
        phone = "9876543210",
        address = "22 Market Lane",
        pinCode = "110001",
        role = UserRole.CUSTOMER.name,
        photoUrl = "https://res.cloudinary.com/demo/image/upload/sample.jpg",
    )

    private val shopOwnerProfile = UserProfile(
        uid = "owner_1",
        fullName = "Arun Owner",
        email = "owner@arunbazaar.in",
        phone = "9876543211",
        role = UserRole.SHOP_OWNER.name,
    )

    private val deliveryProfile = UserProfile(
        uid = "partner_1",
        fullName = "Ravi Partner",
        email = "ravi@arunbazaar.in",
        phone = "9876543212",
        role = UserRole.DELIVERY_PARTNER.name,
    )

    private val adminProfile = UserProfile(
        uid = "admin_1",
        fullName = "Vikram Admin",
        email = "admin@arunbazaar.in",
        phone = "9876543213",
        role = UserRole.ADMIN.name,
    )

    private val verifiedShop = Shop(
        shopId = "ABZ-SHOP-10001",
        ownerId = "owner_1",
        shopName = "Arun Heritage Mart",
        shopAddress = "12 Bazaar Road",
        phone = "9876543211",
        category = "Fashion",
        verificationStatus = VerificationStatus.VERIFIED.name,
        shopStatus = "ACTIVE",
    )

    private val verifiedPartner = DeliveryPartner(
        partnerId = "partner_1",
        fullName = "Ravi Partner",
        phone = "9876543212",
        vehicleType = "Bike",
        linkedShopId = "ABZ-SHOP-10001",
        linkedShopName = "Arun Heritage Mart",
        verificationStatus = VerificationStatus.VERIFIED.name,
        accountStatus = "ACTIVE",
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
    }

    @Test
    fun `customer profile displays default icon without upload button or email verification card`() {
        val vm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { flowOf(emptyList()) },
            verifiedShopsFlowProvider = { flowOf(listOf(verifiedShop)) },
            activeCategoriesFlowProvider = { flowOf(emptyList()) },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(
                    profile = customerProfile,
                    viewModel = vm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Switch to Profile tab
        composeRule.onNodeWithTag("nav_customer_profile").performClick()
        composeRule.waitForIdle()

        // Default avatar icon, customer name, and email are shown
        composeRule.onNodeWithTag("customer_profile_header_card").assertIsDisplayed()
        composeRule.onNodeWithTag("customer_profile_default_avatar").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Profile icon").assertIsDisplayed()
        composeRule.onAllNodesWithText("Meera Shopper").assertCountEquals(2) // Header card + Full Name field
        composeRule.onNodeWithText("meera@arunbazaar.in").assertIsDisplayed()
        composeRule.onNodeWithText("Save Profile").performScrollTo().assertIsDisplayed()

        // Profile photo upload button and clickable uploader must NOT exist on Customer Profile
        composeRule.onAllNodesWithTag("change_profile_photo_button").assertCountEquals(0)
        composeRule.onAllNodesWithTag("profile_avatar_button").assertCountEquals(0)
        composeRule.onAllNodesWithText("Upload Profile Photo", ignoreCase = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Change Photo", ignoreCase = true).assertCountEquals(0)

        // Email verification UI must NOT exist anywhere on Customer Profile
        composeRule.onAllNodesWithTag("email_verification_card").assertCountEquals(0)
        composeRule.onAllNodesWithTag("resend_verification_button").assertCountEquals(0)
        composeRule.onAllNodesWithTag("refresh_verification_button").assertCountEquals(0)
        composeRule.onAllNodesWithText("Verify Your Email Address").assertCountEquals(0)
        composeRule.onAllNodesWithText("Resend Email").assertCountEquals(0)
        composeRule.onAllNodesWithText("I've Verified").assertCountEquals(0)
    }

    @Test
    fun `shop owner profile photo upload remains intact and has no email verification UI`() {
        val vm = ShopOwnerViewModel(
            shopOwnerRepository = ShopOwnerRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            cloudinaryService = CloudinaryService(context),
            ownerId = shopOwnerProfile.uid,
            shopFlowProvider = { flowOf(verifiedShop) },
            productsFlowProvider = { flowOf(emptyList()) },
            ordersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                ShopOwnerDashboardScreen(
                    profile = shopOwnerProfile,
                    viewModel = vm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("change_profile_photo_button").assertIsDisplayed()
        composeRule.onNodeWithText("Upload Profile Photo").assertIsDisplayed()
        composeRule.onAllNodesWithTag("email_verification_card").assertCountEquals(0)
        composeRule.onAllNodesWithText("Verify Your Email Address").assertCountEquals(0)
    }

    @Test
    fun `delivery partner profile displays default icon without upload button or email verification UI`() {
        val vm = DeliveryViewModel(
            deliveryRepository = DeliveryRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            partnerId = deliveryProfile.uid,
            partnerFlowProvider = { flowOf(verifiedPartner) },
            assignedOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                DeliveryDashboardScreen(
                    profile = deliveryProfile,
                    viewModel = vm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Profile").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("delivery_profile_header_card").assertIsDisplayed()
        composeRule.onNodeWithTag("delivery_profile_default_avatar").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Profile icon").assertIsDisplayed()
        composeRule.onNodeWithTag("delivery_profile_assigned_shop_id").assertIsDisplayed()

        // Upload Profile Photo button and camera avatar uploader must NOT exist on Delivery Partner Profile
        composeRule.onAllNodesWithTag("change_profile_photo_button").assertCountEquals(0)
        composeRule.onAllNodesWithTag("profile_avatar_button").assertCountEquals(0)
        composeRule.onAllNodesWithText("Upload Profile Photo", ignoreCase = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Change Photo", ignoreCase = true).assertCountEquals(0)

        composeRule.onAllNodesWithTag("email_verification_card").assertCountEquals(0)
        composeRule.onAllNodesWithText("Verify Your Email Address").assertCountEquals(0)
    }

    @Test
    fun `admin dashboard has no email verification prompts`() {
        val vm = AdminViewModel(
            adminRepository = AdminRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            adminUid = adminProfile.uid,
            categoriesFlowProvider = { flowOf(emptyList()) },
            ordersFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                AdminDashboardScreen(
                    profile = adminProfile,
                    viewModel = vm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("email_verification_card").assertCountEquals(0)
        composeRule.onAllNodesWithText("Verify Your Email Address").assertCountEquals(0)
        composeRule.onAllNodesWithText("Resend Email").assertCountEquals(0)
    }

    @Test
    fun `registration and login screens for all four roles do not contain email verification prompts`() {
        var screenStep by mutableIntStateOf(0)
        composeRule.setContent {
            ArunBazaarTheme {
                when (screenStep) {
                    0 -> CustomerRegistrationScreen(
                        isBusy = false,
                        authError = null,
                        onBack = {},
                        onCreateAccount = { _, _, _, _, _ -> },
                        onNavigateToLogin = {},
                        onClearFeedback = {},
                    )
                    1 -> CustomerLoginScreen(
                        isBusy = false,
                        authError = null,
                        authNotice = null,
                        onBack = {},
                        onLogin = { _, _ -> },
                        onForgotPassword = {},
                        onNavigateToRegister = {},
                        onClearFeedback = {},
                    )
                    2 -> ShopOwnerRegistrationScreen(
                        isBusy = false,
                        authError = null,
                        onBack = {},
                        onCreateAccount = { _, _, _, _, _, _, _ -> },
                        onNavigateToLogin = {},
                        onClearFeedback = {},
                    )
                    3 -> ShopOwnerLoginScreen(
                        isBusy = false,
                        authError = null,
                        authNotice = null,
                        onBack = {},
                        onLogin = { _, _ -> },
                        onForgotPassword = {},
                        onNavigateToRegister = {},
                        onClearFeedback = {},
                    )
                    4 -> DeliveryRegistrationScreen(
                        isBusy = false,
                        authError = null,
                        onBack = {},
                        onCreateAccount = { _, _, _, _, _, _, _, _ -> },
                        onNavigateToLogin = {},
                        onClearFeedback = {},
                    )
                    5 -> DeliveryLoginScreen(
                        isBusy = false,
                        authError = null,
                        authNotice = null,
                        onBack = {},
                        onLogin = { _, _ -> },
                        onForgotPassword = {},
                        onNavigateToRegister = {},
                        onClearFeedback = {},
                    )
                    6 -> AdminRegistrationScreen(
                        isBusy = false,
                        authError = null,
                        onBack = {},
                        onCreateAccount = { _, _, _, _, _, _ -> },
                        onNavigateToLogin = {},
                        onClearFeedback = {},
                    )
                    else -> AdminLoginScreen(
                        isBusy = false,
                        authError = null,
                        authNotice = null,
                        onBack = {},
                        onLogin = { _, _ -> },
                        onForgotPassword = {},
                        onNavigateToRegister = {},
                        onClearFeedback = {},
                    )
                }
            }
        }

        for (step in 0..7) {
            composeRule.runOnUiThread { screenStep = step }
            composeRule.waitForIdle()
            composeRule.onAllNodesWithText("Verify Your Email", substring = true, ignoreCase = true).assertCountEquals(0)
            composeRule.onAllNodesWithText("verification link", substring = true, ignoreCase = true).assertCountEquals(0)
            composeRule.onAllNodesWithText("Resend Email", substring = true, ignoreCase = true).assertCountEquals(0)
        }
    }

    @Test
    fun `auth repository and customer viewmodel expose no email verification methods while keeping photo upload for portals`() {
        val authRepoMethods = AuthRepository::class.java.declaredMethods.map { it.name }.toSet()
        fun hasMethod(name: String) = authRepoMethods.any { it == name || it.startsWith("$name-") }

        assertFalse("isPasswordUserEmailUnverified should be removed", hasMethod("isPasswordUserEmailUnverified"))
        assertFalse("resendEmailVerification should be removed", hasMethod("resendEmailVerification"))
        assertFalse("reloadEmailVerificationStatus should be removed", hasMethod("reloadEmailVerificationStatus"))

        assertTrue("registerCustomerWithEmail must stay present", hasMethod("registerCustomerWithEmail"))
        assertTrue("createEmailPasswordAccount must stay present", hasMethod("createEmailPasswordAccount"))
        assertTrue("signInCustomerWithEmail must stay present", hasMethod("signInCustomerWithEmail"))
        assertTrue("signInWithEmailForPortal must stay present", hasMethod("signInWithEmailForPortal"))
        assertTrue("uploadProfilePhoto must remain for Shop Owner", hasMethod("uploadProfilePhoto"))

        val customerVmMethods = CustomerViewModel::class.java.declaredMethods.map { it.name }.toSet()
        assertFalse("CustomerViewModel should not expose email verification state", customerVmMethods.any { it.startsWith("getIsEmailUnverified") })
        assertFalse("CustomerViewModel should not expose resendVerificationEmail", customerVmMethods.any { it.startsWith("resendVerificationEmail") })
        assertFalse("CustomerViewModel should not expose refreshEmailVerificationStatus", customerVmMethods.any { it.startsWith("refreshEmailVerificationStatus") })
        assertFalse("CustomerViewModel should not expose uploadProfilePhoto", customerVmMethods.any { it.startsWith("uploadProfilePhoto") })

        val deliveryVmMethods = DeliveryViewModel::class.java.declaredMethods.map { it.name }.toSet()
        assertFalse("DeliveryViewModel should not expose uploadProfilePhoto", deliveryVmMethods.any { it.startsWith("uploadProfilePhoto") })
        assertFalse("DeliveryViewModel should not expose retryProfilePhotoUpload", deliveryVmMethods.any { it.startsWith("retryProfilePhotoUpload") })
    }
}
