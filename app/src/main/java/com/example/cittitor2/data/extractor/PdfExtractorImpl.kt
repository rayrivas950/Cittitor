package com.example.cittitor2.data.extractor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import com.example.cittitor2.domain.extractor.BookExtractor
import com.example.cittitor2.domain.extractor.ExtractedBookData
import com.example.cittitor2.domain.extractor.ExtractedChapter
import com.example.cittitor2.domain.extractor.ExtractedParagraph
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class PdfExtractorImpl(private val context: Context) : BookExtractor {

    companion object {
        private const val TAG = "PdfExtractorImpl"
    }

    override suspend fun extract(
        sourcePath: String,
        outputImagesDirPath: String
    ): ExtractedBookData = withContext(Dispatchers.IO) {
        
        val pdfFile = File(sourcePath)
        val outputImagesDir = File(outputImagesDirPath)
        if (!outputImagesDir.exists()) outputImagesDir.mkdirs()

        var document: PDDocument? = null
        try {
            document = PDDocument.load(pdfFile, MemoryUsageSetting.setupTempFileOnly())
            val info = document.documentInformation
            val title = info.title ?: pdfFile.nameWithoutExtension
            val author = info.author ?: "Desconocido"

            val coverPath = extractNativeCover(pdfFile, outputImagesDir)

            val bookUniqueId = pdfFile.nameWithoutExtension
            val stripper = IndentationAwareStripper(context, bookUniqueId, outputImagesDir)
            stripper.sortByPosition = true
            stripper.spacingTolerance = 0.3f
            stripper.lineSeparator = "\n"

            val totalPages = document.numberOfPages
            val chapters = mutableListOf<ExtractedChapter>()
            val pagesPerChapter = 5

            for (startPage in 1..totalPages step pagesPerChapter) {
                yield() // Pausa cooperativa

                val endPage = (startPage + pagesPerChapter - 1).coerceAtMost(totalPages)
                stripper.startPage = startPage
                stripper.endPage = endPage
                
                val text = stripper.getText(document)
                
                // Procesar el texto enriquecido
                val rawParagraphs = text.split(Regex("(\r?\n){2,}"))
                val paragraphs = rawParagraphs.flatMap { p ->
                    val clean = p.trim().replace(Regex("\r?\n"), " ")
                    if (clean.isBlank()) return@flatMap emptyList<ExtractedParagraph>()
                    
                    val imageMatch = Regex("\\[IMAGE_REF:(.*?)\\]").find(clean)
                    if (imageMatch != null) {
                        val filename = imageMatch.groupValues[1]
                        listOf(ExtractedParagraph(
                            htmlContent = "",
                            isHeader = false,
                            isImage = true,
                            imageLocalPath = File(outputImagesDir, filename).absolutePath,
                            textAlign = 0
                        ))
                    } else if (clean.startsWith("[GEOMETRIC_TITLE]")) {
                        val titleText = clean.removePrefix("[GEOMETRIC_TITLE]").trim()
                        listOf(ExtractedParagraph(
                            htmlContent = titleText,
                            isHeader = true,
                            isImage = false,
                            textAlign = 1 // Alineación centrada para títulos
                        ))
                    } else {
                        // Protección contra textos masivos por ausencia de saltos de línea
                        if (clean.length > 1200) {
                            clean.split(Regex("(?<=[.!?])\\s+")).mapNotNull { sentence ->
                                val s = sentence.trim()
                                if (s.isNotBlank()) ExtractedParagraph(htmlContent = s, isHeader = false, isImage = false, textAlign = 0) else null
                            }
                        } else {
                            listOf(ExtractedParagraph(htmlContent = clean, isHeader = false, isImage = false, textAlign = 0))
                        }
                    }
                }

                if (paragraphs.isNotEmpty()) {
                    chapters.add(ExtractedChapter(
                        title = "Capítulo ${chapters.size + 1} (Pág. $startPage-$endPage)",
                        paragraphs = paragraphs
                    ))
                }
            }

            ExtractedBookData(
                title = title,
                author = author,
                coverImagePath = coverPath,
                chapters = chapters
            )

        } finally {
            document?.close()
        }
    }

    private fun extractNativeCover(pdfFile: File, outputDir: File): String? {
        return try {
            val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            val page = renderer.openPage(0)

            val bitmap = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            
            val coverFile = File(outputDir, "cover.jpg")
            FileOutputStream(coverFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            
            page.close()
            renderer.close()
            pfd.close()
            coverFile.canonicalPath
        } catch (e: Exception) {
            null
        }
    }

    private class IndentationAwareStripper(
        private val context: Context,
        private val bookUniqueId: String,
        private val outputImagesDir: File
    ) : PDFTextStripper() {
        private var minX = Float.MAX_VALUE
        private val indentationThreshold = 15f
        
        private var originalOutput: java.io.Writer? = null
        private var pageBufferWriter: java.io.StringWriter? = null

        private val pageImages = mutableListOf<PdfImageInfo>()
        private var lastProcessedY = -1f

        data class PdfImageInfo(val filename: String, val yTopDown: Float)
        
        private val connectors = setOf(
            "y", "e", "o", "u", "el", "la", "los", "las", "un", "una", "unos", "unas",
            "de", "del", "a", "al", "en", "por", "para", "con", "sin", "ante", "tras",
            "mi", "tu", "su", "sus", "que"
        )

        override fun startPage(page: PDPage) {
            this.originalOutput = this.output
            this.pageBufferWriter = java.io.StringWriter()
            this.output = this.pageBufferWriter
            
            super.startPage(page)
            minX = Float.MAX_VALUE
            pageImages.clear()
            lastProcessedY = 0f
        }

        override fun processOperator(operator: Operator?, operands: MutableList<COSBase>?) {
            val symbol = operator?.name
            if ("Do" == symbol && operands != null && operands.isNotEmpty()) {
                val name = operands[0] as? COSName
                if (name != null) {
                    val xObject = resources.getXObject(name)
                    if (xObject is PDImageXObject) {
                        val matrix = graphicsState.currentTransformationMatrix
                        val yBottomUp = matrix.translateY
                        val w = matrix.scalingFactorX
                        val h = matrix.scalingFactorY
                        
                        val pageHeight = currentPage.mediaBox.height
                        val yTopDown = pageHeight - yBottomUp - h

                        if (w > 30 && h > 30) {
                            try {
                                val bitmap = xObject.image
                                val filename = "pdf_${bookUniqueId}_${name.name.hashCode()}_${yTopDown.toInt()}.jpg"
                                val outputFile = File(outputImagesDir, filename)
                                if (!outputFile.exists()) {
                                    FileOutputStream(outputFile).use { out ->
                                        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                                    }
                                }
                                pageImages.add(PdfImageInfo(filename, yTopDown))
                            } catch (e: Exception) {
                                Log.e(TAG, "Error extracting PDF image $name", e)
                            }
                        }
                    }
                }
            }
            super.processOperator(operator, operands)
        }

        override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
            if (textPositions != null && textPositions.isNotEmpty()) {
                val firstChar = textPositions[0]
                val firstCharX = firstChar.xDirAdj
                val firstCharY = firstChar.yDirAdj

                val pendingImages = pageImages.filter { it.yTopDown >= lastProcessedY && it.yTopDown < firstCharY }
                pendingImages.forEach { img ->
                    try { output.write("\n\n[IMAGE_REF:${img.filename}]\n\n") } catch (e: IOException) {}
                }
                lastProcessedY = firstCharY
                
                val pageHeight = currentPage.mediaBox.height
                val topGuillotine = pageHeight * 0.06f
                val bottomGuillotine = pageHeight * 0.06f

                if (firstCharY < topGuillotine) return
                if (firstCharY > pageHeight - bottomGuillotine) return

                val pageWidth = currentPage.mediaBox.width
                if (firstCharX < pageWidth * 0.25f && firstCharX < minX) {
                    minX = firstCharX
                }

                val textWidth = calculateTextWidth(textPositions)
                val trimmedText = text?.trim() ?: ""
                
                val isShortLine = textWidth < (pageWidth * 0.5f)
                val endsWithPeriod = trimmedText.endsWith(".")
                val isDialogue = trimmedText.startsWith("—") || trimmedText.startsWith("-")

                val pageMidpoint = pageWidth / 2
                val midpoint = firstCharX + textWidth / 2
                val diffFromCenter = Math.abs(midpoint - pageMidpoint)
                val isCentered = isShortLine && diffFromCenter < 25f
                
                val significantWordCount = countSignificantWords(trimmedText)
                val isSemanticTitle = isShortLine && !endsWithPeriod

                val isPotentialTitle = isCentered || isSemanticTitle
                val passesFilters = !isDialogue && significantWordCount <= 3 && significantWordCount > 0

                val isIndented = firstCharX > minX + indentationThreshold

                try {
                    if (isPotentialTitle && passesFilters) {
                        output.write("\n\n[GEOMETRIC_TITLE] ")
                    } else if (isIndented) {
                        output.write("\n\n")
                    }
                } catch (e: IOException) {
                    // Ignore write errors to buffer
                }
            }
            super.writeString(text, textPositions)
        }

        override fun endPage(page: PDPage) {
            val trailingImages = pageImages.filter { it.yTopDown >= lastProcessedY }
            trailingImages.forEach { img ->
                try { output.write("\n\n[IMAGE_REF:${img.filename}]\n\n") } catch (e: IOException) {}
            }

            super.endPage(page)
            this.output = this.originalOutput
            
            var pageContent = pageBufferWriter?.toString() ?: ""
            
            val titleCount = pageContent.split("[GEOMETRIC_TITLE]").size - 1
            if (titleCount > 2) {
                pageContent = pageContent.replace("[GEOMETRIC_TITLE] ", "")
            }
            
            pageContent = pageContent.replace(Regex("(?m)^\\s*\\d+\\s*$"), "")
            pageContent = pageContent.replace(Regex("(?m)^\\s*(?i)[IVXLCDM]+\\s*$"), "")
            
            try {
                output.write(pageContent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        private fun countSignificantWords(text: String): Int {
            if (text.isBlank()) return 0
            val words = text.lowercase()
                .replace(Regex("[¡!¿?,.;:()\"]"), "")
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }
            return words.count { it !in connectors }
        }

        private fun calculateTextWidth(positions: List<TextPosition>): Float {
            if (positions.isEmpty()) return 0f
            val first = positions.first().xDirAdj
            val last = positions.last().let { it.xDirAdj + it.widthDirAdj }
            return last - first
        }
    }
}
