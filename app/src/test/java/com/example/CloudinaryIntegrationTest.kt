package com.example

import com.example.data.AndroidImageUploadPreparer
import com.example.data.CloudinaryService
import com.example.data.ImageUploadPreparer
import com.example.data.PreparedImagePayload
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudinaryIntegrationTest {

    @Test
    fun `optimizedImageUrl injects responsive Cloudinary transformations without duplicating`() {
        val raw = "https://res.cloudinary.com/arun_bazaar/image/upload/v1700000000/arun_bazaar/products/kurta.jpg"
        val optimized = CloudinaryService.optimizedImageUrl(raw, maxWidth = 600)
        assertEquals(
            "https://res.cloudinary.com/arun_bazaar/image/upload/f_auto,q_auto,w_600,c_limit/v1700000000/arun_bazaar/products/kurta.jpg",
            optimized
        )

        // Calling again must not duplicate transformations
        assertEquals(optimized, CloudinaryService.optimizedImageUrl(optimized, maxWidth = 600))

        // Upgrades http://res.cloudinary.com to https://
        val httpUrl = "http://res.cloudinary.com/arun_bazaar/image/upload/v1/avatar.jpg"
        assertEquals(
            "https://res.cloudinary.com/arun_bazaar/image/upload/f_auto,q_auto,w_300,c_limit/v1/avatar.jpg",
            CloudinaryService.optimizedImageUrl(httpUrl, maxWidth = 300)
        )

        // Leaves non-Cloudinary URLs unchanged
        val external = "https://example.com/photo.jpg"
        assertEquals(external, CloudinaryService.optimizedImageUrl(external, maxWidth = 300))

        // Optimizes canonical nm8b52yz delivery URLs returned by Cloudinary
        val nm8Url = "https://res.cloudinary.com/nm8b52yz/image/upload/v1795449743/arun_bazaar/products/sample.png"
        assertEquals(
            "https://res.cloudinary.com/nm8b52yz/image/upload/f_auto,q_auto,w_600,c_limit/v1795449743/arun_bazaar/products/sample.png",
            CloudinaryService.optimizedImageUrl(nm8Url, maxWidth = 600)
        )
    }

    @Test
    fun `scaling and sampleSize helpers resize oversized images while preserving aspect ratio`() {
        val (w, h) = AndroidImageUploadPreparer.computeScaledDimensions(
            width = 2560,
            height = 1280,
            maxDimensionPx = CloudinaryService.PRODUCT_MAX_DIMENSION_PX,
        )
        assertEquals(1280, w)
        assertEquals(640, h)

        val (pw, ph) = AndroidImageUploadPreparer.computeScaledDimensions(
            width = 1024,
            height = 2048,
            maxDimensionPx = CloudinaryService.PROFILE_MAX_DIMENSION_PX,
        )
        assertEquals(256, pw)
        assertEquals(512, ph)

        assertEquals(2, AndroidImageUploadPreparer.computeSampleSize(4000, 3000, 1280))
        assertEquals(1, AndroidImageUploadPreparer.computeSampleSize(800, 600, 1280))
    }

    @Test
    fun `uploadPreparedPayload posts unsigned preset arun_bazaar_unsigned with progress and returns HTTPS URL`() = runTest {
        var capturedUrl = ""
        var capturedBodyText = ""

        val mockClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                capturedUrl = req.url.toString()
                val buffer = Buffer()
                req.body?.writeTo(buffer)
                capturedBodyText = buffer.readUtf8()

                val json = """
                    {
                      "secure_url": "https://res.cloudinary.com/arun_bazaar/image/upload/v1700001/arun_bazaar/products/sample.jpg",
                      "public_id": "arun_bazaar/products/sample"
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

        val service = CloudinaryService(
            imagePreparer = ImageUploadPreparer { _, _ -> error("Not called directly") },
            client = mockClient,
        )
        val progressEvents = mutableListOf<Float>()

        val result = service.uploadPreparedPayload(
            payload = PreparedImagePayload(
                bytes = ByteArray(20_000) { 0x2A },
                mimeType = "image/jpeg",
                fileName = "product_test.jpg",
            ),
            folder = CloudinaryService.PRODUCTS_FOLDER,
        ) { pct ->
            progressEvents.add(pct)
        }

        assertTrue(result.isSuccess)
        assertEquals(
            "https://res.cloudinary.com/arun_bazaar/image/upload/v1700001/arun_bazaar/products/sample.jpg",
            result.getOrNull()
        )
        assertEquals("https://api.cloudinary.com/v1_1/arun_bazaar/image/upload", capturedUrl)
        assertTrue(capturedBodyText.contains("arun_bazaar_unsigned"))
        assertTrue(capturedBodyText.contains("642152279748911"))
        assertTrue(capturedBodyText.contains("arun_bazaar/products"))
        assertFalse(capturedBodyText.contains("api_secret"))
        assertTrue(progressEvents.contains(1f))
    }

    @Test
    fun `uploadPreparedPayload handles failed upload error and allows successful retry`() = runTest {
        var attemptCount = 0

        val mockClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                attemptCount++
                val req = chain.request()
                val buffer = Buffer()
                req.body?.writeTo(buffer)
                val body = buffer.readUtf8()
                assertTrue(body.contains("arun_bazaar/profiles"))

                if (attemptCount == 1) {
                    val errJson = """{"error":{"message":"Upload preset must be whitelisted for unsigned uploads"}}"""
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(400)
                        .message("Bad Request")
                        .body(errJson.toResponseBody("application/json".toMediaType()))
                        .build()
                } else {
                    val okJson = """{"secure_url":"https://res.cloudinary.com/arun_bazaar/image/upload/v2/arun_bazaar/profiles/avatar.jpg"}"""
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

        val service = CloudinaryService(
            imagePreparer = ImageUploadPreparer { _, _ -> error("Not called directly") },
            client = mockClient,
        )
        val payload = PreparedImagePayload(ByteArray(1024) { 1 }, "image/jpeg", "avatar.jpg")

        // First attempt fails gracefully with readable Cloudinary error message
        val failed = service.uploadPreparedPayload(payload, CloudinaryService.PROFILES_FOLDER)
        assertTrue(failed.isFailure)
        assertEquals(
            "Upload preset must be whitelisted for unsigned uploads",
            failed.exceptionOrNull()?.message
        )

        // Retry succeeds
        val retried = service.uploadPreparedPayload(payload, CloudinaryService.PROFILES_FOLDER)
        assertTrue(retried.isSuccess)
        assertEquals(
            "https://res.cloudinary.com/arun_bazaar/image/upload/v2/arun_bazaar/profiles/avatar.jpg",
            retried.getOrNull()
        )
    }

    @Test
    fun `extractPublicIdFromUrl and uploadPreparedAsset preserve Cloudinary public asset identifiers`() = runTest {
        assertEquals(
            "arun_bazaar/products/kurta",
            CloudinaryService.extractPublicIdFromUrl(
                "https://res.cloudinary.com/arun_bazaar/image/upload/v1700000000/arun_bazaar/products/kurta.jpg"
            )
        )
        assertEquals(
            "arun_bazaar/products/sample",
            CloudinaryService.extractPublicIdFromUrl(
                "https://res.cloudinary.com/nm8b52yz/image/upload/f_auto,q_auto,w_600,c_limit/v1795449743/arun_bazaar/products/sample.png"
            )
        )

        val product = com.example.model.Product(
            productId = "p1",
            imageUrls = listOf(
                "https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/products/img1.jpg",
                "https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/products/img2.webp",
            )
        )
        assertEquals(
            listOf("arun_bazaar/products/img1", "arun_bazaar/products/img2"),
            product.resolvedImagePublicIds
        )

        val mockClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val json = """
                    {
                      "secure_url": "https://res.cloudinary.com/arun_bazaar/image/upload/v1700001/arun_bazaar/products/asset1.jpg",
                      "public_id": "arun_bazaar/products/asset1"
                    }
                """.trimIndent()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(json.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val service = CloudinaryService(
            imagePreparer = ImageUploadPreparer { _, _ -> error("Not called directly") },
            client = mockClient,
        )
        val uploadResult = service.uploadPreparedAsset(
            payload = PreparedImagePayload(ByteArray(256) { 0x1F }, "image/jpeg", "asset1.jpg"),
            folder = CloudinaryService.PRODUCTS_FOLDER,
        )
        assertTrue(uploadResult.isSuccess)
        assertEquals("arun_bazaar/products/asset1", uploadResult.getOrNull()?.publicId)
        assertEquals(
            "https://res.cloudinary.com/arun_bazaar/image/upload/v1700001/arun_bazaar/products/asset1.jpg",
            uploadResult.getOrNull()?.secureUrl
        )
    }
}
