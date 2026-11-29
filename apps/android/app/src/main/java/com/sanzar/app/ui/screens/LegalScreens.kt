package com.sanzar.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sanzar.app.core.LocalStrings
import com.sanzar.app.ui.components.SanzarCard
import com.sanzar.app.ui.theme.LocalSanzarPalette
import com.sanzar.app.ui.theme.SanzarSpace

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) {
    val s = LocalStrings.current
    val palette = LocalSanzarPalette.current

    Scaffold(
        containerColor = palette.bg,
        topBar = {
            TopAppBar(
                title = { Text(s("privacyPolicy"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = null)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.bg)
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
            item {
                LegalSectionCard(
                    title = "1. Data We Collect",
                    body = "SANZAR collects only the information necessary to provide language learning, dictionary sync, progress tracking, exams, and community discussions: your display name, email address (when signed in via Logto OIDC), learning language preference, saved vocabulary, translation history, exam attempts, and study session durations. Guest users store data locally on their device until they choose to sign in."
                )
            }
            item {
                LegalSectionCard(
                    title = "2. How We Use Your Data",
                    body = "Your data is used exclusively to personalize your study plan, sync saved words and flashcards across devices, display your study streak and XP, and power optional AI Tutor and translation features. SANZAR does not sell your personal information or display third-party behavioral ads."
                )
            }
            item {
                LegalSectionCard(
                    title = "3. Data Security & Storage",
                    body = "All network traffic is encrypted in transit over HTTPS/TLS. Authentication is handled via OpenID Connect (Logto) with PKCE. Offline downloads and guest preferences are stored privately inside the app sandbox on your device."
                )
            }
            item {
                LegalSectionCard(
                    title = "4. Account & Data Deletion Policy",
                    body = "You can permanently delete your SANZAR account and all associated cloud data (profile, saved vocabulary, translation history, exam attempts, and study progress) directly inside Settings → Delete Account or Profile → Delete Account. You may also request deletion or partial data removal at any time by emailing support@sanzar.org."
                )
            }
            item {
                LegalSectionCard(
                    title = "5. Contact Privacy Team",
                    body = "For any privacy questions, data access requests, or child-safety inquiries, contact support@sanzar.org."
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermsScreen(onBack: () -> Unit) {
    val s = LocalStrings.current
    val palette = LocalSanzarPalette.current

    Scaffold(
        containerColor = palette.bg,
        topBar = {
            TopAppBar(
                title = { Text(s("termsAndConditions"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = null)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.bg)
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
            item {
                LegalSectionCard(
                    title = "1. Acceptance of Terms",
                    body = "By accessing or using SANZAR (web or mobile), you agree to these Terms & Conditions. SANZAR is a free educational platform designed for multilingual learning."
                )
            }
            item {
                LegalSectionCard(
                    title = "2. Community & User-Generated Content (UGC)",
                    body = "When posting questions, polls, or comments in the SANZAR Community, you agree to remain respectful and on-topic. Harassment, hate speech, spam, illegal content, or impersonation is strictly prohibited. Users can report or block abusive accounts, and moderators may remove violating content or suspend accounts."
                )
            }
            item {
                LegalSectionCard(
                    title = "3. AI Tutor & Automated Translations Disclaimer",
                    body = "SANZAR provides an AI Tutor, dictionary insights, and machine translation to support learning. Automated outputs may occasionally contain inaccuracies; always cross-check important translations or exam materials with official textbooks and teachers."
                )
            }
            item {
                LegalSectionCard(
                    title = "4. Contact",
                    body = "Questions regarding these terms can be sent to support@sanzar.org."
                )
            }
        }
    }
}

@Composable
private fun LegalSectionCard(title: String, body: String) {
    val palette = LocalSanzarPalette.current
    SanzarCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(SanzarSpace.S4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = palette.text2)
        }
    }
}
