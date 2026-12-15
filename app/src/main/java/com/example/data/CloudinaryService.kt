package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PreparedImagePayload(
    val bytes: ByteArray,
    val mimeType: String,
    val fileName: String,
)

data class CloudinaryUploadResult(
    val secureUrl: String,
    val publicId: String,
)

fun interface ImageUploadPreparer {
    fun prepare(uri: Uri, maxDimensionPx: Int): Result<PreparedImagePayload>
}

class AndroidImageUploadPreparer(private val context: Context) : ImageUploadPreparer {
    override fun prepare(uri: Uri, maxDimensionPx: Int): Result<PreparedImagePayload> {
        return try {
            val resolver = context.contentResolver
            val resolvedMime = resolver.getType(uri)?.lowercase()?.trim()
            if (resolvedMime != null && resolvedMime !in ALLOWED_MIME_TYPES) {
                return Result.failure(
                    IllegalArgumentException("Unsupported file type ($resolvedMime). Please select a JPG, PNG, or WEBP image.")
                )
            }

            if (resolvedMime == null) {
                val pathExt = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
                if (pathExt.isNotBlank() && pathExt !in ALLOWED_EXTENSIONS) {
                    return Result.failure(
                        IllegalArgumentException("Unsupported file extension (.$pathExt). Please select a JPG, PNG, or WEBP image.")
                    )
                }
            }

            val reportedSize = queryContentSize(uri)
            if (reportedSize != null) {
                if (reportedSize <= 0L) {
                    return Result.failure(IllegalArgumentException("Selected image file is empty."))
                }
                if (reportedSize > CloudinaryService.MAX_SOURCE_BYTES) {
                    return Result.failure(IllegalArgumentException("Selected image is too large (maximum 20 MB)."))
                }
            }

            val headerBytes = resolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(16)
                val read = stream.read(buf)
                if (read <= 0) ByteArray(0) else buf.copyOf(read)
            } ?: return Result.failure(IllegalStateException("Unable to read selected image."))

            if (headerBytes.isEmpty()) {
                return Result.failure(IllegalArgumentException("Selected image file is empty."))
            }
            if (!hasSupportedImageSignature(headerBytes)) {
                return Result.failure(
                    IllegalArgumentException("Selected file is corrupted or not a valid JPG, PNG, WEBP, or HEIC image.")
                )
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsStream = resolver.openInputStream(uri)
                ?: return Result.failure(IllegalStateException("Unable to read selected image."))
            boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }

            val decodedMime = bounds.outMimeType?.lowercase()?.trim()
            if (decodedMime != null && decodedMime !in ALLOWED_MIME_TYPES) {
                return Result.failure(
                    IllegalArgumentException("Unsupported image format ($decodedMime). Please use JPG, PNG, or WEBP.")
                )
            }

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return Result.failure(
                    IllegalArgumentException("Selected file is corrupted or not a valid image.")
                )
            }

            val sampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
                ?: return Result.failure(
                    IllegalArgumentException("Selected image appears corrupted and cannot be decoded.")
                )

            if (decoded.width <= 0 || decoded.height <= 0) {
                if (!decoded.isRecycled) decoded.recycle()
                return Result.failure(
                    IllegalArgumentException("Selected image has invalid dimensions.")
                )
            }

            val oriented = applyExifOrientationIfNeeded(uri, decoded)
            val compressedBytes = compressBitmapForUpload(oriented, maxDimensionPx)
            if (!oriented.isRecycled) {
                oriented.recycle()
            }
            if (decoded !== oriented && !decoded.isRecycled) {
                decoded.recycle()
            }

            if (compressedBytes.isEmpty()) {
                return Result.failure(IllegalStateException("Failed to compress selected image."))
            }
            if (compressedBytes.size > CloudinaryService.MAX_UPLOAD_BYTES) {
                return Result.failure(IllegalArgumentException("Compressed image exceeds 5 MB upload limit."))
            }

            Result.success(
                PreparedImagePayload(
                    bytes = compressedBytes,
                    mimeType = "image/jpeg",
                    fileName = "img_${System.currentTimeMillis()}.jpg"
                )
            )
        } catch (e: OutOfMemoryError) {
            Result.failure(IllegalArgumentException("Selected image resolution is too large to process.", e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun queryContentSize(uri: Uri): Long? {
        if (uri.scheme == "file") {
            val fileSize = uri.path?.let { java.io.File(it).takeIf(java.io.File::exists)?.length() }
            if (fileSize != null) return fileSize
        }
        val cursorSize = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && cursor.moveToFirst() && !cursor.isNull(idx)) {
                    cursor.getLong(idx)
                } else {
                    null
                }
            }
        }.getOrNull()
        if (cursorSize != null) return cursorSize

        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length.takeIf { it >= 0L }
            }
        }.getOrNull()
    }

    private fun applyExifOrientationIfNeeded(uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: return bitmap

        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bitmap

        return runCatching {
            val matrix = Matrix().apply { postRotate(degrees) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    companion object {
        private val ALLOWED_MIME_TYPES = setOf(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp",
            "image/heic",
            "image/heif",
        )
        private val ALLOWED_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "heic", "heif")

        internal fun hasSupportedImageSignature(header: ByteArray): Boolean {
            if (header.size >= 3 &&
                header[0] == 0xFF.toByte() &&
                header[1] == 0xD8.toByte() &&
                header[2] == 0xFF.toByte()
            ) {
                return true // JPEG
            }
            if (header.size >= 8 &&
                header[0] == 0x89.toByte() &&
                header[1] == 0x50.toByte() &&
                header[2] == 0x4E.toByte() &&
                header[3] == 0x47.toByte() &&
                header[4] == 0x0D.toByte() &&
                header[5] == 0x0A.toByte() &&
                header[6] == 0x1A.toByte() &&
                header[7] == 0x0A.toByte()
            ) {
                return true // PNG
            }
            if (header.size >= 12 &&
                header[0] == 'R'.code.toByte() &&
                header[1] == 'I'.code.toByte() &&
                header[2] == 'F'.code.toByte() &&
                header[3] == 'F'.code.toByte() &&
                header[8] == 'W'.code.toByte() &&
                header[9] == 'E'.code.toByte() &&
                header[10] == 'B'.code.toByte() &&
                header[11] == 'P'.code.toByte()
            ) {
                return true // WEBP
            }
            if (header.size >= 12 &&
                header[4] == 'f'.code.toByte() &&
                header[5] == 't'.code.toByte() &&
                header[6] == 'y'.code.toByte() &&
                header[7] == 'p'.code.toByte()
            ) {
                return true // HEIC / HEIF (ISO BMFF)
            }
            return false
        }

        internal fun computeSampleSize(width: Int, height: Int, maxDimensionPx: Int): Int {
            val maxOriginal = max(width, height)
            var sampleSize = 1
            while (maxOriginal / sampleSize > maxDimensionPx * 2) {
                sampleSize *= 2
            }
            return sampleSize
        }

        internal fun computeScaledDimensions(width: Int, height: Int, maxDimensionPx: Int): Pair<Int, Int> {
            val longestSide = max(width, height)
            if (longestSide <= maxDimensionPx || longestSide <= 0) {
                return width to height
            }
            val scale = maxDimensionPx.toFloat() / longestSide.toFloat()
            return max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())
        }

        internal fun compressBitmapForUpload(bitmap: Bitmap, maxDimensionPx: Int): ByteArray {
            val (targetW, targetH) = computeScaledDimensions(bitmap.width, bitmap.height, maxDimensionPx)
            val scaledBitmap = if (targetW != bitmap.width || targetH != bitmap.height) {
                Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            } else {
                bitmap
            }

            val output = ByteArrayOutputStream()
            var quality = 84
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)

            // Re-compress down if larger than 1.2 MB so mobile uploads stay fast
            while (output.size() > TARGET_COMPRESSED_BYTES && quality > 52) {
                output.reset()
                quality -= 12
                scaledBitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
            }

            if (scaledBitmap !== bitmap && !scaledBitmap.isRecycled) {
                scaledBitmap.recycle()
            }
            return output.toByteArray()
        }

        private const val TARGET_COMPRESSED_BYTES = 1_200_000
    }
}

private class ProgressRequestBody(
    private val bytes: ByteArray,
    private val contentType: MediaType?,
    private val onProgress: (Float) -> Unit,
) : RequestBody() {
    override fun contentType(): MediaType? = contentType

    override fun contentLength(): Long = bytes.size.toLong()

    override fun writeTo(sink: BufferedSink) {
        val total = bytes.size.toLong().coerceAtLeast(1L)
        var offset = 0
        onProgress(0f)
        while (offset < bytes.size) {
            val chunkSize = min(CHUNK_SIZE, bytes.size - offset)
            sink.write(bytes, offset, chunkSize)
            offset += chunkSize
            onProgress((offset.toFloat() / total.toFloat()).coerceIn(0f, 1f))
        }
    }

    private companion object {
        const val CHUNK_SIZE = 8 * 1024
    }
}

class CloudinaryService(
    private val imagePreparer: ImageUploadPreparer,
    private val client: OkHttpClient = defaultOkHttpClient(),
) {
    constructor(context: Context) : this(
        imagePreparer = AndroidImageUploadPreparer(context.applicationContext),
        client = defaultOkHttpClient(),
    )

    suspend fun validateProductImage(uri: Uri): Result<PreparedImagePayload> = withContext(Dispatchers.IO) {
        imagePreparer.prepare(uri, PRODUCT_MAX_DIMENSION_PX)
    }

    suspend fun uploadProductImage(
        uri: Uri,
        onProgress: (Float) -> Unit = {},
    ): Result<String> = uploadProductImageAsset(
        uri = uri,
        onProgress = onProgress,
    ).map { it.secureUrl }

    suspend fun uploadProductImageAsset(
        uri: Uri,
        onProgress: (Float) -> Unit = {},
    ): Result<CloudinaryUploadResult> = uploadImageAsset(
        uri = uri,
        folder = PRODUCTS_FOLDER,
        maxDimensionPx = PRODUCT_MAX_DIMENSION_PX,
        onProgress = onProgress,
    )

    suspend fun uploadProfileImage(
        uri: Uri,
        onProgress: (Float) -> Unit = {},
    ): Result<String> = uploadImageAsset(
        uri = uri,
        folder = PROFILES_FOLDER,
        maxDimensionPx = PROFILE_MAX_DIMENSION_PX,
        onProgress = onProgress,
    ).map { it.secureUrl }

    private suspend fun uploadImageAsset(
        uri: Uri,
        folder: String,
        maxDimensionPx: Int,
        onProgress: (Float) -> Unit,
    ): Result<CloudinaryUploadResult> = withContext(Dispatchers.IO) {
        val preparedResult = imagePreparer.prepare(uri, maxDimensionPx)
        val payload = preparedResult.getOrElse { return@withContext Result.failure(it) }
        uploadPreparedAsset(payload, folder, onProgress)
    }

    internal suspend fun uploadPreparedPayload(
        payload: PreparedImagePayload,
        folder: String,
        onProgress: (Float) -> Unit = {},
    ): Result<String> = uploadPreparedAsset(payload, folder, onProgress).map { it.secureUrl }

    internal suspend fun uploadPreparedAsset(
        payload: PreparedImagePayload,
        folder: String,
        onProgress: (Float) -> Unit = {},
    ): Result<CloudinaryUploadResult> = withContext(Dispatchers.IO) {
        try {
            val fileRequestBody = ProgressRequestBody(
                bytes = payload.bytes,
                contentType = payload.mimeType.toMediaTypeOrNull(),
                onProgress = onProgress,
            )

            // Unsigned upload using preset "arun_bazaar_unsigned" — never embed API Secret
            val multipartBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("upload_preset", UNSIGNED_UPLOAD_PRESET)
                .addFormDataPart("api_key", API_KEY)
                .addFormDataPart("folder", folder)
                .addFormDataPart("file", payload.fileName, fileRequestBody)
                .build()

            val request = Request.Builder()
                .url(UPLOAD_URL)
                .post(multipartBody)
                .build()

            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errMsg = extractErrorMessage(rawBody)
                        .ifBlank { "Cloudinary upload failed (HTTP ${response.code})." }
                    return@withContext Result.failure(IllegalStateException(errMsg))
                }
                val rawImageUrl = extractJsonStringField(rawBody, "secure_url")
                    .ifBlank { extractJsonStringField(rawBody, "url") }
                val secureUrl = rawImageUrl
                    .replace("http://res.cloudinary.com/", "https://res.cloudinary.com/")
                    .trim()
                if (secureUrl.isBlank() || !secureUrl.startsWith("https://")) {
                    return@withContext Result.failure(IllegalStateException("Cloudinary did not return a valid HTTPS image URL."))
                }
                val publicId = extractJsonStringField(rawBody, "public_id")
                    .ifBlank { extractPublicIdFromUrl(secureUrl) }
                onProgress(1f)
                Result.success(CloudinaryUploadResult(secureUrl = secureUrl, publicId = publicId))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val CLOUD_NAME = "arun_bazaar"
        const val API_KEY = "642152279748911"
        const val UNSIGNED_UPLOAD_PRESET = "arun_bazaar_unsigned"
        const val UPLOAD_URL = "https://api.cloudinary.com/v1_1/$CLOUD_NAME/image/upload"
        const val PRODUCTS_FOLDER = "arun_bazaar/products"
        const val PROFILES_FOLDER = "arun_bazaar/profiles"
        const val MAX_SOURCE_BYTES = 20 * 1024 * 1024
        const val MAX_UPLOAD_BYTES = 5 * 1024 * 1024
        const val PRODUCT_MAX_DIMENSION_PX = 1280
        const val PROFILE_MAX_DIMENSION_PX = 512

        fun optimizedImageUrl(rawUrl: String, maxWidth: Int = 720): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty() ||
                trimmed.equals("null", ignoreCase = true) ||
                trimmed.equals("undefined", ignoreCase = true)
            ) {
                return ""
            }
            val httpsUrl = if (trimmed.startsWith("http://res.cloudinary.com/")) {
                "https://" + trimmed.removePrefix("http://")
            } else {
                trimmed
            }
            val marker = "/image/upload/"
            if (!httpsUrl.contains("res.cloudinary.com") || !httpsUrl.contains(marker)) {
                return httpsUrl
            }
            val idx = httpsUrl.indexOf(marker)
            val prefix = httpsUrl.substring(0, idx + marker.length)
            val suffix = httpsUrl.substring(idx + marker.length)
            // Avoid duplicating transformation parameters if already present
            val firstSegment = suffix.substringBefore('/')
            if (firstSegment.contains("f_auto") || firstSegment.contains("q_auto")) {
                return httpsUrl
            }
            return "${prefix}f_auto,q_auto,w_${maxWidth},c_limit/${suffix}"
        }

        fun extractPublicIdFromUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            val marker = "/image/upload/"
            if (!trimmed.contains("res.cloudinary.com") || !trimmed.contains(marker)) {
                return ""
            }
            val pathAfterUpload = trimmed.substringAfter(marker).substringBefore('?').trimStart('/')
            if (pathAfterUpload.isBlank()) return ""
            val segments = pathAfterUpload.split('/').filter { it.isNotBlank() }.toMutableList()
            while (segments.isNotEmpty() && (
                segments.first().contains(',') ||
                    segments.first().startsWith("f_") ||
                    segments.first().startsWith("q_") ||
                    segments.first().startsWith("w_") ||
                    segments.first().startsWith("c_")
                )
            ) {
                segments.removeAt(0)
            }
            if (segments.isNotEmpty() && Regex("^v\\d+$").matches(segments.first())) {
                segments.removeAt(0)
            }
            if (segments.isEmpty()) return ""
            val joined = segments.joinToString("/")
            return joined.substringBeforeLast('.', missingDelimiterValue = joined)
        }

        private fun extractErrorMessage(rawJson: String): String {
            val fromAndroidJson = runCatching {
                JSONObject(rawJson).optJSONObject("error")?.optString("message")
            }.getOrNull()
            if (!fromAndroidJson.isNullOrBlank()) return fromAndroidJson
            return extractJsonStringField(rawJson, "message")
        }

        private fun extractJsonStringField(rawJson: String, fieldName: String): String {
            val fromAndroidJson = runCatching { JSONObject(rawJson).optString(fieldName) }.getOrNull()
            if (!fromAndroidJson.isNullOrBlank()) return fromAndroidJson
            val regex = Regex("\"${Regex.escape(fieldName)}\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
            return regex.find(rawJson)?.groupValues?.getOrNull(1)
                ?.replace("\\/", "/")
                ?.replace("\\\"", "\"")
                .orEmpty()
        }

        private fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
