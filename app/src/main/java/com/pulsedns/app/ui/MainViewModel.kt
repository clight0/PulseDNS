package com.pulsedns.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pulsedns.app.PulseDnsApp
import com.pulsedns.app.data.AdminOpResult
import com.pulsedns.app.data.AnnouncementsLocalState
import com.pulsedns.app.data.DnsSettings
import com.pulsedns.app.data.OpenVpnSettings
import com.pulsedns.app.data.WireGuardSettings
import com.pulsedns.app.model.AnnouncementCategory
import com.pulsedns.app.model.AnnouncementMessage
import com.pulsedns.app.model.AppProtectionMode
import com.pulsedns.app.model.AppUpdateInfo
import com.pulsedns.app.model.DnsServer
import com.pulsedns.app.model.DnsUrlValidator
import com.pulsedns.app.model.OpenVpnConfigHelper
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
import com.pulsedns.app.net.CloudflareWarpProvisioner
import com.pulsedns.app.net.DohClient
import com.pulsedns.app.net.VpnGateClient
import com.pulsedns.app.vpn.DnsVpnService
import com.pulsedns.app.vpn.VpnStateHolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val selectedTab: AppProtectionMode = AppProtectionMode.DNS_ONLY,
    val settings: DnsSettings = DnsSettings(),
    val wgSettings: WireGuardSettings = WireGuardSettings(),
    val openVpnSettings: OpenVpnSettings = OpenVpnSettings(),
    val connectionState: VpnConnectionState = VpnConnectionState.DISCONNECTED,
    val connectedMode: AppProtectionMode? = null,
    val activeVpnEngine: VpnEngineMode? = null,
    val activeServer: DnsServer? = null,
    val activeWgProfile: WireGuardProfile? = null,
    val activeOpenVpnServer: OpenVpnServer? = null,
    val stats: VpnStats = VpnStats(),
    val wgStats: WireGuardTrafficStats = WireGuardTrafficStats(),
    val wgHealthStatus: WireGuardHealthStatus = WireGuardHealthStatus.Idle,
    val openVpnHealthStatus: OpenVpnHealthStatus = OpenVpnHealthStatus.Idle,
    val lastError: String? = null,
    val testResult: ServerTestResult = ServerTestResult.Idle,
    val infoMessage: String? = null,
    val isProvisioningWarp: Boolean = false,
    val isFetchingOpenVpnServers: Boolean = false,
    val announcementsState: AnnouncementsLocalState = AnnouncementsLocalState(),
    val unreadAnnouncementsCount: Int = 0,
    val popupAnnouncement: AnnouncementMessage? = null,
    val updateInfo: AppUpdateInfo? = null,
    val latestReleaseVersion: String? = null,
    val isAdminBusy: Boolean = false,
    val adminFeedback: AdminUiFeedback? = null,
    val updateFeedback: AdminUiFeedback? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as PulseDnsApp
    private val dnsRepo = app.preferencesRepository
    private val wgRepo = app.wireGuardRepository
    private val openVpnRepo = app.openVpnRepository
    private val announcementsRepo = app.announcementsRepository
    private val wgManager = app.wireGuardManager
    private val openVpnManager = app.openVpnManager

    // Always launch directly onto the DNS tab first, then let user switch to VPN tab.
    // If a full VPN is already actively running when returning to the app, reflect it.
    private val selectedTabFlow = MutableStateFlow(
        if (VpnStateHolder.connectedMode.value == AppProtectionMode.WIREGUARD_VPN &&
            (VpnStateHolder.connectionState.value == VpnConnectionState.CONNECTED ||
                VpnStateHolder.connectionState.value == VpnConnectionState.CONNECTING)
        ) {
            AppProtectionMode.WIREGUARD_VPN
        } else {
            AppProtectionMode.DNS_ONLY
        }
    )

    private val testResultFlow = MutableStateFlow<ServerTestResult>(ServerTestResult.Idle)
    private val infoMessageFlow = MutableStateFlow<String?>(null)
    private val provisioningWarpFlow = MutableStateFlow(false)
    private val fetchingOpenVpnFlow = MutableStateFlow(false)
    private val popupAnnouncementFlow = MutableStateFlow<AnnouncementMessage?>(null)
    private val updateInfoFlow = MutableStateFlow<AppUpdateInfo?>(null)
    private val latestReleaseVersionFlow = MutableStateFlow<String?>(null)
    private val adminBusyFlow = MutableStateFlow(false)
    private val adminFeedbackFlow = MutableStateFlow<AdminUiFeedback?>(null)
    private val updateFeedbackFlow = MutableStateFlow<AdminUiFeedback?>(null)

    private val vpnRuntimeFlow = combine(
        combine(
            VpnStateHolder.connectionState,
            VpnStateHolder.connectedMode,
            VpnStateHolder.activeVpnEngine,
            VpnStateHolder.activeServer,
            VpnStateHolder.activeWgProfile
        ) { conn, mode, engine, dns, wg ->
            listOf(conn, mode, engine, dns, wg)
        },
        combine(
            VpnStateHolder.activeOpenVpnServer,
            VpnStateHolder.stats,
            VpnStateHolder.wgStats,
            VpnStateHolder.wgHealthStatus,
            VpnStateHolder.openVpnHealthStatus,
            VpnStateHolder.lastError
        ) { values ->
            values
        }
    ) { left, right ->
        VpnRuntimeSnapshot(
            connectionState = left[0] as VpnConnectionState,
            connectedMode = left[1] as AppProtectionMode?,
            activeVpnEngine = left[2] as VpnEngineMode?,
            activeServer = left[3] as DnsServer?,
            activeWgProfile = left[4] as WireGuardProfile?,
            activeOpenVpnServer = right[0] as OpenVpnServer?,
            stats = right[1] as VpnStats,
            wgStats = right[2] as WireGuardTrafficStats,
            wgHealthStatus = right[3] as WireGuardHealthStatus,
            openVpnHealthStatus = right[4] as OpenVpnHealthStatus,
            lastError = right[5] as String?
        )
    }

    private val adminUiFlow = combine(
        announcementsRepo.localStateFlow,
        popupAnnouncementFlow,
        updateInfoFlow,
        latestReleaseVersionFlow,
        adminBusyFlow,
        adminFeedbackFlow,
        updateFeedbackFlow
    ) { values ->
        val localState = values[0] as AnnouncementsLocalState
        val unread = localState.bundle.messages.count { it.id !in localState.seenIds }
        AdminUiSnapshot(
            localState = localState,
            unreadCount = unread,
            popup = values[1] as AnnouncementMessage?,
            updateInfo = values[2] as AppUpdateInfo?,
            latestRelease = values[3] as String?,
            busy = values[4] as Boolean,
            adminFeedback = values[5] as AdminUiFeedback?,
            updateFeedback = values[6] as AdminUiFeedback?
        )
    }

    private val extrasFlow = combine(
        testResultFlow,
        infoMessageFlow,
        provisioningWarpFlow,
        fetchingOpenVpnFlow
    ) { test, info, warp, fetchingOvpn ->
        UiExtras(test, info, warp, fetchingOvpn)
    }

    private val settingsBundleFlow = combine(
        selectedTabFlow,
        dnsRepo.settingsFlow,
        wgRepo.settingsFlow,
        openVpnRepo.settingsFlow
    ) { tab, dns, wg, ovpn ->
        SettingsBundle(tab, dns, wg, ovpn)
    }

    val uiState: StateFlow<MainUiState> = combine(
        settingsBundleFlow,
        vpnRuntimeFlow,
        extrasFlow,
        adminUiFlow
    ) { settingsBundle, runtime, extras, admin ->
        MainUiState(
            selectedTab = settingsBundle.selectedTab,
            settings = settingsBundle.dnsSettings,
            wgSettings = settingsBundle.wgSettings,
            openVpnSettings = settingsBundle.openVpnSettings,
            connectionState = runtime.connectionState,
            connectedMode = runtime.connectedMode,
            activeVpnEngine = runtime.activeVpnEngine,
            activeServer = runtime.activeServer,
            activeWgProfile = runtime.activeWgProfile,
            activeOpenVpnServer = runtime.activeOpenVpnServer,
            stats = runtime.stats,
            wgStats = runtime.wgStats,
            wgHealthStatus = runtime.wgHealthStatus,
            openVpnHealthStatus = runtime.openVpnHealthStatus,
            lastError = runtime.lastError,
            testResult = extras.testResult,
            infoMessage = extras.infoMessage,
            isProvisioningWarp = extras.isProvisioningWarp,
            isFetchingOpenVpnServers = extras.isFetchingOpenVpnServers,
            announcementsState = admin.localState,
            unreadAnnouncementsCount = admin.unreadCount,
            popupAnnouncement = admin.popup,
            updateInfo = admin.updateInfo,
            latestReleaseVersion = admin.latestRelease,
            isAdminBusy = admin.busy,
            adminFeedback = admin.adminFeedback,
            updateFeedback = admin.updateFeedback
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainUiState()
    )

    init {
        refreshAnnouncementsAndUpdateCheck(showPopupIfUnseen = true)
    }

    fun setActiveMode(mode: AppProtectionMode) {
        selectedTabFlow.value = mode
        viewModelScope.launch {
            wgRepo.setActiveMode(mode)
        }
    }

    fun selectServer(server: DnsServer) {
        viewModelScope.launch {
            testResultFlow.value = ServerTestResult.Idle
            dnsRepo.selectServer(server.id)
            if (isDnsRunning()) {
                DnsVpnService.reload(getApplication())
            }
        }
    }

    fun addCustomServer(
        name: String,
        rawUrl: String,
        rawBootstrapIps: String
    ): String? {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            return "Lütfen sunucu için bir ad girin."
        }
        val urlError = DnsUrlValidator.validateDohUrl(rawUrl)
        if (urlError != null) return urlError

        val ipsResult = DnsUrlValidator.parseBootstrapIps(rawBootstrapIps)
        if (ipsResult.isFailure) {
            return ipsResult.exceptionOrNull()?.message ?: "Geçersiz bootstrap IP."
        }

        val bootstrapIps = ipsResult.getOrDefault(emptyList())
        viewModelScope.launch {
            testResultFlow.value = ServerTestResult.Idle
            dnsRepo.addCustomServer(trimmedName, rawUrl.trim(), bootstrapIps)
            if (isDnsRunning()) {
                DnsVpnService.reload(getApplication())
            }
        }
        return null
    }

    fun deleteCustomServer(serverId: String) {
        viewModelScope.launch {
            val wasActive = uiState.value.activeServer?.id == serverId
            dnsRepo.deleteCustomServer(serverId)
            if (wasActive && isDnsRunning()) {
                DnsVpnService.reload(getApplication())
            }
        }
    }

    fun setIpv6Enabled(enabled: Boolean) {
        viewModelScope.launch {
            dnsRepo.setIpv6Enabled(enabled)
            if (isDnsRunning()) {
                DnsVpnService.reload(getApplication())
            }
        }
    }

    fun testSelectedServer() {
        val server = uiState.value.settings.selectedServer
        viewModelScope.launch {
            testResultFlow.value = ServerTestResult.Testing
            testResultFlow.value = DohClient.testServer(server)
        }
    }

    fun generateFreeWarpProfile() {
        if (provisioningWarpFlow.value) return
        viewModelScope.launch {
            provisioningWarpFlow.value = true
            VpnStateHolder.clearError()
            try {
                val wgSettings = uiState.value.wgSettings
                val tuning = wgSettings.tuning
                val count = wgSettings.profiles.count {
                    it.name.startsWith("Cloudflare WARP", ignoreCase = true)
                }
                val label = if (count == 0) {
                    "Cloudflare WARP (Ücretsiz)"
                } else {
                    "Cloudflare WARP #${count + 1}"
                }

                val result = CloudflareWarpProvisioner.provisionFreeWarpProfile(
                    customPort = tuning.preferredWarpPort,
                    ipv4Only = tuning.ipv4Only,
                    mtu = tuning.mtu,
                    dns = tuning.dnsPreset.dnsValue,
                    profileName = label
                )
                if (result.isSuccess) {
                    val parsed = result.getOrThrow()
                    val saved = wgRepo.addProfile(
                        name = label,
                        normalizedConfig = parsed.normalizedConfig,
                        endpointPreview = parsed.endpoint,
                        addressPreview = parsed.address,
                        dnsPreview = parsed.dns
                    )
                    wgRepo.setActiveMode(AppProtectionMode.WIREGUARD_VPN)
                    selectedTabFlow.value = AppProtectionMode.WIREGUARD_VPN
                    infoMessageFlow.value = "'${saved.name}' düşük hız ayarlarıyla oluşturuldu (Port ${tuning.preferredWarpPort} • MTU ${tuning.mtu} • IPv4). Bağlanmak için güç düğmesine dokunun."
                } else {
                    VpnStateHolder.setError(
                        result.exceptionOrNull()?.message
                            ?: "Ücretsiz WARP profili oluşturulamadı."
                    )
                }
            } finally {
                provisioningWarpFlow.value = false
            }
        }
    }

    fun setWgIpv4Only(enabled: Boolean) {
        viewModelScope.launch {
            wgRepo.setIpv4Only(enabled)
            reloadWgIfRunning()
        }
    }

    fun setWgMtu(mtu: Int) {
        viewModelScope.launch {
            wgRepo.setMtu(mtu)
            reloadWgIfRunning()
        }
    }

    fun setWgPreferredPort(port: Int) {
        viewModelScope.launch {
            wgRepo.setPreferredWarpPort(port)
            reloadWgIfRunning()
        }
    }

    fun setWgDnsPreset(preset: WireGuardDnsPreset) {
        viewModelScope.launch {
            wgRepo.setDnsPreset(preset)
            reloadWgIfRunning()
        }
    }

    fun setWgDpiMode(mode: WireGuardDpiMode) {
        viewModelScope.launch {
            wgRepo.setDpiMode(mode)
            reloadWgIfRunning()
        }
    }

    fun optimizeWireGuardConnection() {
        wgManager.optimizeCurrentProfileAsync()
    }

    fun recheckWireGuardHealth() {
        wgManager.recheckHealthAsync()
    }

    private suspend fun reloadWgIfRunning() {
        if (isWireGuardRunning()) {
            val selected = wgRepo.getCurrentSettings().selectedProfile ?: return
            wgManager.connect(selected)
        }
    }

    fun selectWireGuardProfile(profile: WireGuardProfile) {
        viewModelScope.launch {
            wgRepo.selectProfile(profile.id)
            if (isWireGuardRunning()) {
                wgManager.connect(profile)
            }
        }
    }

    fun importWireGuardConfig(rawConfig: String, customName: String? = null): String? {
        val parsedResult = WireGuardConfigHelper.parseAndValidate(
            rawConfig = rawConfig,
            fallbackName = customName
        )
        if (parsedResult.isFailure) {
            return parsedResult.exceptionOrNull()?.message ?: "WireGuard yapılandırması okunamadı."
        }

        val parsed = parsedResult.getOrThrow()
        val finalName = customName?.trim()?.takeIf { it.isNotEmpty() } ?: parsed.suggestedName

        viewModelScope.launch {
            val saved = wgRepo.addProfile(
                name = finalName,
                normalizedConfig = parsed.normalizedConfig,
                endpointPreview = parsed.endpoint,
                addressPreview = parsed.address,
                dnsPreview = parsed.dns
            )
            wgRepo.setActiveMode(AppProtectionMode.WIREGUARD_VPN)
            selectedTabFlow.value = AppProtectionMode.WIREGUARD_VPN
            infoMessageFlow.value = "'${saved.name}' WireGuard profili eklendi."
            if (isWireGuardRunning()) {
                wgManager.connect(saved)
            }
        }
        return null
    }

    fun deleteWireGuardProfile(profileId: String) {
        viewModelScope.launch {
            val wasActive = uiState.value.activeWgProfile?.id == profileId && isWireGuardRunning()
            wgRepo.deleteProfile(profileId)
            if (wasActive) {
                wgManager.disconnect()
            }
        }
    }

    fun refreshAnnouncementsAndUpdateCheck(showPopupIfUnseen: Boolean = false) {
        viewModelScope.launch {
            adminBusyFlow.value = true
            try {
                when (val res = announcementsRepo.fetchPublicAnnouncements()) {
                    is AdminOpResult.Success -> {
                        val bundle = res.data
                        val update = announcementsRepo.checkForControlledUpdate(bundle)
                        updateInfoFlow.value = if (update.hasUpdate) update else null

                        if (showPopupIfUnseen) {
                            val seen = announcementsRepo.getSeenIds()
                            val popup = bundle.messages
                                .filter { it.showPopup && it.id !in seen }
                                .maxByOrNull { it.createdAt }
                            if (popup != null) {
                                popupAnnouncementFlow.value = popup
                            }
                        }
                    }
                    is AdminOpResult.Error -> Unit
                }
                latestReleaseVersionFlow.value = announcementsRepo.fetchLatestReleaseVersion()
            } finally {
                adminBusyFlow.value = false
            }
        }
    }

    fun markAnnouncementsBoardOpened() {
        val msgs = uiState.value.announcementsState.bundle.messages
        viewModelScope.launch {
            announcementsRepo.markMessagesSeen(msgs)
        }
        popupAnnouncementFlow.value = null
    }

    fun dismissPopupAnnouncement() {
        val popup = popupAnnouncementFlow.value
        popupAnnouncementFlow.value = null
        if (popup != null) {
            viewModelScope.launch {
                announcementsRepo.markMessagesSeen(listOf(popup))
            }
        }
    }

    fun dismissUpdateDialog() {
        val current = updateInfoFlow.value
        if (current != null && !current.mandatory) {
            updateInfoFlow.value = null
        }
    }

    fun adminLogin(rawToken: String) {
        viewModelScope.launch {
            adminBusyFlow.value = true
            adminFeedbackFlow.value = null
            try {
                when (val res = announcementsRepo.verifyAndSaveAdminToken(rawToken)) {
                    is AdminOpResult.Success -> {
                        adminFeedbackFlow.value = AdminUiFeedback("Yönetici girişi başarılı!", isError = false)
                    }
                    is AdminOpResult.Error -> {
                        adminFeedbackFlow.value = AdminUiFeedback(res.message, isError = true)
                    }
                }
            } finally {
                adminBusyFlow.value = false
            }
        }
    }

    fun adminLogout() {
        viewModelScope.launch {
            announcementsRepo.clearAdminToken()
            adminFeedbackFlow.value = AdminUiFeedback("Çıkış yapıldı.", isError = false)
            updateFeedbackFlow.value = null
        }
    }

    fun publishAdminMessage(
        title: String,
        body: String,
        category: AnnouncementCategory,
        pinned: Boolean,
        showPopup: Boolean
    ) {
        viewModelScope.launch {
            adminBusyFlow.value = true
            adminFeedbackFlow.value = null
            try {
                when (
                    val res = announcementsRepo.publishAdminMessage(
                        title = title,
                        body = body,
                        category = category,
                        pinned = pinned,
                        showPopup = showPopup
                    )
                ) {
                    is AdminOpResult.Success -> {
                        val feedbackText = if (showPopup) {
                            "Pop-up mesaj tüm kullanıcılara gönderildi! Uygulamayı açınca/yenileyince otomatik görünür."
                        } else {
                            "Mesaj duyuru panosuna gönderildi!"
                        }
                        adminFeedbackFlow.value = AdminUiFeedback(feedbackText, isError = false)
                    }
                    is AdminOpResult.Error -> {
                        adminFeedbackFlow.value = AdminUiFeedback(res.message, isError = true)
                    }
                }
            } finally {
                adminBusyFlow.value = false
            }
        }
    }

    fun deleteAdminMessage(messageId: String) {
        viewModelScope.launch {
            adminBusyFlow.value = true
            adminFeedbackFlow.value = null
            try {
                when (val res = announcementsRepo.deleteAdminMessage(messageId)) {
                    is AdminOpResult.Success -> {
                        adminFeedbackFlow.value = AdminUiFeedback("Duyuru silindi.", isError = false)
                    }
                    is AdminOpResult.Error -> {
                        adminFeedbackFlow.value = AdminUiFeedback(res.message, isError = true)
                    }
                }
            } finally {
                adminBusyFlow.value = false
            }
        }
    }

    fun saveAdminUpdatePolicy(
        enabled: Boolean,
        version: String,
        mandatory: Boolean,
        note: String
    ) {
        viewModelScope.launch {
            adminBusyFlow.value = true
            updateFeedbackFlow.value = null
            try {
                when (
                    val res = announcementsRepo.saveAdminUpdatePolicy(
                        enabled = enabled,
                        version = version,
                        mandatory = mandatory,
                        note = note
                    )
                ) {
                    is AdminOpResult.Success -> {
                        val update = announcementsRepo.checkForControlledUpdate(res.data)
                        updateInfoFlow.value = if (update.hasUpdate) update else null
                        updateFeedbackFlow.value = AdminUiFeedback(
                            if (enabled) "Güncelleme bildirimi açıldı (v$version)." else "Güncelleme bildirimi kapatıldı.",
                            isError = false
                        )
                    }
                    is AdminOpResult.Error -> {
                        updateFeedbackFlow.value = AdminUiFeedback(res.message, isError = true)
                    }
                }
            } finally {
                adminBusyFlow.value = false
            }
        }
    }

    fun clearError() {
        VpnStateHolder.clearError()
    }

    fun clearInfoMessage() {
        infoMessageFlow.value = null
    }

    fun setVpnEngineMode(mode: VpnEngineMode) {
        viewModelScope.launch {
            openVpnRepo.setEngineMode(mode)
        }
    }

    fun refreshOpenVpnServers() {
        if (fetchingOpenVpnFlow.value) return
        viewModelScope.launch {
            fetchingOpenVpnFlow.value = true
            VpnStateHolder.clearError()
            try {
                val res = VpnGateClient.fetchLiveTcp443Servers()
                if (res.isSuccess) {
                    val servers = res.getOrThrow()
                    openVpnRepo.replaceLiveServers(servers)
                    infoMessageFlow.value = "${servers.size} canlı TCP 443 (HTTPS benzeri) sunucu güncellendi. Bağlanmak için güç düğmesine dokunun."
                } else {
                    VpnStateHolder.setError(
                        res.exceptionOrNull()?.message ?: "Canlı TCP 443 sunucuları alınamadı."
                    )
                }
            } finally {
                fetchingOpenVpnFlow.value = false
            }
        }
    }

    fun selectOpenVpnServer(server: OpenVpnServer) {
        viewModelScope.launch {
            openVpnRepo.selectServer(server.id)
            if (isOpenVpnRunning()) {
                openVpnManager.connect(server)
            }
        }
    }

    fun tryNextOpenVpnServer() {
        openVpnManager.tryNextServerAsync()
    }

    fun recheckOpenVpnHealth() {
        openVpnManager.recheckHealthAsync()
    }

    fun importOpenVpnConfig(rawConfig: String, customName: String? = null): String? {
        val parsed = OpenVpnConfigHelper.parseAndSanitize(
            rawConfig = rawConfig,
            fallbackName = customName
        )
        if (parsed.isFailure) {
            return parsed.exceptionOrNull()?.message ?: "Geçersiz OpenVPN (.ovpn) dosyası."
        }
        val meta = parsed.getOrThrow()
        val finalName = customName
            ?.substringAfterLast('/')
            ?.removeSuffix(".ovpn")
            ?.removeSuffix(".txt")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: meta.suggestedName

        viewModelScope.launch {
            val saved = openVpnRepo.addCustomProfile(
                name = finalName,
                host = meta.host,
                port = meta.port,
                protocol = meta.protocol,
                ovpnConfig = meta.normalizedConfig
            )
            wgRepo.setActiveMode(AppProtectionMode.WIREGUARD_VPN)
            selectedTabFlow.value = AppProtectionMode.WIREGUARD_VPN
            infoMessageFlow.value = "'${saved.name}' (${saved.endpointPreview}) eklendi."
            if (isOpenVpnRunning()) {
                openVpnManager.connect(saved)
            }
        }
        return null
    }

    fun deleteOpenVpnProfile(profileId: String) {
        viewModelScope.launch {
            val wasActive = uiState.value.activeOpenVpnServer?.id == profileId && isOpenVpnRunning()
            openVpnRepo.deleteCustomProfile(profileId)
            if (wasActive) {
                openVpnManager.disconnect()
            }
        }
    }

    private fun isDnsRunning(): Boolean {
        val state = VpnStateHolder.connectionState.value
        val mode = VpnStateHolder.connectedMode.value
        return mode == AppProtectionMode.DNS_ONLY &&
            (state == VpnConnectionState.CONNECTED || state == VpnConnectionState.CONNECTING)
    }

    private fun isWireGuardRunning(): Boolean {
        val state = VpnStateHolder.connectionState.value
        val mode = VpnStateHolder.connectedMode.value
        return mode == AppProtectionMode.WIREGUARD_VPN &&
            VpnStateHolder.activeVpnEngine.value == VpnEngineMode.UDP_AMNEZIA_WG &&
            (state == VpnConnectionState.CONNECTED || state == VpnConnectionState.CONNECTING)
    }

    private fun isOpenVpnRunning(): Boolean {
        val state = VpnStateHolder.connectionState.value
        val mode = VpnStateHolder.connectedMode.value
        return mode == AppProtectionMode.WIREGUARD_VPN &&
            VpnStateHolder.activeVpnEngine.value == VpnEngineMode.TCP_443_OPENVPN &&
            (state == VpnConnectionState.CONNECTED || state == VpnConnectionState.CONNECTING)
    }

    private data class SettingsBundle(
        val selectedTab: AppProtectionMode,
        val dnsSettings: DnsSettings,
        val wgSettings: WireGuardSettings,
        val openVpnSettings: OpenVpnSettings
    )

    private data class UiExtras(
        val testResult: ServerTestResult,
        val infoMessage: String?,
        val isProvisioningWarp: Boolean,
        val isFetchingOpenVpnServers: Boolean
    )

    private data class VpnRuntimeSnapshot(
        val connectionState: VpnConnectionState,
        val connectedMode: AppProtectionMode?,
        val activeVpnEngine: VpnEngineMode?,
        val activeServer: DnsServer?,
        val activeWgProfile: WireGuardProfile?,
        val activeOpenVpnServer: OpenVpnServer?,
        val stats: VpnStats,
        val wgStats: WireGuardTrafficStats,
        val wgHealthStatus: WireGuardHealthStatus,
        val openVpnHealthStatus: OpenVpnHealthStatus,
        val lastError: String?
    )

    private data class AdminUiSnapshot(
        val localState: AnnouncementsLocalState,
        val unreadCount: Int,
        val popup: AnnouncementMessage?,
        val updateInfo: AppUpdateInfo?,
        val latestRelease: String?,
        val busy: Boolean,
        val adminFeedback: AdminUiFeedback?,
        val updateFeedback: AdminUiFeedback?
    )
}
