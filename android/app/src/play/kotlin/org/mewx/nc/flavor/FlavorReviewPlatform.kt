package org.mewx.nc.flavor

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import com.google.android.play.core.review.ReviewManagerFactory
import kotlinx.coroutines.CancellationException

/**
 * Google Play distribution review integration:
 * - Verifies at runtime that the app was installed from Google Play (`com.android.vending`) so
 *   sideloaded APKs and local debug installs are never prompted.
 * - Uses official Google Play In-App Review (`play:review-ktx`) for calm, policy-compliant
 *   in-app prompts, and direct Play Store deep-links for explicit Settings links.
 */
object FlavorReviewPlatform : PlayReviewGateway {
    override val isPlayDistribution: Boolean = true

    override fun isInstalledFromPlayStore(context: Context): Boolean = runCatching {
        val pm = context.packageManager
        val pkg = context.packageName
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val info = pm.getInstallSourceInfo(pkg)
            info.installingPackageName == GOOGLE_PLAY_STORE_PACKAGE ||
                info.initiatingPackageName == GOOGLE_PLAY_STORE_PACKAGE
        } else {
            @Suppress("DEPRECATION")
            pm.getInstallerPackageName(pkg) == GOOGLE_PLAY_STORE_PACKAGE
        }
    }.getOrDefault(false)

    override suspend fun requestAndLaunchReview(activity: Activity): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        return try {
            val manager = ReviewManagerFactory.create(activity)
            val reviewInfo = manager.requestReview()
            if (activity.isFinishing || activity.isDestroyed) return false
            manager.launchReview(activity, reviewInfo)
            true
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            false
        }
    }

    override fun openPlayStoreListing(context: Context): Boolean {
        val pkg = context.packageName
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).apply {
            setPackage(GOOGLE_PLAY_STORE_PACKAGE)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val openedMarket = runCatching {
            context.startActivity(marketIntent)
            true
        }.getOrDefault(false)
        if (openedMarket) return true

        val webIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=$pkg")
        ).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(webIntent)
            true
        }.getOrDefault(false)
    }
}
