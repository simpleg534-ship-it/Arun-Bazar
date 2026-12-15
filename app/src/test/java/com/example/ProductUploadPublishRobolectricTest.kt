package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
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
import com.example.ui.customer.CustomerDashboardScreen
import com.example.ui.customer.CustomerViewModel
import com.example.ui.shop.ShopOwnerDashboardScreen
import com.example.ui.shop.ShopOwnerViewModel
import com.example.ui.shop.UploadItemStatus
import com.example.ui.theme.ArunBazaarTheme
import com.google.firebase.FirebaseApp
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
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
@Config(sdk = [36])
class ProductUploadPublishRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private val tempFiles = mutableListOf<File>()

    private val verifiedShop = Shop(
        shopId = "ABZ-SHOP-10001",
        ownerId = "owner_1",
        shopName = "Arun Heritage Mart",
        shopAddress = "12 Bazaar Road, Bengaluru",
        phone = "9876543211",
        category = "Fashion",
        verificationStatus = VerificationStatus.VERIFIED.name,
        shopStatus = "ACTIVE",
        manuallyClosed = false,
        openingTime = "09:00 AM",
        closingTime = "09:00 PM",
        workingDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat"),
    )

    private val ownerProfile = UserProfile(
        uid = "owner_1",
        fullName = "Arun Owner",
        email = "owner@arunbazaar.in",
        phone = "9876543211",
        role = UserRole.SHOP_OWNER.name,
    )

    private val customerProfile = UserProfile(
        uid = "customer_1",
        fullName = "Meera Shopper",
        email = "meera@arunbazaar.in",
        phone = "9876543210",
        role = UserRole.CUSTOMER.name,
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

    private fun createTempImageFile(
        name: String,
        width: Int = 640,
        height: Int = 480,
        format: Bitmap.CompressFormat = Bitmap.CompressFormat.JPEG,
        color: Int = Color.rgb(220, 110, 40),
    ): Uri {
        val file = File(context.cacheDir, name)
        tempFiles.add(file)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        FileOutputStream(file).use { out ->
            bmp.compress(format, 90, out)
        }
        bmp.recycle()
        return Uri.fromFile(file)
    }

    private fun createTempRawFile(name: String, bytes: ByteArray): Uri {
        val file = File(context.cacheDir, name)
        tempFiles.add(file)
        file.writeBytes(bytes)
        return Uri.fromFile(file)
    }

    private fun waitWithMainLooper(timeoutMillis: Long = 5000L, condition: () -> Boolean) {
        composeRule.waitUntil(timeoutMillis = timeoutMillis) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
    }

    @Test
    fun `AndroidImageUploadPreparer validates type size integrity and resizes large images`() {
        val preparer = AndroidImageUploadPreparer(context)

        // 1. Oversized valid image -> resized to max 1280px preserving aspect ratio
        val largeUri = createTempImageFile("large_banner.png", width = 2560, height = 1280, format = Bitmap.CompressFormat.PNG)
        val okRes = preparer.prepare(largeUri, CloudinaryService.PRODUCT_MAX_DIMENSION_PX)
        assertTrue("Expected valid image to succeed: ${okRes.exceptionOrNull()}", okRes.isSuccess)
        val payload = okRes.getOrThrow()
        assertEquals("image/jpeg", payload.mimeType)
        assertTrue(payload.bytes.isNotEmpty())
        assertTrue(payload.bytes.size <= CloudinaryService.MAX_UPLOAD_BYTES)
        val decoded = BitmapFactory.decodeByteArray(payload.bytes, 0, payload.bytes.size)
        assertEquals(1280, decoded.width)
        assertEquals(640, decoded.height)
        decoded.recycle()

        // 1b. Standard JPEG file also validates and compresses cleanly
        val jpgUri = createTempImageFile("sample_kurta.jpg", width = 640, height = 480, format = Bitmap.CompressFormat.JPEG)
        val jpgRes = preparer.prepare(jpgUri, CloudinaryService.PRODUCT_MAX_DIMENSION_PX)
        assertTrue("Expected valid JPEG to succeed: ${jpgRes.exceptionOrNull()}", jpgRes.isSuccess)

        // 2. Unsupported file extension
        val txtUri = createTempRawFile("notes.txt", "not an image".toByteArray())
        val txtRes = preparer.prepare(txtUri, CloudinaryService.PRODUCT_MAX_DIMENSION_PX)
        assertTrue(txtRes.isFailure)
        assertTrue(txtRes.exceptionOrNull()?.message.orEmpty().contains("Unsupported file", ignoreCase = true))

        // 3. Empty 0-byte file
        val emptyUri = createTempRawFile("empty.jpg", ByteArray(0))
        val emptyRes = preparer.prepare(emptyUri, CloudinaryService.PRODUCT_MAX_DIMENSION_PX)
        assertTrue(emptyRes.isFailure)
        assertTrue(emptyRes.exceptionOrNull()?.message.orEmpty().contains("empty", ignoreCase = true))

        // 4. Corrupted / disguised bytes with .jpg extension (old rawBytes fallback bug must NOT pass)
        val corruptUri = createTempRawFile("corrupt.jpg", "<html>not a real jpeg</html>".toByteArray())
        val corruptRes = preparer.prepare(corruptUri, CloudinaryService.PRODUCT_MAX_DIMENSION_PX)
        assertTrue(corruptRes.isFailure)
        assertTrue(corruptRes.exceptionOrNull()?.message.orEmpty().contains("corrupted", ignoreCase = true))

        // 5. File exceeding 20 MB limit (sparse file avoids actually writing 21 MB of zeros in RAM)
        val hugeFile = File(context.cacheDir, "huge_photo.jpg")
        tempFiles.add(hugeFile)
        RandomAccessFile(hugeFile, "rw").use { raf ->
            raf.setLength(CloudinaryService.MAX_SOURCE_BYTES.toLong() + 1024L)
        }
        val hugeRes = preparer.prepare(Uri.fromFile(hugeFile), CloudinaryService.PRODUCT_MAX_DIMENSION_PX)
        assertTrue(hugeRes.isFailure)
        assertTrue(hugeRes.exceptionOrNull()?.message.orEmpty().contains("too large", ignoreCase = true))
    }

    @Test
    fun `1-image upload and publish saves URL and displays product in Shop Owner Products and Customer Marketplace`() {
        val uploadCounter = AtomicInteger(0)
        val mockClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val count = uploadCounter.incrementAndGet()
                val req = chain.request()
                val json = """
                    {
                      "secure_url": "https://res.cloudinary.com/arun_bazaar/image/upload/v1700001/arun_bazaar/products/item_$count.jpg"
                    }
                """.trimIndent()
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(json.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val cloudinaryService = CloudinaryService(
            imagePreparer = AndroidImageUploadPreparer(context),
            client = mockClient,
        )
        val publishedProductsFlow = MutableStateFlow<List<Product>>(emptyList())

        val shopVm = ShopOwnerViewModel(
            shopOwnerRepository = ShopOwnerRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            cloudinaryService = cloudinaryService,
            ownerId = verifiedShop.ownerId,
            shopFlowProvider = { flowOf(verifiedShop) },
            productsFlowProvider = { publishedProductsFlow },
            ordersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
            categoriesFlowProvider = {
                flowOf(
                    listOf(
                        Category("cat_fashion", "Fashion", "ACTIVE"),
                        Category("cat_electronics", "Electronics", "ACTIVE"),
                    )
                )
            },
            publishProductWithCategoryHandler = { _, name, desc, catId, catName, price, disc, stock, urls ->
                val prod = Product(
                    productId = "prod_1_img",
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
                )
                publishedProductsFlow.value = listOf(prod)
                Result.success(prod.productId)
            },
        )

        val img1 = createTempImageFile("kurta_1.jpg")
        shopVm.addSelectedImages(listOf(img1))

        val customerVm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { publishedProductsFlow },
            verifiedShopsFlowProvider = { flowOf(listOf(verifiedShop)) },
            activeCategoriesFlowProvider = { flowOf(listOf(Category("cat_1", "Fashion", "ACTIVE"))) },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )
        val showCustomerMarketplace = MutableStateFlow(false)

        composeRule.setContent {
            val isCustomerView by showCustomerMarketplace.collectAsState()
            ArunBazaarTheme {
                if (!isCustomerView) {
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

        // Navigate to Upload tab, fill product fields, and publish
        composeRule.onNodeWithTag("nav_shop_upload").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Product Images (1/5)").assertExists()
        composeRule.onNodeWithTag("product_name_input").performScrollTo().performTextReplacement("Handloom Silk Kurta")
        composeRule.onNodeWithTag("product_desc_input").performScrollTo().performTextReplacement("Pure handloom festive silk kurta.")
        composeRule.onNodeWithTag("product_category_dropdown").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("product_category_option_cat_fashion").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("product_price_input").performScrollTo().performTextReplacement("1499")
        composeRule.onNodeWithTag("publish_product_button").performScrollTo().performClick()

        try {
            waitWithMainLooper(timeoutMillis = 5000) {
                publishedProductsFlow.value.isNotEmpty()
            }
        } catch (t: Throwable) {
            throw AssertionError(
                "Timed out waiting for publish. uploadCalls=${uploadCounter.get()}, isPublishing=${shopVm.isPublishing.value}, moderationError=${shopVm.moderationError.value}, images=${shopVm.selectedImages.value}",
                t
            )
        }

        // Uploaded once to Cloudinary, published with 1 URL & categoryId/categoryName, and auto-switched to Shop Owner Products tab
        assertEquals(1, uploadCounter.get())
        assertEquals(1, publishedProductsFlow.value.single().imageUrls.size)
        assertEquals("cat_fashion", publishedProductsFlow.value.single().categoryId)
        assertEquals("Fashion", publishedProductsFlow.value.single().categoryName)
        composeRule.onNodeWithText("Handloom Silk Kurta").assertExists()
        composeRule.onNodeWithText("₹1,499 • Stock: 10 • 1 photo(s)").assertExists()

        // Switch to Customer Marketplace and confirm the published product is visible
        showCustomerMarketplace.value = true
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Handloom Silk Kurta").assertExists()
        composeRule.onNodeWithText("Arun Heritage Mart").assertExists()
    }

    @Test
    fun `5-image upload caps at 5 retries only failed images and publishes to Shop Products and Customer Marketplace`() {
        val totalUploadCalls = AtomicInteger(0)
        val failingAttempts = mutableSetOf(2, 4) // fail images #2 and #4 on first pass

        val mockClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val callNum = totalUploadCalls.incrementAndGet()
                val req = chain.request()
                if (callNum in failingAttempts) {
                    val errJson = """{"error":{"message":"Temporary network glitch on upload #$callNum"}}"""
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(500)
                        .message("Internal Server Error")
                        .body(errJson.toResponseBody("application/json".toMediaType()))
                        .build()
                } else {
                    val okJson = """
                        {
                          "secure_url": "https://res.cloudinary.com/arun_bazaar/image/upload/v170000$callNum/arun_bazaar/products/photo_$callNum.jpg"
                        }
                    """.trimIndent()
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(okJson.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            })
            .build()

        val cloudinaryService = CloudinaryService(
            imagePreparer = AndroidImageUploadPreparer(context),
            client = mockClient,
        )
        val publishedProductsFlow = MutableStateFlow<List<Product>>(emptyList())
        val publishInvocations = AtomicInteger(0)

        val shopVm = ShopOwnerViewModel(
            shopOwnerRepository = ShopOwnerRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            cloudinaryService = cloudinaryService,
            ownerId = verifiedShop.ownerId,
            shopFlowProvider = { flowOf(verifiedShop) },
            productsFlowProvider = { publishedProductsFlow },
            ordersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
            categoriesFlowProvider = {
                flowOf(
                    listOf(
                        Category("cat_fashion", "Fashion", "ACTIVE"),
                        Category("cat_bridal", "Bridal Wear", "ACTIVE"),
                    )
                )
            },
            publishProductWithCategoryHandler = { _, name, desc, catId, catName, price, disc, stock, urls ->
                publishInvocations.incrementAndGet()
                val prod = Product(
                    productId = "prod_5_img",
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
                )
                publishedProductsFlow.value = listOf(prod)
                Result.success(prod.productId)
            },
        )

        // Attempt adding 6 images -> verify capped at 5 with clear error
        val uris = (1..6).map { idx ->
            createTempImageFile("multi_$idx.jpg", color = Color.rgb(30 * idx, 100, 180))
        }
        shopVm.addSelectedImages(uris)
        assertEquals(5, shopVm.selectedImages.value.size)
        assertEquals("Maximum 5 images allowed per product.", shopVm.moderationError.value)

        val customerVm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { publishedProductsFlow },
            verifiedShopsFlowProvider = { flowOf(listOf(verifiedShop)) },
            activeCategoriesFlowProvider = { flowOf(listOf(Category("cat_1", "Fashion", "ACTIVE"))) },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )
        val showCustomerMarketplace = MutableStateFlow(false)

        composeRule.setContent {
            val isCustomerView by showCustomerMarketplace.collectAsState()
            ArunBazaarTheme {
                if (!isCustomerView) {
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

        composeRule.onNodeWithTag("nav_shop_upload").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Product Images (5/5)").assertExists()
        composeRule.onNodeWithTag("product_name_input").performScrollTo().performTextReplacement("Festive Lehenga Set")
        composeRule.onNodeWithTag("product_desc_input").performScrollTo().performTextReplacement("Embroidered bridal lehenga with 5 gallery angles.")
        composeRule.onNodeWithTag("product_category_dropdown").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("product_category_option_cat_bridal").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("product_price_input").performScrollTo().performTextReplacement("4999")
        composeRule.onNodeWithTag("publish_product_button").performScrollTo().performClick()

        // Wait until initial 5-image pass completes with 2 failures and stops publishing
        try {
            waitWithMainLooper(timeoutMillis = 5000) {
                !shopVm.isPublishing.value && totalUploadCalls.get() == 5
            }
        } catch (t: Throwable) {
            throw AssertionError(
                "Timed out waiting for 5-image initial pass. totalUploadCalls=${totalUploadCalls.get()}, isPublishing=${shopVm.isPublishing.value}, moderationError=${shopVm.moderationError.value}, images=${shopVm.selectedImages.value}",
                t
            )
        }

        assertEquals(0, publishInvocations.get())
        assertEquals(3, shopVm.selectedImages.value.count { it.status == UploadItemStatus.UPLOADED })
        assertEquals(2, shopVm.selectedImages.value.count { it.status == UploadItemStatus.FAILED })
        composeRule.onNodeWithText("RETRY FAILED UPLOADS & PUBLISH").assertExists()

        // Tap RETRY FAILED UPLOADS & PUBLISH -> must re-upload ONLY the 2 failed images (calls 6 and 7), NOT all 5!
        composeRule.onNodeWithTag("publish_product_button").performScrollTo().performClick()

        waitWithMainLooper(timeoutMillis = 5000) {
            publishedProductsFlow.value.isNotEmpty()
        }

        assertEquals(7, totalUploadCalls.get())
        assertEquals(1, publishInvocations.get())
        val savedProduct = publishedProductsFlow.value.single()
        assertEquals(5, savedProduct.imageUrls.size)
        assertTrue(savedProduct.imageUrls.all { it.startsWith("https://res.cloudinary.com/arun_bazaar/image/upload/") })

        // Verify visible in Shop Owner Products tab with 5 photos
        composeRule.onNodeWithText("Festive Lehenga Set").assertExists()
        composeRule.onNodeWithText("₹4,999 • Stock: 10 • 5 photo(s)").assertExists()

        // Verify CustomerDashboardScreen displays the published 5-image product
        showCustomerMarketplace.value = true
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Festive Lehenga Set").assertExists()
        composeRule.onNodeWithText("Arun Heritage Mart").assertExists()
    }
}
