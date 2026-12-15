package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuthRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FcmSyncResilienceRobolectricTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        context.getSharedPreferences("arun_bazaar_fcm_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `TOO_MANY_REGISTRATIONS triggers persisted cooldown and skips repeated token requests`() = runTest {
        var fetchCalls = 0
        val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
        val firstRepo = AuthRepository(
            db = db,
            appContext = context,
            fcmTokenFetcher = {
                fetchCalls++
                throw IOException("TOO_MANY_REGISTRATIONS")
            },
        )

        firstRepo.syncFcmToken("user_123")
        assertEquals(1, fetchCalls)

        // Same instance should skip immediately
        firstRepo.syncFcmToken("user_123")
        assertEquals(1, fetchCalls)

        // Fresh instance (simulating app restart) should respect persisted cooldown
        val restartedRepo = AuthRepository(
            db = db,
            appContext = context,
            fcmTokenFetcher = {
                fetchCalls++
                throw IOException("TOO_MANY_REGISTRATIONS")
            },
        )
        restartedRepo.syncFcmToken("user_123")
        assertEquals(1, fetchCalls)

        val cooldownUntil = context
            .getSharedPreferences("arun_bazaar_fcm_prefs", Context.MODE_PRIVATE)
            .getLong("fcm_cooldown_until_ms", 0L)
        assertTrue(cooldownUntil > System.currentTimeMillis())
        assertTrue(AuthRepository.isFcmCooldownActive(context))

        // Signing out during an active cooldown must NOT retry token retrieval
        firstRepo.signOutSilently()
        assertEquals(1, fetchCalls)
    }

    @Test
    fun `syncFcmToken skips cleanly when Play Services is unavailable`() = runTest {
        val repo = AuthRepository(context)
        repo.syncFcmToken("user_456")
    }
}
