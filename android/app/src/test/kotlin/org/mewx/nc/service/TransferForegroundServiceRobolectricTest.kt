package org.mewx.nc.service

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mewx.nc.MainActivity
import org.mewx.nc.R
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Verifies [TransferForegroundService] lifecycle, notification metadata, Android 8+ background-safe
 * `stopService()` semantics, Android 14+/15+ `onTimeout()` compliance, and multi-API compatibility.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TransferForegroundServiceRobolectricTest {

    @After
    fun tearDown() {
        TransferForegroundService.cancelHandler = null
    }

    @Test
    fun startUpdateCreatesLowImportanceChannelPopulatesNotificationAndUpdatesViaNotify() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val controller = Robolectric.buildService(TransferForegroundService::class.java).create()
        val service = controller.get()
        assertNull(service.onBind(null))

        val initial = Intent(context, TransferForegroundService::class.java).apply {
            action = TransferForegroundService.ACTION_UPDATE
            putExtra(TransferForegroundService.EXTRA_TITLE, "Streaming kstuff-ng")
            putExtra(TransferForegroundService.EXTRA_DETAIL, "64 KiB / 128 KiB")
            putExtra(TransferForegroundService.EXTRA_PROGRESS, 50)
        }
        service.onStartCommand(initial, 0, 1)

        val nm = context.getSystemService(NotificationManager::class.java)
        val channel = nm.getNotificationChannel(TransferForegroundService.CHANNEL_ID)
        assertNotNull("Expected notification channel to be created on API 26+", channel)
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)

        val shadowService = shadowOf(service)
        val fgNotification = shadowService.lastForegroundNotification
        assertNotNull(fgNotification)
        assertEquals(TransferForegroundService.NOTIFICATION_ID, shadowService.lastForegroundNotificationId)
        assertEquals("Streaming kstuff-ng", fgNotification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("64 KiB / 128 KiB", fgNotification.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(100, fgNotification.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertEquals(50, fgNotification.extras.getInt(Notification.EXTRA_PROGRESS))
        assertEquals(false, fgNotification.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
        assertTrue((fgNotification.flags and Notification.FLAG_ONGOING_EVENT) != 0)

        // Verify content intent targets MainActivity and Cancel action targets ACTION_CANCEL
        val contentIntent = shadowOf(fgNotification.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, contentIntent.component?.className)
        assertEquals(1, fgNotification.actions.size)
        assertEquals(context.getString(R.string.action_cancel), fgNotification.actions[0].title.toString())
        val cancelActionIntent = shadowOf(fgNotification.actions[0].actionIntent).savedIntent
        assertEquals(TransferForegroundService.ACTION_CANCEL, cancelActionIntent.action)

        // Second update while already foregrounded updates via NotificationManager.notify()
        val second = Intent(context, TransferForegroundService::class.java).apply {
            action = TransferForegroundService.ACTION_UPDATE
            putExtra(TransferForegroundService.EXTRA_TITLE, "Streaming kstuff-ng")
            putExtra(TransferForegroundService.EXTRA_DETAIL, "128 KiB / 128 KiB")
            putExtra(TransferForegroundService.EXTRA_PROGRESS, 100)
        }
        service.onStartCommand(second, 0, 2)
        val posted = shadowOf(nm).getNotification(TransferForegroundService.NOTIFICATION_ID)
        assertNotNull(posted)
        assertEquals("128 KiB / 128 KiB", posted.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(100, posted.extras.getInt(Notification.EXTRA_PROGRESS))

        // Indeterminate update (-1) sets EXTRA_PROGRESS_INDETERMINATE = true
        val indeterminate = Intent(context, TransferForegroundService::class.java).apply {
            action = TransferForegroundService.ACTION_UPDATE
            putExtra(TransferForegroundService.EXTRA_TITLE, "Waiting for port")
            putExtra(TransferForegroundService.EXTRA_DETAIL, "Attempt #2")
            putExtra(TransferForegroundService.EXTRA_PROGRESS, -1)
        }
        service.onStartCommand(indeterminate, 0, 3)
        val postedInd = shadowOf(nm).getNotification(TransferForegroundService.NOTIFICATION_ID)
        assertEquals(true, postedInd.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))

        controller.destroy()
        assertTrue(shadowService.isForegroundStopped)
    }

    @Test
    fun actionCancelInvokesCancelHandlerAndStopsService() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var cancelled = false
        TransferForegroundService.cancelHandler = { cancelled = true }

        val controller = Robolectric.buildService(TransferForegroundService::class.java).create()
        val service = controller.get()
        service.onStartCommand(
            Intent(context, TransferForegroundService::class.java).apply {
                action = TransferForegroundService.ACTION_UPDATE
                putExtra(TransferForegroundService.EXTRA_TITLE, "Active")
            },
            0,
            1
        )

        service.onStartCommand(
            Intent(context, TransferForegroundService::class.java).apply {
                action = TransferForegroundService.ACTION_CANCEL
            },
            0,
            2
        )

        assertTrue(cancelled)
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertTrue(shadowOf(service).isForegroundStopped)
    }

    @Test
    fun stopHelperCallsStopServiceInsteadOfStartServiceForAndroid8BackgroundSafety() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = shadowOf(app)

        TransferForegroundService.startOrUpdate(app, "Streaming", "10%", 10)
        val started = shadowApp.nextStartedService
        assertNotNull(started)
        assertEquals(TransferForegroundService::class.java.name, started.component?.className)
        assertEquals(TransferForegroundService.ACTION_UPDATE, started.action)

        // Trap regression: stop() MUST call stopService(), NOT startService(ACTION_STOP)
        TransferForegroundService.stop(app)
        assertNull("stop() must never call startService()", shadowApp.nextStartedService)
        val stopped = shadowApp.nextStoppedService
        assertNotNull("stop() must invoke stopService()", stopped)
        assertEquals(TransferForegroundService::class.java.name, stopped.component?.className)
    }

    @Test
    fun onTimeoutStopsForegroundAndStopsSelfOnApi35() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = Robolectric.buildService(TransferForegroundService::class.java).create()
        val service = controller.get()
        service.onStartCommand(
            Intent(context, TransferForegroundService::class.java).apply {
                action = TransferForegroundService.ACTION_UPDATE
                putExtra(TransferForegroundService.EXTRA_TITLE, "Long Transfer")
            },
            0,
            7
        )

        service.onTimeout(7, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

        assertTrue(shadowOf(service).isForegroundStopped)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    @Config(sdk = [24])
    fun worksCleanlyOnApi24PreNotificationChannelAndPreQ() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = Robolectric.buildService(TransferForegroundService::class.java).create()
        val service = controller.get()

        service.onStartCommand(
            Intent(context, TransferForegroundService::class.java).apply {
                action = TransferForegroundService.ACTION_UPDATE
                putExtra(TransferForegroundService.EXTRA_TITLE, "Legacy API 24")
                putExtra(TransferForegroundService.EXTRA_DETAIL, "Running")
                putExtra(TransferForegroundService.EXTRA_PROGRESS, 25)
            },
            0,
            1
        )
        assertNotNull(shadowOf(service).lastForegroundNotification)

        service.onStartCommand(
            Intent(context, TransferForegroundService::class.java).apply {
                action = TransferForegroundService.ACTION_STOP
            },
            0,
            2
        )
        assertTrue(shadowOf(service).isStoppedBySelf)
        controller.destroy()
    }

    @Test
    @Config(sdk = [28])
    fun worksCleanlyOnApi28WithNotificationChannelPreQ() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val controller = Robolectric.buildService(TransferForegroundService::class.java).create()
        val service = controller.get()

        service.onStartCommand(
            Intent(context, TransferForegroundService::class.java).apply {
                action = TransferForegroundService.ACTION_UPDATE
                putExtra(TransferForegroundService.EXTRA_TITLE, "API 28 Stream")
                putExtra(TransferForegroundService.EXTRA_DETAIL, "Running")
                putExtra(TransferForegroundService.EXTRA_PROGRESS, 75)
            },
            0,
            1
        )
        val nm = context.getSystemService(NotificationManager::class.java)
        assertNotNull(nm.getNotificationChannel(TransferForegroundService.CHANNEL_ID))
        assertNotNull(shadowOf(service).lastForegroundNotification)
        controller.destroy()
    }
}
