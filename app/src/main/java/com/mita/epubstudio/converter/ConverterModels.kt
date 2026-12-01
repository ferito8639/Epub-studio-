package com.mita.epubstudio.converter

import android.net.Uri
import java.util.UUID

enum class TextDirectionOption(val code: String, val labelFa: String, val labelEn: String) {
    RTL("rtl", "راست‌به‌چپ (فارسی)", "RTL (Persian)"),
    LTR("ltr", "چپ‌به‌راست (انگلیسی)", "LTR (English)")
}

data class ParagraphItem(
    val id: String = "p_${UUID.randomUUID().toString().take(8)}",
    val text: String,
    val isHeading: Boolean = false,
    val headingLevel: Int = 2,
    val imagePath: String? = null,
    val sourcePdfPage: Int = 1
)

data class ChapterDraft(
    val id: String = "ch_${UUID.randomUUID().toString().take(8)}",
    val title: String,
    val paragraphs: List<ParagraphItem>
)

data class TocNode(
    val id: String = "toc_${UUID.randomUUID().toString().take(8)}",
    val title: String,
    val level: Int = 0, // 0 = سطح اصلی، 1 = زیرفصل، 2 = زیرزیرفصل
    val targetChapterId: String,
    val targetParagraphId: String? = null
)

data class PageAudioAttachment(
    val pageNumber: Int,
    val audioUri: Uri,
    val displayName: String
)

data class BookMetadata(
    val title: String = "کتاب بدون عنوان",
    val author: String = "نویسنده نامشخص",
    val language: String = "fa",
    val direction: TextDirectionOption = TextDirectionOption.RTL,
    val coverImageUri: Uri? = null
)

data class PdfExtractionResult(
    val paragraphs: List<ParagraphItem>,
    val detectedLanguage: String,
    val detectedDirection: TextDirectionOption,
    val importedBookmarks: List<Pair<String, Int>>, // (Title, PageNumber)
    val totalPages: Int
)
