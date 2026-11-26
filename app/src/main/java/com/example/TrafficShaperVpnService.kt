package com.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class TrafficShaperVpnService : VpnService() {

    private val vpnLock = Any()

    @Volatile
    private var vpnInterface: ParcelFileDescriptor? = null

    @Volatile
    private var drainThread: Thread? = null

    @Volatile
    private var isRunning = false

    @Volatile
    private var isForegroundStarted = false

    private var controlExecutor: ExecutorService? = null
    private lateinit var settingsManager: SettingsManager

    companion object {
        private const val TAG = "AppDataBlockerVpn"
        private const val CHANNEL_ID = "AppDataBlockerVpnChannel"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.example.START"
        const val ACTION_STOP = "com.example.STOP"
        const val ACTION_REFRESH = "com.example.REFRESH"

        @Volatile
        var isServiceRunning: Boolean = false
            private set
    }

    override fun onCreate() {
        super.onCreate()
        settingsManager = SettingsManager(this)
        controlExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "AppDataBlockerVpnControl").apply { isDaemon = true }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        Log.d(TAG, "onStartCommand with action: $action")

        if (action == ACTION_STOP) {
            stopVpn()
            stopSelf()
            return START_NOT_STICKY
        }

        // Always satisfy Android's startForegroundService() contract before any early exit
        ensureForegroundNotification()

        // Guard against missing/revoked VPN authorization
        if (VpnService.prepare(this) != null) {
            Log.w(TAG, "VPN permission not granted; stopping service.")
            stopVpn()
            stopSelf()
            return START_NOT_STICKY
        }

        startOrRefreshVpn()
        return START_STICKY
    }

    override fun onDestroy() {
        stopVpn()
        controlExecutor?.shutdownNow()
        controlExecutor = null
        super.onDestroy()
    }

    override fun onRevoke() {
        Log.i(TAG, "VPN permission revoked by system or another VPN connected")
        stopVpn()
        stopSelf()
        super.onRevoke()
    }

    private fun ensureForegroundNotification() {
        createNotificationChannel()
        val notification = buildNotification()
        if (!isForegroundStarted) {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isForegroundStarted = true
        } else {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun startOrRefreshVpn() {
        settingsManager.isVpnActive = true
        isRunning = true
        isServiceRunning = true
        ensureForegroundNotification()

        val executor = controlExecutor ?: return
        if (executor.isShutdown) return

        executor.execute {
            if (!isRunning) return@execute
            establishAndSwapTunnel()
        }
    }

    private fun stopVpn() {
        isRunning = false
        isServiceRunning = false
        settingsManager.isVpnActive = false
        settingsManager.isInstalledShieldEnabled = false
        settingsManager.isSystemShieldEnabled = false

        val oldInterface: ParcelFileDescriptor?
        val oldThread: Thread?
        synchronized(vpnLock) {
            oldInterface = vpnInterface
            vpnInterface = null
            oldThread = drainThread
            drainThread = null
        }

        closeQuietly(oldInterface)
        oldThread?.interrupt()

        if (isForegroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForegroundStarted = false
        }
        Log.d(TAG, "VPN stopped completely")
    }

    /**
     * Builds and establishes a fresh local TUN interface before closing the previous one,
     * ensuring seamless rule switches without an unblocked packet leak window.
     */
    private fun establishAndSwapTunnel() {
        var newInterface: ParcelFileDescriptor? = null
        var attempt = 0
        while (isRunning && newInterface == null && attempt < 3) {
            attempt++
            try {
                newInterface = buildVpnInterface()
            } catch (e: Exception) {
                Log.e(TAG, "Error establishing VPN interface (attempt #$attempt)", e)
            }
            if (newInterface == null && isRunning && attempt < 3) {
                try {
                    Thread.sleep(500)
                } catch (_: InterruptedException) {
                    return
                }
            }
        }

        if (!isRunning) {
            closeQuietly(newInterface)
            return
        }

        if (newInterface == null) {
            Log.e(TAG, "Failed to establish VPN interface after 3 attempts. Stopping service.")
            stopVpn()
            stopSelf()
            return
        }

        val oldInterface: ParcelFileDescriptor?
        val oldThread: Thread?
        val nextThread = Thread({ drainPackets(newInterface) }, "AppDataBlockerVpnDrain").apply {
            isDaemon = true
        }

        synchronized(vpnLock) {
            if (!isRunning) {
                closeQuietly(newInterface)
                return
            }
            oldInterface = vpnInterface
            oldThread = drainThread
            vpnInterface = newInterface
            drainThread = nextThread
        }

        nextThread.start()
        closeQuietly(oldInterface)
        oldThread?.interrupt()
    }

    private fun drainPackets(pfd: ParcelFileDescriptor) {
        val buffer = ByteBuffer.allocate(32768)
        try {
            FileInputStream(pfd.fileDescriptor).use { input ->
                while (isRunning && vpnInterface === pfd && !Thread.currentThread().isInterrupted) {
                    val readBytes = try {
                        input.read(buffer.array())
                    } catch (_: IOException) {
                        break
                    }

                    if (readBytes > 0) {
                        // FIREWALL BLACKHOLE:
                        // Discard all packets from blocked apps locally on-device.
                        buffer.clear()
                    } else if (readBytes < 0) {
                        break
                    } else {
                        Thread.sleep(25)
                    }
                }
            }
        } catch (_: InterruptedException) {
            Log.d(TAG, "VPN drain thread interrupted")
        } catch (e: Exception) {
            Log.e(TAG, "Exception in VPN drain loop", e)
        }
    }

    private fun closeQuietly(pfd: ParcelFileDescriptor?) {
        if (pfd == null) return
        try {
            pfd.close()
        } catch (e: IOException) {
            Log.v(TAG, "Error closing VPN interface descriptor", e)
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, TrafficShaperVpnService::class.java).apply {
            action = ACTION_STOP
        }

        val flag = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val stopPendingIntent = PendingIntent.getService(this, 0, stopIntent, flag)

        val sysOn = settingsManager.isSystemShieldEnabled
        val instOn = settingsManager.isInstalledShieldEnabled
        val shieldsText = when {
            sysOn && instOn -> "Installed & System Shields Active"
            instOn -> "Installed Apps Shield Active"
            sysOn -> "System Apps Shield Active"
            else -> "No Shields Active"
        }

        val mainIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val mainPendingIntent = PendingIntent.getActivity(this, 0, mainIntent, flag)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("App Data Blocker Active")
            .setContentText(shieldsText)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(mainPendingIntent)
            .setOngoing(true)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Deactivate Protection",
                stopPendingIntent
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "App Data Blocker Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows App Data Blocker firewall active status"
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildVpnInterface(): ParcelFileDescriptor? {
        val builder = Builder()

        // Configure standard IP routing for IPv4 (strictly local loopback)
        builder.setMtu(1500)
        builder.addAddress("10.0.0.2", 32)
        builder.addRoute("0.0.0.0", 0)
        builder.addDnsServer("10.0.0.1")

        // Configure IPv6 routing to prevent IPv6 bypass leaks
        try {
            builder.addAddress("fd00:1::2", 128)
            builder.addRoute("::", 0)
            builder.addDnsServer("fd00:1::1")
        } catch (e: Exception) {
            Log.w(TAG, "IPv6 address/route configuration skipped: ${e.message}")
        }

        builder.setSession("AppDataBlockerLocalTunnel")

        // Populate apps to route into VPN based on active shields
        val blockedApps = getBlockedAppsList()

        if (blockedApps.isEmpty()) {
            // When no apps are blocked, route only our own offline app package into the TUN.
            // Never leave allowed applications empty, as Android would route ALL apps into the blackhole.
            try {
                builder.addAllowedApplication(packageName)
                Log.d(TAG, "No apps blocked; routing self ($packageName) to keep local VPN idle safely")
            } catch (e: Exception) {
                Log.e(TAG, "Error adding idle self target", e)
            }
        } else {
            for (appPkg in blockedApps) {
                try {
                    builder.addAllowedApplication(appPkg)
                    Log.d(TAG, "Routing app to VPN to block: $appPkg")
                } catch (e: PackageManager.NameNotFoundException) {
                    Log.w(TAG, "Package not found to route: $appPkg", e)
                } catch (e: Exception) {
                    Log.e(TAG, "Error adding package: $appPkg", e)
                }
            }
        }

        val established = builder.establish()
        Log.i(TAG, "VPN Interface established with ${blockedApps.size} blocked applications")
        return established
    }

    /**
     * Identifies which packages should have their internet traffic blocked (routed into VPN).
     */
    private fun getBlockedAppsList(): List<String> {
        val blockedList = mutableListOf<String>()
        val pm = packageManager

        val isSystemShield = settingsManager.isSystemShieldEnabled
        val isInstalledShield = settingsManager.isInstalledShieldEnabled
        val exempted = settingsManager.exemptApps

        val packages = pm.getInstalledPackages(0)
        for (pkgInfo in packages) {
            val appInfo = pkgInfo.applicationInfo ?: continue
            val pkgName = pkgInfo.packageName ?: continue

            // Never block ourselves
            if (pkgName == packageName) continue

            val isSystem = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
            val isCoreSystem = appInfo.uid < 10000 || SettingsManager.isEssentialSystemPackage(pkgName)

            if (exempted.contains(pkgName)) {
                continue // User exempted this app
            }

            if (isSystem) {
                if (isSystemShield && !isCoreSystem) {
                    blockedList.add(pkgName)
                }
            } else {
                if (isInstalledShield) {
                    blockedList.add(pkgName)
                }
            }
        }

        return blockedList
    }
}
