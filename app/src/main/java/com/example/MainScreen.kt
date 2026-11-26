package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.drawBehind
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BodyFontFamily
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElectricCyanSoft
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.SapphireContainer
import com.example.ui.theme.SlateTextDisabled
import com.example.ui.theme.SlateTextPrimary
import com.example.ui.theme.SlateTextSecondary
import androidx.compose.material.icons.automirrored.filled.*

// Obsidian Security UI Color Palette
val CyberDarkBg = ObsidianBg
val CyberCardBg = ObsidianSurface
val CyberCyan = ElectricCyan
val CyberGreen = EmeraldSafe
val CyberRed = CoralAlert
val CyberOrange = AmberWarn
val CyberTextSecondary = SlateTextSecondary
val CyberTextDisabled = SlateTextDisabled
val ImmersiveBorder = ObsidianBorder
val ImmersiveActiveBlue = SapphireContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val isVpnActive by viewModel.isVpnActive.collectAsStateWithLifecycle()
    val isSystemShieldEnabled by viewModel.isSystemShieldEnabled.collectAsStateWithLifecycle()
    val isInstalledShieldEnabled by viewModel.isInstalledShieldEnabled.collectAsStateWithLifecycle()
    val exemptPackages by viewModel.exemptPackages.collectAsStateWithLifecycle()
    val appsList by viewModel.appsList.collectAsStateWithLifecycle()
    val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()

    val realtimeDownloadSpeed by viewModel.realtimeDownloadSpeed.collectAsStateWithLifecycle()
    val realtimeUploadSpeed by viewModel.realtimeUploadSpeed.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedTab by remember { mutableStateOf(0) } // 0 = User Apps, 1 = System Apps
    var showExemptionRosterDialog by remember { mutableStateOf(false) }
    var showAboutDeveloperDialog by remember { mutableStateOf(false) }
    var showHowToUseDialog by remember { mutableStateOf(false) }
    var showPrivacyPolicyDialog by remember { mutableStateOf(false) }
    val isWelcomeCardDismissed by viewModel.isWelcomeCardDismissed.collectAsStateWithLifecycle()
    val isPrivacyNoticeAcknowledged by viewModel.isPrivacyNoticeAcknowledged.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val installedAppsCount = remember(appsList) { appsList.count { !it.isSystem } }
    val systemAppsCount = remember(appsList) { appsList.count { it.isSystem } }
    val filteredApps = remember(appsList, selectedTab, searchQuery) {
        appsList.filter { app ->
            val matchesTab = if (selectedTab == 0) !app.isSystem else app.isSystem
            val matchesSearch = searchQuery.isBlank() ||
                app.appName.contains(searchQuery, ignoreCase = true) ||
                app.packageName.contains(searchQuery, ignoreCase = true)
            matchesTab && matchesSearch
        }
    }

    // Sync live VPN state & installed apps list whenever returning to the app
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.syncOnResume()
    }

    // Collect user messages from ViewModel (such as exemption limit reached)
    LaunchedEffect(Unit) {
        viewModel.userMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Runtime permission launcher for notifications on Android 13+
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { /* User granted or denied notification permission */ }
    )

    LaunchedEffect(isPrivacyNoticeAcknowledged) {
        if (isPrivacyNoticeAcknowledged && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val hasPermission = androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!hasPermission) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Launcher for VPN authorization intent
    val vpnPrepareLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
        onResult = { result ->
            if (result.resultCode == android.app.Activity.RESULT_OK) {
                viewModel.toggleVpnState(true)
            }
        }
    )

    fun handleVpnToggle(active: Boolean) {
        if (active) {
            try {
                val vpnIntent = VpnService.prepare(context)
                if (vpnIntent != null) {
                    vpnPrepareLauncher.launch(vpnIntent)
                } else {
                    viewModel.toggleVpnState(true)
                }
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    "Unable to request local VPN permission on this device.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        } else {
            viewModel.toggleVpnState(false)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column(modifier = Modifier.background(CyberDarkBg)) {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                if (isVpnActive) CyberGreen.copy(alpha = 0.22f) else SapphireContainer,
                                                if (isVpnActive) CyberCyan.copy(alpha = 0.16f) else ObsidianSurfaceElevated
                                            )
                                        )
                                    )
                                    .border(
                                        1.dp,
                                        if (isVpnActive) CyberGreen.copy(alpha = 0.45f) else CyberCyan.copy(alpha = 0.35f),
                                        RoundedCornerShape(10.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Security,
                                    contentDescription = "App Data Blocker Logo",
                                    tint = if (isVpnActive) CyberGreen else CyberCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "App Data Blocker",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = DisplayFontFamily,
                                letterSpacing = (-0.2).sp,
                                color = SlateTextPrimary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showPrivacyPolicyDialog = true },
                            modifier = Modifier.testTag("top_bar_privacy_policy_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Policy,
                                contentDescription = "Privacy Policy",
                                tint = CyberTextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Switch(
                            checked = isVpnActive,
                            onCheckedChange = { handleVpnToggle(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianBg,
                                checkedTrackColor = CyberGreen,
                                checkedBorderColor = CyberGreen,
                                uncheckedThumbColor = SlateTextSecondary,
                                uncheckedTrackColor = ObsidianSurfaceElevated,
                                uncheckedBorderColor = ImmersiveBorder
                            ),
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .testTag("global_vpn_switch")
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = CyberDarkBg,
                        titleContentColor = SlateTextPrimary
                    )
                )
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = ImmersiveBorder.copy(alpha = 0.7f)
                )
            }
        },
        containerColor = CyberDarkBg
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(CyberDarkBg),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(
                visible = isVpnActive,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    color = ObsidianSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.5.dp, CyberGreen.copy(alpha = 0.28f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(CyberGreen)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "LIVE TRAFFIC",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MonoFontFamily,
                                letterSpacing = 0.8.sp,
                                color = SlateTextPrimary
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.ArrowDownward,
                                contentDescription = "Download",
                                tint = CyberGreen,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = formatTrafficSpeed(realtimeDownloadSpeed),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MonoFontFamily,
                                color = CyberGreen
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Icon(
                                imageVector = Icons.Filled.ArrowUpward,
                                contentDescription = "Upload",
                                tint = CyberCyan,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = formatTrafficSpeed(realtimeUploadSpeed),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MonoFontFamily,
                                color = CyberCyan
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(top = 14.dp, bottom = 28.dp)
            ) {
                // Hero Firewall Status Card
                item {
                    ProtectionDashboardCard(
                        isVpnActive = isVpnActive,
                        isSystemShieldEnabled = isSystemShieldEnabled,
                        isInstalledShieldEnabled = isInstalledShieldEnabled,
                        realtimeDlSpeed = realtimeDownloadSpeed,
                        realtimeUlSpeed = realtimeUploadSpeed,
                        onToggleVpn = { handleVpnToggle(it) }
                    )
                }

                // First-Time Welcome Card (Dismissible)
                item {
                    AnimatedVisibility(
                        visible = !isWelcomeCardDismissed,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        FirstTimeWelcomeCard(
                            onViewGuide = { showHowToUseDialog = true },
                            onDismiss = { viewModel.dismissWelcomeCard() }
                        )
                    }
                }

                // Dual Shields Firewall Control
                item {
                    DualShieldsSection(
                        isVpnActive = isVpnActive,
                        isSystemShieldEnabled = isSystemShieldEnabled,
                        isInstalledShieldEnabled = isInstalledShieldEnabled,
                        installedAppsCount = installedAppsCount,
                        systemAppsCount = systemAppsCount,
                        onToggleSystemShield = { viewModel.toggleSystemShield() },
                        onToggleInstalledShield = { viewModel.toggleInstalledShield() }
                    )
                }

                // Whitelisted Apps Overview
                item {
                    AppWhitelistCounterCard(
                        exemptCount = exemptPackages.size,
                        onClick = { showExemptionRosterDialog = true }
                    )
                }

                // How to Use Guide Dashboard Card
                item {
                    HowToUseDashboardCard(
                        onClick = { showHowToUseDialog = true }
                    )
                }

                // About Developer & Support Banner
                item {
                    DeveloperSupportBannerCard(
                        onClick = { showAboutDeveloperDialog = true }
                    )
                }

                // Apps List Tabs & Search Bar
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(14.dp)
                                        .clip(CircleShape)
                                        .background(CyberCyan)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "APPLICATION RULES",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp,
                                    fontFamily = MonoFontFamily,
                                    color = SlateTextPrimary
                                )
                            }
                            Text(
                                text = "${appsList.size} APPS",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MonoFontFamily,
                                color = CyberTextSecondary
                            )
                        }

                        SearchBarField(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it }
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        AppTypeTabs(
                            selectedTab = selectedTab,
                            onTabSelected = { selectedTab = it },
                            userAppsCount = installedAppsCount,
                            systemAppsCount = systemAppsCount
                        )
                    }
                }

                // List of filtered apps

                if (isLoadingApps) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = CyberCyan,
                                strokeWidth = 2.5.dp
                            )
                        }
                    }
                } else if (filteredApps.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = CyberCardBg),
                            border = BorderStroke(1.dp, ImmersiveBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SearchOff,
                                    contentDescription = "No results",
                                    tint = CyberTextSecondary,
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "No matching applications",
                                    color = SlateTextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = DisplayFontFamily
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Try a different app name or package ID",
                                    color = CyberTextSecondary,
                                    fontSize = 12.sp,
                                    fontFamily = BodyFontFamily
                                )
                            }
                        }
                    }
                } else {
                    items(filteredApps, key = { it.packageName }) { appInfo ->
                        AppListItemRow(
                            appInfo = appInfo,
                            exemptCount = exemptPackages.size,
                            onExemptToggled = { viewModel.toggleAppExemption(appInfo.packageName) }
                        )
                    }
                }
            }
        }
    }

    ExemptionRosterDialog(
        isOpen = showExemptionRosterDialog,
        onDismiss = { showExemptionRosterDialog = false },
        appsList = appsList,
        exemptPackages = exemptPackages,
        onToggleExemption = { viewModel.toggleAppExemption(it) }
    )

    AboutDeveloperDialog(
        isOpen = showAboutDeveloperDialog,
        onDismiss = { showAboutDeveloperDialog = false },
        onOpenPrivacyPolicy = { showPrivacyPolicyDialog = true }
    )

    HowToUseDialog(
        isOpen = showHowToUseDialog,
        onDismiss = { showHowToUseDialog = false }
    )

    PrivacyPolicyDialog(
        isOpen = showPrivacyPolicyDialog,
        onDismiss = { showPrivacyPolicyDialog = false }
    )

    LocalPrivacyNoticeDialog(
        isOpen = !isPrivacyNoticeAcknowledged,
        onContinue = { viewModel.acknowledgePrivacyNotice() }
    )
}

fun formatTrafficSpeed(bytesPerSec: Long): String {
    return when {
        bytesPerSec >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB/s", bytesPerSec / (1024.0 * 1024.0))
        bytesPerSec >= 1024 -> String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
        else -> "$bytesPerSec B/s"
    }
}

@Composable
fun ProtectionDashboardCard(
    isVpnActive: Boolean,
    isSystemShieldEnabled: Boolean,
    isInstalledShieldEnabled: Boolean,
    realtimeDlSpeed: Long,
    realtimeUlSpeed: Long,
    onToggleVpn: (Boolean) -> Unit
) {
    val neitherShieldActive = isVpnActive && !isSystemShieldEnabled && !isInstalledShieldEnabled
    val targetAccent = when {
        neitherShieldActive -> CyberOrange
        isVpnActive -> CyberGreen
        else -> CyberRed
    }
    val accentColor by animateColorAsState(targetValue = targetAccent, label = "heroAccent")

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = CyberCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        accentColor.copy(alpha = 0.45f),
                        ImmersiveBorder
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.16f),
                                Color.Transparent
                            ),
                            center = Offset(size.width / 2f, size.height * 0.28f),
                            radius = size.width * 0.72f
                        )
                    )
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Status Pill Badge
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.12f))
                        .border(1.dp, accentColor.copy(alpha = 0.35f), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            neitherShieldActive -> "BLOCKING ON • NO SHIELDS"
                            isVpnActive -> "INTERNET BLOCKING IS ON"
                            else -> "INTERNET BLOCKING IS OFF"
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MonoFontFamily,
                        letterSpacing = 0.8.sp,
                        color = accentColor
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Concentric Glowing Shield Emblem
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.08f))
                        .border(1.dp, accentColor.copy(alpha = 0.25f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                neitherShieldActive -> Icons.Filled.WarningAmber
                                isVpnActive -> Icons.Filled.Shield
                                else -> Icons.Filled.ShieldMoon
                            },
                            contentDescription = "Protection Status",
                            tint = accentColor,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = when {
                        neitherShieldActive -> "No Shields Active"
                        isVpnActive -> "Protection Active"
                        else -> "Firewall Disabled"
                    },
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = DisplayFontFamily,
                    color = SlateTextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = when {
                        neitherShieldActive -> "Turn on Installed Apps or System Apps below to start blocking."
                        isVpnActive -> "Blocked apps cannot use Wi-Fi or mobile data in the background."
                        else -> "Tap below to block background app data locally on your phone."
                    },
                    fontSize = 12.sp,
                    fontFamily = BodyFontFamily,
                    color = if (neitherShieldActive) CyberOrange else CyberTextSecondary,
                    textAlign = TextAlign.Center,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                Spacer(modifier = Modifier.height(18.dp))

                // Direct One-Tap Action Button
                Button(
                    onClick = { onToggleVpn(!isVpnActive) },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isVpnActive) ObsidianSurfaceElevated else CyberCyan,
                        contentColor = if (isVpnActive) SlateTextPrimary else ObsidianBg
                    ),
                    border = if (isVpnActive) BorderStroke(1.dp, ImmersiveBorder) else null,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("hero_vpn_toggle_button")
                ) {
                    Icon(
                        imageVector = if (isVpnActive) Icons.Filled.PowerSettingsNew else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = if (isVpnActive) CyberRed else ObsidianBg,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isVpnActive) "Disable App Data Blocking" else "Enable App Data Blocking",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = DisplayFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isVpnActive) {
                    Spacer(modifier = Modifier.height(16.dp))

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianBg.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, ImmersiveBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp, horizontal = 12.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.ArrowDownward,
                                        contentDescription = "Download Traffic",
                                        tint = CyberGreen,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "DOWNLOAD",
                                        fontSize = 10.sp,
                                        fontFamily = MonoFontFamily,
                                        color = CyberTextSecondary
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = formatTrafficSpeed(realtimeDlSpeed),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MonoFontFamily,
                                    color = CyberGreen
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(30.dp)
                                    .background(ImmersiveBorder)
                            )

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.ArrowUpward,
                                        contentDescription = "Upload Traffic",
                                        tint = CyberCyan,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "UPLOAD",
                                        fontSize = 10.sp,
                                        fontFamily = MonoFontFamily,
                                        color = CyberTextSecondary
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = formatTrafficSpeed(realtimeUlSpeed),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MonoFontFamily,
                                    color = CyberCyan
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DualShieldsSection(
    isVpnActive: Boolean,
    isSystemShieldEnabled: Boolean,
    isInstalledShieldEnabled: Boolean,
    installedAppsCount: Int,
    systemAppsCount: Int,
    onToggleSystemShield: () -> Unit,
    onToggleInstalledShield: () -> Unit
) {
    val activeShieldCount = (if (isSystemShieldEnabled) 1 else 0) + (if (isInstalledShieldEnabled) 1 else 0)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(14.dp)
                        .clip(CircleShape)
                        .background(CyberCyan)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "DUAL-SHIELD FIREWALL",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    fontFamily = MonoFontFamily,
                    color = SlateTextPrimary
                )
            }
            Text(
                text = when {
                    activeShieldCount > 0 && isVpnActive -> "$activeShieldCount/2 BLOCKING"
                    activeShieldCount > 0 -> "$activeShieldCount/2 ARMED"
                    else -> "OPEN"
                },
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = MonoFontFamily,
                color = when {
                    activeShieldCount > 0 && isVpnActive -> CyberGreen
                    activeShieldCount > 0 -> CyberOrange
                    else -> CyberTextSecondary
                }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Installed Apps first (left)
            ShieldCard(
                title = "Installed Apps",
                subtitle = "Downloaded apps & games",
                appCount = installedAppsCount,
                icon = Icons.Filled.AppSettingsAlt,
                isEnabled = isInstalledShieldEnabled,
                isVpnActive = isVpnActive,
                accentColor = CyberOrange,
                onToggle = onToggleInstalledShield,
                modifier = Modifier
                    .weight(1f)
                    .testTag("installed_shield_card")
            )

            // System Apps second (right)
            ShieldCard(
                title = "System Apps",
                subtitle = "Pre-installed phone apps",
                appCount = systemAppsCount,
                icon = Icons.Filled.Dns,
                isEnabled = isSystemShieldEnabled,
                isVpnActive = isVpnActive,
                accentColor = CyberRed,
                onToggle = onToggleSystemShield,
                modifier = Modifier
                    .weight(1f)
                    .testTag("system_shield_card")
            )
        }
    }
}

@Composable
fun ShieldCard(
    title: String,
    subtitle: String,
    appCount: Int,
    icon: ImageVector,
    isEnabled: Boolean,
    isVpnActive: Boolean,
    accentColor: Color,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor by animateColorAsState(
        targetValue = if (isEnabled) accentColor.copy(alpha = 0.55f) else ImmersiveBorder,
        label = "shieldBorder"
    )
    val statusLabel = when {
        isEnabled && isVpnActive -> "Blocking"
        isEnabled -> "Armed"
        else -> "Open"
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CyberCardBg),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(18.dp))
            .clickable(onClick = onToggle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (isEnabled) {
                        Brush.verticalGradient(
                            listOf(accentColor.copy(alpha = 0.13f), Color.Transparent)
                        )
                    } else {
                        SolidColor(Color.Transparent)
                    }
                )
                .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.Start
        ) {
            // Compact Top Row: Icon left + Switch right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            if (isEnabled) accentColor.copy(alpha = 0.18f) else ObsidianSurfaceElevated
                        )
                        .border(
                            1.dp,
                            if (isEnabled) accentColor.copy(alpha = 0.4f) else ImmersiveBorder,
                            RoundedCornerShape(11.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = if (isEnabled) accentColor else CyberTextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Switch(
                    checked = isEnabled,
                    onCheckedChange = { onToggle() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianBg,
                        checkedTrackColor = accentColor,
                        checkedBorderColor = accentColor,
                        uncheckedThumbColor = CyberTextSecondary,
                        uncheckedTrackColor = ObsidianBg,
                        uncheckedBorderColor = ImmersiveBorder
                    ),
                    modifier = Modifier.scale(0.88f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = DisplayFontFamily,
                color = SlateTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = subtitle,
                fontSize = 11.sp,
                fontFamily = BodyFontFamily,
                color = CyberTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Compact Live Count + Status Pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (isEnabled) accentColor.copy(alpha = 0.14f) else ObsidianSurfaceElevated
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (isEnabled) accentColor else CyberTextSecondary)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "$appCount apps • $statusLabel",
                    fontSize = 10.sp,
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = if (isEnabled) accentColor else CyberTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// Simple extension helper to scale switches or components slightly
fun Modifier.scale(scale: Float): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(
            (placeable.width * scale).toInt(),
            (placeable.height * scale).toInt()
        ) {
            placeable.placeRelativeWithLayer(0, 0) {
                scaleX = scale
                scaleY = scale
            }
        }
    }
)

@Composable
fun AppWhitelistCounterCard(exemptCount: Int, onClick: () -> Unit) {
    val isFull = exemptCount >= SettingsManager.MAX_EXEMPT_APPS
    val quotaProgress = (exemptCount.toFloat() / SettingsManager.MAX_EXEMPT_APPS).coerceIn(0f, 1f)

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CyberCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(BorderStroke(1.dp, ImmersiveBorder), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("exemption_roster_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(SapphireContainer)
                        .border(1.dp, CyberCyan.copy(alpha = 0.3f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = "Data Allowed Apps",
                        tint = CyberCyan,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Data Allowed Apps",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = DisplayFontFamily,
                        color = SlateTextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Always keep internet ON for these apps",
                        fontSize = 12.sp,
                        fontFamily = BodyFontFamily,
                        color = CyberTextSecondary,
                        lineHeight = 16.sp
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianSurfaceElevated)
                        .border(1.dp, ImmersiveBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "$exemptCount/${SettingsManager.MAX_EXEMPT_APPS}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MonoFontFamily,
                        color = if (isFull) CyberRed else CyberCyan
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = "Manage Data Allowed Apps",
                        tint = CyberTextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Subtle quota bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(ObsidianSurfaceElevated)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(quotaProgress)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(if (isFull) CyberRed else CyberCyan)
                )
            }
        }
    }
}

@Composable
fun SearchBarField(
    query: String,
    onQueryChange: (String) -> Unit
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = {
            Text(
                "Search apps by name or package...",
                color = CyberTextSecondary,
                fontSize = 13.sp,
                fontFamily = BodyFontFamily
            )
        },
        leadingIcon = {
            Icon(
                Icons.Filled.Search,
                contentDescription = "Search",
                tint = CyberCyan,
                modifier = Modifier.size(20.dp)
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Filled.Clear, contentDescription = "Clear", tint = CyberTextSecondary)
                }
            }
        },
        singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(
            fontFamily = BodyFontFamily,
            fontSize = 14.sp,
            color = SlateTextPrimary
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = SlateTextPrimary,
            unfocusedTextColor = SlateTextPrimary,
            focusedContainerColor = CyberCardBg,
            unfocusedContainerColor = CyberCardBg,
            focusedBorderColor = CyberCyan.copy(alpha = 0.7f),
            unfocusedBorderColor = ImmersiveBorder
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("app_search_field")
    )
}

@Composable
fun AppTypeTabs(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    userAppsCount: Int,
    systemAppsCount: Int
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CyberCardBg,
        border = BorderStroke(1.dp, ImmersiveBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SegmentedTabPill(
                label = "Installed",
                count = userAppsCount,
                selected = selectedTab == 0,
                onClick = { onTabSelected(0) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("tab_installed_apps")
            )
            SegmentedTabPill(
                label = "System",
                count = systemAppsCount,
                selected = selectedTab == 1,
                onClick = { onTabSelected(1) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("tab_system_apps")
            )
        }
    }
}

@Composable
private fun SegmentedTabPill(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) SapphireContainer else Color.Transparent,
        label = "tabBg"
    )
    Row(
        modifier = modifier
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .then(
                if (selected) Modifier.border(1.dp, CyberCyan.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontFamily = DisplayFontFamily,
            color = if (selected) ElectricCyanSoft else CyberTextSecondary
        )
        Spacer(modifier = Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (selected) CyberCyan.copy(alpha = 0.22f) else ObsidianSurfaceElevated)
                .padding(horizontal = 7.dp, vertical = 2.dp)
        ) {
            Text(
                text = count.toString(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = MonoFontFamily,
                color = if (selected) CyberCyan else CyberTextSecondary
            )
        }
    }
}

@Composable
fun AppListItemRow(
    appInfo: AppInfo,
    exemptCount: Int,
    onExemptToggled: () -> Unit
) {
    val isLimitReached = exemptCount >= SettingsManager.MAX_EXEMPT_APPS
    val isOptionDisabled = isLimitReached && !appInfo.isExempted

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CyberCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(
                BorderStroke(
                    1.dp,
                    when {
                        appInfo.isExempted -> CyberGreen.copy(alpha = 0.38f)
                        appInfo.isBlocked -> CyberRed.copy(alpha = 0.32f)
                        else -> ImmersiveBorder
                    }
                ),
                RoundedCornerShape(16.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !isOptionDisabled, onClick = onExemptToggled)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(ObsidianSurfaceElevated)
                    .border(0.75.dp, ImmersiveBorder, RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (appInfo.icon != null) {
                    DrawableImage(
                        drawable = appInfo.icon,
                        contentDescription = appInfo.appName,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(7.dp))
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Android,
                        contentDescription = "Android App",
                        tint = CyberTextSecondary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = appInfo.appName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = DisplayFontFamily,
                    color = if (isOptionDisabled) CyberTextDisabled else SlateTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = appInfo.packageName,
                    fontSize = 11.sp,
                    fontFamily = MonoFontFamily,
                    color = if (isOptionDisabled) CyberTextDisabled else CyberTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(5.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    when {
                        appInfo.isExempted -> StatusTag(label = "EXEMPTED", color = CyberGreen)
                        appInfo.isBlocked -> StatusTag(label = "BLOCKED", color = CyberRed)
                        else -> StatusTag(label = "ALLOWED", color = CyberCyan)
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Checkbox(
                checked = appInfo.isExempted,
                onCheckedChange = { onExemptToggled() },
                enabled = !isOptionDisabled,
                colors = CheckboxDefaults.colors(
                    checkedColor = CyberGreen,
                    uncheckedColor = if (isOptionDisabled) CyberTextDisabled else CyberTextSecondary.copy(alpha = 0.5f),
                    checkmarkColor = ObsidianBg,
                    disabledCheckedColor = CyberGreen.copy(alpha = 0.3f),
                    disabledUncheckedColor = CyberTextDisabled.copy(alpha = 0.2f)
                ),
                modifier = Modifier.testTag("app_exempt_checkbox_${appInfo.packageName}")
            )
        }
    }
}

@Composable
fun StatusTag(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.12f))
            .border(BorderStroke(0.6.dp, color.copy(alpha = 0.35f)), CircleShape)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = MonoFontFamily,
            letterSpacing = 0.5.sp,
            color = color
        )
    }
}

// Simple Shadow representation helper
private val Int.shadowDp get() = this.dp

// Compatibility helper to draw Drawables in Compose safely
@Composable
fun DrawableImage(
    drawable: android.graphics.drawable.Drawable,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val androidImageBitmap = remember(drawable) {
        runCatching {
            val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth.coerceAtMost(96) else 72
            val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight.coerceAtMost(96) else 72
            val bitmap = createBitmap(width, height)
            val canvas = android.graphics.Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bitmap.asImageBitmap()
        }.getOrNull()
    }
    if (androidImageBitmap != null) {
        androidx.compose.foundation.Image(
            bitmap = androidImageBitmap,
            contentDescription = contentDescription,
            modifier = modifier
        )
    } else {
        Icon(
            imageVector = Icons.Filled.Android,
            contentDescription = contentDescription,
            tint = CyberTextSecondary,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExemptionRosterDialog(
    isOpen: Boolean,
    onDismiss: () -> Unit,
    appsList: List<AppInfo>,
    exemptPackages: Set<String>,
    onToggleExemption: (String) -> Unit
) {
    if (!isOpen) return

    var searchQuery by remember { mutableStateOf("") }
    var selectedTab by remember { mutableStateOf(0) } // 0 = Exempted, 1 = Add More

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.85f)
            .padding(16.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(1.dp, ImmersiveBorder, RoundedCornerShape(24.dp)),
        containerColor = CyberDarkBg,
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ImmersiveActiveBlue,
                    contentColor = CyberCyan
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("dialog_close_button")
            ) {
                Text(
                    text = "DONE",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    letterSpacing = 1.sp
                )
            }
        },
        title = {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.VerifiedUser,
                            contentDescription = "Data Allowed Apps",
                            tint = CyberCyan,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Data Allowed Apps",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = DisplayFontFamily,
                            color = SlateTextPrimary
                        )
                    }
                    Text(
                        text = "${exemptPackages.size}/${SettingsManager.MAX_EXEMPT_APPS}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (exemptPackages.size >= SettingsManager.MAX_EXEMPT_APPS) CyberRed else CyberGreen,
                        fontFamily = MonoFontFamily
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "These apps always keep internet ON, even when blocking is active.",
                    fontSize = 12.sp,
                    fontFamily = BodyFontFamily,
                    color = CyberTextSecondary
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxSize()) {
                // Search field inside the Dialog
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            "Search apps...",
                            color = CyberTextSecondary,
                            fontSize = 12.sp
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search icon",
                            tint = CyberTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = CyberCardBg,
                        unfocusedContainerColor = CyberCardBg,
                        focusedBorderColor = CyberCyan.copy(alpha = 0.8f),
                        unfocusedBorderColor = ImmersiveBorder
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .testTag("dialog_search_field"),
                    singleLine = true
                )

                // Tab Row for "ALLOWED" and "ADD MORE"
                val exemptedApps = remember(appsList, exemptPackages) {
                    appsList.filter { it.packageName in exemptPackages }
                }
                val availableApps = remember(appsList, exemptPackages) {
                    appsList.filter { it.packageName !in exemptPackages }
                }

                val filteredExempted = remember(exemptedApps, searchQuery) {
                    exemptedApps.filter {
                        searchQuery.isBlank() ||
                            it.appName.contains(searchQuery, ignoreCase = true) ||
                            it.packageName.contains(searchQuery, ignoreCase = true)
                    }
                }
                val filteredAvailable = remember(availableApps, searchQuery) {
                    availableApps.filter {
                        searchQuery.isBlank() ||
                            it.appName.contains(searchQuery, ignoreCase = true) ||
                            it.packageName.contains(searchQuery, ignoreCase = true)
                    }
                }

                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = CyberDarkBg,
                    contentColor = CyberCyan,
                    indicator = { tabPositions ->
                        if (selectedTab < tabPositions.size) {
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                                color = CyberCyan
                            )
                        }
                    },
                    divider = {
                        HorizontalDivider(color = ImmersiveBorder)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.testTag("dialog_tab_exempted")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 12.dp)
                        ) {
                            Text(
                                text = "ALLOWED",
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = if (selectedTab == 0) Color.White else CyberTextSecondary
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Badge(
                                containerColor = if (selectedTab == 0) ImmersiveActiveBlue else Color(0xFF333538),
                                contentColor = if (selectedTab == 0) CyberCyan else Color.White
                            ) {
                                Text(text = exemptedApps.size.toString(), fontSize = 9.sp)
                            }
                        }
                    }
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.testTag("dialog_tab_add_more")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 12.dp)
                        ) {
                            Text(
                                text = "ADD MORE",
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = if (selectedTab == 1) Color.White else CyberTextSecondary
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Badge(
                                containerColor = if (selectedTab == 1) ImmersiveActiveBlue else Color(0xFF333538),
                                contentColor = if (selectedTab == 1) CyberCyan else Color.White
                            ) {
                                Text(text = availableApps.size.toString(), fontSize = 9.sp)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Scrollable List
                val activeList = if (selectedTab == 0) filteredExempted else filteredAvailable

                if (activeList.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (searchQuery.isNotEmpty()) "No matching apps found"
                                   else if (selectedTab == 0) "No data allowed apps yet"
                                   else "All apps are already allowed!",
                            color = CyberTextSecondary,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        items(
                            items = activeList,
                            key = { it.packageName }
                        ) { app ->
                            RosterAppItem(
                                appInfo = app,
                                isExempted = app.packageName in exemptPackages,
                                isLimitReached = exemptPackages.size >= SettingsManager.MAX_EXEMPT_APPS,
                                onToggle = { onToggleExemption(app.packageName) }
                            )
                        }
                    }
                }
            }
        }
    )
}

@Composable
fun RosterAppItem(
    appInfo: AppInfo,
    isExempted: Boolean,
    isLimitReached: Boolean,
    onToggle: () -> Unit
) {
    val isOptionDisabled = isLimitReached && !isExempted

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = CyberCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                BorderStroke(
                    1.dp,
                    if (isExempted) CyberCyan.copy(alpha = 0.4f) else ImmersiveBorder
                ),
                RoundedCornerShape(12.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .clickable(enabled = !isOptionDisabled, onClick = onToggle)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // App icon or safe fallback
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.05f)),
                contentAlignment = Alignment.Center
            ) {
                if (appInfo.icon != null) {
                    DrawableImage(
                        drawable = appInfo.icon,
                        contentDescription = appInfo.appName,
                        modifier = Modifier.size(28.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Android,
                        contentDescription = "Android App",
                        tint = CyberTextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            // App name and package
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = appInfo.appName,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isOptionDisabled) CyberTextDisabled else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = appInfo.packageName,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    color = if (isOptionDisabled) CyberTextDisabled else CyberTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Checkbox
            Checkbox(
                checked = isExempted,
                onCheckedChange = { onToggle() },
                enabled = !isOptionDisabled,
                colors = CheckboxDefaults.colors(
                    checkedColor = CyberGreen,
                    uncheckedColor = if (isOptionDisabled) CyberTextDisabled else Color.White.copy(alpha = 0.2f),
                    checkmarkColor = Color.Black,
                    disabledCheckedColor = CyberGreen.copy(alpha = 0.3f),
                    disabledUncheckedColor = CyberTextDisabled.copy(alpha = 0.1f)
                ),
                modifier = Modifier.testTag("dialog_app_exempt_checkbox_${appInfo.packageName}")
            )
        }
    }
}

@Composable
fun DeveloperSupportBannerCard(onClick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CyberCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(
                BorderStroke(1.dp, ImmersiveBorder),
                RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
            .testTag("developer_support_banner_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(CyberRed.copy(alpha = 0.14f))
                    .border(1.dp, CyberRed.copy(alpha = 0.3f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = "Support Developer",
                    tint = CyberRed,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Deepak Kumar",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = DisplayFontFamily,
                        color = SlateTextPrimary
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(CyberGreen.copy(alpha = 0.14f))
                            .border(0.6.dp, CyberGreen.copy(alpha = 0.35f), CircleShape)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "DEV",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MonoFontFamily,
                            color = CyberGreen
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Independent developer • Info & UPI support",
                    fontSize = 12.sp,
                    fontFamily = BodyFontFamily,
                    color = CyberTextSecondary,
                    lineHeight = 16.sp
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianSurfaceElevated)
                    .border(1.dp, ImmersiveBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "Support",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = DisplayFontFamily,
                    color = CyberCyan
                )
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = "Open Support",
                    tint = CyberTextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutDeveloperDialog(
    isOpen: Boolean,
    onDismiss: () -> Unit,
    onOpenPrivacyPolicy: (() -> Unit)? = null
) {
    if (!isOpen) return
    val context = LocalContext.current
    var selectedTipAmount by remember { mutableStateOf<Int?>(null) } // null = any amount

    val developerName = "Deepak Kumar"
    val developerRole = "Independent Developer"
    val developerBio = "Dedicated to building privacy-first, on-device Android applications and embedded utilities. Focused on local offline data security and intuitive mobile solutions."
    val developerEmail = "deepakkumar1115@gmail.com"
    val developerGitHub = "https://github.com/deepakkumar1115"
    val upiId = "deepakkumar1115-1@oksbi"

    fun copyToClipboard(label: String, text: String, message: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun launchUpiPayment() {
        val note = "Support App Data Blocker Development"
        val encodedNote = Uri.encode(note)
        val encodedName = Uri.encode(developerName)
        val amountParam = if (selectedTipAmount != null) "&am=${selectedTipAmount}" else ""
        val upiUriString = "upi://pay?pa=$upiId&pn=$encodedName&cu=INR&tn=$encodedNote$amountParam"

        val upiIntent = Intent(Intent.ACTION_VIEW, upiUriString.toUri())
        val chooser = Intent.createChooser(upiIntent, "Support Deepak Kumar via UPI")
        try {
            context.startActivity(chooser)
        } catch (e: Exception) {
            copyToClipboard("UPI ID", upiId, "No UPI app found. UPI ID copied to clipboard!")
        }
    }

    fun launchEmail() {
        try {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = "mailto:$developerEmail".toUri()
                putExtra(Intent.EXTRA_SUBJECT, "[App Data Blocker] Inquiry / Feedback")
            }
            context.startActivity(Intent.createChooser(intent, "Send Email to Developer"))
        } catch (e: Exception) {
            copyToClipboard("Email", developerEmail, "Email copied to clipboard!")
        }
    }

    fun launchGitHub() {
        try {
            val intent = Intent(Intent.ACTION_VIEW, developerGitHub.toUri())
            context.startActivity(intent)
        } catch (e: Exception) {
            copyToClipboard("GitHub URL", developerGitHub, "GitHub URL copied to clipboard!")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.92f)
            .padding(16.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(1.dp, ImmersiveBorder, RoundedCornerShape(24.dp)),
        containerColor = CyberDarkBg,
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ImmersiveActiveBlue,
                    contentColor = CyberCyan
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("about_dialog_close_button")
            ) {
                Text(
                    text = "CLOSE",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    letterSpacing = 1.sp
                )
            }
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.AccountCircle,
                        contentDescription = "Developer",
                        tint = CyberCyan,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "ABOUT DEVELOPER",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = CyberTextSecondary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                // Developer Profile Header
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = CyberCardBg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ImmersiveBorder, RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Monogram Avatar
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF004A77), Color(0xFF00796B))
                                    )
                                )
                                .border(2.dp, CyberCyan.copy(alpha = 0.5f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "DK",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = developerName,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )

                        Spacer(modifier = Modifier.height(2.dp))

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(CyberCyan.copy(alpha = 0.15f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = developerRole.uppercase(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = CyberCyan
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = developerBio,
                            fontSize = 11.sp,
                            color = CyberTextSecondary,
                            textAlign = TextAlign.Center,
                            lineHeight = 16.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Contact & Links Card
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = CyberCardBg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ImmersiveBorder, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "CONTACT & LINKS",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = CyberCyan,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Email Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF131720))
                                .clickable { launchEmail() }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Email,
                                contentDescription = "Email",
                                tint = CyberCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Email",
                                    fontSize = 9.sp,
                                    color = CyberTextSecondary,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    text = developerEmail,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                            IconButton(
                                onClick = { copyToClipboard("Email", developerEmail, "Email copied!") },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = "Copy Email",
                                    tint = CyberCyan,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // GitHub Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF131720))
                                .clickable { launchGitHub() }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Code,
                                contentDescription = "GitHub",
                                tint = CyberGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "GitHub Profile",
                                    fontSize = 9.sp,
                                    color = CyberTextSecondary,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    text = "github.com/deepakkumar1115",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = "Open GitHub",
                                tint = CyberGreen,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Support Developer via UPI Card
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF141926)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CyberCyan.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Favorite,
                                contentDescription = "Support",
                                tint = CyberRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "SUPPORT DEVELOPER (UPI)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = CyberCyan,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "If you appreciate privacy-focused, zero-tracker utility tools, support independent development with a direct contribution via any UPI app.",
                            fontSize = 10.sp,
                            color = CyberTextSecondary,
                            lineHeight = 14.sp
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // UPI ID Copyable Box
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF0A0F1A))
                                .border(0.5.dp, CyberCyan.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "UPI ID / VPA",
                                    fontSize = 8.sp,
                                    color = CyberTextSecondary,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    text = upiId,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color.White
                                )
                            }
                            IconButton(
                                onClick = { copyToClipboard("UPI ID", upiId, "UPI ID copied: $upiId") },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = "Copy UPI ID",
                                    tint = CyberCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Preset Tip Amount Chips
                        Text(
                            text = "CHOOSE CONTRIBUTION AMOUNT",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = CyberTextSecondary,
                            fontFamily = FontFamily.Monospace
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val tipPresets = listOf(
                                null to "Any",
                                50 to "₹50",
                                100 to "₹100",
                                250 to "₹250",
                                500 to "₹500"
                            )
                            tipPresets.forEach { (amount, label) ->
                                val isSelected = selectedTipAmount == amount
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSelected) ImmersiveActiveBlue else Color(0xFF1E2433))
                                        .border(
                                            1.dp,
                                            if (isSelected) CyberCyan else ImmersiveBorder,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable { selectedTipAmount = amount }
                                        .padding(vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (isSelected) CyberCyan else Color.White
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Primary Pay via UPI Button
                        Button(
                            onClick = { launchUpiPayment() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyberGreen,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("pay_via_upi_button")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Bolt,
                                    contentDescription = "Pay",
                                    tint = Color.Black,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (selectedTipAmount != null) "PAY ₹$selectedTipAmount VIA UPI" else "PAY VIA ANY UPI APP",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 1.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Opens Google Pay, PhonePe, Paytm, BHIM, Cred, or your default UPI app",
                            fontSize = 8.sp,
                            color = CyberTextSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // App Security / Integrity Note
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1218)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = "Shield",
                                tint = CyberGreen,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "App Data Blocker v${BuildConfig.VERSION_NAME}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = "100% Ad-Free • On-device local VPN • Zero data collection",
                                    fontSize = 9.sp,
                                    color = CyberTextSecondary
                                )
                            }
                        }

                        if (onOpenPrivacyPolicy != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onOpenPrivacyPolicy,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberCyan),
                                border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("dialog_view_privacy_policy_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Policy,
                                    contentDescription = "Policy",
                                    tint = CyberCyan,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "VIEW PRIVACY POLICY",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 1.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    )
}

@Composable
fun FirstTimeWelcomeCard(
    onViewGuide: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF131926)),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                BorderStroke(1.dp, CyberCyan.copy(alpha = 0.5f)),
                RoundedCornerShape(16.dp)
            )
            .testTag("first_time_welcome_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(CyberCyan.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = "Welcome Icon",
                            tint = CyberCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "WELCOME TO APP DATA BLOCKER",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = CyberCyan,
                            letterSpacing = 1.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "On-Device Dual-Shield Firewall",
                            fontSize = 10.sp,
                            color = CyberTextSecondary
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss Welcome Card",
                        tint = CyberTextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Block background app data and stay in control in 3 easy steps:",
                fontSize = 12.sp,
                fontFamily = BodyFontFamily,
                color = SlateTextPrimary.copy(alpha = 0.9f),
                lineHeight = 17.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            // 3 Steps Row
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                WelcomeStepRow(number = "1", title = "Tap 'Enable App Data Blocking' or use the top-right toggle")
                WelcomeStepRow(number = "2", title = "Installed Apps turns ON automatically; add System Apps if needed")
                WelcomeStepRow(number = "3", title = "Keep needed apps online in Data Allowed Apps (up to 25)")
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, ImmersiveBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberTextSecondary),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("welcome_dismiss_button")
                ) {
                    Text(
                        text = "DISMISS",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Button(
                    onClick = onViewGuide,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ImmersiveActiveBlue,
                        contentColor = CyberCyan
                    ),
                    modifier = Modifier
                        .weight(1.4f)
                        .heightIn(min = 48.dp)
                        .testTag("welcome_read_guide_button")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = "Book",
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "HOW TO USE",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun WelcomeStepRow(number: String, title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(ImmersiveActiveBlue),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = CyberCyan,
                fontFamily = FontFamily.Monospace
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            fontSize = 10.sp,
            color = CyberTextSecondary
        )
    }
}

@Composable
fun HowToUseDashboardCard(onClick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CyberCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(
                BorderStroke(1.dp, ImmersiveBorder),
                RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
            .testTag("how_to_use_dashboard_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianSurfaceElevated)
                    .border(1.dp, CyberCyan.copy(alpha = 0.25f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = "How to Use",
                    tint = CyberCyan,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "How to Use & User Guide",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = DisplayFontFamily,
                    color = SlateTextPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Dual Shields, Data Allowed Apps & Offline Privacy",
                    fontSize = 12.sp,
                    fontFamily = BodyFontFamily,
                    color = CyberTextSecondary,
                    lineHeight = 16.sp
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianSurfaceElevated)
                    .border(1.dp, ImmersiveBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "Guide",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = DisplayFontFamily,
                    color = CyberCyan
                )
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = "Open Guide",
                    tint = CyberTextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HowToUseDialog(
    isOpen: Boolean,
    onDismiss: () -> Unit
) {
    if (!isOpen) return

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .fillMaxHeight(0.9f)
            .padding(16.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(1.dp, ImmersiveBorder, RoundedCornerShape(24.dp)),
        containerColor = CyberDarkBg,
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyberCyan,
                    contentColor = ObsidianBg
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("how_to_use_dialog_close_button")
            ) {
                Text(
                    text = "Got It",
                    fontWeight = FontWeight.Bold,
                    fontFamily = DisplayFontFamily,
                    fontSize = 14.sp
                )
            }
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SapphireContainer)
                            .border(1.dp, CyberCyan.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = "User Guide",
                            tint = CyberCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "How to Use",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = DisplayFontFamily,
                            color = SlateTextPrimary
                        )
                        Text(
                            text = "Simple User Guide",
                            fontSize = 11.sp,
                            fontFamily = BodyFontFamily,
                            color = CyberTextSecondary
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close Guide",
                        tint = CyberTextSecondary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Section 1: Quick Start
                GuideSectionCard(
                    title = "Quick Start (3 Easy Steps)",
                    icon = Icons.Filled.RocketLaunch,
                    accentColor = CyberCyan
                ) {
                    GuideStepItem(
                        step = "1",
                        title = "Start Blocking",
                        desc = "Tap 'Enable App Data Blocking' on the home screen or slide the top-right toggle ON. When Android asks for local VPN permission, tap OK."
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    GuideStepItem(
                        step = "2",
                        title = "Automatic & Custom Shields",
                        desc = "Both shields start OFF by default. Enabling App Data Blocking automatically turns ON Installed Apps. You can also turn ON System Apps anytime."
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    GuideStepItem(
                        step = "3",
                        title = "Allow Essential Apps (Up to 25)",
                        desc = "Keep apps like WhatsApp, UPI, or your browser online by ticking their checkbox in the app list or tapping Data Allowed Apps (up to 25 apps)."
                    )
                }

                // Section 2: Dual Shields
                GuideSectionCard(
                    title = "Dual-Shield Firewall",
                    icon = Icons.Filled.Shield,
                    accentColor = CyberOrange
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        GuideBulletItem(
                            dotColor = CyberOrange,
                            title = "Installed Apps (Auto-ON)",
                            desc = "Blocks internet access for your downloaded apps and games so they cannot use data in the background. Turns ON automatically when you enable blocking."
                        )
                        GuideBulletItem(
                            dotColor = CyberRed,
                            title = "System Apps (Optional)",
                            desc = "Blocks internet for non-essential pre-installed apps. Core phone services (Android System, Google Play Services, Settings, and Network) stay allowed automatically so your phone works smoothly."
                        )
                    }
                }

                // Section 3: App Rules & Status Badges
                GuideSectionCard(
                    title = "App Status Badges",
                    icon = Icons.Filled.CheckCircle,
                    accentColor = CyberGreen
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BadgeExplanationRow(
                            label = "EXEMPTED",
                            badgeColor = CyberGreen,
                            desc = "In Data Allowed Apps: stays online even when blocking is ON."
                        )
                        BadgeExplanationRow(
                            label = "BLOCKED",
                            badgeColor = CyberRed,
                            desc = "Internet is blocked while its shield is ON."
                        )
                        BadgeExplanationRow(
                            label = "ALLOWED",
                            badgeColor = CyberCyan,
                            desc = "Online normally because its shield is OFF."
                        )
                    }
                }

                // Section 4: Live Traffic & Turning Off
                GuideSectionCard(
                    title = "Live Speed & Turning Off",
                    icon = Icons.Filled.Speed,
                    accentColor = CyberCyan
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        GuideBulletItem(
                            dotColor = CyberGreen,
                            title = "Live Traffic Monitor",
                            desc = "While blocking is active, view real-time download and upload speeds right on the home screen."
                        )
                        GuideBulletItem(
                            dotColor = CyberCyan,
                            title = "Stop Anytime",
                            desc = "Slide the top-right toggle OFF, tap 'Disable App Data Blocking', or tap 'Deactivate Protection' from the notification bar. Both shields turn OFF automatically."
                        )
                    }
                }

                // Section 5: Offline Privacy
                GuideSectionCard(
                    title = "100% Offline & Local Privacy",
                    icon = Icons.Filled.Lock,
                    accentColor = CyberGreen
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "App Data Blocker runs completely offline on your phone using Android's built-in local VPN without root.",
                            fontSize = 12.sp,
                            fontFamily = BodyFontFamily,
                            color = CyberTextSecondary,
                            lineHeight = 17.sp
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        GuideCheckRow(text = "100% Ad-Free (No ads at all)")
                        GuideCheckRow(text = "No remote servers")
                        GuideCheckRow(text = "No traffic monitoring or logs")
                        GuideCheckRow(text = "No data shared with the developer")
                    }
                }
            }
        }
    )
}

@Composable
fun GuideSectionCard(
    title: String,
    icon: ImageVector,
    accentColor: Color,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CyberCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ImmersiveBorder, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = SlateTextPrimary,
                    fontFamily = DisplayFontFamily
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
fun GuideStepItem(
    step: String,
    title: String,
    desc: String
) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(SapphireContainer)
                .border(1.dp, CyberCyan.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = step,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = CyberCyan,
                fontFamily = MonoFontFamily
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = DisplayFontFamily,
                color = SlateTextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = desc,
                fontSize = 12.sp,
                fontFamily = BodyFontFamily,
                color = CyberTextSecondary,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun GuideBulletItem(
    dotColor: Color,
    title: String,
    desc: String
) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = DisplayFontFamily,
                color = SlateTextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = desc,
                fontSize = 12.sp,
                fontFamily = BodyFontFamily,
                color = CyberTextSecondary,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun GuideCheckRow(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = CyberGreen,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = BodyFontFamily,
            color = SlateTextPrimary
        )
    }
}

@Composable
fun BadgeExplanationRow(
    label: String,
    badgeColor: Color,
    desc: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        StatusTag(label = label, color = badgeColor)
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = desc,
            fontSize = 12.sp,
            fontFamily = BodyFontFamily,
            color = CyberTextSecondary,
            lineHeight = 16.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyPolicyDialog(
    isOpen: Boolean,
    onDismiss: () -> Unit
) {
    if (!isOpen) return

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .fillMaxHeight(0.86f)
            .padding(16.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(1.dp, ImmersiveBorder, RoundedCornerShape(24.dp)),
        containerColor = CyberDarkBg,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(CyberCyan.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Policy,
                            contentDescription = "Privacy Policy Icon",
                            tint = CyberCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "PRIVACY POLICY",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            letterSpacing = 1.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "App Data Blocker • 100% On-Device",
                            fontSize = 10.sp,
                            color = CyberGreen
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp).testTag("close_privacy_policy_dialog")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close Privacy Policy",
                        tint = CyberTextSecondary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                // Key Summary Card
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1E24)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CyberCyan.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VerifiedUser,
                            contentDescription = "Verified",
                            tint = CyberGreen,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "App Data Blocker does not collect, record, store, or transmit any personal data, network activity, or browsing history. Zero external servers. 100% local on-device operation.",
                            fontSize = 11.sp,
                            color = Color.White,
                            lineHeight = 15.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Section 1: Android VpnService Disclosure
                PrivacyPolicySection(
                    title = "1. Android VpnService Disclosure",
                    icon = Icons.Filled.VpnKey,
                    content = "App Data Blocker uses the Android VpnService API solely to create a local on-device loopback network interface (10.0.0.2 and fd00:1::2). This allows the application to block or permit network connections on a per-app basis without requiring root access.\n\n" +
                            "• Zero Remote Proxies: Your network traffic is NEVER routed to external servers.\n" +
                            "• On-Device Blackhole: Packets from blocked applications are dropped locally before leaving your phone.\n" +
                            "• No Inspection or Decryption: App Data Blocker never decrypts HTTPS/TLS data, inspects packet contents, or monitors online activity."
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Section 2: Data Collection Policy
                PrivacyPolicySection(
                    title = "2. Data Collection Policy",
                    icon = Icons.Filled.NoAccounts,
                    content = "• Personal Information: NONE collected, stored, or transmitted.\n" +
                            "• Network & Web Activity: NONE logged, decrypted, or sent off-device.\n" +
                            "• Installed Apps List: Processed strictly in-memory on your device to enable firewall controls. Never uploaded.\n" +
                            "• Device Identifiers: No IMEI, MAC address, or Advertising IDs are accessed or collected."
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Section 3: Device Permissions Explained
                PrivacyPolicySection(
                    title = "3. Device Permissions & Purpose",
                    icon = Icons.Filled.Lock,
                    content = "• INTERNET: Standard OS requirement to open the local firewall socket adapter.\n" +
                            "• QUERY_ALL_PACKAGES: Allows you to view and select installed apps to block or exempt.\n" +
                            "• FOREGROUND_SERVICE: Keeps the firewall running reliably in the background without getting killed by the OS.\n" +
                            "• POST_NOTIFICATIONS: Displays the active firewall status notification and one-tap stop control."
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Section 4: Third-Party Trackers & Ads
                PrivacyPolicySection(
                    title = "4. Third-Party Trackers & Ads",
                    icon = Icons.Filled.Block,
                    content = "App Data Blocker contains NO third-party advertising SDKs, NO tracking cookies, and NO analytics frameworks. Voluntary support payments use the standard Android upi://pay intent, opening your existing banking or UPI app directly without App Data Blocker ever seeing your financial details."
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Section 5: Developer Contact
                PrivacyPolicySection(
                    title = "5. Developer & Contact",
                    icon = Icons.Filled.ContactMail,
                    content = "Independent Developer: Deepak Kumar\n" +
                            "Email: deepakkumar1115@gmail.com\n" +
                            "GitHub: https://github.com/deepakkumar1115\n" +
                            "Application ID: com.appdatablocker.android\n" +
                            "Effective Date: November 9, 2026"
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Section 6: Closed Testing Program (Beta Testers)
                PrivacyPolicySection(
                    title = "6. Closed Testing Program (Beta Testers)",
                    icon = Icons.Filled.Science,
                    content = "Effective Date: November 24, 2026\n" +
                            "Operator / Business Name: App Beta Testing (Independent Developer)\n" +
                            "Contact Email: deepakkumar1115@gmail.com\n\n" +
                            "1. Purpose of This Policy\n" +
                            "This Privacy Policy explains how information submitted through our closed beta testing registration form and related testing communications for App Data Blocker is collected, used, and protected.\n\n" +
                            "2. Information We Collect\n" +
                            "When you register for closed testing of App Data Blocker via our lead form or linked registration form, we may collect:\n" +
                            "• Contact & Account Details: Your name, email address (such as the Google Play Store email address needed to grant closed-test access), and optional phone number if provided.\n" +
                            "• Testing Feedback & Device Context: Optional feedback, bug reports, Android OS/device details, or testing notes you voluntarily share during the closed testing period.\n\n" +
                            "3. How We Use Your Information\n" +
                            "We use the information you provide solely to:\n" +
                            "• Add your eligible Google Play account to the App Data Blocker closed testing track and send testing instructions or updates.\n" +
                            "• Coordinate closed beta testing, review reported issues or feedback, and improve app stability and features prior to release.\n" +
                            "• Respond to support or testing-related inquiries you send us.\n\n" +
                            "4. Data Sharing and Retention\n" +
                            "• We do not sell your personal information to third parties.\n" +
                            "• Information is shared only where strictly necessary to administer closed testing (for example, with Google Play testing distribution tools) or as required by applicable law.\n" +
                            "• We retain tester registration details only for as long as needed to manage the closed testing program and related support, after which they are deleted or removed from active testing lists.\n\n" +
                            "5. Your Choices and Contact\n" +
                            "You may request to update your testing details, opt out of closed testing communications, or ask for your registration information to be removed by contacting us at deepakkumar1115@gmail.com."
                )

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ImmersiveActiveBlue,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("dismiss_privacy_policy_button")
                ) {
                    Text(
                        text = "I UNDERSTAND & CLOSE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp
                    )
                }
            }
        },
        confirmButton = {}
    )
}

@Composable
fun PrivacyPolicySection(
    title: String,
    icon: ImageVector,
    content: String
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = CyberCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ImmersiveBorder, RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = CyberCyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = CyberCyan,
                    fontFamily = FontFamily.Monospace
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = content,
                fontSize = 10.sp,
                color = CyberTextSecondary,
                lineHeight = 15.sp
            )
        }
    }
}

