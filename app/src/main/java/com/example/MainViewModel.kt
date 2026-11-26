package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.net.VpnService
import android.os.Build
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext: Context
        get() = getApplication<Application>().applicationContext

    val settingsManager = SettingsManager(application.applicationContext)

    // UI States
    private val _isVpnActive = MutableStateFlow(false)
    val isVpnActive: StateFlow<Boolean> = _isVpnActive.asStateFlow()

    private val _isSystemShieldEnabled = MutableStateFlow(false)
    val isSystemShieldEnabled: StateFlow<Boolean> = _isSystemShieldEnabled.asStateFlow()

    private val _isInstalledShieldEnabled = MutableStateFlow(false)
    val isInstalledShieldEnabled: StateFlow<Boolean> = _isInstalledShieldEnabled.asStateFlow()

    private val _exemptPackages = MutableStateFlow<Set<String>>(emptySet())
    val exemptPackages: StateFlow<Set<String>> = _exemptPackages.asStateFlow()

    private val _isWelcomeCardDismissed = MutableStateFlow(false)
    val isWelcomeCardDismissed: StateFlow<Boolean> = _isWelcomeCardDismissed.asStateFlow()

    private val _isPrivacyNoticeAcknowledged = MutableStateFlow(false)
    val isPrivacyNoticeAcknowledged: StateFlow<Boolean> = _isPrivacyNoticeAcknowledged.asStateFlow()

    private val _appsList = MutableStateFlow<List<AppInfo>>(emptyList())
    val appsList: StateFlow<List<AppInfo>> = _appsList.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    private val _realtimeDownloadSpeed = MutableStateFlow(0L)
    val realtimeDownloadSpeed: StateFlow<Long> = _realtimeDownloadSpeed.asStateFlow()

    private val _realtimeUploadSpeed = MutableStateFlow(0L)
    val realtimeUploadSpeed: StateFlow<Long> = _realtimeUploadSpeed.asStateFlow()

    // Event flow for user messages (e.g. limit reached or VPN inactive hint)
    private val _userMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val userMessage: SharedFlow<String> = _userMessage.asSharedFlow()

    private var speedMonitorJob: Job? = null
    private var refreshAppsJob: Job? = null

    // Preference change listener to keep UI in sync if changed by Service or notification action
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            SettingsManager.KEY_VPN_ACTIVE -> {
                val active = settingsManager.isVpnActive
                if (_isVpnActive.value != active) {
                    _isVpnActive.value = active
                    if (active) startSpeedMonitor() else stopSpeedMonitor()
                    recomputeAppStatuses()
                }
            }
            SettingsManager.KEY_SYSTEM_SHIELD -> {
                val enabled = settingsManager.isSystemShieldEnabled
                if (_isSystemShieldEnabled.value != enabled) {
                    _isSystemShieldEnabled.value = enabled
                    recomputeAppStatuses()
                }
            }
            SettingsManager.KEY_INSTALLED_SHIELD -> {
                val enabled = settingsManager.isInstalledShieldEnabled
                if (_isInstalledShieldEnabled.value != enabled) {
                    _isInstalledShieldEnabled.value = enabled
                    recomputeAppStatuses()
                }
            }
            SettingsManager.KEY_EXEMPT_APPS -> {
                val updated = settingsManager.exemptApps
                if (_exemptPackages.value != updated) {
                    _exemptPackages.value = updated
                    recomputeAppStatuses()
                }
            }
        }
    }

    init {
        syncLiveVpnState()
        _exemptPackages.value = settingsManager.exemptApps
        _isWelcomeCardDismissed.value = settingsManager.isWelcomeCardDismissed
        _isPrivacyNoticeAcknowledged.value = settingsManager.isPrivacyNoticeAcknowledged

        settingsManager.registerListener(prefListener)
        refreshAppsList(showSpinner = true)
    }

    override fun onCleared() {
        settingsManager.unregisterListener(prefListener)
        stopSpeedMonitor()
        refreshAppsJob?.cancel()
        super.onCleared()
    }

    /**
     * Reconciles UI and preferences with the actual in-process VPN service state
     * and quietly refreshes the installed packages list when returning to the app.
     */
    fun syncOnResume() {
        syncLiveVpnState()
        refreshAppsList(showSpinner = _appsList.value.isEmpty())
    }

    private fun syncLiveVpnState() {
        val active = settingsManager.isVpnActive && TrafficShaperVpnService.isServiceRunning
        _isVpnActive.value = active
        if (active) {
            _isSystemShieldEnabled.value = settingsManager.isSystemShieldEnabled
            _isInstalledShieldEnabled.value = settingsManager.isInstalledShieldEnabled
            if (speedMonitorJob == null || speedMonitorJob?.isActive != true) {
                startSpeedMonitor()
            }
        } else {
            if (settingsManager.isVpnActive) {
                settingsManager.isVpnActive = false
            }
            if (!_isVpnActive.value && settingsManager.isSystemShieldEnabled && !TrafficShaperVpnService.isServiceRunning) {
                // Keep shields OFF whenever VPN was externally stopped/killed
                _isSystemShieldEnabled.value = false
                settingsManager.isSystemShieldEnabled = false
            }
            if (!_isVpnActive.value && settingsManager.isInstalledShieldEnabled && !TrafficShaperVpnService.isServiceRunning) {
                _isInstalledShieldEnabled.value = false
                settingsManager.isInstalledShieldEnabled = false
            }
            stopSpeedMonitor()
        }
        recomputeAppStatuses()
    }

    companion object {
        internal fun evaluateBlocked(
            pkgName: String,
            isSystem: Boolean,
            uid: Int,
            isExempted: Boolean,
            vpnActive: Boolean,
            sysShield: Boolean,
            instShield: Boolean
        ): Boolean {
            if (!vpnActive || isExempted) return false
            return if (isSystem) {
                sysShield && uid >= 10000 && !SettingsManager.isEssentialSystemPackage(pkgName)
            } else {
                instShield
            }
        }

        internal fun pruneUninstalledExemptions(
            exemptPackages: Set<String>,
            installedPackages: Set<String>
        ): Set<String> {
            if (installedPackages.isEmpty()) return exemptPackages
            return exemptPackages.filterTo(LinkedHashSet()) { it in installedPackages }
        }
    }

    /**
     * Recomputes exemption & blocked flags in memory instantly without rescanning PackageManager.
     */
    private fun recomputeAppStatuses() {
        val currentList = _appsList.value
        if (currentList.isEmpty()) return

        val vpnActive = _isVpnActive.value
        val exempts = _exemptPackages.value
        val sysShield = _isSystemShieldEnabled.value
        val instShield = _isInstalledShieldEnabled.value

        _appsList.value = currentList.map { app ->
            val isExempted = exempts.contains(app.packageName)
            val isBlocked = evaluateBlocked(
                pkgName = app.packageName,
                isSystem = app.isSystem,
                uid = app.uid,
                isExempted = isExempted,
                vpnActive = vpnActive,
                sysShield = sysShield,
                instShield = instShield
            )
            if (app.isExempted == isExempted && app.isBlocked == isBlocked) {
                app
            } else {
                app.copy(isExempted = isExempted, isBlocked = isBlocked)
            }
        }
    }

    /**
     * Refreshes the package list from PackageManager, prunes uninstalled exemptions,
     * categorizes into System/User, and updates block status.
     */
    fun refreshAppsList(showSpinner: Boolean = false) {
        refreshAppsJob?.cancel()
        refreshAppsJob = viewModelScope.launch(Dispatchers.IO) {
            if (showSpinner) {
                _isLoadingApps.value = true
            }
            try {
                val pm = appContext.packageManager
                val ownPackage = appContext.packageName
                val packages = pm.getInstalledPackages(0)

                val installedPkgNames = packages.mapNotNullTo(HashSet()) { pkg ->
                    val pkgName = pkg.packageName
                    if (pkg.applicationInfo != null && pkgName != ownPackage) {
                        pkgName
                    } else {
                        null
                    }
                }

                // Prune uninstalled packages from Data Allowed Apps so quota stays accurate
                val currentExempts = _exemptPackages.value
                val prunedExempts = pruneUninstalledExemptions(currentExempts, installedPkgNames)
                if (prunedExempts.size != currentExempts.size) {
                    _exemptPackages.value = prunedExempts
                    settingsManager.exemptApps = prunedExempts
                }

                val vpnActive = _isVpnActive.value
                val sysShield = _isSystemShieldEnabled.value
                val instShield = _isInstalledShieldEnabled.value

                val appInfos = packages.mapNotNull { pkgInfo ->
                    val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
                    val pkgName = pkgInfo.packageName ?: return@mapNotNull null

                    // Skip our own app
                    if (pkgName == ownPackage) return@mapNotNull null

                    val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    val isExempted = prunedExempts.contains(pkgName)
                    val uid = appInfo.uid

                    val isBlocked = evaluateBlocked(
                        pkgName = pkgName,
                        isSystem = isSystem,
                        uid = uid,
                        isExempted = isExempted,
                        vpnActive = vpnActive,
                        sysShield = sysShield,
                        instShield = instShield
                    )

                    val appName = pm.getApplicationLabel(appInfo).toString()
                    val icon = try {
                        pm.getApplicationIcon(appInfo)
                    } catch (e: Exception) {
                        null
                    }

                    AppInfo(
                        packageName = pkgName,
                        appName = appName,
                        icon = icon,
                        isSystem = isSystem,
                        isExempted = isExempted,
                        isBlocked = isBlocked,
                        uid = uid
                    )
                }.sortedBy { it.appName.lowercase() }

                _appsList.value = appInfos
            } catch (e: Exception) {
                Log.e("MainViewModel", "Error fetching packages", e)
            } finally {
                _isLoadingApps.value = false
            }
        }
    }

    // Settings modifiers
    fun toggleVpnState(active: Boolean) {
        if (active) {
            if (VpnService.prepare(appContext) != null) {
                _userMessage.tryEmit("Please allow local VPN permission to enable blocking.")
                return
            }
            if (!_isInstalledShieldEnabled.value) {
                // Auto-enable Installed Apps shield whenever App Data Blocking is enabled
                _isInstalledShieldEnabled.value = true
                settingsManager.isInstalledShieldEnabled = true
            }
        } else {
            // Reset both shields to OFF when App Data Blocking is disabled
            _isInstalledShieldEnabled.value = false
            _isSystemShieldEnabled.value = false
            settingsManager.isInstalledShieldEnabled = false
            settingsManager.isSystemShieldEnabled = false
        }

        _isVpnActive.value = active
        settingsManager.isVpnActive = active

        val intent = Intent(appContext, TrafficShaperVpnService::class.java).apply {
            action = if (active) TrafficShaperVpnService.ACTION_START else TrafficShaperVpnService.ACTION_STOP
        }

        try {
            if (active) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appContext.startForegroundService(intent)
                } else {
                    appContext.startService(intent)
                }
                startSpeedMonitor()
            } else {
                if (TrafficShaperVpnService.isServiceRunning) {
                    appContext.startService(intent)
                }
                stopSpeedMonitor()
            }
        } catch (e: Exception) {
            Log.e("MainViewModel", "Failed to transition VPN state", e)
            // Roll back state if start failed
            _isVpnActive.value = false
            _isInstalledShieldEnabled.value = false
            _isSystemShieldEnabled.value = false
            settingsManager.isVpnActive = false
            settingsManager.isInstalledShieldEnabled = false
            settingsManager.isSystemShieldEnabled = false
            stopSpeedMonitor()
            _userMessage.tryEmit("Could not start local VPN service. Please try again.")
        }

        recomputeAppStatuses()
    }

    fun toggleSystemShield() {
        val newVal = !_isSystemShieldEnabled.value
        _isSystemShieldEnabled.value = newVal
        settingsManager.isSystemShieldEnabled = newVal
        if (newVal && !_isVpnActive.value) {
            _userMessage.tryEmit("Tap 'Enable App Data Blocking' above to activate blocking.")
        }
        triggerVpnRefresh()
        recomputeAppStatuses()
    }

    fun toggleInstalledShield() {
        val newVal = !_isInstalledShieldEnabled.value
        _isInstalledShieldEnabled.value = newVal
        settingsManager.isInstalledShieldEnabled = newVal
        if (newVal && !_isVpnActive.value) {
            _userMessage.tryEmit("Tap 'Enable App Data Blocking' above to activate blocking.")
        }
        triggerVpnRefresh()
        recomputeAppStatuses()
    }

    fun toggleAppExemption(packageName: String) {
        val current = _exemptPackages.value.toMutableSet()
        if (current.contains(packageName)) {
            current.remove(packageName)
            settingsManager.removeExemptApp(packageName)
        } else {
            if (current.size >= SettingsManager.MAX_EXEMPT_APPS) {
                _userMessage.tryEmit("Data Allowed Apps limit reached (${SettingsManager.MAX_EXEMPT_APPS} apps). Remove an existing app first.")
                return
            }
            current.add(packageName)
            settingsManager.addExemptApp(packageName)
        }
        _exemptPackages.value = current
        triggerVpnRefresh()
        recomputeAppStatuses()
    }

    fun dismissWelcomeCard() {
        _isWelcomeCardDismissed.value = true
        settingsManager.isWelcomeCardDismissed = true
    }

    fun resetWelcomeCard() {
        _isWelcomeCardDismissed.value = false
        settingsManager.isWelcomeCardDismissed = false
    }

    fun acknowledgePrivacyNotice() {
        _isPrivacyNoticeAcknowledged.value = true
        settingsManager.isPrivacyNoticeAcknowledged = true
    }

    private fun triggerVpnRefresh() {
        if (_isVpnActive.value && TrafficShaperVpnService.isServiceRunning) {
            val intent = Intent(appContext, TrafficShaperVpnService::class.java).apply {
                action = TrafficShaperVpnService.ACTION_REFRESH
            }
            try {
                appContext.startService(intent)
            } catch (e: Exception) {
                Log.e("MainViewModel", "Failed to refresh VPN service", e)
            }
        }
    }

    private fun startSpeedMonitor() {
        speedMonitorJob?.cancel()
        speedMonitorJob = viewModelScope.launch(Dispatchers.IO) {
            var lastRxBytes = android.net.TrafficStats.getTotalRxBytes()
            var lastTxBytes = android.net.TrafficStats.getTotalTxBytes()
            var lastTime = System.currentTimeMillis()

            if (lastRxBytes == android.net.TrafficStats.UNSUPPORTED.toLong()) {
                lastRxBytes = 0L
            }
            if (lastTxBytes == android.net.TrafficStats.UNSUPPORTED.toLong()) {
                lastTxBytes = 0L
            }

            while (isActive) {
                delay(1000)
                val currentTime = System.currentTimeMillis()
                val currentRxBytes = android.net.TrafficStats.getTotalRxBytes()
                val currentTxBytes = android.net.TrafficStats.getTotalTxBytes()

                val timeDiffSec = (currentTime - lastTime) / 1000.0
                if (timeDiffSec > 0 && currentRxBytes != android.net.TrafficStats.UNSUPPORTED.toLong() && currentTxBytes != android.net.TrafficStats.UNSUPPORTED.toLong()) {
                    val rxDiff = if (currentRxBytes >= lastRxBytes) currentRxBytes - lastRxBytes else 0L
                    val txDiff = if (currentTxBytes >= lastTxBytes) currentTxBytes - lastTxBytes else 0L

                    _realtimeDownloadSpeed.value = (rxDiff / timeDiffSec).toLong()
                    _realtimeUploadSpeed.value = (txDiff / timeDiffSec).toLong()

                    lastRxBytes = currentRxBytes
                    lastTxBytes = currentTxBytes
                }
                lastTime = currentTime
            }
        }
    }

    private fun stopSpeedMonitor() {
        speedMonitorJob?.cancel()
        speedMonitorJob = null
        _realtimeDownloadSpeed.value = 0L
        _realtimeUploadSpeed.value = 0L
    }
}
