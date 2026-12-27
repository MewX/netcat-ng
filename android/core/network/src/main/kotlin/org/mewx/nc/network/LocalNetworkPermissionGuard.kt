package org.mewx.nc.network

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Handles Android 17 (API 37+) Local Network Protection (`ACCESS_LOCAL_NETWORK`).
 * Without this permission on SDK 37+, Android silently drops private LAN packets as generic timeouts.
 */
object LocalNetworkPermissionGuard {
    const val PERMISSION_ACCESS_LOCAL_NETWORK: String = "android.permission.ACCESS_LOCAL_NETWORK"
    const val ANDROID_17_API_LEVEL: Int = 37

    fun requiresRuntimePermission(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt >= ANDROID_17_API_LEVEL

    fun isGranted(context: Context, sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
        if (!requiresRuntimePermission(sdkInt)) return true
        return ContextCompat.checkSelfPermission(context, PERMISSION_ACCESS_LOCAL_NETWORK) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun buildTimeoutDiagnostic(
        host: String,
        isLocalNetworkGranted: Boolean,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): String? {
        if (!PrivateLanSubnet.isPrivateLanHost(host)) return null
        if (requiresRuntimePermission(sdkInt) && !isLocalNetworkGranted) {
            return "Android 17 blocked local network access to $host. Grant 'Nearby devices / Local network' permission in app settings and retry."
        }
        return null
    }
}
