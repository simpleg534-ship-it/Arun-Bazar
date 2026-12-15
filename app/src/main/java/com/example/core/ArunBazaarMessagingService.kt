package com.example.core

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class ArunBazaarMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val cleanToken = token.trim()
        if (cleanToken.isBlank()) return
        Log.d(TAG, "FCM token refreshed")
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()?.trim().orEmpty()
        if (uid.isBlank()) return
        val dbId = applicationContext.getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(dbId)
        db.collection("users").document(uid)
            .update(
                mapOf(
                    "fcmToken" to cleanToken,
                    "fcmTokens" to FieldValue.arrayUnion(cleanToken),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            .addOnFailureListener { err ->
                Log.w(TAG, "Failed to update FCM token in Firestore: ${err.message}")
            }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        handleIncomingMessage(
            data = remoteMessage.data,
            notificationTitle = remoteMessage.notification?.title,
            notificationBody = remoteMessage.notification?.body,
        )
    }

    internal fun handleIncomingMessage(
        data: Map<String, String>,
        notificationTitle: String?,
        notificationBody: String?,
    ) {
        val title = notificationTitle?.takeIf { it.isNotBlank() }
            ?: data["title"]?.takeIf { it.isNotBlank() }
            ?: getString(R.string.app_name)
        val body = notificationBody?.takeIf { it.isNotBlank() }
            ?: data["message"]?.takeIf { it.isNotBlank() }
            ?: return

        val notificationId = data["notificationId"]?.trim().orEmpty()
        val type = data["type"]?.trim().orEmpty()
        val orderId = data["orderId"]?.trim().orEmpty()
        val shopId = data["shopId"]?.trim().orEmpty()

        val dedupeKey = notificationId.ifBlank { "${type}_${orderId}_${shopId}_${title.hashCode()}" }
        if (notificationId.isNotBlank() && !markNotificationSeen(notificationId)) {
            Log.d(TAG, "Skipping duplicate FCM notification: $notificationId")
            return
        }

        showLocalNotification(
            title = title,
            body = body,
            dedupeTag = dedupeKey,
            orderId = orderId,
            shopId = shopId,
            type = type,
            notificationId = notificationId,
        )
    }

    @SuppressLint("MissingPermission")
    private fun showLocalNotification(
        title: String,
        body: String,
        dedupeTag: String,
        orderId: String,
        shopId: String,
        type: String,
        notificationId: String,
    ) {
        if (!NotificationChannelHelper.canPostNotifications(this)) {
            Log.w(TAG, "Notification permission disabled; skipping local notification.")
            return
        }

        val notification = buildNotification(
            context = this,
            title = title,
            body = body,
            orderId = orderId,
            shopId = shopId,
            type = type,
            notificationId = notificationId,
        )

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val stableIntId = dedupeTag.hashCode()
        manager.notify(dedupeTag, stableIntId, notification)
    }

    internal companion object {
        private const val TAG = "ArunBazaarFCM"
        private const val MAX_SEEN_IDS = 128

        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_ORDER_ID = "extra_order_id"
        const val EXTRA_SHOP_ID = "extra_shop_id"
        const val EXTRA_NOTIFICATION_TYPE = "extra_notification_type"

        private val seenLock = Any()
        private val seenNotificationIds = object : LinkedHashMap<String, Long>(MAX_SEEN_IDS, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
                size > MAX_SEEN_IDS
        }

        internal fun markNotificationSeen(notificationId: String): Boolean {
            if (notificationId.isBlank()) return true
            synchronized(seenLock) {
                if (seenNotificationIds.containsKey(notificationId)) {
                    return false
                }
                seenNotificationIds[notificationId] = System.currentTimeMillis()
                return true
            }
        }

        internal fun clearSeenNotificationsForTest() {
            synchronized(seenLock) {
                seenNotificationIds.clear()
            }
        }

        internal fun buildNotification(
            context: Context,
            title: String,
            body: String,
            orderId: String = "",
            shopId: String = "",
            type: String = "",
            notificationId: String = "",
        ): Notification {
            val channelId = NotificationChannelHelper.ensureOrderNotificationChannel(context)
            val soundUri = NotificationChannelHelper.getNotificationSoundUri(context)

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                if (notificationId.isNotBlank()) putExtra(EXTRA_NOTIFICATION_ID, notificationId)
                if (orderId.isNotBlank()) putExtra(EXTRA_ORDER_ID, orderId)
                if (shopId.isNotBlank()) putExtra(EXTRA_SHOP_ID, shopId)
                if (type.isNotBlank()) putExtra(EXTRA_NOTIFICATION_TYPE, type)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                notificationId.ifBlank { "${type}_$orderId" }.hashCode(),
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            return NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setSound(soundUri)
                .setDefaults(NotificationCompat.DEFAULT_LIGHTS or NotificationCompat.DEFAULT_VIBRATE)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()
        }
    }
}
