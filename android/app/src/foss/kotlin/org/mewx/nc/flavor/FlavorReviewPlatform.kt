package org.mewx.nc.flavor

import android.app.Activity
import android.content.Context

/**
 * FOSS distribution stub: zero Google Play SDK dependencies and never prompts for Play ratings.
 */
object FlavorReviewPlatform : PlayReviewGateway {
    override val isPlayDistribution: Boolean = false

    override fun isInstalledFromPlayStore(context: Context): Boolean = false

    override suspend fun requestAndLaunchReview(activity: Activity): Boolean = false

    override fun openPlayStoreListing(context: Context): Boolean = false
}
