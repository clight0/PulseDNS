package com.pulsedns.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.pulsedns.app.model.AnnouncementCategory
import com.pulsedns.app.model.AnnouncementMessage
import com.pulsedns.app.model.AnnouncementsBundle
import com.pulsedns.app.model.AppUpdateInfo
import com.pulsedns.app.ui.theme.AmberConnecting
import com.pulsedns.app.ui.theme.CoralError
import com.pulsedns.app.ui.theme.EmeraldPrimary
import com.pulsedns.app.ui.theme.SkySecondary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class AdminUiFeedback(
    val text: String = "",
    val isError: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AnnouncementsSheet(
    bundle: AnnouncementsBundle,
    isAdminAuthenticated: Boolean,
    isBusy: Boolean,
    latestReleaseVersion: String?,
    adminFeedback: AdminUiFeedback?,
    updateFeedback: AdminUiFeedback?,
    onRefresh: () -> Unit,
    onAdminLogin: (String) -> Unit,
    onAdminLogout: () -> Unit,
    onPublishMessage: (title: String, body: String, category: AnnouncementCategory, pinned: Boolean, showPopup: Boolean) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onSaveUpdatePolicy: (enabled: Boolean, version: String, mandatory: Boolean, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var adminExpanded by remember { mutableStateOf(false) }

    var tokenInput by remember { mutableStateOf("") }
    var msgTitle by remember { mutableStateOf("") }
    var msgBody by remember { mutableStateOf("") }
    var msgCategory by remember { mutableStateOf(AnnouncementCategory.DUYURU) }
    var msgPinned by remember { mutableStateOf(false) }
    var msgPopup by remember { mutableStateOf(true) }

    var updEnabled by remember(bundle.updatePolicy.enabled) { mutableStateOf(bundle.updatePolicy.enabled) }
    var updVersion by remember(bundle.updatePolicy.version, latestReleaseVersion) {
        mutableStateOf(
            bundle.updatePolicy.version.ifBlank { latestReleaseVersion.orEmpty() }
        )
    }
    var updMandatory by remember(bundle.updatePolicy.mandatory) { mutableStateOf(bundle.updatePolicy.mandatory) }
    var updNote by remember(bundle.updatePolicy.note) { mutableStateOf(bundle.updatePolicy.note) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .heightIn(max = 680.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Campaign,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Duyuru Panosu",
                        style = MaterialTheme.typography.titleLarge
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRefresh, enabled = !isBusy) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Yenile"
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isAdminAuthenticated) {
                            EmeraldPrimary.copy(alpha = 0.18f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isAdminAuthenticated) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.clickable { adminExpanded = !adminExpanded }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = if (isAdminAuthenticated) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Admin",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (isAdminAuthenticated) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Admin Panel (matching clight0/acik-artirma)
                item(key = "admin_panel") {
                    AnimatedVisibility(visible = adminExpanded) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        ) {
                            if (!isAdminAuthenticated) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "Yönetici Girişi",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Tüm kullanıcılara duyuru veya güncelleme bildirimi göndermek için GitHub erişim anahtarınızı (Personal Access Token - Contents: Read & Write) bir kez girin. Anahtar yalnızca bu cihazda saklanır.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedTextField(
                                        value = tokenInput,
                                        onValueChange = { tokenInput = it },
                                        label = { Text("GitHub Token") },
                                        placeholder = { Text("github_pat_...") },
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(
                                        onClick = { onAdminLogin(tokenInput) },
                                        enabled = !isBusy && tokenInput.isNotBlank(),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Giriş Yap")
                                    }
                                    if (adminFeedback != null && adminFeedback.text.isNotBlank()) {
                                        FeedbackPill(adminFeedback)
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Admin Mesaj Gönder",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        TextButton(onClick = onAdminLogout) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Çıkış")
                                        }
                                    }

                                    OutlinedTextField(
                                        value = msgTitle,
                                        onValueChange = { msgTitle = it.take(90) },
                                        label = { Text("Başlık") },
                                        placeholder = { Text("Örn: Yeni Güncelleme") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    OutlinedTextField(
                                        value = msgBody,
                                        onValueChange = { msgBody = it.take(800) },
                                        label = { Text("Mesaj") },
                                        placeholder = { Text("Kullanıcılara iletilecek duyuruyu yazın...") },
                                        minLines = 3,
                                        maxLines = 5,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        AnnouncementCategory.entries.forEach { cat ->
                                            FilterChip(
                                                selected = msgCategory == cat,
                                                onClick = { msgCategory = cat },
                                                label = { Text(cat.label) }
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { msgPinned = !msgPinned }
                                        ) {
                                            Checkbox(
                                                checked = msgPinned,
                                                onCheckedChange = { msgPinned = it }
                                            )
                                            Text("Üstte sabitle", style = MaterialTheme.typography.labelMedium)
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { msgPopup = !msgPopup }
                                        ) {
                                            Checkbox(
                                                checked = msgPopup,
                                                onCheckedChange = { msgPopup = it }
                                            )
                                            Text("Pop-up olarak göster", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }

                                    Button(
                                        onClick = {
                                            onPublishMessage(msgTitle, msgBody, msgCategory, msgPinned, msgPopup)
                                            msgTitle = ""
                                            msgBody = ""
                                            msgPinned = false
                                            msgPopup = true
                                        },
                                        enabled = !isBusy && msgTitle.isNotBlank() && msgBody.isNotBlank(),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Campaign,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Tüm Kullanıcılara Gönder")
                                    }

                                    if (adminFeedback != null && adminFeedback.text.isNotBlank()) {
                                        FeedbackPill(adminFeedback)
                                    }

                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                    )

                                    // Update Policy section (just like acik-artirma)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Download,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = "Güncelleme Bildirimi",
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                        }
                                        val statusLabel = if (bundle.updatePolicy.enabled) {
                                            "Açık · v${bundle.updatePolicy.version}" +
                                                if (bundle.updatePolicy.mandatory) " (Zorunlu)" else ""
                                        } else {
                                            "Kapalı"
                                        }
                                        Text(
                                            text = statusLabel,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = if (bundle.updatePolicy.enabled) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Text(
                                        text = "Otomatik güncelleme bildirimi kapalıdır. Sadece buradan açtığınız sürüm için kullanıcılara güncelleme penceresi gösterilir.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Bildirimi Aç", style = MaterialTheme.typography.bodyMedium)
                                        Switch(checked = updEnabled, onCheckedChange = { updEnabled = it })
                                    }

                                    OutlinedTextField(
                                        value = updVersion,
                                        onValueChange = { updVersion = it.trim() },
                                        label = { Text("Sürüm") },
                                        placeholder = { Text(latestReleaseVersion ?: "1.2.0") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    OutlinedTextField(
                                        value = updNote,
                                        onValueChange = { updNote = it.take(300) },
                                        label = { Text("Güncelleme Notu (İsteğe Bağlı)") },
                                        minLines = 2,
                                        maxLines = 3,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { updMandatory = !updMandatory }
                                    ) {
                                        Checkbox(
                                            checked = updMandatory,
                                            onCheckedChange = { updMandatory = it }
                                        )
                                        Text("Zorunlu güncelleme (kapatılamaz)", style = MaterialTheme.typography.labelMedium)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            onSaveUpdatePolicy(updEnabled, updVersion, updMandatory, updNote)
                                        },
                                        enabled = !isBusy,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Güncelleme Ayarını Kaydet")
                                    }

                                    if (updateFeedback != null && updateFeedback.text.isNotBlank()) {
                                        FeedbackPill(updateFeedback)
                                    }
                                }
                            }
                        }
                    }
                }

                if (bundle.messages.isEmpty()) {
                    item(key = "empty_announcements") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Text(
                                text = "Henüz duyuru bulunmuyor.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    items(items = bundle.messages, key = { it.id }) { msg ->
                        AnnouncementMessageCard(
                            message = msg,
                            showDelete = isAdminAuthenticated,
                            onDelete = { onDeleteMessage(msg.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnnouncementMessageCard(
    message: AnnouncementMessage,
    showDelete: Boolean,
    onDelete: () -> Unit
) {
    val categoryColor = when (message.category) {
        AnnouncementCategory.ONEMLI -> CoralError
        AnnouncementCategory.GUNCELLEME -> EmeraldPrimary
        AnnouncementCategory.ETKINLIK -> AmberConnecting
        AnnouncementCategory.DUYURU -> SkySecondary
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (message.pinned) categoryColor.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = categoryColor.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = message.category.label,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = categoryColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    if (message.pinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "Sabitlenmiş",
                            tint = categoryColor,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    val dateLabel = formatTurkishDate(message.createdAt)
                    if (dateLabel.isNotEmpty()) {
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (showDelete) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Duyuruyu sil",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Text(
                text = message.title,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = message.body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FeedbackPill(feedback: AdminUiFeedback) {
    val bgColor = if (feedback.isError) CoralError.copy(alpha = 0.15f) else EmeraldPrimary.copy(alpha = 0.15f)
    val fgColor = if (feedback.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Text(
            text = feedback.text,
            style = MaterialTheme.typography.labelMedium,
            color = fgColor
        )
    }
}

@Composable
fun AnnouncementPopupDialog(
    message: AnnouncementMessage,
    onOpenBoard: () -> Unit,
    onDismiss: () -> Unit
) {
    val categoryColor = when (message.category) {
        AnnouncementCategory.ONEMLI -> CoralError
        AnnouncementCategory.GUNCELLEME -> EmeraldPrimary
        AnnouncementCategory.ETKINLIK -> AmberConnecting
        AnnouncementCategory.DUYURU -> SkySecondary
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Campaign,
                contentDescription = null,
                tint = categoryColor
            )
        },
        title = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = categoryColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = message.category.label,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = categoryColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
                Text(message.title)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = message.body,
                    style = MaterialTheme.typography.bodyMedium
                )
                val dateLabel = formatTurkishDate(message.createdAt)
                if (dateLabel.isNotEmpty()) {
                    Text(
                        text = "Admin • $dateLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Tamam")
            }
        },
        dismissButton = {
            TextButton(onClick = onOpenBoard) {
                Text("Tüm Duyurular")
            }
        }
    )
}

@Composable
fun UpdateAvailableDialog(
    updateInfo: AppUpdateInfo,
    onDownloadClick: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {
            if (!updateInfo.mandatory) onDismiss()
        },
        icon = {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (updateInfo.mandatory) {
                    "Zorunlu Güncelleme (v${updateInfo.targetVersion})"
                } else {
                    "Yeni Sürüm Hazır (v${updateInfo.targetVersion})"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Mevcut sürümünüz: v${updateInfo.currentVersion}")
                if (updateInfo.note.isNotBlank()) {
                    Text(
                        text = updateInfo.note,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "Tüm APK'lar aynı imzayla imzalandığı için mevcut verileriniz silinmeden üzerine güncellenir.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDownloadClick,
                colors = ButtonDefaults.buttonColors()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("APK İndir")
            }
        },
        dismissButton = if (!updateInfo.mandatory) {
            {
                TextButton(onClick = onDismiss) {
                    Text("Sonra")
                }
            }
        } else {
            null
        }
    )
}

private fun formatTurkishDate(iso: String): String {
    if (iso.isBlank()) return ""
    return try {
        val instant = Instant.parse(iso)
        val formatter = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale("tr", "TR"))
            .withZone(ZoneId.systemDefault())
        formatter.format(instant)
    } catch (_: Exception) {
        ""
    }
}
