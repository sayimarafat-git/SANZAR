package com.sanzar.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sanzar.app.core.LocalStrings
import com.sanzar.app.core.SanzarLanguages
import com.sanzar.app.core.SanzarStrings
import com.sanzar.app.data.model.Book
import com.sanzar.app.data.model.Catalog
import com.sanzar.app.data.model.ProgressData
import com.sanzar.app.ui.SanzarUiState
import com.sanzar.app.ui.components.*
import com.sanzar.app.ui.theme.LocalSanzarPalette
import com.sanzar.app.ui.theme.SanzarColors
import com.sanzar.app.ui.theme.SanzarRadius
import com.sanzar.app.ui.theme.SanzarSpace
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun HomeScreen(
    state: SanzarUiState,
    onRefresh: () -> Unit,
    onMarkNotificationsRead: (String?) -> Unit,
    onToggleTheme: () -> Unit,
    onSelectLanguage: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onSetDailyGoalMinutes: (Int) -> Unit,
    onSetFocusDuration: (Int) -> Unit,
    onStartFocusTimer: () -> Unit,
    onStopFocusTimer: () -> Unit,
    onOpenExams: () -> Unit,
    onOpenProgress: () -> Unit,
    onOpenLeaderboard: () -> Unit,
    onOpenDictionary: () -> Unit,
    onOpenSubjectLibrary: (String) -> Unit,
    onOpenAllLibrary: () -> Unit,
    onOpenBook: (String) -> Unit,
    onSignInClick: () -> Unit
) {
    val s = LocalStrings.current
    val palette = LocalSanzarPalette.current
    val cat: Catalog? = state.catalog
    val levelId = state.profile?.levelId ?: state.selectedLevelId
    val firstName = state.profile?.displayName
        ?.trim()
        ?.split(" ")
        ?.firstOrNull()
        ?.takeIf { it.isNotEmpty() }
        ?: state.authUser?.displayName?.split(" ")?.firstOrNull()
        ?: if (state.guestMode) state.guestDisplayName.split(" ").firstOrNull().orEmpty().ifBlank { s("guestMode") } else ""

    var notifOpen by remember { mutableStateOf(false) }
    var langOpen by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(bottomStart = SanzarRadius.XL.dp, bottomEnd = SanzarRadius.XL.dp))
                    .background(SanzarColors.HeroGradient)
                    .statusBarsPadding()
                    .padding(horizontal = SanzarSpace.S5.dp, vertical = SanzarSpace.S5.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BrandMark(size = 36.dp)
                        Spacer(Modifier.width(SanzarSpace.S2.dp))
                        Text(
                            text = "SANZAR",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.catalogOffline) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = 0.16f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(s("offline"), color = Color.White, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                        }

                        Box {
                            IconButton(onClick = { notifOpen = true }) {
                                BadgedBox(
                                    badge = {
                                        if (state.unreadNotifications > 0) {
                                            Badge { Text("${state.unreadNotifications}") }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.NotificationsNone,
                                        contentDescription = s("notifications"),
                                        tint = Color.White
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = notifOpen,
                                onDismissRequest = { notifOpen = false }
                            ) {
                                if (state.notifications.isEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text(s("noNotifications")) },
                                        onClick = { notifOpen = false }
                                    )
                                } else {
                                    if (state.unreadNotifications > 0) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    s("markAllRead"),
                                                    color = palette.primary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            },
                                            onClick = { onMarkNotificationsRead(null) }
                                        )
                                        HorizontalDivider(color = palette.border)
                                    }
                                    state.notifications.take(6).forEach { n ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(
                                                        n.title,
                                                        fontWeight = if (n.read) FontWeight.Normal else FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (n.body.isNotEmpty()) {
                                                        Text(
                                                            n.body,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            },
                                            onClick = { onMarkNotificationsRead(n.id) }
                                        )
                                    }
                                }
                            }
                        }

                        IconButton(onClick = onToggleTheme) {
                            Icon(
                                imageVector = if (state.themeMode == "dark") Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = s("theme"),
                                tint = Color.White
                            )
                        }

                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = s("settings"),
                                tint = Color.White
                            )
                        }

                        Box {
                            IconButton(onClick = { langOpen = true }) {
                                Icon(Icons.Rounded.Translate, contentDescription = s("language"), tint = Color.White)
                            }
                            DropdownMenu(expanded = langOpen, onDismissRequest = { langOpen = false }) {
                                SanzarLanguages.UI_LANGUAGES.forEach { (code, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        onClick = {
                                            langOpen = false
                                            onSelectLanguage(code)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(SanzarSpace.S4.dp))
                    Text(
                        text = s("hello", mapOf("name" to firstName)),
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = s("tagline"),
                        color = Color.White.copy(alpha = 0.78f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(SanzarSpace.S3.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SanzarPill(
                            text = s("streak", mapOf("n" to state.progress.streak)),
                            icon = Icons.Rounded.LocalFireDepartment,
                            containerColor = Color.White.copy(alpha = 0.16f),
                            contentColor = Color.White
                        )
                        SanzarPill(
                            text = "${s("levelN", mapOf("n" to state.progress.level))} · ${s("xpTotal", mapOf("n" to state.progress.xp))}",
                            icon = Icons.Rounded.Star,
                            containerColor = Color.White.copy(alpha = 0.16f),
                            contentColor = Color.White
                        )
                    }
                }
            }
        }

        if (state.guestMode && state.authUser == null) {
            item {
                Spacer(Modifier.height(SanzarSpace.S3.dp))
                SanzarCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SanzarSpace.S4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(SanzarSpace.S3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = palette.primary)
                        Spacer(Modifier.width(SanzarSpace.S3.dp))
                        Text(
                            text = s("guestSyncHint"),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onSignInClick) {
                            Text(s("signIn"))
                        }
                    }
                }
            }
        }

        if (cat == null) {
            item {
                if (state.catalogError != null) {
                    ErrorRetryView(
                        message = s(if (state.catalogOffline) "err.network" else "err.generic"),
                        onRetry = onRefresh
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(SanzarSpace.S8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
        } else {
            // Daily Study Goal with inline editor (matching web HomePage)
            item {
                Spacer(Modifier.height(SanzarSpace.S4.dp))
                DailyGoalSummaryCard(
                    progress = state.progress,
                    customGoalMinutes = state.dailyGoalMinutes,
                    onSaveGoalMinutes = onSetDailyGoalMinutes,
                    modifier = Modifier.padding(horizontal = SanzarSpace.S4.dp),
                    onClick = onOpenProgress
                )
            }

            // Analog Focus Timer Card (matching web AnalogFocusTimer)
            item {
                Spacer(Modifier.height(SanzarSpace.S3.dp))
                AnalogFocusTimerCard(
                    durationMins = state.focusDurationMins,
                    remainingSec = state.focusRemainingSec,
                    running = state.focusRunning,
                    onSelectDuration = onSetFocusDuration,
                    onStart = onStartFocusTimer,
                    onStop = onStopFocusTimer,
                    modifier = Modifier.padding(horizontal = SanzarSpace.S4.dp)
                )
            }

            // Quick Actions (matching web HomePage)
            item {
                SectionTitle(title = s("quickActions"))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SanzarSpace.S4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickActionTile(
                        icon = Icons.Rounded.LocalLibrary,
                        label = s("library"),
                        onClick = onOpenAllLibrary,
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionTile(
                        icon = Icons.Rounded.MenuBook,
                        label = s("dictionary"),
                        onClick = onOpenDictionary,
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionTile(
                        icon = Icons.Rounded.Assignment,
                        label = s("exams"),
                        onClick = onOpenExams,
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionTile(
                        icon = Icons.Rounded.Leaderboard,
                        label = s("leaderboard"),
                        onClick = onOpenLeaderboard,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Synced Flashcards Section (matching web HomeFlashcardsSection)
            item {
                Spacer(Modifier.height(SanzarSpace.S3.dp))
                HomeFlashcardsCard(
                    savedVocabulary = state.savedVocabulary,
                    onOpenDictionary = onOpenDictionary,
                    modifier = Modifier.padding(horizontal = SanzarSpace.S4.dp)
                )
            }

            if (cat.announcements.isNotEmpty()) {
                item {
                    SectionTitle(title = s("announcements"))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = SanzarSpace.S4.dp),
                        horizontalArrangement = Arrangement.spacedBy(SanzarSpace.S3.dp)
                    ) {
                        items(cat.announcements.take(5), key = { it.id }) { ann ->
                            SanzarCard(modifier = Modifier.width(280.dp)) {
                                Column(modifier = Modifier.padding(SanzarSpace.S4.dp)) {
                                    Text(
                                        text = ann.title,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = ann.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.text2,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val levelBooks = cat.booksFor(levelId)
            val subjects = cat.subjects.filter { sub -> levelBooks.any { it.subjectId == sub.id } }
            if (subjects.isNotEmpty()) {
                item {
                    SectionTitle(title = s("subjects"))
                    val rows = subjects.chunked(4)
                    Column(
                        modifier = Modifier.padding(horizontal = SanzarSpace.S4.dp),
                        verticalArrangement = Arrangement.spacedBy(SanzarSpace.S3.dp)
                    ) {
                        rows.forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(SanzarSpace.S3.dp)
                            ) {
                                rowItems.forEach { sub ->
                                    val subColor = SanzarColors.forSubject(sub.id)
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(SanzarRadius.MD.dp))
                                            .clickable { onOpenSubjectLibrary(sub.id) }
                                            .padding(vertical = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(SanzarRadius.MD.dp))
                                                .background(subColor.copy(alpha = 0.14f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = subjectIcon(sub.icon),
                                                contentDescription = null,
                                                tint = subColor
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = sub.name(s.lang),
                                            style = MaterialTheme.typography.bodySmall,
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                repeat(4 - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            val featured = cat.featured(levelId).ifEmpty { levelBooks.take(6) }
            if (featured.isNotEmpty()) {
                item {
                    SectionTitle(
                        title = s("featured"),
                        trailing = {
                            TextButton(onClick = onOpenAllLibrary) {
                                Text(s("seeAll"))
                            }
                        }
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = SanzarSpace.S4.dp),
                        horizontalArrangement = Arrangement.spacedBy(SanzarSpace.S3.dp)
                    ) {
                        items(featured, key = { it.id }) { book ->
                            FeaturedBookItem(
                                book = book,
                                chaptersLabel = s("chapters", mapOf("n" to book.chapters.size)),
                                onClick = { onOpenBook(book.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalogFocusTimerCard(
    durationMins: Int,
    remainingSec: Int,
    running: Boolean,
    onSelectDuration: (Int) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val palette = LocalSanzarPalette.current
    val presets = listOf(15, 25, 45)
    val clamped = remainingSec.coerceIn(0, 3600)
    val sweepAngle = (clamped / 3600f) * 360f

    SanzarCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(SanzarSpace.S4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 60-minute Analog Dial matching web AnalogFocusTimer
                Canvas(modifier = Modifier.size(64.dp)) {
                    val strokeW = 5.dp.toPx()
                    val r = size.minDimension / 2f - strokeW
                    val center = Offset(size.width / 2f, size.height / 2f)

                    drawCircle(color = palette.surface2, radius = r + strokeW / 2f, center = center)
                    drawCircle(
                        color = palette.primarySoft,
                        radius = r,
                        center = center,
                        style = Stroke(width = strokeW)
                    )
                    drawArc(
                        color = palette.primary,
                        startAngle = -90f,
                        sweepAngle = sweepAngle,
                        useCenter = false,
                        topLeft = Offset(center.x - r, center.y - r),
                        size = Size(r * 2f, r * 2f),
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                    // 12 dial ticks
                    for (i in 0 until 12) {
                        val rad = Math.toRadians((i * 30 - 90).toDouble())
                        val isCardinal = i % 3 == 0
                        val inner = r - (if (isCardinal) 8.dp.toPx() else 5.dp.toPx())
                        val outer = r - 2.dp.toPx()
                        drawLine(
                            color = if (isCardinal) palette.text else palette.muted,
                            start = Offset(center.x + (cos(rad) * inner).toFloat(), center.y + (sin(rad) * inner).toFloat()),
                            end = Offset(center.x + (cos(rad) * outer).toFloat(), center.y + (sin(rad) * outer).toFloat()),
                            strokeWidth = if (isCardinal) 2.dp.toPx() else 1.2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                    // Hand
                    val handRad = Math.toRadians((sweepAngle - 90f).toDouble())
                    val handLen = r * 0.65f
                    drawLine(
                        color = palette.text,
                        start = center,
                        end = Offset(center.x + (cos(handRad) * handLen).toFloat(), center.y + (sin(handRad) * handLen).toFloat()),
                        strokeWidth = 2.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = palette.primary, radius = 3.dp.toPx(), center = center)
                }

                Spacer(Modifier.width(SanzarSpace.S4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(s("focus"), fontWeight = FontWeight.Bold)
                    Text(
                        text = SanzarStrings.formatMmSs(remainingSec),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = palette.primary
                    )
                }

                Button(
                    onClick = if (running) onStop else onStart,
                    shape = RoundedCornerShape(SanzarRadius.SM.dp),
                    colors = if (running) {
                        ButtonDefaults.buttonColors(containerColor = SanzarColors.Danger)
                    } else {
                        ButtonDefaults.buttonColors()
                    }
                ) {
                    Icon(
                        imageVector = if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (running) s("focusStop") else s("startExam"), fontWeight = FontWeight.Bold)
                }
            }

            if (!running) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { m ->
                        FilterChip(
                            selected = durationMins == m,
                            onClick = { onSelectDuration(m) },
                            label = { Text("${m}m") }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeFlashcardsCard(
    savedVocabulary: List<Map<String, String>>,
    onOpenDictionary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val palette = LocalSanzarPalette.current
    var idx by remember(savedVocabulary.size) { mutableIntStateOf(0) }
    var flipped by remember { mutableStateOf(false) }
    var recallOpen by remember { mutableStateOf(false) }

    val recallCards = remember(savedVocabulary) {
        savedVocabulary.mapIndexed { i, item ->
            com.sanzar.app.core.RecallCard(
                id = item["id"] ?: "sv_$i",
                word = item["word"].orEmpty(),
                phonetic = item["phonetic"].orEmpty(),
                meaning = item["meaning"].orEmpty(),
                lang = item["source_language"] ?: "en"
            )
        }.filter { it.word.isNotBlank() && it.meaning.isNotBlank() }
    }

    SanzarCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(SanzarSpace.S4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Layers, contentDescription = null, tint = palette.primary)
                    Text(s("flashcards"), fontWeight = FontWeight.Bold)
                    if (savedVocabulary.isNotEmpty()) {
                        SanzarPill(text = "${savedVocabulary.size}")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (recallCards.isNotEmpty()) {
                        FilledTonalButton(
                            onClick = { recallOpen = true },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Timed Recall", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                    TextButton(onClick = onOpenDictionary) {
                        Text(s("dictionary"))
                    }
                }
            }

            if (recallOpen) {
                com.sanzar.app.ui.components.TimedRecallDialog(
                    cards = recallCards,
                    onDismiss = { recallOpen = false }
                )
            }

            if (savedVocabulary.isEmpty()) {
                Text(
                    text = "Save words in Dictionary to review synced flashcards right here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted
                )
            } else {
                val safeIdx = idx.coerceIn(0, savedVocabulary.lastIndex)
                val card = savedVocabulary[safeIdx]
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 124.dp)
                        .clip(RoundedCornerShape(SanzarRadius.MD.dp))
                        .background(palette.surface2)
                        .clickable { flipped = !flipped }
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SanzarPill(
                            text = if (flipped) "Meaning" else SanzarLanguages.fullLabel(card["source_language"] ?: "en")
                        )
                        Text(
                            text = if (flipped) card["meaning"].orEmpty() else card["word"].orEmpty(),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                            textAlign = TextAlign.Center
                        )
                        if (!flipped && !card["phonetic"].isNullOrBlank()) {
                            Text(card["phonetic"].orEmpty(), color = palette.primary, style = MaterialTheme.typography.bodySmall)
                        }
                        Text("Tap to flip", style = MaterialTheme.typography.labelSmall, color = palette.muted)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        enabled = safeIdx > 0,
                        onClick = { idx = (safeIdx - 1).coerceAtLeast(0); flipped = false }
                    ) { Text("Prev") }
                    Text("${safeIdx + 1} / ${savedVocabulary.size}", style = MaterialTheme.typography.labelMedium, color = palette.muted)
                    TextButton(
                        enabled = safeIdx < savedVocabulary.lastIndex,
                        onClick = { idx = (safeIdx + 1).coerceAtMost(savedVocabulary.lastIndex); flipped = false }
                    ) { Text(s("next")) }
                }
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalSanzarPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(SanzarRadius.MD.dp))
            .clickable(onClick = onClick)
            .padding(vertical = SanzarSpace.S2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(SanzarRadius.MD.dp))
                .background(palette.primarySoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = palette.primary)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun FeaturedBookItem(
    book: Book,
    chaptersLabel: String,
    onClick: () -> Unit
) {
    val palette = LocalSanzarPalette.current
    Column(
        modifier = Modifier
            .width(110.dp)
            .clickable(onClick = onClick)
    ) {
        BookCover(
            colors = book.cover,
            title = book.title,
            width = 110.dp,
            imageUrl = book.coverImage,
            aspectRatio = book.coverRatio
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = chaptersLabel,
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun DailyGoalSummaryCard(
    progress: ProgressData,
    customGoalMinutes: Int? = null,
    onSaveGoalMinutes: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val s = LocalStrings.current
    val palette = LocalSanzarPalette.current
    val minsDone = progress.todaySec / 60
    val minsGoal = customGoalMinutes ?: ((progress.goalSec + 30) / 60).coerceAtLeast(1)
    val ratio = (progress.todaySec.toFloat() / (minsGoal * 60).coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

    var editorOpen by remember { mutableStateOf(false) }
    var customInput by remember(minsGoal) { mutableStateOf(minsGoal.toString()) }

    SanzarCard(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(SanzarSpace.S4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(68.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier.fillMaxSize(),
                        strokeWidth = 7.dp,
                        trackColor = palette.primarySoft,
                        color = palette.primary
                    )
                    Text(
                        text = "${minsDone}′",
                        fontWeight = FontWeight.ExtraBold,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Spacer(Modifier.width(SanzarSpace.S4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(s("today"), fontWeight = FontWeight.Bold)
                        if (onSaveGoalMinutes != null) {
                            IconButton(
                                onClick = { editorOpen = !editorOpen },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = if (editorOpen) Icons.Rounded.Close else Icons.Rounded.Edit,
                                    contentDescription = s("dailyGoal"),
                                    tint = palette.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = s("goalOf", mapOf("m" to minsDone, "g" to minsGoal)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.text2
                    )
                    Spacer(Modifier.height(SanzarSpace.S2.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SanzarPill(
                            text = s("streak", mapOf("n" to progress.streak)),
                            icon = Icons.Rounded.LocalFireDepartment,
                            containerColor = SanzarColors.Warning.copy(alpha = 0.14f),
                            contentColor = SanzarColors.Warning
                        )
                        SanzarPill(
                            text = s("levelN", mapOf("n" to progress.level)),
                            icon = Icons.Rounded.Star,
                            containerColor = SanzarColors.Gold.copy(alpha = 0.16f),
                            contentColor = SanzarColors.Gold
                        )
                    }
                }
            }

            if (editorOpen && onSaveGoalMinutes != null) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = palette.border)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(10, 15, 30, 60).forEach { m ->
                        FilterChip(
                            selected = minsGoal == m,
                            onClick = {
                                onSaveGoalMinutes(m)
                                editorOpen = false
                            },
                            label = { Text("${m}m") }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customInput,
                        onValueChange = { customInput = it.filter { ch -> ch.isDigit() } },
                        placeholder = { Text(s("customGoal")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val parsed = customInput.toIntOrNull()
                            if (parsed != null) {
                                onSaveGoalMinutes(parsed)
                                editorOpen = false
                            }
                        }
                    ) {
                        Text(s("apply"))
                    }
                }
            }
        }
    }
}
