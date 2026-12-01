package com.mita.epubstudio.converter

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun TocEditorTab(
    isPersian: Boolean,
    tocNodes: List<TocNode>,
    chapters: List<ChapterDraft>,
    importedBookmarks: List<Pair<String, Int>>,
    onUpdateToc: (List<TocNode>) -> Unit,
    onRebuildSuggested: () -> Unit,
    onImportPdfBookmarks: () -> Unit
) {
    var editingNodeIndex by remember { mutableStateOf<Int?>(null) }
    var linkingNodeIndex by remember { mutableStateOf<Int?>(null) }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val firstCh = chapters.firstOrNull()?.id ?: ""
                    val label = if (isPersian) "سرفصل جدید" else "New Entry"
                    onUpdateToc(tocNodes + TocNode(title = label, level = 0, targetChapterId = firstCh))
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (isPersian) "افزودن" else "Add")
            }

            if (importedBookmarks.isNotEmpty()) {
                OutlinedButton(onClick = onImportPdfBookmarks, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isPersian) "بوکمارک PDF" else "PDF TOC")
                }
            }

            OutlinedButton(onClick = onRebuildSuggested) {
                Text(if (isPersian) "بازسازی خودکار" else "Auto")
            }
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(tocNodes) { idx, node ->
                val targetChTitle = chapters.firstOrNull { it.id == node.targetChapterId }?.title ?: "-"
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = (node.level * 16).dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(node.title, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (isPersian) "مقصد: $targetChTitle" else "Target: $targetChTitle",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row {
                            IconButton(onClick = {
                                if (idx > 0) {
                                    onUpdateToc(tocNodes.toMutableList().apply {
                                        val item = removeAt(idx)
                                        add(idx - 1, item)
                                    })
                                }
                            }) { Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(18.dp)) }

                            IconButton(onClick = {
                                if (idx < tocNodes.lastIndex) {
                                    onUpdateToc(tocNodes.toMutableList().apply {
                                        val item = removeAt(idx)
                                        add(idx + 1, item)
                                    })
                                }
                            }) { Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(18.dp)) }

                            IconButton(onClick = {
                                onUpdateToc(tocNodes.toMutableList().apply {
                                    set(idx, node.copy(level = (node.level + 1).coerceAtMost(3)))
                                })
                            }) { Icon(Icons.Default.FormatIndentIncrease, contentDescription = null, modifier = Modifier.size(18.dp)) }

                            IconButton(onClick = {
                                onUpdateToc(tocNodes.toMutableList().apply {
                                    set(idx, node.copy(level = (node.level - 1).coerceAtLeast(0)))
                                })
                            }) { Icon(Icons.Default.FormatIndentDecrease, contentDescription = null, modifier = Modifier.size(18.dp)) }

                            IconButton(onClick = { editingNodeIndex = idx }) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { linkingNodeIndex = idx }) {
                                Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = {
                                onUpdateToc(tocNodes.toMutableList().apply { removeAt(idx) })
                            }) { Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        }
                    }
                }
            }
        }
    }

    editingNodeIndex?.let { idx ->
        var titleState by remember { mutableStateOf(tocNodes[idx].title) }
        AlertDialog(
            onDismissRequest = { editingNodeIndex = null },
            title = { Text(if (isPersian) "تغییر عنوان سرفصل" else "Rename TOC Entry") },
            text = { OutlinedTextField(value = titleState, onValueChange = { titleState = it }) },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateToc(tocNodes.toMutableList().apply { set(idx, tocNodes[idx].copy(title = titleState)) })
                    editingNodeIndex = null
                }) { Text(if (isPersian) "تایید" else "OK") }
            },
            dismissButton = {
                TextButton(onClick = { editingNodeIndex = null }) { Text(if (isPersian) "لغو" else "Cancel") }
            }
        )
    }

    linkingNodeIndex?.let { idx ->
        val current = tocNodes[idx]
        var selectedChId by remember { mutableStateOf(current.targetChapterId) }
        AlertDialog(
            onDismissRequest = { linkingNodeIndex = null },
            title = { Text(if (isPersian) "اتصال مقصد سرفصل" else "Link Destination") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                    itemsIndexed(chapters) { _, ch ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = selectedChId == ch.id,
                                onClick = { selectedChId = ch.id }
                            )
                            Text(ch.title, modifier = Modifier.padding(start = 4.dp))
                        }
                        if (selectedChId == ch.id) {
                            ch.paragraphs.take(15).forEach { p ->
                                if (p.text.isNotBlank()) {
                                    TextButton(
                                        onClick = {
                                            onUpdateToc(tocNodes.toMutableList().apply {
                                                set(idx, current.copy(targetChapterId = ch.id, targetParagraphId = p.id))
                                            })
                                            linkingNodeIndex = null
                                        },
                                        modifier = Modifier.padding(start = 24.dp)
                                    ) {
                                        Text(p.text.take(35), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateToc(tocNodes.toMutableList().apply {
                        set(idx, current.copy(targetChapterId = selectedChId, targetParagraphId = null))
                    })
                    linkingNodeIndex = null
                }) { Text(if (isPersian) "اتصال به ابتدای فصل" else "Link to Chapter") }
            },
            dismissButton = {
                TextButton(onClick = { linkingNodeIndex = null }) { Text(if (isPersian) "بستن" else "Close") }
            }
        )
    }
}

@Composable
fun ExportTab(
    isPersian: Boolean,
    pdfLoaded: Boolean,
    metadata: BookMetadata,
    onMetadataChange: (BookMetadata) -> Unit,
    onPickCover: () -> Unit,
    onExport: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = metadata.title,
            onValueChange = { onMetadataChange(metadata.copy(title = it)) },
            label = { Text(if (isPersian) "نام کتاب" else "Book Title") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = metadata.author,
            onValueChange = { onMetadataChange(metadata.copy(author = it)) },
            label = { Text(if (isPersian) "نام نویسنده" else "Author") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedButton(onClick = onPickCover, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Image, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                if (metadata.coverImageUri != null) {
                    if (isPersian) "تصویر جلد انتخاب شد ✓" else "Cover Selected ✓"
                } else {
                    if (isPersian) "انتخاب تصویر جلد (اختیاری)" else "Select Cover Image (Optional)"
                }
            )
        }

        Spacer(Modifier.weight(1f))

        Button(
            onClick = onExport,
            enabled = pdfLoaded,
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Icon(Icons.Default.Save, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (isPersian) "تولید و ذخیره فایل EPUB 3" else "Generate & Save EPUB 3")
        }
    }
}
