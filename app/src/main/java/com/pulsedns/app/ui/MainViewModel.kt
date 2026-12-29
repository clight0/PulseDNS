package com.pulsedns.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pulsedns.app.PulseDnsApp
import com.pulsedns.app.data.DnsSettings
import com.pulsedns.app.data.WireGuardSettings
import com.pulsedns.app.model.AppProtectionMode
import com.pulsedns.app.model.DnsServer
import com.pulsedns.app.model.DnsUrlValidator
import com.pulsedns.app.model.ServerTestResult
import com.pulsedns.app.model.VpnConnectionState
import com.pulsedns.app.model.VpnStats
import com.pulsedns.app.model.WireGuardConfigHelper
import com.pulsedns.app.model.WireGuardProfile
import com.pulsedns.app.model.WireGuardTrafficStats
import com.pulsedns.app.net.DohClient
import com.pulsedns.app.vpn.DnsVpnService
import com.pulsedns.app.vpn.VpnStateHolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val settings: DnsSettings = DnsSettings(),
    val wgSettings: WireGuardSettings = WireGuardSettings(),
    val connectionState: VpnConnectionState = VpnConnectionState.DISCONNECTED,
    val connectedMode: AppProtectionMode? = null,
    val activeServer: DnsServer? = null,
    val activeWgProfile: WireGuardProfile? = null,
    val stats: VpnStats = VpnStats(),
    val wgStats: WireGuardTrafficStats = WireGuardTrafficStats(),
    val lastError: String? = null,
    val testResult: ServerTestResult = ServerTestResult.Idle,
    val infoMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as PulseDnsApp
    private val dnsRepo = app.preferencesRepository
    private val wgRepo = app.wireGuardRepository
    private val wgManager = app.wireGuardManager

    private val testResultFlow = MutableStateFlow<ServerTestResult>(ServerTestResult.Idle)
    private val infoMessageFlow = MutableStateFlow<String?>(null)

    private val vpnRuntimeFlow = combine(
        VpnStateHolder.connectionState,
        VpnStateHolder.connectedMode,
        VpnStateHolder.activeServer,
        VpnStateHolder.activeWgProfile,
        VpnStateHolder.stats,
        VpnStateHolder.wgStats,
        VpnStateHolder.lastError
    ) { values ->
        VpnRuntimeSnapshot(
            connectionState = values[0] as VpnConnectionState,
            connectedMode = values[1] as AppProtectionMode?,
            activeServer = values[2] as DnsServer?,
            activeWgProfile = values[3] as WireGuardProfile?,
            stats = values[4] as VpnStats,
            wgStats = values[5] as WireGuardTrafficStats,
            lastError = values[6] as String?
        )
    }

    val uiState: StateFlow<MainUiState> = combine(
        dnsRepo.settingsFlow,
        wgRepo.settingsFlow,
        vpnRuntimeFlow,
        testResultFlow,
        infoMessageFlow
    ) { dnsSettings, wgSettings, runtime, testResult, infoMsg ->
        MainUiState(
            settings = dnsSettings,
            wgSettings = wgSettings,
            connectionState = runtime.connectionState,
            connectedMode = runtime.connectedMode,
            activeServer = runtime.activeServer,
            activeWgProfile = runtime.activeWgProfile,
            stats = runtime.stats,
            wgStats = runtime.wgStats,
            lastError = runtime.lastError,
            testResult = testResult,
            infoMessage = infoMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainUiState()
    )

    fun setActiveMode(mode: AppProtectionMode) {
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

    fun clearError() {
        VpnStateHolder.clearError()
    }

    fun clearInfoMessage() {
        infoMessageFlow.value = null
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
            (state == VpnConnectionState.CONNECTED || state == VpnConnectionState.CONNECTING)
    }

    private data class VpnRuntimeSnapshot(
        val connectionState: VpnConnectionState,
        val connectedMode: AppProtectionMode?,
        val activeServer: DnsServer?,
        val activeWgProfile: WireGuardProfile?,
        val stats: VpnStats,
        val wgStats: WireGuardTrafficStats,
        val lastError: String?
    )
}
