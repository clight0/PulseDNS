package com.pulsedns.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pulsedns.app.PulseDnsApp
import com.pulsedns.app.data.DnsSettings
import com.pulsedns.app.model.DnsServer
import com.pulsedns.app.model.DnsUrlValidator
import com.pulsedns.app.model.ServerTestResult
import com.pulsedns.app.model.VpnConnectionState
import com.pulsedns.app.model.VpnStats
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
    val connectionState: VpnConnectionState = VpnConnectionState.DISCONNECTED,
    val activeServer: DnsServer? = null,
    val stats: VpnStats = VpnStats(),
    val lastError: String? = null,
    val testResult: ServerTestResult = ServerTestResult.Idle
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = (application as PulseDnsApp).preferencesRepository
    private val testResultFlow = MutableStateFlow<ServerTestResult>(ServerTestResult.Idle)

    val uiState: StateFlow<MainUiState> = combine(
        repo.settingsFlow,
        VpnStateHolder.connectionState,
        VpnStateHolder.activeServer,
        VpnStateHolder.stats,
        VpnStateHolder.lastError,
        testResultFlow
    ) { values ->
        val settings = values[0] as DnsSettings
        val connState = values[1] as VpnConnectionState
        val activeServer = values[2] as DnsServer?
        val stats = values[3] as VpnStats
        val lastError = values[4] as String?
        val testResult = values[5] as ServerTestResult

        MainUiState(
            settings = settings,
            connectionState = connState,
            activeServer = activeServer,
            stats = stats,
            lastError = lastError,
            testResult = testResult
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainUiState()
    )

    fun selectServer(server: DnsServer) {
        viewModelScope.launch {
            testResultFlow.value = ServerTestResult.Idle
            repo.selectServer(server.id)
            if (isVpnRunning()) {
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
            repo.addCustomServer(trimmedName, rawUrl.trim(), bootstrapIps)
            if (isVpnRunning()) {
                DnsVpnService.reload(getApplication())
            }
        }
        return null
    }

    fun deleteCustomServer(serverId: String) {
        viewModelScope.launch {
            val wasActive = uiState.value.activeServer?.id == serverId
            repo.deleteCustomServer(serverId)
            if (wasActive && isVpnRunning()) {
                DnsVpnService.reload(getApplication())
            }
        }
    }

    fun setIpv6Enabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.setIpv6Enabled(enabled)
            if (isVpnRunning()) {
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

    fun clearError() {
        VpnStateHolder.clearError()
    }

    private fun isVpnRunning(): Boolean {
        val state = VpnStateHolder.connectionState.value
        return state == VpnConnectionState.CONNECTED || state == VpnConnectionState.CONNECTING
    }
}
