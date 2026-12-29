package com.pulsedns.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.pulsedns.app.model.AppProtectionMode
import com.pulsedns.app.model.VpnConnectionState
import com.pulsedns.app.model.VpnEngineMode
import com.pulsedns.app.ui.MainScreen
import com.pulsedns.app.ui.MainViewModel
import com.pulsedns.app.ui.theme.PulseDnsTheme
import com.pulsedns.app.vpn.DnsVpnService
import com.pulsedns.app.vpn.VpnStateHolder

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var pendingStartMode: AppProtectionMode = AppProtectionMode.DNS_ONLY

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            startProtectionForMode(pendingStartMode)
        } else {
            VpnStateHolder.setError("VPN izni verilmedi. Koruma için izin gereklidir.")
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        prepareAndStartVpn(pendingStartMode)
    }

    private val confFilePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            importConfigFromUri(uri)
        }
    }

    private val ovpnFilePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            importOvpnFromUri(uri)
        }
    }

    private val qrScannerLauncher = registerForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (!contents.isNullOrBlank()) {
            val error = viewModel.importWireGuardConfig(rawConfig = contents)
            if (error != null) {
                VpnStateHolder.setError("QR kod geçerli bir WireGuard yapılandırması değil: $error")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            PulseDnsTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                MainScreen(
                    uiState = uiState,
                    onSelectMode = viewModel::setActiveMode,
                    onSelectVpnEngine = viewModel::setVpnEngineMode,
                    onToggleVpn = ::handleToggleVpn,
                    onSelectServer = viewModel::selectServer,
                    onAddCustomServer = viewModel::addCustomServer,
                    onDeleteCustomServer = viewModel::deleteCustomServer,
                    onTestServer = viewModel::testSelectedServer,
                    onToggleIpv6 = viewModel::setIpv6Enabled,
                    onGenerateFreeWarp = viewModel::generateFreeWarpProfile,
                    onSelectWireGuardProfile = viewModel::selectWireGuardProfile,
                    onDeleteWireGuardProfile = viewModel::deleteWireGuardProfile,
                    onSetWgIpv4Only = viewModel::setWgIpv4Only,
                    onSetWgMtu = viewModel::setWgMtu,
                    onSetWgPreferredPort = viewModel::setWgPreferredPort,
                    onSetWgDnsPreset = viewModel::setWgDnsPreset,
                    onSetWgDpiMode = viewModel::setWgDpiMode,
                    onOptimizeWireGuard = viewModel::optimizeWireGuardConnection,
                    onRecheckWireGuardHealth = viewModel::recheckWireGuardHealth,
                    onRefreshOpenVpnServers = viewModel::refreshOpenVpnServers,
                    onSelectOpenVpnServer = viewModel::selectOpenVpnServer,
                    onDeleteOpenVpnProfile = viewModel::deleteOpenVpnProfile,
                    onTryNextOpenVpnServer = viewModel::tryNextOpenVpnServer,
                    onRecheckOpenVpnHealth = viewModel::recheckOpenVpnHealth,
                    onImportOvpnFile = ::launchOvpnFilePicker,
                    onImportConfFile = ::launchConfFilePicker,
                    onScanQrCode = ::launchQrScanner,
                    onPasteWireGuardConfig = { name, rawConfig ->
                        viewModel.importWireGuardConfig(rawConfig = rawConfig, customName = name)
                    },
                    onOpenUrl = ::openExternalUrl,
                    onOpenSystemVpnSettings = ::openSystemVpnSettings,
                    onDismissError = viewModel::clearError,
                    onDismissInfo = viewModel::clearInfoMessage,
                    onOpenAnnouncements = viewModel::markAnnouncementsBoardOpened,
                    onRefreshAnnouncements = {
                        viewModel.refreshAnnouncementsAndUpdateCheck(showPopupIfUnseen = true)
                    },
                    onAdminLogin = viewModel::adminLogin,
                    onAdminLogout = viewModel::adminLogout,
                    onPublishAdminMessage = viewModel::publishAdminMessage,
                    onDeleteAdminMessage = viewModel::deleteAdminMessage,
                    onSaveAdminUpdatePolicy = viewModel::saveAdminUpdatePolicy,
                    onDismissPopupAnnouncement = viewModel::dismissPopupAnnouncement,
                    onDismissUpdateDialog = viewModel::dismissUpdateDialog
                )
            }
        }

        if (intent?.getBooleanExtra(EXTRA_AUTO_CONNECT, false) == true) {
            intent.removeExtra(EXTRA_AUTO_CONNECT)
            requestNotificationsThenStartVpn(viewModel.uiState.value.selectedTab)
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshAnnouncementsAndUpdateCheck(showPopupIfUnseen = true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_AUTO_CONNECT, false)) {
            intent.removeExtra(EXTRA_AUTO_CONNECT)
            requestNotificationsThenStartVpn(viewModel.uiState.value.selectedTab)
        }
    }

    private fun handleToggleVpn() {
        val currentState = VpnStateHolder.connectionState.value
        val connectedMode = VpnStateHolder.connectedMode.value
        val activeEngine = VpnStateHolder.activeVpnEngine.value
        val selectedMode = viewModel.uiState.value.selectedTab
        val selectedEngine = viewModel.uiState.value.openVpnSettings.engineMode
        val app = application as PulseDnsApp

        val isSelectedRunning = (currentState == VpnConnectionState.CONNECTED || currentState == VpnConnectionState.CONNECTING) &&
            connectedMode == selectedMode &&
            (selectedMode == AppProtectionMode.DNS_ONLY || activeEngine == selectedEngine)

        if (isSelectedRunning) {
            when (selectedMode) {
                AppProtectionMode.DNS_ONLY -> DnsVpnService.stop(this)
                AppProtectionMode.WIREGUARD_VPN -> {
                    if (selectedEngine == VpnEngineMode.TCP_443_OPENVPN) {
                        app.openVpnManager.disconnectAsync()
                    } else {
                        app.wireGuardManager.disconnectAsync()
                    }
                }
            }
        } else {
            if (selectedMode == AppProtectionMode.WIREGUARD_VPN &&
                selectedEngine == VpnEngineMode.UDP_AMNEZIA_WG &&
                viewModel.uiState.value.wgSettings.selectedProfile == null
            ) {
                VpnStateHolder.setError("Önce 'Tek Dokunuşla Ücretsiz WARP Oluştur' ile profil oluşturun veya .conf/QR ekleyin.")
                return
            }
            requestNotificationsThenStartVpn(selectedMode)
        }
    }

    private fun requestNotificationsThenStartVpn(mode: AppProtectionMode) {
        pendingStartMode = mode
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
        prepareAndStartVpn(mode)
    }

    private fun prepareAndStartVpn(mode: AppProtectionMode) {
        pendingStartMode = mode
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            startProtectionForMode(mode)
        }
    }

    private fun startProtectionForMode(mode: AppProtectionMode) {
        val app = application as PulseDnsApp
        when (mode) {
            AppProtectionMode.DNS_ONLY -> DnsVpnService.start(this)
            AppProtectionMode.WIREGUARD_VPN -> {
                if (viewModel.uiState.value.openVpnSettings.engineMode == VpnEngineMode.TCP_443_OPENVPN) {
                    app.openVpnManager.connectSelectedAsync()
                } else {
                    app.wireGuardManager.connectSelectedAsync()
                }
            }
        }
    }

    private fun launchConfFilePicker() {
        try {
            confFilePickerLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
        } catch (_: Exception) {
            VpnStateHolder.setError("Dosya seçici açılamadı.")
        }
    }

    private fun launchOvpnFilePicker() {
        try {
            ovpnFilePickerLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
        } catch (_: Exception) {
            VpnStateHolder.setError("Dosya seçici açılamadı.")
        }
    }

    private fun launchQrScanner() {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("WireGuard QR kodunu kameraya gösterin")
            setBeepEnabled(false)
            setOrientationLocked(false)
        }
        qrScannerLauncher.launch(options)
    }

    private fun importConfigFromUri(uri: Uri) {
        try {
            val fileName = resolveDisplayName(uri)
            val rawText = contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                val text = reader.readText()
                if (text.length > MAX_CONFIG_FILE_CHARS) {
                    VpnStateHolder.setError("Seçilen dosya bir WireGuard .conf dosyası için çok büyük.")
                    return
                }
                text
            } ?: run {
                VpnStateHolder.setError("Dosya okunamadı.")
                return
            }

            val error = viewModel.importWireGuardConfig(rawConfig = rawText, customName = fileName)
            if (error != null) {
                VpnStateHolder.setError("Config içe aktarılamadı: $error")
            }
        } catch (e: Exception) {
            VpnStateHolder.setError("Dosya okuma hatası: ${e.message ?: "Bilinmeyen hata"}")
        }
    }

    private fun importOvpnFromUri(uri: Uri) {
        try {
            val fileName = resolveDisplayName(uri)
            val rawText = contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                val text = reader.readText()
                if (text.length > MAX_OVPN_FILE_CHARS) {
                    VpnStateHolder.setError("Seçilen dosya bir .ovpn profili için çok büyük.")
                    return
                }
                text
            } ?: run {
                VpnStateHolder.setError("Dosya okunamadı.")
                return
            }

            val error = viewModel.importOpenVpnConfig(rawConfig = rawText, customName = fileName)
            if (error != null) {
                VpnStateHolder.setError(".ovpn içe aktarılamadı: $error")
            }
        } catch (e: Exception) {
            VpnStateHolder.setError("Dosya okuma hatası: ${e.message ?: "Bilinmeyen hata"}")
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun openExternalUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            VpnStateHolder.setError("Tarayıcı açılamadı: $url")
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
        private const val MAX_CONFIG_FILE_CHARS = 32_768
        private const val MAX_OVPN_FILE_CHARS = 131_072
    }
}
