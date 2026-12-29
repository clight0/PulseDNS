package com.pulsedns.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pulsedns.app.model.VpnConnectionState
import com.pulsedns.app.ui.MainScreen
import com.pulsedns.app.ui.MainViewModel
import com.pulsedns.app.ui.theme.PulseDnsTheme
import com.pulsedns.app.vpn.DnsVpnService
import com.pulsedns.app.vpn.VpnStateHolder

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            DnsVpnService.start(this)
        } else {
            VpnStateHolder.setError("VPN izni verilmedi. DNS koruması için izin gereklidir.")
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // Proceed with VPN permission/start regardless of notification permission decision
        prepareAndStartVpn()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            PulseDnsTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                MainScreen(
                    uiState = uiState,
                    onToggleVpn = ::handleToggleVpn,
                    onSelectServer = viewModel::selectServer,
                    onAddCustomServer = viewModel::addCustomServer,
                    onDeleteCustomServer = viewModel::deleteCustomServer,
                    onTestServer = viewModel::testSelectedServer,
                    onToggleIpv6 = viewModel::setIpv6Enabled,
                    onOpenSystemVpnSettings = ::openSystemVpnSettings,
                    onDismissError = viewModel::clearError
                )
            }
        }

        if (intent?.getBooleanExtra(EXTRA_AUTO_CONNECT, false) == true) {
            intent.removeExtra(EXTRA_AUTO_CONNECT)
            requestNotificationsThenStartVpn()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_AUTO_CONNECT, false)) {
            intent.removeExtra(EXTRA_AUTO_CONNECT)
            requestNotificationsThenStartVpn()
        }
    }

    private fun handleToggleVpn() {
        val state = VpnStateHolder.connectionState.value
        if (state == VpnConnectionState.CONNECTED || state == VpnConnectionState.CONNECTING) {
            DnsVpnService.stop(this)
        } else {
            requestNotificationsThenStartVpn()
        }
    }

    private fun requestNotificationsThenStartVpn() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        prepareAndStartVpn()
    }

    private fun prepareAndStartVpn() {
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            DnsVpnService.start(this)
        }
    }

    private fun openSystemVpnSettings() {
        try {
            startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    companion object {
        const val EXTRA_AUTO_CONNECT = "extra_auto_connect"
    }
}
