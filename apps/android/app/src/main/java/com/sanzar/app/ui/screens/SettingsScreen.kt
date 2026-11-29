package com.sanzar.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sanzar.app.BuildConfig
import com.sanzar.app.core.LocalStrings
import com.sanzar.app.core.SanzarLanguages
import com.sanzar.app.ui.SanzarUiState
import com.sanzar.app.ui.components.BrandMark
import com.sanzar.app.ui.components.SanzarCard
import com.sanzar.app.ui.components.SanzarPill
import com.sanzar.app.ui.theme.LocalSanzarPalette
import com.sanzar.app.ui.theme.SanzarColors
import com.sanzar.app.ui.theme.SanzarRadius
import com.sanzar.app.ui.theme.SanzarSpace
import kotlinx.coroutines.launch

private const val SUPPORT_EMAIL = "support@sanzar.org"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SanzarUiState,
    onBack: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenDictionary: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onOpenTerms: () -> Unit,
    onChangeLanguage: (String) -> Unit,
    onChangeTheme: (String) -> Unit,
    onClearLocalCache: () -> Unit,
    onSignInClick: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: suspend () -> String?
) {
    val s = LocalStrings.current
    val palette = LocalSanzarPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isGuest = state.authUser == null
    val displayName = if (isGuest) {
        state.guestDisplayName.ifBlank { "Guest Learner" }
    } else {
        state.profile?.displayName?.ifBlank { null }
            ?: state.authUser?.displayName
            ?: state.authUser?.email
            ?: "Sanzar Student"
    }
    val email = state.profile?.email?.ifBlank { null } ?: state.authUser?.email.orEmpty()

    var langExpanded by remember { mutableStateOf(false) }
    var themeExpanded by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var deleteConfirmText by remember { mutableStateOf("") }
    var deleteError by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text(s("settings"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = null)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(SanzarSpace.S4.dp),
            verticalArrangement = Arrangement.spacedBy(SanzarSpace.S3.dp)
        ) {
            // Account / Guest Dummy Profile & Sync Card
            item {
                SanzarCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(SanzarSpace.S4.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(palette.primarySoft),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = displayName.firstOrNull()?.uppercase() ?: "G",
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                                    color = palette.primary
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = displayName,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    SanzarPill(
                                        text = if (isGuest) s("guestProfile") else "Synced",
                                        containerColor = if (isGuest) palette.primarySoft else SanzarColors.Success.copy(alpha = 0.14f),
                                        contentColor = if (isGuest) palette.primary else SanzarColors.Success
                                    )
                                }
                                Text(
                                    text = if (isGuest) {
                                        "Cached locally on this device · Auto-syncs when you sign in"
                                    } else {
                                        email
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.muted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onOpenProfile,
                                shape = RoundedCornerShape(SanzarRadius.SM.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Person, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isGuest) s("editGuestProfile") else s("profile"),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isGuest) {
                                Button(
                                    onClick = onSignInClick,
                                    shape = RoundedCornerShape(SanzarRadius.SM.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Login, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(s("signInAndSync"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        if (isGuest) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(SanzarRadius.SM.dp))
                                    .background(palette.primarySoft.copy(alpha = 0.6f))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Sync,
                                    contentDescription = null,
                                    tint = palette.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Pending local sync: ${state.savedVocabulary.size} saved words · ${state.translationHistory.size} history items",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.text2,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onOpenDictionary) {
                                    Text(s("dictionary"), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Appearance & Language
            item {
                SanzarCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        Text(
                            text = "Appearance & Language",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(horizontal = SanzarSpace.S4.dp, vertical = 10.dp)
                        )
                        HorizontalDivider(color = palette.border)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { langExpanded = true }
                                .padding(horizontal = SanzarSpace.S4.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Translate, contentDescription = null, tint = palette.primary)
                            Spacer(Modifier.width(12.dp))
                            Text(s("language"), modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            Box {
                                val currentLabel = SanzarLanguages.UI_LANGUAGES.firstOrNull { it.first == state.language }?.second ?: "English"
                                Text(currentLabel, color = palette.primary, fontWeight = FontWeight.SemiBold)
                                DropdownMenu(expanded = langExpanded, onDismissRequest = { langExpanded = false }) {
                                    SanzarLanguages.UI_LANGUAGES.forEach { (code, label) ->
                                        DropdownMenuItem(
                                            text = { Text(label) },
                                            onClick = {
                                                langExpanded = false
                                                onChangeLanguage(code)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = palette.border)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { themeExpanded = true }
                                .padding(horizontal = SanzarSpace.S4.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (state.themeMode == "dark") Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                                contentDescription = null,
                                tint = palette.primary
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(s("theme"), modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            Box {
                                val tKey = if (state.themeMode == "dark") "themeDark" else "themeLight"
                                Text(s(tKey), color = palette.primary, fontWeight = FontWeight.SemiBold)
                                DropdownMenu(expanded = themeExpanded, onDismissRequest = { themeExpanded = false }) {
                                    listOf("light" to "themeLight", "dark" to "themeDark").forEach { (mode, key) ->
                                        DropdownMenuItem(
                                            text = { Text(s(key)) },
                                            onClick = {
                                                themeExpanded = false
                                                onChangeTheme(mode)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Privacy, Legal & Data Safety
            item {
                SanzarCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        Column(modifier = Modifier.padding(horizontal = SanzarSpace.S4.dp, vertical = 10.dp)) {
                            Text(
                                text = "Privacy, Legal & Data Safety",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "Required policies, Google Play Data Safety disclosures, and account deletion controls.",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.muted
                            )
                        }
                        HorizontalDivider(color = palette.border)

                        SettingsLinkRow(
                            icon = Icons.Rounded.VerifiedUser,
                            title = s("privacyPolicy"),
                            subtitle = "How SANZAR collects, uses, and protects your data",
                            onClick = onOpenPrivacyPolicy
                        )
                        HorizontalDivider(color = palette.border)

                        SettingsLinkRow(
                            icon = Icons.Rounded.Description,
                            title = s("termsAndConditions"),
                            subtitle = "Platform rules, community UGC guidelines & AI disclaimers",
                            onClick = onOpenTerms
                        )
                        HorizontalDivider(color = palette.border)

                        SettingsLinkRow(
                            icon = Icons.Rounded.Email,
                            title = s("contactSupport"),
                            subtitle = SUPPORT_EMAIL,
                            onClick = {
                                runCatching {
                                    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SUPPORT_EMAIL"))
                                    context.startActivity(intent)
                                }
                            }
                        )
                    }
                }
            }

            // Storage & Account Management
            item {
                SanzarCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(SanzarSpace.S4.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Storage & Account Management",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(SanzarRadius.SM.dp))
                                .background(palette.surface2)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Storage, contentDescription = null, tint = palette.muted)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s("clearCache"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = if (isGuest) {
                                        "Resets cached guest translations, saved words, and guest profile on this device."
                                    } else {
                                        "Clears local cached data on this device (your cloud-synced data remains safe)."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.muted
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(onClick = onClearLocalCache) {
                                Text("Clear")
                            }
                        }

                        if (!isGuest) {
                            HorizontalDivider(color = palette.border)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onSignOut,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(SanzarRadius.SM.dp)
                                ) {
                                    Icon(Icons.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(s("signOut"))
                                }
                                Button(
                                    onClick = {
                                        deleteConfirmText = ""
                                        deleteError = null
                                        showDeleteDialog = true
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = SanzarColors.Danger),
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(SanzarRadius.SM.dp)
                                ) {
                                    Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(s("deleteAccount"))
                                }
                            }
                        }
                    }
                }
            }

            // App Version & Brand Footer
            item {
                SanzarCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(SanzarSpace.S4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BrandMark(size = 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("SANZAR", fontWeight = FontWeight.ExtraBold)
                            Text(s("tagline"), style = MaterialTheme.typography.bodySmall, color = palette.muted)
                        }
                        SanzarPill(text = "v${BuildConfig.VERSION_NAME}")
                    }
                }
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete SANZAR Account") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s("deleteConfirm"), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = deleteConfirmText,
                        onValueChange = { deleteConfirmText = it },
                        placeholder = { Text("DELETE") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (deleteError != null) {
                        Text(deleteError!!, color = SanzarColors.Danger, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = deleteConfirmText.trim().uppercase() == "DELETE",
                    onClick = {
                        scope.launch {
                            val err = onDeleteAccount()
                            if (err == null) showDeleteDialog = false
                            else deleteError = err
                        }
                    }
                ) {
                    Text(s("delete"), color = SanzarColors.Danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text(s("cancel")) }
            }
        )
    }
}

@Composable
private fun SettingsLinkRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val palette = LocalSanzarPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = SanzarSpace.S4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = palette.primary)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = palette.muted)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.muted)
    }
}
