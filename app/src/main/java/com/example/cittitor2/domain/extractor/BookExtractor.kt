package com.example.cittitor2.domain.extractor

/**
 * Representa los datos extraídos de un archivo (EPUB o PDF) listos para 
 * ser insertados de forma amigable en nuestra Base de Datos (Room).
 */
data class ExtractedBookData(
    val title: String,
    val author: String,
    val coverImagePath: String?,
    val chapters: List<ExtractedChapter>
)

data class ExtractedChapter(
    val title: String,
    val paragraphs: List<ExtractedParagraph>
)

data class ExtractedParagraph(
    val htmlContent: String, // String con tags estructurales (<b>, <i>, <span>).
    val isHeader: Boolean = false, // True si es <h1>, <h2>.
    val isImage: Boolean = false, 
    val imageLocalPath: String? = null,
    val textAlign: Int = 0, // 0: Start, 1: Center, 2: Right, 3: Justify
    val cssClass: String? = null // Clase CSS original (ej: "poema", "capital")
)

/**
 * Interfaz base para extraer información de cualquier tipo de libro.
 */
interface BookExtractor {
    /**
     * Extrae todo el contenido del libro en un formato listo para la BD.
     * @param sourcePath Ruta del archivo fuente (Directorio temporal o URI)
     * @param outputImagesDirPath Directorio donde se deben comprimir y guardar las imágenes extraídas.
     */
    suspend fun extract(sourcePath: String, outputImagesDirPath: String): ExtractedBookData
}
