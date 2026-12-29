package com.pulsedns.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pulsedns.app.model.AnnouncementCategory
import com.pulsedns.app.model.AppProtectionMode
import com.pulsedns.app.model.DnsServer
import com.pulsedns.app.model.OpenVpnHealthStatus
import com.pulsedns.app.model.OpenVpnServer
import com.pulsedns.app.model.ServerTestResult
import com.pulsedns.app.model.VpnConnectionState
import com.pulsedns.app.model.VpnEngineMode
import com.pulsedns.app.model.VpnStats
import com.pulsedns.app.model.WireGuardConfigHelper
import com.pulsedns.app.model.WireGuardDnsPreset
import com.pulsedns.app.model.WireGuardDpiMode
import com.pulsedns.app.model.WireGuardHealthStatus
import com.pulsedns.app.model.WireGuardProfile
import com.pulsedns.app.model.WireGuardTrafficStats
import com.pulsedns.app.model.WireGuardTuningOptions
import com.pulsedns.app.ui.theme.AmberConnecting
import com.pulsedns.app.ui.theme.CoralError
import com.pulsedns.app.ui.theme.EmeraldPrimary
import com.pulsedns.app.ui.theme.SkySecondary
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    uiState: MainUiState,
    onSelectMode: (AppProtectionMode) -> Unit,
    onSelectVpnEngine: (VpnEngineMode) -> Unit,
    onToggleVpn: () -> Unit,
    onSelectServer: (DnsServer) -> Unit,
    onAddCustomServer: (name: String, url: String, bootstrapIps: String) -> String?,
    onDeleteCustomServer: (String) -> Unit,
    onTestServer: () -> Unit,
    onToggleIpv6: (Boolean) -> Unit,
    onGenerateFreeWarp: () -> Unit,
    onSelectWireGuardProfile: (WireGuardProfile) -> Unit,
    onDeleteWireGuardProfile: (String) -> Unit,
    onSetWgIpv4Only: (Boolean) -> Unit,
    onSetWgMtu: (Int) -> Unit,
    onSetWgPreferredPort: (Int) -> Unit,
    onSetWgDnsPreset: (WireGuardDnsPreset) -> Unit,
    onSetWgDpiMode: (WireGuardDpiMode) -> Unit,
    onOptimizeWireGuard: () -> Unit,
    onRecheckWireGuardHealth: () -> Unit,
    onRefreshOpenVpnServers: () -> Unit,
    onSelectOpenVpnServer: (OpenVpnServer) -> Unit,
    onDeleteOpenVpnProfile: (String) -> Unit,
    onTryNextOpenVpnServer: () -> Unit,
    onRecheckOpenVpnHealth: () -> Unit,
    onImportOvpnFile: () -> Unit,
    onImportConfFile: () -> Unit,
    onScanQrCode: () -> Unit,
    onPasteWireGuardConfig: (name: String, rawConfig: String) -> String?,
    onOpenUrl: (String) -> Unit,
    onOpenSystemVpnSettings: () -> Unit,
    onDismissError: () -> Unit,
    onDismissInfo: () -> Unit,
    onOpenAnnouncements: () -> Unit,
    onRefreshAnnouncements: () -> Unit,
    onAdminLogin: (String) -> Unit,
    onAdminLogout: () -> Unit,
    onPublishAdminMessage: (title: String, body: String, category: AnnouncementCategory, pinned: Boolean, showPopup: Boolean) -> Unit,
    onDeleteAdminMessage: (String) -> Unit,
    onSaveAdminUpdatePolicy: (enabled: Boolean, version: String, mandatory: Boolean, note: String) -> Unit,
    onDismissPopupAnnouncement: () -> Unit,
    onDismissUpdateDialog: () -> Unit
) {
    var showAddServerDialog by remember { mutableStateOf(false) }
    var showPasteWgDialog by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showAnnouncementsSheet by remember { mutableStateOf(false) }

    val selectedMode = uiState.selectedTab
    val selectedEngine = uiState.openVpnSettings.engineMode
    val selectedServer = uiState.settings.selectedServer
    val allServers = uiState.settings.allServers
    val selectedWgProfile = uiState.wgSettings.selectedProfile
    val wgProfiles = uiState.wgSettings.profiles
    val selectedOpenVpnServer = uiState.openVpnSettings.selectedServer
    val openVpnServers = uiState.openVpnSettings.allServers

    val isSelectedModeActive = uiState.connectedMode == selectedMode &&
        (selectedMode == AppProtectionMode.DNS_ONLY || uiState.activeVpnEngine == selectedEngine) &&
        (uiState.connectionState == VpnConnectionState.CONNECTED ||
            uiState.connectionState == VpnConnectionState.CONNECTING)

    val displayedConnectionState = when {
        uiState.connectionState == VpnConnectionState.ERROR -> VpnConnectionState.ERROR
        isSelectedModeActive -> uiState.connectionState
        else -> VpnConnectionState.DISCONNECTED
    }

    val otherModeRunningBanner = if (
        uiState.connectionState == VpnConnectionState.CONNECTED &&
        uiState.connectedMode != null &&
        (uiState.connectedMode != selectedMode ||
            (selectedMode == AppProtectionMode.WIREGUARD_VPN && uiState.activeVpnEngine != selectedEngine))
    ) {
        when {
            uiState.connectedMode == AppProtectionMode.DNS_ONLY ->
                "Arka planda Şifreli DNS (${uiState.activeServer?.name ?: "DoH"}) aktif. Başlatırsanız Tam VPN moduna geçilir."
            uiState.activeVpnEngine == VpnEngineMode.TCP_443_OPENVPN ->
                "Arka planda TCP 443 VPN (${uiState.activeOpenVpnServer?.ip ?: "OpenVPN"}) aktif. Başlatırsanız bu moda geçilir."
            else ->
                "Arka planda UDP AmneziaWG (${uiState.activeWgProfile?.name ?: "WireGuard"}) aktif. Başlatırsanız bu moda geçilir."
        }
    } else {
        null
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = if (selectedMode == AppProtectionMode.WIREGUARD_VPN) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = "PulseDNS",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            showAnnouncementsSheet = true
                            onOpenAnnouncements()
                        }
                    ) {
                        BadgedBox(
                            badge = {
                                if (uiState.unreadAnnouncementsCount > 0) {
                                    Badge {
                                        Text(uiState.unreadAnnouncementsCount.coerceAtMost(99).toString())
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Campaign,
                                contentDescription = "Duyurular ve Admin Paneli"
                            )
                        }
                    }
                    IconButton(onClick = { showSettingsSheet = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Ayarlar"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 4.dp,
                bottom = 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Mode Switcher (DNS-Only DoH first, then Full VPN)
            item(key = "mode_switcher") {
                ModeSwitcherPill(
                    selectedMode = selectedMode,
                    connectedMode = if (uiState.connectionState == VpnConnectionState.CONNECTED) {
                        uiState.connectedMode
                    } else {
                        null
                    },
                    onSelectMode = onSelectMode
                )
            }

            // Info banner if present
            if (!uiState.infoMessage.isNullOrBlank()) {
                item(key = "info_banner") {
                    InfoBanner(
                        message = uiState.infoMessage,
                        onDismiss = onDismissInfo
                    )
                }
            }

            // Error banner if present
            if (!uiState.lastError.isNullOrBlank()) {
                item(key = "error_banner") {
                    ErrorBanner(
                        message = uiState.lastError,
                        onDismiss = onDismissError
                    )
                }
            }

            // Hero Shield / Power Section
            item(key = "hero_shield") {
                ProtectionHeroCard(
                    mode = selectedMode,
                    vpnEngineMode = selectedEngine,
                    connectionState = displayedConnectionState,
                    wgHealthStatus = uiState.wgHealthStatus,
                    openVpnHealthStatus = uiState.openVpnHealthStatus,
                    targetLabel = when {
                        selectedMode == AppProtectionMode.DNS_ONLY ->
                            (uiState.activeServer ?: selectedServer).name
                        selectedEngine == VpnEngineMode.TCP_443_OPENVPN ->
                            (uiState.activeOpenVpnServer ?: selectedOpenVpnServer)?.let { "${it.countryFlag} ${it.name}" }
                                ?: "Canlı TCP 443 sunucu otomatik alınır"
                        else ->
                            (uiState.activeWgProfile ?: selectedWgProfile)?.name
                                ?: "Profil seçilmedi"
                    },
                    otherModeHint = otherModeRunningBanner,
                    canStart = selectedMode == AppProtectionMode.DNS_ONLY ||
                        selectedEngine == VpnEngineMode.TCP_443_OPENVPN ||
                        selectedWgProfile != null,
                    onToggleVpn = onToggleVpn,
                    onOptimizeWireGuard = onOptimizeWireGuard,
                    onRecheckHealth = {
                        if (selectedEngine == VpnEngineMode.TCP_443_OPENVPN) {
                            onRecheckOpenVpnHealth()
                        } else {
                            onRecheckWireGuardHealth()
                        }
                    },
                    onTryNextOpenVpnServer = onTryNextOpenVpnServer
                )
            }

            if (selectedMode == AppProtectionMode.DNS_ONLY) {
                // Live DoH stats row
                item(key = "dns_stats_row") {
                    AnimatedVisibility(
                        visible = displayedConnectionState == VpnConnectionState.CONNECTED
                    ) {
                        LiveDnsStatsRow(stats = uiState.stats)
                    }
                }

                // Active server diagnostic card
                item(key = "active_server_card") {
                    ActiveServerTestCard(
                        server = selectedServer,
                        testResult = uiState.testResult,
                        onTestClick = onTestServer
                    )
                }

                // Servers section header
                item(key = "servers_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "DNS Sunucuları (DoH)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Tüm DNS sorgularınız HTTPS ile şifrelenir",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = { showAddServerDialog = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Özel Ekle")
                        }
                    }
                }

                // Server cards list
                items(items = allServers, key = { it.id }) { server ->
                    DnsServerCard(
                        server = server,
                        isSelected = server.id == selectedServer.id,
                        onSelect = { onSelectServer(server) },
                        onDelete = if (server.isCustom) {
                            { onDeleteCustomServer(server.id) }
                        } else {
                            null
                        }
                    )
                }
            } else {
                // VPN Protocol Engine Switcher (TCP 443 HTTPS-like OpenVPN vs UDP AmneziaWG)
                item(key = "vpn_engine_switcher") {
                    VpnEngineSwitcherPill(
                        selectedEngine = selectedEngine,
                        activeEngine = if (uiState.connectionState == VpnConnectionState.CONNECTED &&
                            uiState.connectedMode == AppProtectionMode.WIREGUARD_VPN
                        ) {
                            uiState.activeVpnEngine
                        } else {
                            null
                        },
                        onSelectEngine = onSelectVpnEngine
                    )
                }

                if (selectedEngine == VpnEngineMode.TCP_443_OPENVPN) {
                    item(key = "ovpn_actions_card") {
                        OpenVpnTcp443ActionsCard(
                            isFetching = uiState.isFetchingOpenVpnServers,
                            serverCount = openVpnServers.size,
                            onRefreshServers = onRefreshOpenVpnServers,
                            onImportOvpnFile = onImportOvpnFile,
                            onTryNextServer = onTryNextOpenVpnServer
                        )
                    }

                    item(key = "ovpn_servers_header") {
                        Column(modifier = Modifier.padding(top = 4.dp)) {
                            Text(
                                text = "TCP 443 Sunucuları (HTTPS Gibi)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Ücretsiz, hesapsız ve sertifikalı OpenVPN 3 sunucuları",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (openVpnServers.isEmpty()) {
                        item(key = "ovpn_empty_state") {
                            EmptyOpenVpnServersCard()
                        }
                    } else {
                        items(items = openVpnServers, key = { it.id }) { server ->
                            OpenVpnServerCard(
                                server = server,
                                isSelected = server.id == selectedOpenVpnServer?.id,
                                onSelect = { onSelectOpenVpnServer(server) },
                                onDelete = if (server.isCustom) {
                                    { onDeleteOpenVpnProfile(server.id) }
                                } else {
                                    null
                                }
                            )
                        }
                    }

                    item(key = "ovpn_protocol_note") {
                        Tcp443ProtocolNoteCard()
                    }
                } else {
                    // Live WireGuard RX/TX stats row
                    item(key = "wg_stats_row") {
                        AnimatedVisibility(
                            visible = displayedConnectionState == VpnConnectionState.CONNECTED
                        ) {
                            LiveWireGuardStatsRow(stats = uiState.wgStats)
                        }
                    }

                    // Low-Speed / ISP-Throttling Optimizer Card
                    item(key = "wg_low_speed_card") {
                        WireGuardLowSpeedCard(
                            tuning = uiState.wgSettings.tuning,
                            isBusy = uiState.wgHealthStatus is WireGuardHealthStatus.Optimizing ||
                                uiState.wgHealthStatus is WireGuardHealthStatus.Verifying,
                            hasProfile = selectedWgProfile != null,
                            onToggleIpv4Only = onSetWgIpv4Only,
                            onSelectMtu = onSetWgMtu,
                            onSelectPort = onSetWgPreferredPort,
                            onSelectDns = onSetWgDnsPreset,
                            onSelectDpiMode = onSetWgDpiMode,
                            onOptimizeClick = onOptimizeWireGuard
                        )
                    }

                    // Import action bar (One-tap Free WARP + .conf / QR / Paste)
                    item(key = "wg_import_actions") {
                        WireGuardImportCard(
                            isProvisioningWarp = uiState.isProvisioningWarp,
                            onGenerateFreeWarp = onGenerateFreeWarp,
                            onImportFile = onImportConfFile,
                            onScanQr = onScanQrCode,
                            onPasteText = { showPasteWgDialog = true }
                        )
                    }

                    // Profiles header
                    item(key = "wg_profiles_header") {
                        Column(modifier = Modifier.padding(top = 4.dp)) {
                            Text(
                                text = "WireGuard / AmneziaWG Profilleri",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Tüm internet trafiğiniz seçili tünel üzerinden şifrelenir",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (wgProfiles.isEmpty()) {
                        item(key = "wg_empty_state") {
                            EmptyWireGuardProfilesCard()
                        }
                    } else {
                        items(items = wgProfiles, key = { it.id }) { profile ->
                            WireGuardProfileCard(
                                profile = profile,
                                isSelected = profile.id == selectedWgProfile?.id,
                                onSelect = { onSelectWireGuardProfile(profile) },
                                onDelete = { onDeleteWireGuardProfile(profile.id) }
                            )
                        }
                    }

                    // Free WireGuard info card (secondary optional note)
                    item(key = "wg_free_guide") {
                        FreeWireGuardGuideCard(
                            onOpenProtonPage = {
                                onOpenUrl("https://protonvpn.com/free-vpn")
                            }
                        )
                    }
                }
            }
        }
    }

    if (showAddServerDialog) {
        AddCustomServerDialog(
            onDismiss = { showAddServerDialog = false },
            onSave = { name, url, ips ->
                val err = onAddCustomServer(name, url, ips)
                if (err == null) {
                    showAddServerDialog = false
                }
                err
            }
        )
    }

    if (showPasteWgDialog) {
        PasteWireGuardDialog(
            onDismiss = { showPasteWgDialog = false },
            onSave = { name, rawConfig ->
                val err = onPasteWireGuardConfig(name, rawConfig)
                if (err == null) {
                    showPasteWgDialog = false
                }
                err
            }
        )
    }

    if (showSettingsSheet) {
        SettingsBottomSheet(
            ipv6Enabled = uiState.settings.ipv6Enabled,
            onToggleIpv6 = onToggleIpv6,
            onOpenSystemVpnSettings = {
                showSettingsSheet = false
                onOpenSystemVpnSettings()
            },
            onDismiss = { showSettingsSheet = false }
        )
    }

    if (showAnnouncementsSheet) {
        AnnouncementsSheet(
            bundle = uiState.announcementsState.bundle,
            isAdminAuthenticated = uiState.announcementsState.isAdminAuthenticated,
            isBusy = uiState.isAdminBusy,
            latestReleaseVersion = uiState.latestReleaseVersion,
            adminFeedback = uiState.adminFeedback,
            updateFeedback = uiState.updateFeedback,
            onRefresh = onRefreshAnnouncements,
            onAdminLogin = onAdminLogin,
            onAdminLogout = onAdminLogout,
            onPublishMessage = onPublishAdminMessage,
            onDeleteMessage = onDeleteAdminMessage,
            onSaveUpdatePolicy = onSaveAdminUpdatePolicy,
            onDismiss = { showAnnouncementsSheet = false }
        )
    }

    val popupMsg = uiState.popupAnnouncement
    if (popupMsg != null && !showAnnouncementsSheet) {
        AnnouncementPopupDialog(
            message = popupMsg,
            onOpenBoard = {
                onDismissPopupAnnouncement()
                showAnnouncementsSheet = true
                onOpenAnnouncements()
            },
            onDismiss = onDismissPopupAnnouncement
        )
    }

    val updateInfo = uiState.updateInfo
    if (updateInfo != null && updateInfo.hasUpdate) {
        UpdateAvailableDialog(
            updateInfo = updateInfo,
            onDownloadClick = {
                onOpenUrl(updateInfo.apkUrl)
            },
            onDismiss = onDismissUpdateDialog
        )
    }
}

@Composable
private fun ModeSwitcherPill(
    selectedMode: AppProtectionMode,
    connectedMode: AppProtectionMode?,
    onSelectMode: (AppProtectionMode) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ModeTabItem(
                title = "Şifreli DNS",
                isSelected = selectedMode == AppProtectionMode.DNS_ONLY,
                isActiveConnection = connectedMode == AppProtectionMode.DNS_ONLY,
                accent = MaterialTheme.colorScheme.primary,
                icon = Icons.Rounded.Dns,
                onClick = { onSelectMode(AppProtectionMode.DNS_ONLY) },
                modifier = Modifier.weight(1f)
            )
            ModeTabItem(
                title = "Tam VPN",
                isSelected = selectedMode == AppProtectionMode.WIREGUARD_VPN,
                isActiveConnection = connectedMode == AppProtectionMode.WIREGUARD_VPN,
                accent = MaterialTheme.colorScheme.secondary,
                icon = Icons.Rounded.VpnKey,
                onClick = { onSelectMode(AppProtectionMode.WIREGUARD_VPN) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun VpnEngineSwitcherPill(
    selectedEngine: VpnEngineMode,
    activeEngine: VpnEngineMode?,
    onSelectEngine: (VpnEngineMode) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            ModeTabItem(
                title = "TCP 443 (Önerilen)",
                isSelected = selectedEngine == VpnEngineMode.TCP_443_OPENVPN,
                isActiveConnection = activeEngine == VpnEngineMode.TCP_443_OPENVPN,
                accent = EmeraldPrimary,
                icon = Icons.Rounded.Lock,
                onClick = { onSelectEngine(VpnEngineMode.TCP_443_OPENVPN) },
                modifier = Modifier.weight(1f)
            )
            ModeTabItem(
                title = "UDP • WG",
                isSelected = selectedEngine == VpnEngineMode.UDP_AMNEZIA_WG,
                isActiveConnection = activeEngine == VpnEngineMode.UDP_AMNEZIA_WG,
                accent = SkySecondary,
                icon = Icons.Rounded.VpnKey,
                onClick = { onSelectEngine(VpnEngineMode.UDP_AMNEZIA_WG) },
                modifier = Modifier.weight(0.85f)
            )
        }
    }
}

@Composable
private fun ModeTabItem(
    title: String,
    isSelected: Boolean,
    isActiveConnection: Boolean,
    accent: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isSelected) accent.copy(alpha = 0.16f) else Color.Transparent
    val contentColor = if (isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (isActiveConnection) {
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
        }
    }
}

@Composable
private fun ProtectionHeroCard(
    mode: AppProtectionMode,
    vpnEngineMode: VpnEngineMode,
    connectionState: VpnConnectionState,
    wgHealthStatus: WireGuardHealthStatus,
    openVpnHealthStatus: OpenVpnHealthStatus,
    targetLabel: String,
    otherModeHint: String?,
    canStart: Boolean,
    onToggleVpn: () -> Unit,
    onOptimizeWireGuard: () -> Unit,
    onRecheckHealth: () -> Unit,
    onTryNextOpenVpnServer: () -> Unit
) {
    val isConnected = connectionState == VpnConnectionState.CONNECTED
    val isConnecting = connectionState == VpnConnectionState.CONNECTING
    val isTcp443Mode = mode == AppProtectionMode.WIREGUARD_VPN && vpnEngineMode == VpnEngineMode.TCP_443_OPENVPN
    val isWgMode = mode == AppProtectionMode.WIREGUARD_VPN && vpnEngineMode == VpnEngineMode.UDP_AMNEZIA_WG

    val isHealthStalled = isConnected && (
        (isWgMode && wgHealthStatus is WireGuardHealthStatus.Stalled) ||
            (isTcp443Mode && openVpnHealthStatus is OpenVpnHealthStatus.Stalled)
        )
    val isHealthChecking = isConnected && (
        (isWgMode && (wgHealthStatus is WireGuardHealthStatus.Verifying || wgHealthStatus is WireGuardHealthStatus.Optimizing)) ||
            (isTcp443Mode && (openVpnHealthStatus is OpenVpnHealthStatus.Verifying || openVpnHealthStatus is OpenVpnHealthStatus.Switching))
        )

    val activeBrandColor = when {
        isTcp443Mode -> EmeraldPrimary
        isWgMode -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.primary
    }

    val accentColor by animateColorAsState(
        targetValue = when {
            isHealthStalled -> AmberConnecting
            isHealthChecking -> AmberConnecting
            connectionState == VpnConnectionState.CONNECTED -> activeBrandColor
            connectionState == VpnConnectionState.CONNECTING -> AmberConnecting
            connectionState == VpnConnectionState.ERROR -> CoralError
            else -> MaterialTheme.colorScheme.outline
        },
        animationSpec = tween(400),
        label = "accentColor"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (isConnected) accentColor.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp, horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(180.dp)
            ) {
                if (isConnected) {
                    Box(
                        modifier = Modifier
                            .size(156.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.14f))
                    )
                }

                Box(
                    modifier = Modifier
                        .size(148.dp)
                        .clip(CircleShape)
                        .border(
                            width = 2.dp,
                            color = accentColor.copy(alpha = if (isConnected) 0.55f else 0.3f),
                            shape = CircleShape
                        )
                )

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(126.dp)
                        .clip(CircleShape)
                        .background(
                            brush = Brush.verticalGradient(
                                colors = if (isConnected) {
                                    listOf(accentColor, accentColor.copy(alpha = 0.78f))
                                } else {
                                    listOf(
                                        MaterialTheme.colorScheme.surfaceVariant,
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
                                    )
                                }
                            )
                        )
                        .clickable(
                            enabled = !isConnecting && (isConnected || canStart),
                            onClick = onToggleVpn
                        )
                ) {
                    if (isConnecting || isHealthChecking) {
                        CircularProgressIndicator(
                            color = if (isHealthChecking) MaterialTheme.colorScheme.onPrimary else AmberConnecting,
                            strokeWidth = 3.5.dp,
                            modifier = Modifier.size(42.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PowerSettingsNew,
                            contentDescription = if (isConnected) "Bağlantıyı kes" else "Korumayı başlat",
                            tint = when {
                                isConnected -> MaterialTheme.colorScheme.onPrimary
                                !canStart -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.size(50.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Surface(
                shape = RoundedCornerShape(50),
                color = accentColor.copy(alpha = 0.15f)
            ) {
                val badgeText = when {
                    isConnected && isTcp443Mode -> {
                        when (openVpnHealthStatus) {
                            is OpenVpnHealthStatus.Healthy -> "TCP 443 AKTİF • ${openVpnHealthStatus.latencyMs} ms"
                            is OpenVpnHealthStatus.Verifying -> "İNTERNET DOĞRULANIYOR..."
                            is OpenVpnHealthStatus.Switching -> "SUNUCU DEĞİŞTİRİLİYOR..."
                            is OpenVpnHealthStatus.Stalled -> "İNTERNET YAVAŞ / YANIT YOK"
                            OpenVpnHealthStatus.Idle -> "TCP 443 BAĞLI"
                        }
                    }
                    isConnected && isWgMode -> {
                        when (wgHealthStatus) {
                            is WireGuardHealthStatus.Healthy -> "VPN AKTİF • ${wgHealthStatus.latencyMs} ms"
                            is WireGuardHealthStatus.Verifying -> "İNTERNET DOĞRULANIYOR..."
                            is WireGuardHealthStatus.Optimizing -> "EN İYİ AYAR ARANIYOR..."
                            is WireGuardHealthStatus.Stalled -> "İNTERNET YOK / ÇOK YAVAŞ"
                            WireGuardHealthStatus.Idle -> "AMNEZIAWG BAĞLI"
                        }
                    }
                    isConnected -> "DNS KORUMASI AKTİF"
                    isConnecting -> "BAĞLANIYOR..."
                    connectionState == VpnConnectionState.ERROR -> "BAĞLANTI HATASI"
                    else -> "KORUMA KAPALI"
                }
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (connectionState == VpnConnectionState.DISCONNECTED) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        accentColor
                    },
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = when {
                    isConnected && isTcp443Mode -> {
                        when (openVpnHealthStatus) {
                            is OpenVpnHealthStatus.Healthy ->
                                "$targetLabel • ${openVpnHealthStatus.endpoint} (HTTPS Port 443)"
                            is OpenVpnHealthStatus.Switching ->
                                openVpnHealthStatus.message
                            is OpenVpnHealthStatus.Verifying ->
                                openVpnHealthStatus.message
                            is OpenVpnHealthStatus.Stalled ->
                                openVpnHealthStatus.reason
                            OpenVpnHealthStatus.Idle ->
                                "Trafiğiniz HTTPS görünümlü TCP 443 tüneliyle şifreleniyor"
                        }
                    }
                    isConnected && isWgMode -> {
                        when (wgHealthStatus) {
                            is WireGuardHealthStatus.Healthy ->
                                "$targetLabel • ${wgHealthStatus.endpoint} (MTU ${wgHealthStatus.mtu})"
                            is WireGuardHealthStatus.Optimizing ->
                                wgHealthStatus.progressText
                            is WireGuardHealthStatus.Verifying ->
                                wgHealthStatus.attemptLabel.ifBlank { "Tünel üzerinden internet akışı test ediliyor..." }
                            is WireGuardHealthStatus.Stalled ->
                                wgHealthStatus.reason
                            WireGuardHealthStatus.Idle ->
                                "Tüm trafiğiniz $targetLabel tüneliyle şifreleniyor"
                        }
                    }
                    isConnected ->
                        "DNS sorgularınız $targetLabel ile şifreleniyor"
                    isConnecting ->
                        "$targetLabel tüneli hazırlanıyor..."
                    connectionState == VpnConnectionState.ERROR ->
                        "Tekrar bağlanmak için düğmeye dokunun"
                    isTcp443Mode ->
                        "Başlatmak için güç düğmesine dokunun (otomatik TCP 443 sunucu)"
                    isWgMode && !canStart ->
                        "Başlatmak için aşağıdan bir WireGuard profili ekleyin"
                    else ->
                        "Başlatmak için güç düğmesine dokunun"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (isHealthStalled && isWgMode) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onOptimizeWireGuard,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmberConnecting,
                            contentColor = Color.Black
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Otomatik Onar")
                    }
                    OutlinedButton(onClick = onRecheckHealth) {
                        Text("Tekrar Test Et")
                    }
                }
            }

            if (isHealthStalled && isTcp443Mode) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onTryNextOpenVpnServer,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmberConnecting,
                            contentColor = Color.Black
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sonraki Sunucu")
                    }
                    OutlinedButton(onClick = onRecheckHealth) {
                        Text("Tekrar Test Et")
                    }
                }
            }

            if (otherModeHint != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                ) {
                    Text(
                        text = otherModeHint,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WireGuardLowSpeedCard(
    tuning: WireGuardTuningOptions,
    isBusy: Boolean,
    hasProfile: Boolean,
    onToggleIpv4Only: (Boolean) -> Unit,
    onSelectMtu: (Int) -> Unit,
    onSelectPort: (Int) -> Unit,
    onSelectDns: (WireGuardDnsPreset) -> Unit,
    onSelectDpiMode: (WireGuardDpiMode) -> Unit,
    onOptimizeClick: () -> Unit
) {
    var expanded by remember { mutableStateOf(true) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Kısıtlı Ağ & DPI Aşma Ayarları",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "${tuning.dpiMode.label} • Port ${tuning.preferredWarpPort} • MTU ${tuning.mtu}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "AmneziaWG DPI Gizleme (Kısıtlı / Yavaş Ağlar İçin)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        WireGuardDpiMode.entries.forEach { dpi ->
                            FilterChip(
                                selected = tuning.dpiMode == dpi,
                                onClick = { onSelectDpiMode(dpi) },
                                label = { Text(dpi.label) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Yalnızca IPv4 (Önerilen)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Yavaş Wi-Fi ve IPv6 takılmalarını önler",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = tuning.ipv4Only,
                            onCheckedChange = onToggleIpv4Only
                        )
                    }

                    Text("MTU (Paket Boyutu)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        WireGuardTuningOptions.mtuOptions.forEach { (mtuVal, label) ->
                            FilterChip(
                                selected = tuning.mtu == mtuVal,
                                onClick = { onSelectMtu(mtuVal) },
                                label = { Text(label) }
                            )
                        }
                    }

                    Text("WARP Portu (4500/500 genelde kısıtlanmaz)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        WireGuardTuningOptions.warpPortOptions.forEach { port ->
                            FilterChip(
                                selected = tuning.preferredWarpPort == port,
                                onClick = { onSelectPort(port) },
                                label = { Text(if (port == 4500) "4500 (Önerilen)" else port.toString()) }
                            )
                        }
                    }

                    Text("Tünel İçi DNS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        WireGuardDnsPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = tuning.dnsPreset == preset,
                                onClick = { onSelectDns(preset) },
                                label = { Text(preset.label) }
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = onOptimizeClick,
                        enabled = hasProfile && !isBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("En İyi Ayar Aranıyor...")
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Otomatik En İyi Port ve MTU Bul")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveDnsStatsRow(stats: VpnStats) {
    var elapsedSec by remember(stats.connectedSinceMs) { mutableLongStateOf(0L) }

    LaunchedEffect(stats.connectedSinceMs) {
        val start = stats.connectedSinceMs ?: return@LaunchedEffect
        while (true) {
            elapsedSec = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
            delay(1000L)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatMiniCard(
            title = "Sorgu",
            value = stats.totalQueries.toString(),
            accent = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        StatMiniCard(
            title = "Ort. Gecikme",
            value = stats.avgLatencyMs?.let { "$it ms" } ?: "—",
            accent = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        StatMiniCard(
            title = "Süre",
            value = formatDuration(elapsedSec),
            accent = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun LiveWireGuardStatsRow(stats: WireGuardTrafficStats) {
    var elapsedSec by remember(stats.connectedSinceMs) { mutableLongStateOf(0L) }

    LaunchedEffect(stats.connectedSinceMs) {
        val start = stats.connectedSinceMs ?: return@LaunchedEffect
        while (true) {
            elapsedSec = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
            delay(1000L)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatMiniCard(
            title = "İndirilen",
            value = WireGuardConfigHelper.formatBytes(stats.rxBytes),
            accent = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.weight(1f)
        )
        StatMiniCard(
            title = "Gönderilen",
            value = WireGuardConfigHelper.formatBytes(stats.txBytes),
            accent = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.weight(1f)
        )
        StatMiniCard(
            title = "Süre",
            value = formatDuration(elapsedSec),
            accent = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StatMiniCard(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun WireGuardImportCard(
    isProvisioningWarp: Boolean,
    onGenerateFreeWarp: () -> Unit,
    onImportFile: () -> Unit,
    onScanQr: () -> Unit,
    onPasteText: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Ücretsiz VPN Profili Oluştur veya İçe Aktar",
                style = MaterialTheme.typography.titleMedium
            )
            Button(
                onClick = onGenerateFreeWarp,
                enabled = !isProvisioningWarp,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isProvisioningWarp) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Ücretsiz WARP Oluşturuluyor...")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Tek Dokunuşla Ücretsiz WARP Oluştur")
                }
            }
            Text(
                text = "Hesap veya link gerekmez: Cihazınıza özel şifreli Cloudflare WARP WireGuard anahtarı doğrudan oluşturulur.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onImportFile,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileOpen,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(".conf", maxLines = 1)
                }

                FilledTonalButton(
                    onClick = onScanQr,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("QR Tara", maxLines = 1)
                }

                OutlinedButton(
                    onClick = onPasteText,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPaste,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Yapıştır", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun EmptyWireGuardProfilesCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.VpnKey,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = "Henüz WireGuard profili yok",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Yukarıdaki 'Tek Dokunuşla Ücretsiz WARP Oluştur' düğmesine basarak anında şifreli VPN profili oluşturabilir veya kendi .conf / QR kodunuzu ekleyebilirsiniz.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WireGuardProfileCard(
    profile: WireGuardProfile,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                SkySecondary.copy(alpha = 0.12f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = if (isSelected) Icons.Rounded.CheckCircle
                else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (isSelected) MaterialTheme.colorScheme.secondary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp)
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Sunucu: ${profile.endpointPreview}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(2.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (profile.addressPreview.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "IP: ${profile.addressPreview}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (profile.dnsPreview.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "DNS: ${profile.dnsPreview}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Profili sil",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun FreeWireGuardGuideCard(
    onOpenProtonPage: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Alternatif Ücretsiz VPN Seçenekleri",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "• En kolay ve hızlı yöntem: Yukarıdaki 'Tek Dokunuşla Ücretsiz WARP Oluştur' düğmesidir. Her cihaz kendi özel anahtarını ürettiği için başkalarıyla çakışmaz.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "• Farklı ülke IP'si isterseniz Proton VPN Free hesabınızdan indirdiğiniz .conf veya QR kodunu da yukarıdan ekleyebilirsiniz.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenProtonPage,
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Proton VPN Free Sayfasını Aç")
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveServerTestCard(
    server: DnsServer,
    testResult: ServerTestResult,
    onTestClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Dns,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Seçili: ${server.name}",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = server.dohUrl,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                FilledTonalButton(
                    onClick = onTestClick,
                    enabled = testResult !is ServerTestResult.Testing,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    if (testResult is ServerTestResult.Testing) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Test Et")
                }
            }

            when (testResult) {
                is ServerTestResult.Success -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmeraldPrimary.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${testResult.serverName} yanıt verdi: ${testResult.latencyMs} ms (DoH çalışıyor)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
                is ServerTestResult.Failure -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CoralError.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Test başarısız: ${testResult.message}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
                else -> Unit
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DnsServerCard(
    server: DnsServer,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = if (isSelected) Icons.Rounded.CheckCircle
                else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp)
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = server.name,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = server.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = server.dohUrl,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (server.tags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        server.tags.forEach { tag ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = tag,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Sunucuyu sil",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CoralError.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, CoralError.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDismiss) {
                Text("Kapat")
            }
        }
    }
}

@Composable
private fun InfoBanner(
    message: String,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = EmeraldPrimary.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDismiss) {
                Text("Tamam")
            }
        }
    }
}

@Composable
private fun PasteWireGuardDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, rawConfig: String) -> String?
) {
    var profileName by remember { mutableStateOf("") }
    var configText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("WireGuard Config Yapıştır") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = profileName,
                    onValueChange = {
                        profileName = it
                        errorMessage = null
                    },
                    label = { Text("Profil Adı (İsteğe Bağlı)") },
                    placeholder = { Text("Örn: Proton Hollanda") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = configText,
                    onValueChange = {
                        configText = it
                        errorMessage = null
                    },
                    label = { Text("WireGuard .conf İçeriği") },
                    placeholder = { Text("[Interface]\nPrivateKey = ...\nAddress = ...\n\n[Peer]\nPublicKey = ...\nEndpoint = ...") },
                    minLines = 6,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    errorMessage = onSave(profileName, configText)
                }
            ) {
                Text("Ekle")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("İptal")
            }
        }
    )
}

@Composable
private fun AddCustomServerDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, url: String, bootstrapIps: String) -> String?
) {
    var name by remember { mutableStateOf("") }
    var dohUrl by remember { mutableStateOf("https://") }
    var bootstrapIps by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Özel DoH Sunucusu Ekle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorMessage = null
                    },
                    label = { Text("Sunucu Adı") },
                    placeholder = { Text("Örn: NextDNS") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = dohUrl,
                    onValueChange = {
                        dohUrl = it
                        errorMessage = null
                    },
                    label = { Text("DoH URL (RFC 8484)") },
                    placeholder = { Text("https://dns.nextdns.io/...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = bootstrapIps,
                    onValueChange = {
                        bootstrapIps = it
                        errorMessage = null
                    },
                    label = { Text("Bootstrap IP (İsteğe Bağlı)") },
                    placeholder = { Text("45.90.28.0, 45.90.30.0") },
                    supportingText = {
                        Text("DoH alan adını İSS DNS'i kullanmadan doğrudan çözmek için virgülle ayrılmış IP girin.")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    errorMessage = onSave(name, dohUrl, bootstrapIps)
                }
            ) {
                Text("Kaydet")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("İptal")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsBottomSheet(
    ipv6Enabled: Boolean,
    onToggleIpv6: (Boolean) -> Unit,
    onOpenSystemVpnSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Ayarlar",
                style = MaterialTheme.typography.titleLarge
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "IPv6 DNS Yönlendirmesi (DoH Modu)",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "IPv6 ağlarında DNS sorgularını da yerel tünelden geçirir.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = ipv6Enabled,
                    onCheckedChange = onToggleIpv6
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Her Zaman Açık VPN (Always-On)",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Cihaz yeniden başladığında PulseDNS'in otomatik aktif olması için Android VPN ayarlarından 'Her zaman açık VPN' seçeneğini etkinleştirebilirsiniz.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onOpenSystemVpnSettings,
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Android VPN Ayarlarını Aç")
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

            Text(
                text = "Şifreli DNS modu yalnızca DNS trafiğini HTTPS (DoH) üzerinden geçirir. Tam VPN modunda ise kısıtlı ağlardan geçebilen OpenVPN TCP 443 (HTTPS benzeri) veya AmneziaWG (UDP) kullanabilirsiniz.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun OpenVpnTcp443ActionsCard(
    isFetching: Boolean,
    serverCount: Int,
    onRefreshServers: () -> Unit,
    onImportOvpnFile: () -> Unit,
    onTryNextServer: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OpenVPN over TCP 443",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Standart tarayıcı/HTTPS trafiği gibi geçer • Hesap gerekmez",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldPrimary
                    )
                }
            }

            Button(
                onClick = onRefreshServers,
                enabled = !isFetching,
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldPrimary,
                    contentColor = Color.Black
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isFetching) {
                    CircularProgressIndicator(
                        color = Color.Black,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Canlı TCP 443 Sunucuları Alınıyor...")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (serverCount > 0) {
                            "Canlı TCP 443 Listesini Yenile ($serverCount)"
                        } else {
                            "Ücretsiz Canlı TCP 443 Sunucuları Getir"
                        }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onImportOvpnFile,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(".ovpn İçe Aktar", maxLines = 1)
                }
                if (serverCount > 1) {
                    FilledTonalButton(
                        onClick = onTryNextServer,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sonraki", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenVpnServerCard(
    server: OpenVpnServer,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val borderColor = if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                EmeraldPrimary.copy(alpha = 0.09f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = server.countryFlag,
                style = MaterialTheme.typography.headlineSmall
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = server.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (server.isCustom) {
                        server.endpointPreview
                    } else {
                        "${server.ip}:${server.port} • ${server.pingMs} ms • ${server.formattedSpeed}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Profili sil",
                        tint = CoralError
                    )
                }
            }
            Icon(
                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        }
    }
}

@Composable
private fun EmptyOpenVpnServersCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Henüz sunucu listesi yüklenmedi",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            )
            Text(
                text = "Yukarıdaki güç düğmesine dokunduğunuzda uygulama otomatik olarak ücretsiz canlı TCP 443 sunucularını çekip en uygun olanına bağlanır. İsterseniz kendi .ovpn dosyanızı da ekleyebilirsiniz.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun Tcp443ProtocolNoteCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = SkySecondary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Neden TCP 443? Birçok kısıtlı ağ UDP portlarını engeller veya yavaşlatır. TCP 443 ise standart HTTPS web trafiği portu olduğu için açık kalır. Shadowsocks / VLESS / Trojan protokolleri +63 MB harici çekirdek ve kişisel sunucu linki gerektirdiği için uygulama boyutunu küçük tutmak adına bu sürümde hafif ve hesapsız OpenVPN TCP 443 kullanıldı.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
