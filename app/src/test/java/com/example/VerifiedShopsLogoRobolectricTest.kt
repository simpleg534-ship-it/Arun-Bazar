package com.example

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuthRepository
import com.example.data.CloudinaryService
import com.example.data.MarketplaceRepository
import com.example.data.ShopOwnerRepository
import com.example.model.Product
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.model.VerificationStatus
import com.example.ui.customer.CustomerDashboardScreen
import com.example.ui.customer.CustomerHomeProductSelector
import com.example.ui.customer.CustomerViewModel
import com.example.ui.shop.ShopOwnerDashboardScreen
import com.example.ui.shop.ShopOwnerViewModel
import com.example.ui.theme.ArunBazaarTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class VerifiedShopsLogoRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context

    private val customerProfile = UserProfile(
        uid = "cust_logo_test",
        fullName = "Priya Customer",
        email = "priya@arunbazaar.in",
        phone = "9876543210",
        role = UserRole.CUSTOMER.name,
    )

    private val shopAlphaLogo1 = "https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/profiles/alpha_1.jpg"
    private val shopAlphaLogo2 = "https://res.cloudinary.com/arun_bazaar/image/upload/v2/arun_bazaar/profiles/alpha_2.jpg"
    private val shopBetaLogo = "https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/profiles/beta.jpg"
    private val shopGammaCustomDocLogo = "https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/profiles/gamma.jpg"

    private val shopAlpha = Shop(
        shopDocId = "owner_alpha",
        shopId = "ABZ-SHOP-10001",
        ownerId = "owner_alpha",
        shopName = "Alpha Bamboo Crafts",
        shopAddress = "11 Market Road",
        phone = "9811100001",
        category = "Handicrafts",
        openingTime = "00:00",
        closingTime = "23:59",
        workingDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
        verificationStatus = VerificationStatus.VERIFIED.name,
        shopStatus = "ACTIVE",
        logoUrl = shopAlphaLogo1,
    )

    private val shopBeta = Shop(
        shopDocId = "owner_beta",
        shopId = "ABZ-SHOP-10002",
        ownerId = "owner_beta",
        shopName = "Beta Mountain Spices",
        shopAddress = "22 Hill View",
        phone = "9811100002",
        category = "Groceries",
        openingTime = "00:00",
        closingTime = "23:59",
        workingDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
        verificationStatus = VerificationStatus.VERIFIED.name,
        shopStatus = "ACTIVE",
        logoUrl = shopBetaLogo,
    )

    // Shop whose Firestore doc ID differs from ownerId
    private val shopGammaCustomDoc = Shop(
        shopDocId = "custom_shop_doc_gamma",
        shopId = "ABZ-SHOP-10003",
        ownerId = "owner_gamma",
        shopName = "Gamma Silk Weavers",
        shopAddress = "33 River Bank",
        phone = "9811100003",
        category = "Fashion",
        openingTime = "00:00",
        closingTime = "23:59",
        workingDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
        verificationStatus = VerificationStatus.VERIFIED.name,
        shopStatus = "ACTIVE",
        logoUrl = shopGammaCustomDocLogo,
    )

    // Shop with no logo uploaded
    private val shopDeltaNoLogo = Shop(
        shopDocId = "owner_delta",
        shopId = "ABZ-SHOP-10004",
        ownerId = "owner_delta",
        shopName = "Delta Fresh Mart",
        shopAddress = "44 Station Lane",
        phone = "9811100004",
        category = "Groceries",
        openingTime = "09:00",
        closingTime = "21:00",
        workingDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat"),
        verificationStatus = VerificationStatus.VERIFIED.name,
        shopStatus = "ACTIVE",
        logoUrl = "",
        photoUrl = "",
    )

    // Shop with broken/corrupted URL
    private val shopEpsilonBrokenLogo = Shop(
        shopDocId = "owner_epsilon",
        shopId = "ABZ-SHOP-10005",
        ownerId = "owner_epsilon",
        shopName = "Epsilon Heritage Studio",
        shopAddress = "55 Palace Road",
        phone = "9811100005",
        category = "Art",
        openingTime = "10:00",
        closingTime = "20:00",
        workingDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat"),
        verificationStatus = VerificationStatus.VERIFIED.name,
        shopStatus = "ACTIVE",
        logoUrl = "https://invalid.example.invalid/nonexistent_logo.png",
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
    }

    @Test
    fun `verified shops displays distinct logos for multiple shops, handles broken or missing logos, and refreshes in real time`() {
        val shopsFlow = MutableStateFlow(
            listOf(shopAlpha, shopBeta, shopGammaCustomDoc, shopDeltaNoLogo, shopEpsilonBrokenLogo)
        )
        val gammaProduct = Product(
            productId = "prod_gamma_1",
            shopDocId = shopGammaCustomDoc.shopDocId,
            shopId = shopGammaCustomDoc.shopId,
            shopName = shopGammaCustomDoc.shopName,
            shopVerified = true,
            shopActive = true,
            ownerId = shopGammaCustomDoc.ownerId,
            productName = "Handwoven Eri Scarf",
            description = "Pure Assam-Arunachal Eri silk scarf.",
            category = "Fashion",
            price = 1499.0,
            discount = 10.0,
            stock = 6L,
            imageUrls = listOf("https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/products/scarf.jpg"),
            productStatus = "ACTIVE",
            moderationStatus = "APPROVED",
            createdAt = Timestamp(1_730_000_500L, 0),
        )

        val vm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { flowOf(listOf(gammaProduct)) },
            verifiedShopsFlowProvider = { shopsFlow },
            activeCategoriesFlowProvider = { flowOf(emptyList()) },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
            wishlistFlowProvider = { flowOf(emptyList()) },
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

        // Switch to Verified Shops
        composeRule.onNodeWithTag("chip_verified_shops").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("verified_shops_list").assertIsDisplayed()

        // Verify distinct shop cards & left-side logos for all shops (scrolling LazyColumn as needed)
        val allShops = listOf(shopAlpha, shopBeta, shopGammaCustomDoc, shopDeltaNoLogo, shopEpsilonBrokenLogo)
        allShops.forEach { shop ->
            composeRule.onNodeWithTag("verified_shops_list")
                .performScrollToNode(hasTestTag("verified_shop_card_${shop.ownerId}"))
            composeRule.onNodeWithTag("verified_shop_card_${shop.ownerId}").assertIsDisplayed()
            composeRule.onNodeWithTag("verified_shop_logo_${shop.ownerId}").assertIsDisplayed()
            composeRule.onAllNodesWithContentDescription("${shop.shopName} logo").assertCountEquals(1)
        }

        // Verify ViewModel shopsMap keeps every shop's own distinct logo URL (including custom shopDocId)
        val mapped = vm.shopsMap.value
        assertEquals(5, mapped.size)
        assertEquals(shopAlphaLogo1, mapped[shopAlpha.shopDocId]?.resolvedLogoUrl)
        assertEquals(shopBetaLogo, mapped[shopBeta.shopDocId]?.resolvedLogoUrl)
        assertEquals(shopGammaCustomDocLogo, mapped[shopGammaCustomDoc.shopDocId]?.resolvedLogoUrl)
        assertEquals("", mapped[shopDeltaNoLogo.shopDocId]?.resolvedLogoUrl)

        // Real-time update: Shop Owner of Alpha changes logo -> Customer Verified Shops updates automatically
        composeRule.runOnUiThread {
            shopsFlow.value = listOf(
                shopAlpha.copy(logoUrl = shopAlphaLogo2),
                shopBeta,
                shopGammaCustomDoc,
                shopDeltaNoLogo,
                shopEpsilonBrokenLogo,
            )
        }
        composeRule.waitForIdle()

        assertEquals(shopAlphaLogo2, vm.shopsMap.value[shopAlpha.shopDocId]?.resolvedLogoUrl)
        assertEquals(shopBetaLogo, vm.shopsMap.value[shopBeta.shopDocId]?.resolvedLogoUrl)
        composeRule.onNodeWithTag("verified_shops_list")
            .performScrollToNode(hasTestTag("verified_shop_card_${shopAlpha.ownerId}"))
        composeRule.onNodeWithTag("verified_shop_card_${shopAlpha.ownerId}").assertIsDisplayed()
        composeRule.onNodeWithTag("verified_shop_logo_${shopAlpha.ownerId}").assertIsDisplayed()

        // Tap shop with custom shopDocId != ownerId -> opens Shop Detail with correct logo & its products
        composeRule.onNodeWithTag("verified_shops_list")
            .performScrollToNode(hasTestTag("verified_shop_card_${shopGammaCustomDoc.ownerId}"))
        composeRule.onNodeWithTag("verified_shop_card_${shopGammaCustomDoc.ownerId}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shop_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("shop_detail_logo").assertIsDisplayed()
        composeRule.onNodeWithText(gammaProduct.productName).assertIsDisplayed()
    }

    @Test
    fun `persisted shop logos remain visible across fresh ViewModel instance simulating app restart`() {
        val persistedShops = listOf(
            shopAlpha.copy(logoUrl = shopAlphaLogo2),
            shopBeta,
        )
        val restartedVm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { flowOf(emptyList()) },
            verifiedShopsFlowProvider = { flowOf(persistedShops) },
            activeCategoriesFlowProvider = { flowOf(emptyList()) },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
            wishlistFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(
                    profile = customerProfile,
                    viewModel = restartedVm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("chip_verified_shops").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("verified_shops_list")
            .performScrollToNode(hasTestTag("verified_shop_card_${shopAlpha.ownerId}"))
        composeRule.onNodeWithTag("verified_shop_logo_${shopAlpha.ownerId}").assertIsDisplayed()
        composeRule.onNodeWithTag("verified_shops_list")
            .performScrollToNode(hasTestTag("verified_shop_card_${shopBeta.ownerId}"))
        composeRule.onNodeWithTag("verified_shop_logo_${shopBeta.ownerId}").assertIsDisplayed()
        assertEquals(shopAlphaLogo2, restartedVm.shopsMap.value[shopAlpha.shopDocId]?.resolvedLogoUrl)
        assertEquals(shopBetaLogo, restartedVm.shopsMap.value[shopBeta.shopDocId]?.resolvedLogoUrl)
    }

    @Test
    fun `shop owner logo upload handles failure with retry and updates shop logo cleanly`() {
        val ownerProfile = UserProfile(
            uid = shopAlpha.ownerId,
            fullName = "Alpha Owner",
            email = "alpha@arunbazaar.in",
            phone = "9811100001",
            role = UserRole.SHOP_OWNER.name,
        )
        val shopFlow = MutableStateFlow<Shop?>(shopAlpha.copy(logoUrl = ""))
        var shouldFailUpload = true
        var uploadAttempts = 0

        val vm = ShopOwnerViewModel(
            shopOwnerRepository = ShopOwnerRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            cloudinaryService = CloudinaryService(context),
            ownerId = ownerProfile.uid,
            shopFlowProvider = { shopFlow },
            productsFlowProvider = { flowOf(emptyList()) },
            ordersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
            profilePhotoUploader = { _, onProgress ->
                uploadAttempts++
                onProgress(0.5f)
                if (shouldFailUpload) {
                    Result.failure(IllegalStateException("Network error saving shop logo"))
                } else {
                    onProgress(1f)
                    shopFlow.value = shopFlow.value?.copy(logoUrl = shopAlphaLogo1)
                    Result.success(shopAlphaLogo1)
                }
            },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                ShopOwnerDashboardScreen(
                    profile = ownerProfile,
                    viewModel = vm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Trigger initial failing upload
        vm.uploadProfilePhoto(Uri.parse("content://media/external/images/media/101"))
        composeRule.waitUntil(timeoutMillis = 3_000) {
            vm.profileUploadError.value != null
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Network error saving shop logo").assertIsDisplayed()
        composeRule.onNodeWithTag("retry_profile_upload_button").assertIsDisplayed()
        assertEquals(1, uploadAttempts)
        assertEquals("", shopFlow.value?.resolvedLogoUrl)

        // Retry after fixing transient failure
        shouldFailUpload = false
        composeRule.onNodeWithTag("retry_profile_upload_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) {
            vm.profileUploadError.value == null && shopFlow.value?.resolvedLogoUrl == shopAlphaLogo1
        }
        composeRule.waitForIdle()

        assertTrue(uploadAttempts >= 2)
        assertEquals(shopAlphaLogo1, shopFlow.value?.resolvedLogoUrl)
        composeRule.onAllNodesWithTag("retry_profile_upload_button").assertCountEquals(0)
        composeRule.onNodeWithText("Change Photo").assertIsDisplayed()
    }

    @Test
    fun `resolveShop resolves distinct shops accurately by shopDocId, ownerId, and shopId`() {
        val shopsMap = listOf(shopAlpha, shopBeta, shopGammaCustomDoc, shopDeltaNoLogo)
            .associateBy { it.shopDocId.ifBlank { it.ownerId }.ifBlank { it.shopId } }

        assertEquals(
            shopGammaCustomDocLogo,
            CustomerHomeProductSelector.resolveShop(shopsMap, shopGammaCustomDoc.shopDocId)?.resolvedLogoUrl,
        )
        assertEquals(
            shopGammaCustomDocLogo,
            CustomerHomeProductSelector.resolveShop(shopsMap, shopGammaCustomDoc.ownerId)?.resolvedLogoUrl,
        )
        assertEquals(
            shopGammaCustomDocLogo,
            CustomerHomeProductSelector.resolveShop(shopsMap, shopGammaCustomDoc.shopId)?.resolvedLogoUrl,
        )
        assertEquals(
            shopBetaLogo,
            CustomerHomeProductSelector.resolveShop(shopsMap, "", shopBeta.shopId)?.resolvedLogoUrl,
        )
        assertEquals(
            "",
            CustomerHomeProductSelector.resolveShop(shopsMap, shopDeltaNoLogo.ownerId)?.resolvedLogoUrl,
        )
    }
}
