package com.mita.epubstudio.converter

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object PdfExtractor {

    suspend fun extract(context: Context, pdfUri: Uri): PdfExtractionResult = withContext(Dispatchers.IO) {
        PDFBoxResourceLoader.init(context.applicationContext)

        val imageCacheDir = File(context.cacheDir, "pdf_extracted_images").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }

        val rawLines = mutableListOf<Triple<String, Float, Int>>() // text, fontSize, pageNum
        val extractedImages = mutableMapOf<Int, MutableList<String>>() // pageNum -> list of paths
        val bookmarks = mutableListOf<Pair<String, Int>>()
        var totalPages = 0

        context.contentResolver.openInputStream(pdfUri)?.use { inputStream ->
            PDDocument.load(inputStream).use { document ->
                totalPages = document.numberOfPages

                // ۱. استخراج بوکمارک‌های موجود در PDF
                val outline = document.documentCatalog.documentOutline
                if (outline != null) {
                    collectBookmarks(outline.firstChild, document, bookmarks)
                }

                // ۲. استخراج تصاویر صفحات
                for (pageIdx in 0 until totalPages) {
                    val page = document.getPage(pageIdx)
                    val resources = page.resources ?: continue
                    var imgCounter = 0
                    for (name in resources.xObjectNames) {
                        val xObject = try {
                            resources.getXObject(name)
                        } catch (_: Exception) {
                            null
                        }
                        if (xObject is PDImageXObject) {
                            try {
                                val bitmap = xObject.image
                                val file = File(imageCacheDir, "p${pageIdx + 1}_img${imgCounter++}.jpg")
                                FileOutputStream(file).use { out ->
                                    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                                }
                                extractedImages.getOrPut(pageIdx + 1) { mutableListOf() }.add(file.absolutePath)
                            } catch (_: Exception) {
                            }
                        }
                    }
                }

                // ۳. استخراج متن و اندازه فونت هر خط
                val stripper = object : PDFTextStripper() {
                    override fun writeString(text: String?, textPositions: List<TextPosition>?) {
                        val clean = text?.trim() ?: ""
                        if (clean.isNotEmpty()) {
                            val avgSize = if (!textPositions.isNullOrEmpty()) {
                                textPositions.map { it.fontSizeInPt }.average().toFloat()
                            } else {
                                12f
                            }
                            rawLines.add(Triple(clean, avgSize, currentPageNo))
                        }
                    }
                }
                stripper.sortByPosition = true
                stripper.getText(document)
            }
        } ?: throw IllegalStateException("خطا در باز کردن فایل PDF")

        // محاسبه میانگین اندازه فونت بدنه برای تشخیص خودکار سرفصل‌ها
        val bodyFontSize = rawLines.map { it.second }.ifEmpty { listOf(12f) }.sorted().let {
            it[it.size / 2]
        }

        val paragraphs = mutableListOf<ParagraphItem>()
        var currentPageTracked = 0

        for ((text, fontSize, pageNum) in rawLines) {
            if (pageNum != currentPageTracked) {
                currentPageTracked = pageNum
                extractedImages[pageNum]?.forEach { imgPath ->
                    paragraphs.add(
                        ParagraphItem(
                            text = "",
                            imagePath = imgPath,
                            sourcePdfPage = pageNum
                        )
                    )
                }
            }
            val isHeading = fontSize >= bodyFontSize * 1.22f && text.length <= 120
            paragraphs.add(
                ParagraphItem(
                    text = text,
                    isHeading = isHeading,
                    headingLevel = if (fontSize >= bodyFontSize * 1.5f) 1 else 2,
                    sourcePdfPage = pageNum
                )
            )
        }

        // تشخیص خودکار زبان فارسی یا انگلیسی
        val sampleText = paragraphs.take(40).joinToString(" ") { it.text }
        val persianChars = sampleText.count { it in '\u0600'..'\u06FF' }
        val isPersian = persianChars > (sampleText.length * 0.15)

        PdfExtractionResult(
            paragraphs = paragraphs,
            detectedLanguage = if (isPersian) "fa" else "en",
            detectedDirection = if (isPersian) TextDirectionOption.RTL else TextDirectionOption.LTR,
            importedBookmarks = bookmarks,
            totalPages = totalPages
        )
    }

    private fun collectBookmarks(
        item: PDOutlineItem?,
        document: PDDocument,
        result: MutableList<Pair<String, Int>>
    ) {
        var current = item
        while (current != null) {
            val title = current.title?.trim()
            if (!title.isNullOrEmpty()) {
                val pageNum = try {
                    val page = current.findDestinationPage(document)
                    if (page != null) document.pages.indexOf(page) + 1 else 1
                } catch (_: Exception) {
                    1
                }
                result.add(title to pageNum)
            }
            if (current.firstChild != null) {
                collectBookmarks(current.firstChild, document, result)
            }
            current = current.nextSibling
        }
    }
}
