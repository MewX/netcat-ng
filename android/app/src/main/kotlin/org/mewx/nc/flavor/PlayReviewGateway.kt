package org.mewx.nc.flavor

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

/**
 * Flavor-isolated boundary for Google Play Store review integration.
 *
 * - `play` flavor verifies the runtime installer is Google Play (`com.android.vending`) and
 *   invokes the official Google Play In-App Review API (`com.google.android.play:review-ktx`).
 * - `foss` flavor ships a pure no-op implementation with zero proprietary Play dependencies.
 */
interface PlayReviewGateway {
    val isPlayDistribution: Boolean

    fun isInstalledFromPlayStore(context: Context): Boolean

    suspend fun requestAndLaunchReview(activity: Activity): Boolean

    fun openPlayStoreListing(context: Context): Boolean
}

const val GOOGLE_PLAY_STORE_PACKAGE: String = "com.android.vending"

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
