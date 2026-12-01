package com.mita.epubstudio.converter

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun ConverterScreen(isPersian: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var subTab by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    var pdfLoaded by remember { mutableStateOf(false) }
    var totalPages by remember { mutableIntStateOf(0) }
    var importedBookmarks by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }

    var chapters by remember { mutableStateOf<List<ChapterDraft>>(emptyList()) }
    var tocNodes by remember { mutableStateOf<List<TocNode>>(emptyList()) }
    var audioAttachments by remember { mutableStateOf<List<PageAudioAttachment>>(emptyList()) }
    var metadata by remember { mutableStateOf(BookMetadata()) }
    var pendingAudioPage by remember { mutableIntStateOf(1) }

    fun rebuildSuggestedToc(currentChapters: List<ChapterDraft>): List<TocNode> {
        val list = mutableListOf<TocNode>()
        currentChapters.forEach { ch ->
            list.add(TocNode(title = ch.title, level = 0, targetChapterId = ch.id, targetParagraphId = null))
            ch.paragraphs.filter { it.isHeading }.forEach { h ->
                list.add(
                    TocNode(
                        title = h.text,
                        level = if (h.headingLevel <= 1) 1 else 2,
                        targetChapterId = ch.id,
                        targetParagraphId = h.id
                    )
                )
            }
        }
        return list
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                isLoading = true
                statusMessage = null
                try {
                    val result = PdfExtractor.extract(context, uri)
                    totalPages = result.totalPages
                    importedBookmarks = result.importedBookmarks
                    metadata = metadata.copy(
                        language = result.detectedLanguage,
                        direction = result.detectedDirection
                    )

                    val builtChapters = mutableListOf<ChapterDraft>()
                    var currentTitle = if (isPersian) "فصل ۱" else "Chapter 1"
                    val buffer = mutableListOf<ParagraphItem>()

                    result.paragraphs.forEach { item ->
                        if (item.isHeading && item.headingLevel == 1 && buffer.isNotEmpty()) {
                            builtChapters.add(ChapterDraft(title = currentTitle, paragraphs = buffer.toList()))
                            buffer.clear()
                            currentTitle = item.text
                        } else {
                            if (item.isHeading && item.headingLevel == 1 && buffer.isEmpty()) {
                                currentTitle = item.text
                            }
                            buffer.add(item)
                        }
                    }
                    if (buffer.isNotEmpty() || builtChapters.isEmpty()) {
                        builtChapters.add(ChapterDraft(title = currentTitle, paragraphs = buffer.toList()))
                    }

                    chapters = builtChapters
                    tocNodes = rebuildSuggestedToc(builtChapters)
                    audioAttachments = emptyList()
                    pdfLoaded = true
                    statusMessage = if (isPersian) {
                        "PDF استخراج شد: $totalPages صفحه، ${builtChapters.size} فصل"
                    } else {
                        "Extracted $totalPages pages, ${builtChapters.size} chapters"
                    }
                } catch (e: Exception) {
                    statusMessage = "خطا: ${e.message}"
                } finally {
                    isLoading = false
                }
            }
        }
    }

    val mp3Picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            var name = "page_${pendingAudioPage}.mp3"
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    name = cursor.getString(idx) ?: name
                }
            }
            audioAttachments = audioAttachments.filterNot { it.pageNumber == pendingAudioPage } +
                PageAudioAttachment(pendingAudioPage, uri, name)
        }
    }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            metadata = metadata.copy(coverImageUri = uri)
        }
    }

    val epubSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/epub+zip")
    ) { outputUri ->
        if (outputUri != null) {
            scope.launch {
                isLoading = true
                try {
                    Epub3Builder.build(
                        context = context,
                        outputUri = outputUri,
                        metadata = metadata,
                        chapters = chapters,
                        tocNodes = tocNodes,
                        audioAttachments = audioAttachments
                    )
                    statusMessage = if (isPersian) "فایل EPUB 3 با موفقیت ساخته و ذخیره شد!" else "EPUB 3 saved successfully!"
                } catch (e: Exception) {
                    statusMessage = "خطا در ساخت EPUB: ${e.message}"
                } finally {
                    isLoading = false
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        statusMessage?.let { msg ->
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = msg,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        val tabs = if (isPersian) {
            listOf("۱. فایل و متن", "۲. فصل و صدا", "۳. فهرست مطالب", "۴. جلد و خروجی")
        } else {
            listOf("1. PDF & Text", "2. Chapters & MP3", "3. TOC Editor", "4. Export")
        }

        ScrollableTabRow(selectedTabIndex = subTab, edgePadding = 8.dp) {
            tabs.forEachIndexed { index, title ->
                Tab(selected = subTab == index, onClick = { subTab = index }, text = { Text(title, maxLines = 1) })
            }
        }

        when (subTab) {
            0 -> PdfTextTab(
                isPersian = isPersian,
                pdfLoaded = pdfLoaded,
                metadata = metadata,
                chapters = chapters,
                onPickPdf = { pdfPicker.launch(arrayOf("application/pdf")) },
                onDirectionChange = { dir ->
                    metadata = metadata.copy(
                        direction = dir,
                        language = if (dir == TextDirectionOption.RTL) "fa" else "en"
                    )
                },
                onUpdateParagraph = { chIdx, pIdx, newText, isHeading ->
                    chapters = chapters.toMutableList().also { list ->
                        val ch = list[chIdx]
                        val updatedP = ch.paragraphs.toMutableList().also { pList ->
                            pList[pIdx] = pList[pIdx].copy(text = newText, isHeading = isHeading)
                        }
                        list[chIdx] = ch.copy(paragraphs = updatedP)
                    }
                },
                onDeleteParagraph = { chIdx, pIdx ->
                    chapters = chapters.toMutableList().also { list ->
                        val ch = list[chIdx]
                        val updatedP = ch.paragraphs.toMutableList().apply { removeAt(pIdx) }
                        list[chIdx] = ch.copy(paragraphs = updatedP)
                    }
                },
                onSplitChapterAt = { chIdx, pIdx ->
                    val ch = chapters[chIdx]
                    if (pIdx > 0 && pIdx < ch.paragraphs.size) {
                        val firstPart = ch.copy(paragraphs = ch.paragraphs.subList(0, pIdx))
                        val nextTitle = ch.paragraphs[pIdx].text.take(40).ifBlank {
                            if (isPersian) "فصل جدید" else "New Chapter"
                        }
                        val secondPart = ChapterDraft(
                            title = nextTitle,
                            paragraphs = ch.paragraphs.subList(pIdx, ch.paragraphs.size)
                        )
                        chapters = chapters.toMutableList().apply {
                            set(chIdx, firstPart)
                            add(chIdx + 1, secondPart)
                        }
                        tocNodes = rebuildSuggestedToc(chapters)
                    }
                }
            )

            1 -> ChaptersAndAudioTab(
                isPersian = isPersian,
                pdfLoaded = pdfLoaded,
                totalPages = totalPages,
                chapters = chapters,
                audioAttachments = audioAttachments,
                onRenameChapter = { idx, newTitle ->
                    chapters = chapters.toMutableList().also { it[idx] = it[idx].copy(title = newTitle) }
                },
                onPickAudioForPage = { page ->
                    pendingAudioPage = page
                    mp3Picker.launch(arrayOf("audio/mpeg", "audio/*"))
                },
                onRemoveAudioForPage = { page ->
                    audioAttachments = audioAttachments.filterNot { it.pageNumber == page }
                }
            )

            2 -> TocEditorTab(
                isPersian = isPersian,
                tocNodes = tocNodes,
                chapters = chapters,
                importedBookmarks = importedBookmarks,
                onUpdateToc = { tocNodes = it },
                onRebuildSuggested = { tocNodes = rebuildSuggestedToc(chapters) },
                onImportPdfBookmarks = {
                    if (importedBookmarks.isNotEmpty()) {
                        tocNodes = importedBookmarks.map { (title, pageNum) ->
                            val targetCh = chapters.firstOrNull { ch ->
                                ch.paragraphs.any { it.sourcePdfPage >= pageNum }
                            } ?: chapters.firstOrNull()
                            val targetP = targetCh?.paragraphs?.firstOrNull { it.sourcePdfPage >= pageNum }
                            TocNode(
                                title = title,
                                level = 0,
                                targetChapterId = targetCh?.id ?: "",
                                targetParagraphId = targetP?.id
                            )
                        }
                    }
                }
            )

            3 -> ExportTab(
                isPersian = isPersian,
                pdfLoaded = pdfLoaded,
                metadata = metadata,
                onMetadataChange = { metadata = it },
                onPickCover = { coverPicker.launch(arrayOf("image/*")) },
                onExport = {
                    val safeName = metadata.title.ifBlank { "book" }.replace(" ", "_")
                    epubSaver.launch("$safeName.epub")
                }
            )
        }
    }
}

@Composable
private fun PdfTextTab(
    isPersian: Boolean,
    pdfLoaded: Boolean,
    metadata: BookMetadata,
    chapters: List<ChapterDraft>,
    onPickPdf: () -> Unit,
    onDirectionChange: (TextDirectionOption) -> Unit,
    onUpdateParagraph: (Int, Int, String, Boolean) -> Unit,
    onDeleteParagraph: (Int, Int) -> Unit,
    onSplitChapterAt: (Int, Int) -> Unit
) {
    var editingTarget by remember { mutableStateOf<Triple<Int, Int, ParagraphItem>?>(null) }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Button(onClick = onPickPdf, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.PictureAsPdf, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (isPersian) "انتخاب فایل PDF" else "Select PDF File")
        }

        Spacer(Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextDirectionOption.entries.forEach { option ->
                FilterChip(
                    selected = metadata.direction == option,
                    onClick = { onDirectionChange(option) },
                    label = { Text(if (isPersian) option.labelFa else option.labelEn) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (!pdfLoaded) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (isPersian) "ابتدا یک فایل PDF متنی انتخاب کنید" else "Select a text-based PDF first")
            }
        } else {
            val flatItems = remember(chapters) {
                buildList {
                    chapters.forEachIndexed { chIdx, ch ->
                        ch.paragraphs.forEachIndexed { pIdx, p -> add(Triple(chIdx, pIdx, p)) }
                    }
                }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(flatItems) { _, (chIdx, pIdx, p) ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isPersian) "فصل ${chIdx + 1} • صفحه ${p.sourcePdfPage}" else "Ch ${chIdx + 1} • P.${p.sourcePdfPage}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row {
                                    if (p.imagePath == null) {
                                        IconButton(onClick = { editingTarget = Triple(chIdx, pIdx, p) }) {
                                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    IconButton(onClick = { onSplitChapterAt(chIdx, pIdx) }) {
                                        Icon(Icons.Default.CallSplit, contentDescription = null, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onDeleteParagraph(chIdx, pIdx) }) {
                                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            Text(
                                text = if (p.imagePath != null) "[تصویر استخراج‌شده]" else p.text,
                                fontWeight = if (p.isHeading) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    editingTarget?.let { (chIdx, pIdx, p) ->
        var textState by remember { mutableStateOf(p.text) }
        var isHeadingState by remember { mutableStateOf(p.isHeading) }
        AlertDialog(
            onDismissRequest = { editingTarget = null },
            title = { Text(if (isPersian) "ویرایش متن" else "Edit Paragraph") },
            text = {
                Column {
                    OutlinedTextField(value = textState, onValueChange = { textState = it }, modifier = Modifier.fillMaxWidth(), minLines = 3)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isHeadingState, onCheckedChange = { isHeadingState = it })
                        Text(if (isPersian) "این خط سرفصل است" else "Mark as Heading")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateParagraph(chIdx, pIdx, textState, isHeadingState)
                    editingTarget = null
                }) { Text(if (isPersian) "ذخیره" else "Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingTarget = null }) { Text(if (isPersian) "لغو" else "Cancel") }
            }
        )
    }
}

@Composable
private fun ChaptersAndAudioTab(
    isPersian: Boolean,
    pdfLoaded: Boolean,
    totalPages: Int,
    chapters: List<ChapterDraft>,
    audioAttachments: List<PageAudioAttachment>,
    onRenameChapter: (Int, String) -> Unit,
    onPickAudioForPage: (Int) -> Unit,
    onRemoveAudioForPage: (Int) -> Unit
) {
    if (!pdfLoaded) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (isPersian) "ابتدا PDF را در تب اول انتخاب کنید" else "Load a PDF first")
        }
        return
    }

    var selectedPageText by remember { mutableStateOf("1") }
    var renamingIdx by remember { mutableStateOf<Int?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            val chCount = chapters.size
            Text(
                text = if (isPersian) "فصل‌های کتاب ($chCount فصل)" else "Chapters ($chCount)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        itemsIndexed(chapters) { idx, ch ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(12.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ch.title, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (isPersian) "${ch.paragraphs.size} پاراگراف" else "${ch.paragraphs.size} items",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                                    IconButton(onClick = { renamingIdx = idx }) {
                        Icon(Icons.Default.Edit, contentDescription = null)
                    }
                }
            }
        }

        item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text(
                text = if (isPersian) "الصاق فایل صوتی (MP3) به صفحه" else "Attach MP3 Audio to Page",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = selectedPageText,
                    onValueChange = { selectedPageText = it.filter { c -> c.isDigit() } },
                    label = { Text(if (isPersian) "شماره صفحه (۱ تا $totalPages)" else "Page (1-$totalPages)") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                Button(onClick = {
                    val p = selectedPageText.toIntOrNull()?.coerceIn(1, totalPages.coerceAtLeast(1)) ?: 1
                    onPickAudioForPage(p)
                }) {
                    Icon(Icons.Default.AudioFile, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isPersian) "انتخاب MP3" else "Pick MP3")
                }
            }
        }

        itemsIndexed(audioAttachments.sortedBy { it.pageNumber }) { _, audio ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(10.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isPersian) "صفحه ${audio.pageNumber}: ${audio.displayName}" else "Page ${audio.pageNumber}: ${audio.displayName}",
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onRemoveAudioForPage(audio.pageNumber) }) {
                        Icon(Icons.Default.Delete, contentDescription = null)
                    }
                }
            }
        }
    }

    renamingIdx?.let { idx ->
        var titleState by remember { mutableStateOf(chapters[idx].title) }
        AlertDialog(
            onDismissRequest = { renamingIdx = null },
            title = { Text(if (isPersian) "تغییر نام فصل" else "Rename Chapter") },
            text = { OutlinedTextField(value = titleState, onValueChange = { titleState = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    onRenameChapter(idx, titleState)
                    renamingIdx = null
                }) { Text(if (isPersian) "تایید" else "OK") }
            },
            dismissButton = {
                TextButton(onClick = { renamingIdx = null }) { Text(if (isPersian) "لغو" else "Cancel") }
            }
        )
    }
}

