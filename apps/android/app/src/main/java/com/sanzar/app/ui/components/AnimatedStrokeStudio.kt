package com.sanzar.app.ui.components

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sanzar.app.core.LocalStrings
import com.sanzar.app.data.model.DictionaryEntry
import com.sanzar.app.ui.theme.LocalSanzarPalette
import com.sanzar.app.ui.theme.SanzarColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private val strokeHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
}

private data class HanziStrokeData(
    val char: Char,
    val medians: List<List<Offset>>
)

private fun isCjkIdeograph(ch: Char): Boolean {
    val cp = ch.code
    return cp in 0x4E00..0x9FFF || cp in 0x3400..0x4DBF
}

/**
 * Fetches hanzi-writer-data JSON on demand and caches it in app storage so the APK stays lightweight
 * and previously viewed characters work 100% offline.
 */
private suspend fun loadHanziStrokeData(context: Context, ch: Char): HanziStrokeData? = withContext(Dispatchers.IO) {
    val cacheDir = File(context.filesDir, "sanzar_strokes").apply { mkdirs() }
    val cacheFile = File(cacheDir, "${ch.code}.json")
    val raw = if (cacheFile.exists()) {
        runCatching { cacheFile.readText() }.getOrNull()
    } else {
        val encoded = URLEncoder.encode(ch.toString(), "UTF-8")
        val url = "https://cdn.jsdelivr.net/npm/hanzi-writer-data@2.0/$encoded.json"
        runCatching {
            strokeHttpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) null
                else resp.body?.string()?.also { body ->
                    runCatching { cacheFile.writeText(body) }
                }
            }
        }.getOrNull()
    } ?: return@withContext null

    runCatching {
        val json = JSONObject(raw)
        val medArr = json.optJSONArray("medians") ?: return@withContext null
        val medians = List(medArr.length()) { sIdx ->
            val ptsArr = medArr.getJSONArray(sIdx)
            List(ptsArr.length()) { pIdx ->
                val pair = ptsArr.getJSONArray(pIdx)
                val x = pair.getDouble(0).toFloat() / 1024f
                val y = (900f - pair.getDouble(1).toFloat()) / 1024f
                Offset(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
            }
        }
        HanziStrokeData(ch, medians)
    }.getOrNull()
}

@Composable
fun AnimatedStrokeStudioDialog(
    entry: DictionaryEntry,
    onSpeak: () -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    val palette = LocalSanzarPalette.current
    val context = LocalContext.current

    val hanziChars = remember(entry.word) { entry.word.filter(::isCjkIdeograph).toList() }
    var selectedCharIdx by remember(entry.word) { mutableIntStateOf(0) }
    val activeChar = hanziChars.getOrNull(selectedCharIdx)

    var strokeData by remember(activeChar) { mutableStateOf<HanziStrokeData?>(null) }
    var loadingStrokes by remember(activeChar) { mutableStateOf(false) }

    var traceMode by remember { mutableStateOf(false) }
    var playTrigger by remember { mutableIntStateOf(0) }
    val animatedStrokeIndex = remember { mutableIntStateOf(0) }
    val strokeProgress = remember { Animatable(0f) }

    val userStrokes = remember(activeChar, entry.word) { mutableStateListOf<List<Offset>>() }
    var currentUserStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }

    LaunchedEffect(activeChar) {
        if (activeChar != null) {
            loadingStrokes = true
            strokeData = loadHanziStrokeData(context, activeChar)
            loadingStrokes = false
            playTrigger++
        } else {
            strokeData = null
        }
    }

    LaunchedEffect(strokeData, playTrigger, traceMode) {
        val data = strokeData ?: return@LaunchedEffect
        if (traceMode || data.medians.isEmpty()) return@LaunchedEffect
        for (i in data.medians.indices) {
            animatedStrokeIndex.intValue = i
            strokeProgress.snapTo(0f)
            strokeProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = LinearEasing)
            )
        }
        animatedStrokeIndex.intValue = data.medians.size
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(s("writingPractice"), fontWeight = FontWeight.Bold)
                    if (entry.phonetic.isNotBlank()) {
                        Text(entry.phonetic, style = MaterialTheme.typography.bodySmall, color = palette.primary)
                    }
                }
                IconButton(onClick = onSpeak) {
                    Icon(Icons.Rounded.VolumeUp, contentDescription = "Listen", tint = palette.primary)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hanziChars.size > 1) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        hanziChars.forEachIndexed { idx, ch ->
                            FilterChip(
                                selected = selectedCharIdx == idx,
                                onClick = { selectedCharIdx = idx },
                                label = { Text(ch.toString(), fontWeight = FontWeight.Bold) }
                            )
                        }
                    }
                }

                if (activeChar != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = !traceMode,
                                onClick = {
                                    traceMode = false
                                    playTrigger++
                                },
                                label = { Text("Animate") }
                            )
                            FilterChip(
                                selected = traceMode,
                                onClick = { traceMode = true },
                                label = { Text("Trace") }
                            )
                        }
                        if (strokeData != null) {
                            val total = strokeData!!.medians.size
                            val cur = animatedStrokeIndex.intValue.coerceAtMost(total)
                            Text(
                                text = "$cur / $total strokes",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.muted
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surface2)
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (activeChar == null || strokeData == null) {
                        Text(
                            text = activeChar?.toString() ?: entry.word,
                            fontSize = if (entry.word.length <= 2) 112.sp else if (entry.word.length <= 5) 64.sp else 40.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.muted.copy(alpha = 0.22f),
                            textAlign = TextAlign.Center
                        )
                    }

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(traceMode, activeChar) {
                                if (activeChar == null || traceMode) {
                                    detectDragGestures(
                                        onDragStart = { offset -> currentUserStroke = listOf(offset) },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            currentUserStroke = currentUserStroke + change.position
                                        },
                                        onDragEnd = {
                                            if (currentUserStroke.isNotEmpty()) {
                                                userStrokes.add(currentUserStroke)
                                                currentUserStroke = emptyList()
                                            }
                                        },
                                        onDragCancel = { currentUserStroke = emptyList() }
                                    )
                                }
                            }
                    ) {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
                        val guideColor = palette.border
                        // Tianzige guide lines
                        drawLine(guideColor, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), strokeWidth = 1.dp.toPx(), pathEffect = dash)
                        drawLine(guideColor, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), strokeWidth = 1.dp.toPx(), pathEffect = dash)

                        val data = strokeData
                        if (data != null && data.medians.isNotEmpty()) {
                            val pad = 20.dp.toPx()
                            val side = minOf(size.width, size.height) - pad * 2f
                            val ox = (size.width - side) / 2f
                            val oy = (size.height - side) / 2f

                            fun toCanvas(pt: Offset) = Offset(ox + pt.x * side, oy + pt.y * side)

                            fun drawStrokePts(pts: List<Offset>, color: Color, widthPx: Float, fraction: Float = 1f) {
                                if (pts.size < 2 || fraction <= 0f) return
                                val path = Path()
                                val mapped = pts.map(::toCanvas)
                                path.moveTo(mapped.first().x, mapped.first().y)
                                val segCount = mapped.size - 1
                                val exact = fraction * segCount
                                val whole = exact.toInt().coerceAtMost(segCount)
                                for (k in 1..whole) {
                                    path.lineTo(mapped[k].x, mapped[k].y)
                                }
                                if (whole < segCount) {
                                    val rem = exact - whole
                                    val a = mapped[whole]
                                    val b = mapped[whole + 1]
                                    val tip = Offset(a.x + (b.x - a.x) * rem, a.y + (b.y - a.y) * rem)
                                    path.lineTo(tip.x, tip.y)
                                    drawCircle(color = SanzarColors.Warning, radius = 5.dp.toPx(), center = tip)
                                }
                                drawPath(
                                    path = path,
                                    color = color,
                                    style = Stroke(width = widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }

                            // Watermark guide for all strokes
                            data.medians.forEach { pts ->
                                drawStrokePts(pts, palette.muted.copy(alpha = 0.22f), 11.dp.toPx(), 1f)
                            }

                            // Animated playback when not in trace mode
                            if (!traceMode) {
                                val activeIdx = animatedStrokeIndex.intValue
                                data.medians.forEachIndexed { idx, pts ->
                                    when {
                                        idx < activeIdx -> drawStrokePts(pts, palette.primary, 11.dp.toPx(), 1f)
                                        idx == activeIdx -> drawStrokePts(pts, SanzarColors.BrandJade, 12.dp.toPx(), strokeProgress.value)
                                    }
                                }
                            }
                        }

                        // User freehand trace strokes
                        fun drawFreehand(pts: List<Offset>) {
                            if (pts.size < 2) return
                            val p = Path().apply {
                                moveTo(pts.first().x, pts.first().y)
                                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                            }
                            drawPath(
                                path = p,
                                color = palette.primary,
                                style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                        userStrokes.forEach(::drawFreehand)
                        drawFreehand(currentUserStroke)
                    }

                    if (loadingStrokes) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activeChar != null && !traceMode) {
                        FilledTonalButton(
                            onClick = { playTrigger++ },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Replay")
                        }
                    } else {
                        OutlinedButton(
                            enabled = userStrokes.isNotEmpty(),
                            onClick = { if (userStrokes.isNotEmpty()) userStrokes.removeAt(userStrokes.lastIndex) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Undo") }
                        OutlinedButton(
                            enabled = userStrokes.isNotEmpty(),
                            onClick = { userStrokes.clear() },
                            modifier = Modifier.weight(1f)
                        ) { Text("Clear") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
