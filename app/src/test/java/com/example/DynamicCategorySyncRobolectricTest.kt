package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.data.AdminRepository
import com.example.data.AndroidImageUploadPreparer
import com.example.data.AuthRepository
import com.example.data.CloudinaryService
import com.example.data.MarketplaceRepository
import com.example.data.ShopOwnerRepository
import com.example.model.Category
import com.example.model.Product
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.model.VerificationStatus
import com.example.ui.admin.AdminDashboardScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.customer.CustomerDashboardScreen
import com.example.ui.customer.CustomerViewModel
import com.example.ui.shop.ShopOwnerDashboardScreen
import com.example.ui.shop.ShopOwnerViewModel
import com.example.ui.theme.ArunBazaarTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class DynamicCategorySyncRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private val tempFiles = mutableListOf<File>()

    private val verifiedShop = Shop(
        shopId = "ABZ-SHOP-10001",
        ownerId = "owner_cat_1",
        shopName = "Arun Craft Bazaar",
        shopAddress = "14 MG Road, Itanagar",
        phone = "9876543211",
        category = "",
        verificationStatus = VerificationStatus.VERIFIED.name,
        shopStatus = "ACTIVE",
    )

    private val ownerProfile = UserProfile(
        uid = "owner_cat_1",
        fullName = "Arun Owner",
        email = "owner@arunbazaar.in",
        role = UserRole.SHOP_OWNER.name,
    )

    private val customerProfile = UserProfile(
        uid = "cust_cat_1",
        fullName = "Meera Shopper",
        email = "meera@arunbazaar.in",
        role = UserRole.CUSTOMER.name,
    )

    private val adminProfile = UserProfile(
        uid = "admin_cat_1",
        fullName = "Portal Admin",
        email = "admin@arunbazaar.in",
        role = UserRole.ADMIN.name,
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
    }

    @After
    fun tearDown() {
        tempFiles.forEach { runCatching { it.delete() } }
        tempFiles.clear()
    }

    private fun createTempProductImage(): Uri {
        val file = File(context.cacheDir, "cat_test_${System.nanoTime()}.jpg")
        tempFiles.add(file)
        val bmp = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(255, 104, 26))
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bmp.recycle()
        return Uri.fromFile(file)
    }

    private fun createMockCloudinaryService(): CloudinaryService {
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val json = """{"secure_url":"https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/products/cat_item.jpg"}"""
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(json.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        return CloudinaryService(
            imagePreparer = AndroidImageUploadPreparer(context),
            client = client,
        )
    }

    @Test
    fun `upload screen shows loading indicator, error retry, empty category message, and blocks publish without category`() {
        val shouldFailOnce = AtomicBoolean(true)
        val dynamicStream = MutableSharedFlow<List<Category>>(replay = 1)

        val shopVm = ShopOwnerViewModel(
            shopOwnerRepository = ShopOwnerRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            cloudinaryService = createMockCloudinaryService(),
            ownerId = verifiedShop.ownerId,
            shopFlowProvider = { flowOf(verifiedShop) },
            productsFlowProvider = { flowOf(emptyList()) },
            ordersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
            categoriesFlowProvider = {
                flow {
                    if (shouldFailOnce.compareAndSet(true, false)) {
                        throw IllegalStateException("Temporary Firestore categories outage")
                    }
                    dynamicStream.collect { emit(it) }
                }
            },
        )

        shopVm.addSelectedImages(listOf(createTempProductImage()))

        composeRule.setContent {
            ArunBazaarTheme {
                ShopOwnerDashboardScreen(
                    profile = ownerProfile,
                    viewModel = shopVm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Navigate to Upload tab -> initial error recovers on Retry, then shows Loading before first emission
        composeRule.onNodeWithTag("nav_shop_upload").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("product_category_retry_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("product_category_loading").assertIsDisplayed()
        composeRule.onNodeWithText("Loading categories...").assertIsDisplayed()

        // Emit empty categories -> clear empty state message shown, no hardcoded categories exist
        dynamicStream.tryEmit(emptyList())
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("product_category_empty_message").assertIsDisplayed()
        composeRule.onNodeWithText("No categories available").assertIsDisplayed()
        composeRule.onAllNodesWithTag("product_category_dropdown").assertCountEquals(0)

        // Attempting to publish without selecting a category is blocked with mandatory validation message
        composeRule.onNodeWithTag("product_name_input").performScrollTo().performTextReplacement("Bamboo Tray")
        composeRule.onNodeWithTag("product_desc_input").performScrollTo().performTextReplacement("Eco bamboo serving tray.")
        composeRule.onNodeWithTag("product_price_input").performScrollTo().performTextReplacement("599")
        composeRule.onNodeWithTag("publish_product_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Please select a product category before publishing.").assertIsDisplayed()
    }

    @Test
    fun `real-time Admin category add edit delete syncs to Shop Owner dropdown and Customer UI without breaking existing products`() {
        val categoriesFlow = MutableStateFlow(
            listOf(
                Category("cat_handicrafts", "Handicrafts", "ACTIVE"),
                Category("cat_disabled", "Hidden Legacy", "DISABLED"),
            )
        )
        val productsFlow = MutableStateFlow<List<Product>>(emptyList())

        val shopVm = ShopOwnerViewModel(
            shopOwnerRepository = ShopOwnerRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            cloudinaryService = createMockCloudinaryService(),
            ownerId = verifiedShop.ownerId,
            shopFlowProvider = { flowOf(verifiedShop) },
            productsFlowProvider = { productsFlow },
            ordersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
            categoriesFlowProvider = { categoriesFlow },
            publishProductWithCategoryHandler = { _, name, desc, catId, catName, price, disc, stock, urls ->
                val saved = Product(
                    productId = "prod_cat_sync_1",
                    shopDocId = verifiedShop.ownerId,
                    shopId = verifiedShop.shopId,
                    shopName = verifiedShop.shopName,
                    shopVerified = true,
                    shopActive = true,
                    ownerId = verifiedShop.ownerId,
                    productName = name.trim(),
                    description = desc.trim(),
                    category = catName.trim(),
                    categoryId = catId.trim(),
                    categoryName = catName.trim(),
                    price = price,
                    discount = disc,
                    stock = stock.toLong(),
                    imageUrls = urls,
                    moderationStatus = "APPROVED",
                    productStatus = "ACTIVE",
                    createdAt = Timestamp(1700000000L, 0),
                )
                productsFlow.value = listOf(saved)
                Result.success(saved.productId)
            },
        )
        shopVm.addSelectedImages(listOf(createTempProductImage()))

        val customerVm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { productsFlow },
            verifiedShopsFlowProvider = { flowOf(listOf(verifiedShop)) },
            activeCategoriesFlowProvider = { categoriesFlow },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        val screenMode = MutableStateFlow(0) // 0 = Shop Owner, 1 = Customer

        composeRule.setContent {
            val mode by screenMode.collectAsState()
            ArunBazaarTheme {
                if (mode == 0) {
                    ShopOwnerDashboardScreen(
                        profile = ownerProfile,
                        viewModel = shopVm,
                        onSignOut = {},
                    )
                } else {
                    CustomerDashboardScreen(
                        profile = customerProfile,
                        viewModel = customerVm,
                        onSignOut = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Navigate to Upload tab and inspect dropdown -> initially shows Handicrafts (excludes DISABLED)
        composeRule.onNodeWithTag("nav_shop_upload").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("product_category_dropdown").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("product_category_option_cat_handicrafts").assertIsDisplayed()
        composeRule.onAllNodesWithTag("product_category_option_cat_disabled").assertCountEquals(0)

        // Real-time update 1: Admin adds "Organic Spices" -> immediately appears in open/reopened dropdown
        categoriesFlow.value = listOf(
            Category("cat_handicrafts", "Handicrafts", "ACTIVE"),
            Category("cat_spices", "Organic Spices", "ACTIVE"),
            Category("cat_disabled", "Hidden Legacy", "DISABLED"),
        )
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("product_category_option_cat_spices").assertIsDisplayed()
        composeRule.onNodeWithTag("product_category_option_cat_spices").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("product_category_dropdown").assertTextContains("Organic Spices")

        // Real-time update 2: Admin edits/renames "Organic Spices" -> "Hill Spices & Tea"
        categoriesFlow.value = listOf(
            Category("cat_handicrafts", "Handicrafts", "ACTIVE"),
            Category("cat_spices", "Hill Spices & Tea", "ACTIVE"),
        )
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        // Selected category name syncs automatically in Shop Owner dropdown
        composeRule.onNodeWithTag("product_category_dropdown").assertTextContains("Hill Spices & Tea")

        // Real-time update 3: Admin deletes "Hill Spices & Tea" before publish -> selection clears safely
        categoriesFlow.value = listOf(
            Category("cat_handicrafts", "Handicrafts", "ACTIVE"),
            Category("cat_textiles", "Tribal Textiles", "ACTIVE"),
        )
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("product_category_dropdown").assertTextContains("Select category")

        // Shop Owner selects "Tribal Textiles" and publishes product
        composeRule.onNodeWithTag("product_category_dropdown").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("product_category_option_cat_textiles").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("product_name_input").performScrollTo().performTextReplacement("Adi Woven Jacket")
        composeRule.onNodeWithTag("product_desc_input").performScrollTo().performTextReplacement("Traditional handwoven Adi textile jacket.")
        composeRule.onNodeWithTag("product_price_input").performScrollTo().performTextReplacement("2199")
        composeRule.onNodeWithTag("publish_product_button").performScrollTo().performClick()

        composeRule.waitUntil(5000L) {
            shadowOf(Looper.getMainLooper()).idle()
            productsFlow.value.isNotEmpty()
        }
        composeRule.waitForIdle()

        val savedProduct = productsFlow.value.single()
        assertEquals("cat_textiles", savedProduct.categoryId)
        assertEquals("Tribal Textiles", savedProduct.categoryName)
        assertEquals("Tribal Textiles", savedProduct.category)

        // Switch to Customer Marketplace -> dynamic chip, product card, search filter & detail show "Tribal Textiles"
        screenMode.value = 1
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        // Confirm NO hardcoded defaults ("Electronics" / "Groceries") are leaked into filter chips
        composeRule.onAllNodesWithText("Electronics").assertCountEquals(0)
        composeRule.onAllNodesWithText("Groceries").assertCountEquals(0)
        composeRule.onNodeWithText("Tribal Textiles").assertExists()

        // Filter by dynamic category chip
        composeRule.onNodeWithText("Tribal Textiles").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_filtered_grid").assertIsDisplayed()
        composeRule.onNodeWithText("Adi Woven Jacket").assertIsDisplayed()

        // Search by category name
        composeRule.onNodeWithText("All").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_search_input").performTextInput("Tribal Textiles")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Adi Woven Jacket").assertIsDisplayed()

        // Open Product Details -> verify category displays and stays safe after Admin deletes "cat_textiles"
        composeRule.onNodeWithTag("product_card_prod_cat_sync_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("product_detail_category").assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_category").assertTextContains("Tribal Textiles")

        // Admin deletes "Tribal Textiles" while existing product uses it -> no crash, stored category fallback preserved
        categoriesFlow.value = listOf(
            Category("cat_handicrafts", "Handicrafts", "ACTIVE"),
        )
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("product_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_category").assertTextContains("Tribal Textiles")
        composeRule.onNodeWithTag("detail_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_search_input").performTextReplacement("")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Adi Woven Jacket").assertIsDisplayed()
        assertFalse(productsFlow.value.isEmpty())
    }

    @Test
    fun `Admin Category Management renders edit and delete dialogs cleanly`() {
        val categoriesFlow = MutableStateFlow(
            listOf(
                Category("cat_1", "Bamboo Crafts", "ACTIVE"),
                Category("cat_2", "Spices", "ACTIVE"),
            )
        )
        val adminVm = AdminViewModel(
            adminRepository = AdminRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            adminUid = adminProfile.uid,
            categoriesFlowProvider = { categoriesFlow },
            ordersFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                AdminDashboardScreen(
                    profile = adminProfile,
                    viewModel = adminVm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_admin_more").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("admin_more_list").performScrollToNode(hasTestTag("admin_edit_category_cat_1"))
        composeRule.onNodeWithTag("admin_edit_category_cat_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("admin_edit_category_input").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("admin_delete_category_cat_2").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Delete Category").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_confirm_delete_category_button").assertIsDisplayed()
    }
}
