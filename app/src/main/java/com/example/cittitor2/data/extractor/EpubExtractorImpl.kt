package com.example.cittitor2.data.extractor

import com.example.cittitor2.domain.extractor.BookExtractor
import com.example.cittitor2.domain.extractor.ExtractedBookData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Implementación nativa para desempaquetar y parsear archivos EPUB (.epub).
 */
class EpubExtractorImpl : BookExtractor {

    override suspend fun extract(
        sourcePath: String,
        outputImagesDirPath: String
    ): ExtractedBookData = withContext(Dispatchers.IO) {
        
        val epubFile = java.io.File(sourcePath)
        val tempExtractDir = java.io.File(epubFile.parentFile, "epub_temp_${System.currentTimeMillis()}")
        val outputImagesDir = java.io.File(outputImagesDirPath)
        if (!outputImagesDir.exists()) outputImagesDir.mkdirs()
        
        try {
            // 1. Descomprimir
            EpubParserUtils.unzipEpub(epubFile.inputStream(), tempExtractDir)
            
            // 2. Leer META-INF/container.xml
            val containerFile = java.io.File(tempExtractDir, "META-INF/container.xml")
            if (!containerFile.exists()) {
                throw IllegalArgumentException("El archivo no es un EPUB válido (no se encontró META-INF/container.xml).")
            }
            
            val containerDoc = org.jsoup.Jsoup.parse(containerFile, "UTF-8", "")
            val rootfileElement = containerDoc.select("rootfile").first()
                ?: throw IllegalArgumentException("EPUB inválido: No hay nodo rootfile en container.xml")
            
            val opfPath = rootfileElement.attr("full-path")
            val opfFile = java.io.File(tempExtractDir, opfPath)
            
            // 3. Parsear el OPF (Manifest + Spine)
            val opfDoc = org.jsoup.Jsoup.parse(opfFile, "UTF-8", "", org.jsoup.parser.Parser.xmlParser())
            
            // Metadata
            val title = opfDoc.getElementsByTag("dc:title").first()?.text() ?: "Sin título"
            val author = opfDoc.getElementsByTag("dc:creator").first()?.text() ?: "Desconocido"
            
            // Manifest (Archivos e Imágenes)
            val manifestMap = mutableMapOf<String, String>()
            opfDoc.select("manifest > item").forEach { item ->
                manifestMap[item.attr("id")] = item.attr("href")
            }

            // Identificar Portada (Meta cover)
            var coverPath: String? = null
            val coverId = opfDoc.select("meta[name=cover]").first()?.attr("content")
            val coverHref = coverId?.let { manifestMap[it] } ?: opfDoc.select("item[properties=cover-image]").first()?.attr("href")

            if (coverHref != null) {
                val opfDir = opfFile.parentFile ?: tempExtractDir
                val imageSourceFile = java.io.File(opfDir, coverHref)
                if (imageSourceFile.exists()) {
                    val coverFile = java.io.File(outputImagesDir, "cover.jpg")
                    imageSourceFile.copyTo(coverFile, overwrite = true)
                    coverPath = coverFile.canonicalPath
                }
            }
            
            // Spine (Orden de Lectura)
            val spineHrefs = opfDoc.select("spine > itemref").mapNotNull { itemref ->
                manifestMap[itemref.attr("idref")]
            }

            // 3.5 Identificar y Parsear TOC (Table of Contents)
            val tocMap = mutableMapOf<String, String>()
            
            // Intentar EPUB 3 (nav.xhtml)
            val navItem = opfDoc.select("item[properties*=nav]").first()
            if (navItem != null) {
                val navHref = navItem.attr("href")
                val navFile = java.io.File(opfFile.parentFile, navHref)
                if (navFile.exists()) {
                    val navDoc = org.jsoup.Jsoup.parse(navFile, "UTF-8", "")
                    navDoc.select("nav[epub:type=toc] li > a, nav#toc li > a").forEach { a ->
                        val href = a.attr("href").substringBefore("#")
                        if (href.isNotBlank()) tocMap[href] = a.text()
                    }
                }
            }
            
            // Intentar EPUB 2 (toc.ncx) si no hay EPUB 3 o está incompleto
            if (tocMap.isEmpty()) {
                val tocId = opfDoc.select("spine").first()?.attr("toc")
                val tocHref = tocId?.let { manifestMap[it] } ?: manifestMap.values.find { it.endsWith(".ncx") }
                if (tocHref != null) {
                    val tocFile = java.io.File(opfFile.parentFile, tocHref)
                    if (tocFile.exists()) {
                        val tocDoc = org.jsoup.Jsoup.parse(tocFile, "UTF-8", "", org.jsoup.parser.Parser.xmlParser())
                        tocDoc.select("navPoint").forEach { point ->
                            val label = point.select("text").first()?.text()
                            val src = point.select("content").first()?.attr("src")?.substringBefore("#")
                            if (label != null && src != null) {
                                tocMap[src] = label
                            }
                        }
                    }
                }
            }

            // 4. Copiar Fuentes Personalizadas (TTF/OTF) a un directorio global de la app
            val outputFontsDir = java.io.File(outputImagesDir.parentFile, "fonts")
            if (!outputFontsDir.exists()) outputFontsDir.mkdirs()
            tempExtractDir.walkTopDown().forEach { file ->
                if (file.isFile && file.extension.lowercase() in listOf("ttf", "otf", "woff", "woff2")) {
                    val targetFont = java.io.File(outputFontsDir, file.name)
                    if (!targetFont.exists()) file.copyTo(targetFont, overwrite = true)
                }
            }

            // 5. Iterar spineHrefs, parsear HTML y extraer imágenes
            val opfDir = opfFile.parentFile ?: tempExtractDir
            val extractedChapters = mutableListOf<com.example.cittitor2.domain.extractor.ExtractedChapter>()

            spineHrefs.forEachIndexed { index, href ->
                val chapterFile = java.io.File(opfDir, href)
                if (chapterFile.exists()) {
                    val htmlDoc = org.jsoup.Jsoup.parse(chapterFile, "UTF-8", "")
                    
                    // Prioridad de Título: 1. TOC Map, 2. HTML Title, 3. "Capítulo X"
                    val chapterTitle = tocMap[href] 
                        ?: htmlDoc.title().takeIf { it.isNotBlank() } 
                        ?: "Capítulo ${index + 1}"
                    
                    val paragraphs = mutableListOf<com.example.cittitor2.domain.extractor.ExtractedParagraph>()
                    
                    htmlDoc.body().select("p, h1, h2, h3, h4, img, image").forEach { element ->
                        val tagName = element.tagName().lowercase()
                        if (tagName == "img" || tagName == "image") { 
                            val src = element.attr("src").takeIf { it.isNotBlank() } ?: element.attr("xlink:href")
                            if (src.isNotBlank()) {
                                val imageSourceFile = java.io.File(chapterFile.parentFile, src)
                                if (imageSourceFile.exists()) {
                                    val newImgFile = java.io.File(outputImagesDir, "${System.currentTimeMillis()}_${imageSourceFile.name}")
                                    imageSourceFile.copyTo(newImgFile, overwrite = true)
                                    paragraphs.add(com.example.cittitor2.domain.extractor.ExtractedParagraph(
                                        htmlContent = "[Imagen]",
                                        isHeader = false,
                                        isImage = true,
                                        imageLocalPath = newImgFile.canonicalPath
                                    ))
                                }
                            }
                        } else { 
                            // Preservar etiquetas de formato y SPANS con clases
                            val cleanHtml = element.html()
                                .replace(Regex("<(?!\\/?(b|i|u|em|strong|span)\\b)[^>]*>"), "")
                                .trim()
                            
                            if (cleanHtml.isNotBlank() || tagName == "h1" || tagName == "h2") {
                                val isHeader = tagName.matches(Regex("h[1-6]"))
                                val cssClass = element.className().takeIf { it.isNotBlank() }
                                
                                // Detección simple de alineación por nombre de clase común
                                val textAlign = when {
                                    isHeader -> 1 // Centrado por defecto para headers
                                    cssClass?.contains("centrado", ignoreCase = true) == true -> 1
                                    cssClass?.contains("derecha", ignoreCase = true) == true -> 2
                                    cssClass?.contains("justificado", ignoreCase = true) == true -> 3
                                    else -> 0
                                }

                                paragraphs.add(com.example.cittitor2.domain.extractor.ExtractedParagraph(
                                    htmlContent = cleanHtml,
                                    isHeader = isHeader,
                                    isImage = false,
                                    imageLocalPath = null,
                                    textAlign = textAlign,
                                    cssClass = cssClass
                                ))
                            }
                        }
                    }
                    
                    if (paragraphs.isNotEmpty()) {
                        extractedChapters.add(com.example.cittitor2.domain.extractor.ExtractedChapter(
                            title = chapterTitle,
                            paragraphs = paragraphs
                        ))
                    }
                }
            }
            
            ExtractedBookData(
                title = title,
                author = author,
                coverImagePath = coverPath,
                chapters = extractedChapters
            )
        } finally {
            // Limpieza del archivo temporal extraído para no llenar disco si falla
            tempExtractDir.deleteRecursively()
        }
    }
}
