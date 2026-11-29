package com.sanzar.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Xml
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sanzar.app.ui.theme.LocalSanzarPalette
import com.sanzar.app.ui.theme.SanzarRadius
import com.sanzar.app.ui.theme.SanzarSpace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileInputStream
import java.io.StringReader
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

private val docHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
}

private enum class DocKind { PDF, DOCX, PPTX, UNSUPPORTED }

private fun detectDocKind(type: String, url: String?, localPath: String?): DocKind {
    val probe = listOfNotNull(type, url, localPath).joinToString(" ").lowercase()
    return when {
        probe.contains("pdf") -> DocKind.PDF
        probe.contains("docx") -> DocKind.DOCX
        probe.contains("pptx") -> DocKind.PPTX
        else -> DocKind.UNSUPPORTED
    }
}

private suspend fun resolveLocalDocumentFile(
    context: Context,
    resourceId: String,
    localPath: String?,
    remoteUrl: String?,
    kind: DocKind
): File? = withContext(Dispatchers.IO) {
    if (!localPath.isNullOrBlank()) {
        val f = File(localPath)
        if (f.exists() && f.length() > 0L) return@withContext f
    }
    if (remoteUrl.isNullOrBlank()) return@withContext null
    val ext = when (kind) {
        DocKind.PDF -> "pdf"
        DocKind.DOCX -> "docx"
        DocKind.PPTX -> "pptx"
        DocKind.UNSUPPORTED -> "bin"
    }
    val dir = File(context.cacheDir, "sanzar_docs").apply { mkdirs() }
    val target = File(dir, "${resourceId.replace(Regex("[^a-zA-Z0-9._-]"), "_")}.$ext")
    if (target.exists() && target.length() > 0L) return@withContext target

    runCatching {
        docHttpClient.newCall(Request.Builder().url(remoteUrl).build()).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val bytes = resp.body?.bytes() ?: return@runCatching null
            target.writeBytes(bytes)
            target
        }
    }.getOrNull()
}

private suspend fun renderPdfPage(file: File, pageIndex: Int): Pair<ImageBitmap, Int>? = withContext(Dispatchers.IO) {
    runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) return@runCatching null
                val safeIdx = pageIndex.coerceIn(0, count - 1)
                renderer.openPage(safeIdx).use { page ->
                    val scale = 2
                    val w = (page.width * scale).coerceAtMost(2048)
                    val h = (page.height * scale).coerceAtMost(2800)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp.asImageBitmap() to count
                }
            }
        }
    }.getOrNull()
}

private suspend fun parseDocxParagraphs(file: File): List<String> = withContext(Dispatchers.IO) {
    runCatching {
        var xmlText: String? = null
        ZipInputStream(FileInputStream(file)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    xmlText = zis.bufferedReader(Charsets.UTF_8).readText()
                    break
                }
                entry = zis.nextEntry
            }
        }
        val raw = xmlText ?: return@runCatching emptyList()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(raw))

        val paragraphs = mutableListOf<String>()
        val current = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name
                    if (name == "w:p") current.clear()
                    else if (name == "w:t") {
                        current.append(parser.nextText())
                    } else if (name == "w:br" || name == "w:tab") {
                        current.append(" ")
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "w:p") {
                        val line = current.toString().trim()
                        if (line.isNotEmpty()) paragraphs.add(line)
                    }
                }
            }
            event = parser.next()
        }
        paragraphs
    }.getOrDefault(emptyList())
}

private suspend fun parsePptxSlides(file: File): List<List<String>> = withContext(Dispatchers.IO) {
    runCatching {
        val slideXmls = mutableListOf<Pair<Int, String>>()
        val slideRegex = Regex("^ppt/slides/slide(\\d+)\\.xml$")
        ZipInputStream(FileInputStream(file)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val match = slideRegex.matchEntire(entry.name)
                if (match != null) {
                    val num = match.groupValues[1].toIntOrNull() ?: 0
                    slideXmls.add(num to zis.bufferedReader(Charsets.UTF_8).readText())
                }
                entry = zis.nextEntry
            }
        }
        slideXmls.sortedBy { it.first }.map { (_, raw) ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(raw))
            val lines = mutableListOf<String>()
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "a:t") {
                    val txt = parser.nextText().trim()
                    if (txt.isNotEmpty()) lines.add(txt)
                }
                event = parser.next()
            }
            lines
        }
    }.getOrDefault(emptyList())
}

@Composable
fun NativeDocumentViewerCard(
    resourceId: String,
    resourceType: String,
    remoteUrl: String?,
    localPath: String?
) {
    val palette = LocalSanzarPalette.current
    val context = LocalContext.current
    val kind = remember(resourceType, remoteUrl, localPath) {
        detectDocKind(resourceType, remoteUrl, localPath)
    }
    if (kind == DocKind.UNSUPPORTED) return

    var file by remember(resourceId, localPath) { mutableStateOf<File?>(null) }
    var loading by remember(resourceId) { mutableStateOf(false) }
    var error by remember(resourceId) { mutableStateOf<String?>(null) }
    var loadRequested by remember(resourceId, localPath) { mutableStateOf(!localPath.isNullOrBlank()) }

    // PDF state
    var pdfPageIdx by remember(resourceId) { mutableIntStateOf(0) }
    var pdfTotalPages by remember(resourceId) { mutableIntStateOf(0) }
    var pdfBitmap by remember(resourceId) { mutableStateOf<ImageBitmap?>(null) }
    var pdfZoom by remember(resourceId) { mutableFloatStateOf(1f) }

    // DOCX / PPTX state
    var docxParagraphs by remember(resourceId) { mutableStateOf<List<String>>(emptyList()) }
    var pptxSlides by remember(resourceId) { mutableStateOf<List<List<String>>>(emptyList()) }
    var slideIdx by remember(resourceId) { mutableIntStateOf(0) }

    LaunchedEffect(resourceId, localPath, loadRequested) {
        if (!loadRequested) return@LaunchedEffect
        loading = true
        error = null
        val resolved = resolveLocalDocumentFile(context, resourceId, localPath, remoteUrl, kind)
        if (resolved == null) {
            error = "Could not load document for in-app viewing."
            loading = false
            return@LaunchedEffect
        }
        file = resolved
        when (kind) {
            DocKind.PDF -> {
                val rendered = renderPdfPage(resolved, pdfPageIdx)
                if (rendered != null) {
                    pdfBitmap = rendered.first
                    pdfTotalPages = rendered.second
                } else {
                    error = "Unable to render PDF."
                }
            }
            DocKind.DOCX -> {
                docxParagraphs = parseDocxParagraphs(resolved)
                if (docxParagraphs.isEmpty()) error = "No readable text found in DOCX."
            }
            DocKind.PPTX -> {
                pptxSlides = parsePptxSlides(resolved)
                if (pptxSlides.isEmpty()) error = "No readable slides found in PPTX."
            }
            DocKind.UNSUPPORTED -> {}
        }
        loading = false
    }

    LaunchedEffect(file, pdfPageIdx) {
        val f = file ?: return@LaunchedEffect
        if (kind == DocKind.PDF) {
            val rendered = renderPdfPage(f, pdfPageIdx)
            if (rendered != null) {
                pdfBitmap = rendered.first
                pdfTotalPages = rendered.second
                pdfZoom = 1f
            }
        }
    }

    SanzarCard(modifier = Modifier.fillMaxWidth()) {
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
                    Icon(
                        imageVector = when (kind) {
                            DocKind.PDF -> Icons.Rounded.PictureAsPdf
                            DocKind.DOCX -> Icons.Rounded.Description
                            DocKind.PPTX -> Icons.Rounded.Slideshow
                            DocKind.UNSUPPORTED -> Icons.Rounded.InsertDriveFile
                        },
                        contentDescription = null,
                        tint = palette.primary
                    )
                    Text(
                        text = "In-App ${kind.name} Reader",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                if (!loadRequested) {
                    FilledTonalButton(onClick = { loadRequested = true }) {
                        Text("Open Reader")
                    }
                }
            }

            if (loading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else if (error != null) {
                Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            } else if (loadRequested) {
                when (kind) {
                    DocKind.PDF -> {
                        pdfBitmap?.let { bmp ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 320.dp, max = 520.dp)
                                    .clip(RoundedCornerShape(SanzarRadius.MD.dp))
                                    .background(Color.White)
                                    .pointerInput(Unit) {
                                        detectTransformGestures { _, _, zoom, _ ->
                                            pdfZoom = (pdfZoom * zoom).coerceIn(1f, 3f)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = "PDF Page ${pdfPageIdx + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer(scaleX = pdfZoom, scaleY = pdfZoom)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    enabled = pdfPageIdx > 0,
                                    onClick = { pdfPageIdx = (pdfPageIdx - 1).coerceAtLeast(0) }
                                ) { Text("Prev") }
                                Text(
                                    text = "Page ${pdfPageIdx + 1} / ${pdfTotalPages.coerceAtLeast(1)}",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Button(
                                    enabled = pdfPageIdx < pdfTotalPages - 1,
                                    onClick = { pdfPageIdx = (pdfPageIdx + 1).coerceAtMost((pdfTotalPages - 1).coerceAtLeast(0)) }
                                ) { Text("Next") }
                            }
                        }
                    }

                    DocKind.DOCX -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            docxParagraphs.take(80).forEach { para ->
                                Text(para, style = MaterialTheme.typography.bodyMedium, color = palette.text)
                            }
                        }
                    }

                    DocKind.PPTX -> {
                        if (pptxSlides.isNotEmpty()) {
                            val safe = slideIdx.coerceIn(0, pptxSlides.lastIndex)
                            val lines = pptxSlides[safe]
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(SanzarRadius.MD.dp))
                                    .background(palette.surface2)
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SanzarPill(text = "Slide ${safe + 1} / ${pptxSlides.size}")
                                lines.forEachIndexed { i, line ->
                                    Text(
                                        text = line,
                                        style = if (i == 0) {
                                            MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                        } else {
                                            MaterialTheme.typography.bodyMedium
                                        },
                                        color = if (i == 0) palette.text else palette.text2
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    enabled = safe > 0,
                                    onClick = { slideIdx = (safe - 1).coerceAtLeast(0) }
                                ) { Text("Prev") }
                                Text("${safe + 1} / ${pptxSlides.size}", fontWeight = FontWeight.Bold)
                                Button(
                                    enabled = safe < pptxSlides.lastIndex,
                                    onClick = { slideIdx = (safe + 1).coerceAtMost(pptxSlides.lastIndex) }
                                ) { Text("Next") }
                            }
                        }
                    }

                    DocKind.UNSUPPORTED -> {}
                }
            }
        }
    }
}
