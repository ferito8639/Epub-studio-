package com.mita.epubstudio.converter

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object Epub3Builder {

    suspend fun build(
        context: Context,
        outputUri: Uri,
        metadata: BookMetadata,
        chapters: List<ChapterDraft>,
        tocNodes: List<TocNode>,
        audioAttachments: List<PageAudioAttachment>
    ) = withContext(Dispatchers.IO) {
        val bookUuid = "urn:uuid:${UUID.randomUUID()}"
        val modifiedDate = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

        val audioByPage = audioAttachments.associateBy { it.pageNumber }
        val chapterFileMap = chapters.mapIndexed { idx, ch -> ch.id to "chapter_${idx + 1}.xhtml" }.toMap()

        context.contentResolver.openOutputStream(outputUri)?.use { os ->
            ZipOutputStream(os).use { zip ->
                // ۱. فایل mimetype (باید اولین فایل و بدون فشرده‌سازی باشد)
                val mimeBytes = "application/epub+zip".toByteArray(Charsets.US_ASCII)
                val mimeEntry = ZipEntry("mimetype").apply {
                    method = ZipEntry.STORED
                    size = mimeBytes.size.toLong()
                    compressedSize = mimeBytes.size.toLong()
                    crc = CRC32().apply { update(mimeBytes) }.value
                }
                zip.putNextEntry(mimeEntry)
                zip.write(mimeBytes)
                zip.closeEntry()

                // ۲. META-INF/container.xml
                writeTextEntry(
                    zip,
                    "META-INF/container.xml",
                    """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>"""
                )

                // ۳. استایل CSS
                val dirCss = metadata.direction.code
                val textAlign = if (metadata.direction == TextDirectionOption.RTL) "right" else "left"
                writeTextEntry(
                    zip,
                    "OEBPS/styles.css",
                    """body {
  direction: $dirCss;
  text-align: $textAlign;
  font-family: sans-serif;
  line-height: 1.8;
  margin: 5%;
}
h1, h2, h3 { margin-top: 1.2em; margin-bottom: 0.6em; }
img { max-width: 100%; height: auto; display: block; margin: 1em auto; }
.page-audio { margin: 1em 0; padding: 8px; border: 1px solid #ccc; border-radius: 8px; }
audio { width: 100%; }"""
                )

                val manifestItems = mutableListOf<String>()
                manifestItems.add("""<item id="css" href="styles.css" media-type="text/css"/>""")
                manifestItems.add("""<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""")

                // ۴. تصویر جلد (در صورت انتخاب)
                if (metadata.coverImageUri != null) {
                    val coverBytes = context.contentResolver.openInputStream(metadata.coverImageUri)?.use { it.readBytes() }
                    if (coverBytes != null) {
                        zip.putNextEntry(ZipEntry("OEBPS/images/cover.jpg"))
                        zip.write(coverBytes)
                        zip.closeEntry()
                        manifestItems.add("""<item id="cover-image" href="images/cover.jpg" media-type="image/jpeg" properties="cover-image"/>""")
                    }
                }

                // ۵. فایل‌های صوتی MP3 الصاق‌شده به صفحات
                val addedAudioPages = mutableSetOf<Int>()
                audioAttachments.forEach { audio ->
                    if (addedAudioPages.add(audio.pageNumber)) {
                        val bytes = context.contentResolver.openInputStream(audio.audioUri)?.use { it.readBytes() }
                        if (bytes != null) {
                            val href = "audio/page_${audio.pageNumber}.mp3"
                            zip.putNextEntry(ZipEntry("OEBPS/$href"))
                            zip.write(bytes)
                            zip.closeEntry()
                            manifestItems.add("""<item id="audio_p${audio.pageNumber}" href="$href" media-type="audio/mpeg"/>""")
                        }
                    }
                }

                // ۶. تصاویر استخراج‌شده و ساخت فایل‌های XHTML فصل‌ها
                val addedImages = mutableMapOf<String, String>()
                var imgIndex = 1
                val spineItems = mutableListOf<String>()

                chapters.forEachIndexed { chIdx, chapter ->
                    val chFileName = "chapter_${chIdx + 1}.xhtml"
                    val bodyBuilder = StringBuilder()
                    bodyBuilder.append("<h1>${escapeXml(chapter.title)}</h1>\n")

                    val renderedAudioForPage = mutableSetOf<Int>()

                    for (p in chapter.paragraphs) {
                        val pageAudio = audioByPage[p.sourcePdfPage]
                        if (pageAudio != null && renderedAudioForPage.add(p.sourcePdfPage)) {
                            bodyBuilder.append(
                                """<div class="page-audio" data-page="${p.sourcePdfPage}">
  <p>صوت صفحه ${p.sourcePdfPage}</p>
  <audio controls="controls" src="audio/page_${p.sourcePdfPage}.mp3"></audio>
</div>
"""
                            )
                        }

                        if (!p.imagePath.isNullOrEmpty()) {
                            val imgFile = File(p.imagePath)
                            if (imgFile.exists()) {
                                val relHref = addedImages.getOrPut(p.imagePath) {
                                    val name = "images/img_${imgIndex++}.jpg"
                                    zip.putNextEntry(ZipEntry("OEBPS/$name"))
                                    zip.write(imgFile.readBytes())
                                    zip.closeEntry()
                                    manifestItems.add("""<item id="img_${imgIndex}" href="$name" media-type="image/jpeg"/>""")
                                    name
                                }
                                bodyBuilder.append("""<img id="${p.id}" src="$relHref" alt="image"/>""" + "\n")
                            }
                        } else if (p.text.isNotBlank()) {
                            if (p.isHeading) {
                                val tag = if (p.headingLevel <= 1) "h2" else "h3"
                                bodyBuilder.append("""<$tag id="${p.id}">${escapeXml(p.text)}</$tag>""" + "\n")
                            } else {
                                bodyBuilder.append("""<p id="${p.id}">${escapeXml(p.text)}</p>""" + "\n")
                            }
                        }
                    }

                    val xhtml = """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xml:lang="${metadata.language}" lang="${metadata.language}" dir="${metadata.direction.code}">
<head>
  <meta charset="UTF-8"/>
  <title>${escapeXml(chapter.title)}</title>
  <link rel="stylesheet" type="text/css" href="styles.css"/>
</head>
<body>
$bodyBuilder
</body>
</html>"""

                    writeTextEntry(zip, "OEBPS/$chFileName", xhtml)
                    val chItemId = "ch_${chIdx + 1}"
                    manifestItems.add("""<item id="$chItemId" href="$chFileName" media-type="application/xhtml+xml"/>""")
                    spineItems.add("""<itemref idref="$chItemId"/>""")
                }

                // ۷. ساخت فهرست مطالب تودرتوی استاندارد EPUB 3 (nav.xhtml)
                val navHtml = buildNestedNavHtml(tocNodes, chapterFileMap, metadata)
                writeTextEntry(zip, "OEBPS/nav.xhtml", navHtml)

                // ۸. ساخت OEBPS/content.opf
                val opf = """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="BookId" xml:lang="${metadata.language}">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="BookId">$bookUuid</dc:identifier>
    <dc:title>${escapeXml(metadata.title)}</dc:title>
    <dc:creator>${escapeXml(metadata.author)}</dc:creator>
    <dc:language>${metadata.language}</dc:language>
    <meta property="dcterms:modified">$modifiedDate</meta>
  </metadata>
  <manifest>
    ${manifestItems.joinToString("\n    ")}
  </manifest>
  <spine page-progression-direction="${metadata.direction.code}">
    ${spineItems.joinToString("\n    ")}
  </spine>
</package>"""
                writeTextEntry(zip, "OEBPS/content.opf", opf)
            }
        } ?: throw IllegalStateException("خطا در نوشتن فایل EPUB")
    }

    private fun buildNestedNavHtml(
        tocNodes: List<TocNode>,
        chapterFileMap: Map<String, String>,
        metadata: BookMetadata
    ): String {
        val sb = StringBuilder()
        sb.append("<ol>\n")
        var currentLevel = 0

        tocNodes.forEachIndexed { index, node ->
            val targetFile = chapterFileMap[node.targetChapterId] ?: "chapter_1.xhtml"
            val href = if (node.targetParagraphId != null) "$targetFile#${node.targetParagraphId}" else targetFile
            val level = node.level.coerceIn(0, 3)

            if (index > 0) {
                when {
                    level > currentLevel -> {
                        repeat(level - currentLevel) { sb.append("<ol>\n") }
                    }
                    level < currentLevel -> {
                        sb.append("</li>\n")
                        repeat(currentLevel - level) { sb.append("</ol>\n</li>\n") }
                    }
                    else -> sb.append("</li>\n")
                }
            }
            sb.append("""<li><a href="$href">${escapeXml(node.title)}</a>""")
            currentLevel = level
        }

        if (tocNodes.isNotEmpty()) {
            sb.append("</li>\n")
            repeat(currentLevel) { sb.append("</ol>\n</li>\n") }
        }
        sb.append("</ol>\n")

        return """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="${metadata.language}" lang="${metadata.language}" dir="${metadata.direction.code}">
<head>
  <meta charset="UTF-8"/>
  <title>فهرست مطالب</title>
  <link rel="stylesheet" type="text/css" href="styles.css"/>
</head>
<body>
  <nav epub:type="toc" id="toc">
    <h1>فهرست مطالب</h1>
    $sb
  </nav>
</body>
</html>"""
    }

    private fun writeTextEntry(zip: ZipOutputStream, path: String, content: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun escapeXml(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
