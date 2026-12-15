package com.example.core

import android.content.Context
import java.io.File

/**
 * Cleans up interrupted or empty Chromium WebView variation seed cache files
 * before any on-demand WebView (such as Razorpay Checkout) initializes.
 */
object WebViewSeedSanitizer {
    private const val WEBVIEW_DIR_NAME = "app_webview"
    private const val WEBVIEW_DIR_PREFIX = "app_webview_"
    private const val SEED_FILE = "variations_seed"
    private const val STAGED_SEED_FILE = "variations_seed_new"
    private const val STAMP_FILE = "variations_stamp"

    fun cleanupStaleSeeds(context: Context) {
        val dataDirPath = context.applicationInfo?.dataDir?.takeIf { it.isNotBlank() } ?: return
        cleanupStaleSeedsInDataDir(File(dataDirPath))
    }

    internal fun cleanupStaleSeedsInDataDir(dataDir: File?) {
        if (dataDir == null || !dataDir.isDirectory) return
        runCatching {
            val webViewDirs = dataDir.listFiles { file ->
                file.isDirectory && (file.name == WEBVIEW_DIR_NAME || file.name.startsWith(WEBVIEW_DIR_PREFIX))
            } ?: return

            webViewDirs.forEach { webViewDir ->
                val stagedSeed = File(webViewDir, STAGED_SEED_FILE)
                val primarySeed = File(webViewDir, SEED_FILE)
                val stampFile = File(webViewDir, STAMP_FILE)

                val hadStagedSeed = stagedSeed.exists()
                val hasEmptyPrimarySeed = primarySeed.exists() && primarySeed.length() == 0L

                if (hadStagedSeed) {
                    stagedSeed.delete()
                }
                if (hadStagedSeed || hasEmptyPrimarySeed) {
                    if (primarySeed.exists()) primarySeed.delete()
                    if (stampFile.exists()) stampFile.delete()
                } else if (stampFile.exists() && !primarySeed.exists()) {
                    stampFile.delete()
                }
            }
        }
    }
}
