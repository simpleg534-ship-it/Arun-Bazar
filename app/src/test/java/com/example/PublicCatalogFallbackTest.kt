package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.MarketplaceRepository
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PublicCatalogFallbackTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
    }

    @Test
    fun `fetchPublicCatalogViaFunction parses verified shops active categories and approved products with Cloudinary URLs`() = runTest {
        val payload = """
            {
              "ok": true,
              "shops": [
                {
                  "shopDocId": "dk_owner",
                  "shopId": "ABZ-SHOP-10001",
                  "ownerId": "dk_owner",
                  "shopName": "Dk Shop",
                  "shopAddress": "Main Market",
                  "pinCode": "791111",
                  "category": "Grocery",
                  "logoUrl": "http://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/profiles/dk.jpg",
                  "verificationStatus": "VERIFIED",
                  "shopStatus": "ACTIVE",
                  "createdAtSeconds": 1700000000
                },
                {
                  "shopDocId": "pending_owner",
                  "shopName": "Hidden Pending Shop",
                  "verificationStatus": "PENDING_APPROVAL",
                  "shopStatus": "ACTIVE"
                }
              ],
              "categories": [
                { "categoryId": "cat_1", "categoryName": "Grocery", "categoryStatus": "ACTIVE" },
                { "categoryId": "cat_2", "categoryName": "Disabled", "categoryStatus": "DISABLED" }
              ],
              "products": [
                {
                  "productId": "prod_1",
                  "shopDocId": "dk_owner",
                  "shopId": "ABZ-SHOP-10001",
                  "shopName": "Dk Shop",
                  "shopVerified": true,
                  "shopActive": true,
                  "ownerId": "dk_owner",
                  "productName": "Red Rice",
                  "description": "Fresh mountain red rice",
                  "category": "Grocery",
                  "categoryId": "cat_1",
                  "categoryName": "Grocery",
                  "price": 320.0,
                  "discount": 10.0,
                  "stock": 20,
                  "imageUrls": [
                    "http://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/products/rice1.jpg",
                    "https://res.cloudinary.com/nm8b52yz/image/upload/v2/arun_bazaar/products/rice2.webp",
                    "https://untrusted.example.com/bad.jpg"
                  ],
                  "imagePublicIds": [
                    "arun_bazaar/products/rice1",
                    "arun_bazaar/products/rice2"
                  ],
                  "moderationStatus": "APPROVED",
                  "productStatus": "ACTIVE",
                  "createdAtSeconds": 1700000500,
                  "createdAtNanoseconds": 123
                },
                {
                  "productId": "prod_pending",
                  "shopDocId": "dk_owner",
                  "shopVerified": true,
                  "shopActive": true,
                  "productName": "Pending Item",
                  "moderationStatus": "PENDING",
                  "productStatus": "ACTIVE"
                }
              ]
            }
        """.trimIndent()

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(payload.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val repo = MarketplaceRepository(context)
        val result = repo.fetchPublicCatalogViaFunction(
            endpointUrl = MarketplaceRepository.DEFAULT_PUBLIC_CATALOG_URL,
            httpClient = client,
        )

        assertTrue(result.isSuccess)
        val snap = result.getOrThrow()
        assertEquals(1, snap.shops.size)
        assertEquals("ABZ-SHOP-10001", snap.shops[0].shopId)
        assertEquals(
            "https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/profiles/dk.jpg",
            snap.shops[0].logoUrl,
        )
        assertEquals(1, snap.categories.size)
        assertEquals("Grocery", snap.categories[0].categoryName)
        assertEquals(1, snap.products.size)
        val product = snap.products[0]
        assertEquals("prod_1", product.productId)
        assertEquals(2, product.imageUrls.size)
        assertEquals(
            "https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/products/rice1.jpg",
            product.imageUrls[0],
        )
        assertEquals(listOf("arun_bazaar/products/rice1", "arun_bazaar/products/rice2"), product.imagePublicIds)
        assertEquals(1700000500L, product.createdAt?.seconds)
    }

    @Test
    fun `fetchPublicCatalogViaFunction returns failure when endpoint returns HTTP 404`() = runTest {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(404)
                    .message("Not Found")
                    .body("Page not found".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        val repo = MarketplaceRepository(context)
        val result = repo.fetchPublicCatalogViaFunction(
            endpointUrl = MarketplaceRepository.DEFAULT_PUBLIC_CATALOG_URL,
            httpClient = client,
        )

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("404") == true)
    }
}
