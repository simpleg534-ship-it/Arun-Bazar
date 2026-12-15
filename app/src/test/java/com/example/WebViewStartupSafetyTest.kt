package com.example

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.startup.InitializationProvider
import androidx.test.core.app.ApplicationProvider
import com.example.core.WebViewSeedSanitizer
import com.example.data.RazorpayCheckoutBridge
import com.razorpay.Checkout
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WebViewStartupSafetyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun mergedManifest_removesRazorpayWebViewWarmupInitializer_andKeepsCoreInitializer() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val providerComponent = ComponentName(context.packageName, InitializationProvider::class.java.name)
        val providerInfo = context.packageManager.getProviderInfo(
            providerComponent,
            PackageManager.GET_META_DATA,
        )
        val metaData = providerInfo.metaData
        assertTrue(metaData != null)
        assertFalse(
            "RazorpayInitializer must be removed from InitializationProvider so WebView does not warm up at launch",
            metaData!!.containsKey("com.razorpay.RazorpayInitializer"),
        )
        assertTrue(
            "CoreInitializer should remain enabled",
            metaData.containsKey("com.razorpay.CoreInitializer"),
        )
    }

    @Test
    fun preloadSafely_doesNotTriggerRazorpayPreloadWebView() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        RazorpayCheckoutBridge.preloadSafely(context)
        assertFalse(Checkout.isPreloadTriggered)
    }

    @Test
    fun cleanupStaleSeeds_removesInterruptedAndEmptySeeds_whilePreservingIntactSeeds() {
        val dataDir = tempFolder.newFolder("app_data")

        val interruptedDir = File(dataDir, "app_webview").apply { mkdirs() }
        val interruptedPrimary = File(interruptedDir, "variations_seed").apply { writeText("partial") }
        val interruptedStaged = File(interruptedDir, "variations_seed_new").apply { writeText("staged") }
        val interruptedStamp = File(interruptedDir, "variations_stamp").apply { writeText("123") }

        val emptyDir = File(dataDir, "app_webview_secondary").apply { mkdirs() }
        val emptyPrimary = File(emptyDir, "variations_seed").apply { createNewFile() }
        val emptyStamp = File(emptyDir, "variations_stamp").apply { writeText("456") }

        val intactDir = File(dataDir, "app_webview_ok").apply { mkdirs() }
        val intactPrimary = File(intactDir, "variations_seed").apply { writeText("valid_signed_seed_bytes") }
        val intactStamp = File(intactDir, "variations_stamp").apply { writeText("789") }

        WebViewSeedSanitizer.cleanupStaleSeedsInDataDir(dataDir)

        assertFalse(interruptedPrimary.exists())
        assertFalse(interruptedStaged.exists())
        assertFalse(interruptedStamp.exists())

        assertFalse(emptyPrimary.exists())
        assertFalse(emptyStamp.exists())

        assertTrue(intactPrimary.exists())
        assertTrue(intactStamp.exists())
    }
}
