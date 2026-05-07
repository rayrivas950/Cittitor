package com.example.cittitor2.core.util

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import java.util.regex.Pattern

/**
 * Un parseador de HTML extremadamente ligero diseñado para Cittitor 2.
 * Solo entiende: <b>, <i>, <u>, <em>, <strong> y sus cierres.
 * Todo lo demás lo ignora o lo trata como texto plano.
 */
object HtmlToAnnotatedString {

    private val TAG_PATTERN = Pattern.compile("<(/?[a-zA-Z0-9]+)(\\s+[^>]*)?>")
    private val CLASS_PATTERN = Pattern.compile("class=\"([^\"]+)\"")

    fun parse(html: String): AnnotatedString = buildAnnotatedString {
        val matcher = TAG_PATTERN.matcher(html)
        var lastEnd = 0
        
        while (matcher.find()) {
            // Añadir el texto previo
            val textToAppend = html.substring(lastEnd, matcher.start())
            append(decodeHtmlEntities(textToAppend))

            val tagFull = matcher.group(0) ?: ""
            val tagNameFull = matcher.group(1)?.lowercase() ?: continue
            val isClosing = tagNameFull.startsWith("/")
            val tagName = if (isClosing) tagNameFull.substring(1) else tagNameFull

            if (isClosing) {
                pop()
            } else {
                // Extraer clase si existe
                val classMatcher = CLASS_PATTERN.matcher(tagFull)
                val cssClass = if (classMatcher.find()) classMatcher.group(1) else null
                
                val style = when {
                    tagName == "b" || tagName == "strong" || cssClass?.contains("negrita") == true -> 
                        SpanStyle(fontWeight = FontWeight.Bold)
                    
                    tagName == "i" || tagName == "em" || cssClass?.contains("poema") == true || cssClass?.contains("italica") == true -> 
                        SpanStyle(fontStyle = FontStyle.Italic)
                    
                    tagName == "u" || cssClass?.contains("subrayado") == true -> 
                        SpanStyle(textDecoration = TextDecoration.Underline)
                    
                    tagName.startsWith("h") && tagName.length == 2 -> 
                        SpanStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp) // Fallback simple para headers

                    cssClass?.contains("capital") == true -> 
                        SpanStyle(fontWeight = FontWeight.Bold, fontSize = 34.sp) // Letra Capitular (Bold + Grande)
                    
                    else -> null
                }
                
                if (style != null) {
                    pushStyle(style)
                } else {
                    pushStyle(SpanStyle()) // Push vacío para mantener balance con pop()
                }
            }
            lastEnd = matcher.end()
        }

        if (lastEnd < html.length) {
            append(decodeHtmlEntities(html.substring(lastEnd)))
        }
    }
    
    // Extensión para manejar .sp cómodamente en un objeto sin contexto de Compose directamente en el parseo
    // Pero AnnotatedString prefiere SpanStyle con TextUnit. Usaremos .sp si importamos correctamente.
    private val Int.sp get() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp)

    /**
     * Decodifica entidades HTML básicas para evitar que aparezcan &nbsp; o &quot;
     */
    private fun decodeHtmlEntities(text: String): String {
        return text.replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
    }

    /**
     * Convierte un AnnotatedString de vuelta a nuestro HTML ligero.
     * Útil para cuando dividimos segmentos y necesitamos que cada mitad 
     * conserve sus etiquetas de apertura/cierre.
     */
    fun toHtml(annotatedString: AnnotatedString): String {
        val text = annotatedString.text
        val html = StringBuilder()
        
        // Ordenamos los estilos por su posición de inicio
        val spans = annotatedString.spanStyles.sortedBy { it.start }
        
        var currentPos = 0
        
        // Esta es una implementación simplificada que asume que no hay solapamientos complejos
        // (que es el caso de nuestro parseador ligero).
        for (i in 0 until text.length) {
            // Cerrar tags que terminan aquí (en orden inverso de apertura sería ideal, pero aquí es simple)
            spans.filter { it.end == i }.reversed().forEach { span ->
                html.append(getClosingTag(span.item))
            }
            
            // Abrir tags que empiezan aquí
            spans.filter { it.start == i }.forEach { span ->
                html.append(getOpeningTag(span.item))
            }
            
            html.append(escapeHtml(text[i]))
        }
        
        // Cerrar tags que terminan al final exacto
        spans.filter { it.end == text.length }.reversed().forEach { span ->
            html.append(getClosingTag(span.item))
        }
        
        return html.toString()
    }

    private fun getOpeningTag(style: SpanStyle): String = when {
        style.fontWeight == FontWeight.Bold -> "<b>"
        style.fontStyle == FontStyle.Italic -> "<i>"
        style.textDecoration == TextDecoration.Underline -> "<u>"
        else -> ""
    }

    private fun getClosingTag(style: SpanStyle): String = when {
        style.fontWeight == FontWeight.Bold -> "</b>"
        style.fontStyle == FontStyle.Italic -> "</i>"
        style.textDecoration == TextDecoration.Underline -> "</u>"
        else -> ""
    }

    private fun escapeHtml(char: Char): String = when (char) {
        '&' -> "&amp;"
        '<' -> "&lt;"
        '>' -> "&gt;"
        '"' -> "&quot;"
        '\'' -> "&apos;"
        else -> char.toString()
    }
}
