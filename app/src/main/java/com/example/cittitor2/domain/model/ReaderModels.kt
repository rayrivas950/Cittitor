package com.example.cittitor2.domain.model

import androidx.compose.ui.text.style.TextAlign

/**
 * Interfaz base para cualquier segmento de contenido de un libro.
 */
interface TextSegment {
    val text: String
    val paragraphId: Long
    val startIndex: Int
    val endIndex: Int?
}

/**
 * Un segmento que representa una imagen.
 */
data class ImageSegment(
    override val text: String = "[Imagen]",
    val localPath: String,
    override val paragraphId: Long = -1,
    override val startIndex: Int = 0,
    override val endIndex: Int? = null
) : TextSegment

/**
 * Estilos de narración/visualización para el texto.
 */
enum class NarrationStyle {
    TITLE_LARGE,
    TITLE_MEDIUM,
    CHAPTER_INDICATOR,
    BODY
}

/**
 * Un segmento de texto narrable.
 */
data class NarrationSegment(
    override val text: String,
    val style: NarrationStyle = NarrationStyle.BODY,
    val dropCap: String? = null,
    val alignment: TextAlign = TextAlign.Start,
    val isContinuation: Boolean = false,
    val cssClass: String? = null,
    val visualText: androidx.compose.ui.text.AnnotatedString? = null,
    val narrationInstructions: com.example.cittitor2.data.db.model.NarrationInstruction? = null,
    override val paragraphId: Long = -1,
    override val startIndex: Int = 0,
    override val endIndex: Int? = null
) : TextSegment
