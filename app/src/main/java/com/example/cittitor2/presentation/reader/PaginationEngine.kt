package com.example.cittitor2.presentation.reader

import android.util.Log
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontFamily
import com.example.cittitor2.domain.model.ImageSegment
import com.example.cittitor2.domain.model.NarrationSegment
import com.example.cittitor2.domain.model.NarrationStyle
import com.example.cittitor2.domain.model.TextSegment
import com.example.cittitor2.core.util.HtmlToAnnotatedString
import androidx.compose.ui.text.AnnotatedString

private const val TAG = "PaginationEngineV2"

/**
 * Motor de paginación puro — completamente desacoplado de Jetpack Compose.
 *
 * Responsabilidad única: dado un texto y unas dimensiones de pantalla en píxeles,
 * devolver una lista de [PageV2] ya cortadas y con sus frases pre-divididas.
 *
 * Por qué separar esto de la UI:
 * - Jetpack Compose no está diseñado para cálculos matemáticos pesados. Su función
 *   es dibujar. Al mover la paginación aquí, la UI solo recibe datos ya listos.
 * - Esta clase puede ejecutarse en `Dispatchers.Default` (hilos de CPU) sin
 *   ningún riesgo de bloqueo del hilo principal.
 * - Es testeable de forma independiente sin necesitar un emulador o Activity.
 *
 * @param textMeasurer Único componente de Compose necesario: mide cuánto espacio
 *                     ocupa un texto. Se pasa como parámetro para que el motor
 *                     sea independiente del ciclo de vida de la UI.
 * @param density La densidad de pantalla (dp → px), también inyectada desde la UI.
 * @param fontFamilyResolver Resuelve fuentes para la medición exacta.
 */
class PaginationEngine(
    private val textMeasurer: TextMeasurer,
    private val density: Density,
    private val fontFamilyResolver: androidx.compose.ui.text.font.FontFamily.Resolver
) {
    companion object {
        /**
         * Altura estimada para un segmento de imagen (300dp + margen).
         * En píxeles: se calcula durante measureSegmentHeight usando la density inyectada.
         */
        private const val IMAGE_ESTIMATED_HEIGHT_DP = 308

        /**
         * Separadores de frases: punto, punto y coma, dos puntos, coma, signo
         * de exclamación/interrogación (cierre), puntos suspensivos, salto de línea.
         * Usamos una regex que conserva el delimitador al final de cada frase.
         */
        private val SENTENCE_DELIMITER_REGEX =
            Regex("""(?<=[.!?;:,…\n])""")
    }

    /**
     * Pagina una lista de segmentos de texto en páginas del tamaño indicado.
     *
     * Este es el único método público. Se llama desde el ViewModel en un coroutine
     * con `withContext(Dispatchers.Default) { engine.paginate(...) }`.
     *
     * @param segments Todos los segmentos del libro (de todos los capítulos cargados).
     * @param maxWidthPx Ancho máximo disponible para el texto, en píxeles.
     * @param maxHeightPx Alto máximo disponible para el texto, en píxeles.
     * @param bodyStyle El [TextStyle] de cuerpo que se usará para renderizar el texto.
     *                  Debe ser el mismo que usa la UI para garantizar coincidencia exacta.
     * @param titleStyle El [TextStyle] para títulos grandes.
     * @param subtitleStyle El [TextStyle] para subtítulos/encabezados de capítulo.
     * @param chaptersWithImages Conjunto de índices de capítulo que contienen imágenes
     *                           (para forzar salto de página en esos límites).
     * @return Lista de [PageV2] ordenadas, con frases pre-divididas.
     */
    suspend fun paginate(
        segments: List<Pair<TextSegment, Int>>, // (Segmento, chapterIndex)
        maxWidthPx: Float,
        maxHeightPx: Float,
        bodyStyle: TextStyle,
        bodyStyleWithIndent: TextStyle,
        titleStyle: TextStyle,
        subtitleStyle: TextStyle,
        chaptersWithImages: Set<Int> = emptySet()
    ): List<PageV2> {

        Log.d(TAG, "=== PAGINACIÓN V2 START === (${segments.size} segmentos, ${maxWidthPx.toInt()}x${maxHeightPx.toInt()}px)")

        val pages = mutableListOf<PageV2>()
        var currentPageSegments = mutableListOf<TextSegment>()
        var currentChapterIndex = segments.firstOrNull()?.second ?: 0
        var heightUsed = 0f
        val pageCounterPerChapter = mutableMapOf<Int, Int>()

        // Procesamos segmento por segmento
        val workList = ArrayDeque(segments)
        var iterationCount = 0

        while (workList.isNotEmpty()) {
            if (++iterationCount % 20 == 0) {
                kotlinx.coroutines.delay(10) // Respirador nativo de Hardware
            } else {
                kotlinx.coroutines.yield()
            }
            
            val (seg, chapterIdx) = workList.first()

            // --- Detección de salto de página obligatorio ---
            val chapterChanged = chapterIdx != currentChapterIndex
            val forceBreak = chapterChanged && (
                chaptersWithImages.contains(currentChapterIndex) ||
                chaptersWithImages.contains(chapterIdx)
            )
            val isTitle = seg is NarrationSegment && (
                seg.style == NarrationStyle.TITLE_LARGE ||
                seg.style == NarrationStyle.TITLE_MEDIUM ||
                seg.style == NarrationStyle.CHAPTER_INDICATOR
            )
            val lastWasTitle = currentPageSegments.lastOrNull()?.let {
                it is NarrationSegment && (it.style == NarrationStyle.TITLE_LARGE ||
                    it.style == NarrationStyle.TITLE_MEDIUM || it.style == NarrationStyle.CHAPTER_INDICATOR)
            } ?: false
            val titleBreak = isTitle && currentPageSegments.isNotEmpty() && !lastWasTitle

            if ((forceBreak || titleBreak) && currentPageSegments.isNotEmpty()) {
                pages.add(buildPage(currentPageSegments, currentChapterIndex, pageCounterPerChapter))
                currentPageSegments = mutableListOf()
                heightUsed = 0f
            }

            if (currentPageSegments.isEmpty()) currentChapterIndex = chapterIdx

            // --- Cálculo de altura del segmento ---
            val style = selectStyle(seg, bodyStyle, bodyStyleWithIndent, titleStyle, subtitleStyle)
            val segHeight = measureSegmentHeight(seg, style, maxWidthPx, maxHeightPx, chapterIdx)

            val remainingHeight = maxHeightPx - heightUsed
            val SAFE_HEIGHT = maxHeightPx - with(density) { 6.dp.roundToPx() }

            // --- El segmento cabe completo en la página actual ---
            if (heightUsed + segHeight <= SAFE_HEIGHT) {
                workList.removeFirst()
                currentPageSegments.add(seg)
                heightUsed += segHeight
                continue
            }

            // --- El segmento NO cabe: intentar dividir ---
            if (seg is NarrationSegment && remainingHeight > 0f) {
                val paddingPx = with(density) {
                    when {
                        seg.style == NarrationStyle.TITLE_LARGE ||
                        seg.style == NarrationStyle.TITLE_MEDIUM ||
                        seg.style == NarrationStyle.CHAPTER_INDICATOR -> 32.dp.roundToPx().toFloat()
                        else -> 16.dp.roundToPx().toFloat()
                    }
                }
                
                val split = trySplitSegment(seg, style, maxWidthPx, remainingHeight, paddingPx)
                if (split != null) {
                    val (part1, part2) = split
                    workList.removeFirst()
                    workList.addFirst(Pair(part2, chapterIdx))
                    currentPageSegments.add(part1)
                    pages.add(buildPage(currentPageSegments, currentChapterIndex, pageCounterPerChapter))
                    currentPageSegments = mutableListOf()
                    heightUsed = 0f
                    currentChapterIndex = chapterIdx
                    continue
                }
            }

            // --- No se pudo dividir: iniciar página nueva ---
            if (currentPageSegments.isNotEmpty()) {
                pages.add(buildPage(currentPageSegments, currentChapterIndex, pageCounterPerChapter))
                currentPageSegments = mutableListOf()
                heightUsed = 0f
                currentChapterIndex = chapterIdx
            }

            // Añadir el segmento a la nueva página (aunque sea más grande que una página)
            workList.removeFirst()
            currentPageSegments.add(seg)
            heightUsed += segHeight
        }

        // Añadir la última página si tiene contenido
        if (currentPageSegments.isNotEmpty()) {
            pages.add(buildPage(currentPageSegments, currentChapterIndex, pageCounterPerChapter))
        }

        Log.d(TAG, "=== PAGINACIÓN V2 END === (${pages.size} páginas generadas)")
        return pages
    }

    // ---------------------------------------------------------------------------
    // Funciones internas de apoyo
    // ---------------------------------------------------------------------------

    /** Selecciona el [TextStyle] correcto según el tipo y estilo de un segmento. */
    private fun selectStyle(
        seg: TextSegment,
        bodyStyle: TextStyle,
        bodyStyleWithIndent: TextStyle,
        titleStyle: TextStyle,
        subtitleStyle: TextStyle
    ): TextStyle {
        val baseStyle = when {
            seg is NarrationSegment && seg.style == NarrationStyle.TITLE_LARGE -> titleStyle
            seg is NarrationSegment && (
                seg.style == NarrationStyle.TITLE_MEDIUM ||
                seg.style == NarrationStyle.CHAPTER_INDICATOR
            ) -> subtitleStyle
            seg is NarrationSegment -> {
                if (seg.isContinuation) bodyStyle else bodyStyleWithIndent
            }
            else -> bodyStyle
        }
        
        return if (seg is NarrationSegment) {
            baseStyle.copy(textAlign = seg.alignment)
        } else {
            baseStyle
        }
    }

    /** Mide la altura que ocupará un segmento en la pantalla. */
    private fun measureSegmentHeight(
        seg: TextSegment,
        style: TextStyle,
        maxWidthPx: Float,
        maxHeightPx: Float,
        chapterIndex: Int
    ): Float {
        if (seg is ImageSegment) {
            // SI ES LA PORTADA (Capítulo -1), OCUPA TODA LA PÁGINA
            if (chapterIndex == -1) return maxHeightPx

            // Imágenes normales: 400dp (maxHeight en UI) + 32dp (padding vertical)
            return with(density) { 432.dp.toPx() }
        }

        val annotatedString = if (seg is NarrationSegment) {
            seg.visualText ?: HtmlToAnnotatedString.parse(seg.text)
        } else {
            AnnotatedString(seg.text)
        }

        val measured = textMeasurer.measure(
            text = annotatedString,
            style = style,
            constraints = Constraints(maxWidth = maxWidthPx.toInt()),
            density = density,
            fontFamilyResolver = fontFamilyResolver
        )

        val extraPx = with(density) {
            when {
                seg is NarrationSegment && (
                    seg.style == NarrationStyle.TITLE_LARGE ||
                    seg.style == NarrationStyle.TITLE_MEDIUM ||
                    seg.style == NarrationStyle.CHAPTER_INDICATOR
                ) -> 32.dp.roundToPx().toFloat() 
                else -> 16.dp.roundToPx().toFloat() 
            }
        }
        return measured.size.height.toFloat() + extraPx
    }

    /**
     * Intenta dividir un segmento de texto para que la primera parte llene el
     * espacio restante y la segunda parte vaya a la siguiente página.
     * @return Un par (parte1, parte2) si es posible dividir, null si no cabe ni una línea.
     */
    private fun trySplitSegment(
        seg: NarrationSegment,
        style: TextStyle,
        maxWidthPx: Float,
        remainingHeight: Float,
        paddingPx: Float 
    ): Pair<NarrationSegment, NarrationSegment>? {

        val annotatedString = seg.visualText ?: HtmlToAnnotatedString.parse(seg.text)

        val layout = textMeasurer.measure(
            text = annotatedString,
            style = style,
            constraints = Constraints(maxWidth = maxWidthPx.toInt()),
            density = density,
            fontFamilyResolver = fontFamilyResolver
        )

        // Buffer de seguridad para evitar solapamientos milimétricos al renderizar la fuente
        val SAFE_THRESHOLD_PX = with(density) { 6.dp.roundToPx() }.toFloat()
        // NOTA CRÍTICA: Debemos restar el padding del segmento (paddingPx) porque 
        // en la UI cada Text tendrá ese padding bottom, lo cual reduce el área de letras.
        val safeRemainingHeightForText = remainingHeight - paddingPx - SAFE_THRESHOLD_PX

        var bestLine = -1
        for (lineIdx in 0 until layout.lineCount) {
            if (layout.getLineBottom(lineIdx) <= safeRemainingHeightForText) {
                bestLine = lineIdx
            } else break
        }

        if (bestLine < 0) return null

        var splitOffset = -1
        
        // Verificación rigurosa: extraer text1 y medirlo de forma aislada
        for (lineIdx in bestLine downTo 0) {
            val candidateOffset = layout.getLineEnd(lineIdx, visibleEnd = false)
            if (candidateOffset <= 0) continue

            val part1Annotated = annotatedString.subSequence(0, candidateOffset)
            val part1Layout = textMeasurer.measure(
                text = part1Annotated,
                style = style,
                constraints = Constraints(maxWidth = maxWidthPx.toInt()),
                density = density,
                fontFamilyResolver = fontFamilyResolver
            )

            if (part1Layout.size.height <= safeRemainingHeightForText) {
                splitOffset = candidateOffset
                break
            }
        }

        if (splitOffset <= 0 || splitOffset >= annotatedString.text.length) return null

        val part1Annotated = annotatedString.subSequence(0, splitOffset)
        val part2AnnotatedRaw = annotatedString.subSequence(splitOffset, annotatedString.text.length)

        // Limpiamos los espacios en blanco al inicio de la segunda parte (trimStart)
        // pero preservando sus SpanStyles
        var dropCount = 0
        while (dropCount < part2AnnotatedRaw.text.length && part2AnnotatedRaw.text[dropCount].isWhitespace()) {
            dropCount++
        }
        val part2Annotated = part2AnnotatedRaw.subSequence(dropCount, part2AnnotatedRaw.length)

        // NOTA: No convertimos a HTML aquí para no romper tags. 
        // El campo 'text' original se mantiene para referencia, pero la UI usará 'visualText'.
        val part1 = seg.copy(
            visualText = part1Annotated,
            text = part1Annotated.text,
            narrationInstructions = null,
            startIndex = seg.startIndex,
            endIndex = seg.startIndex + splitOffset
        )
        val part2 = seg.copy(
            visualText = part2Annotated,
            text = part2Annotated.text,
            narrationInstructions = null,
            dropCap = null,
            isContinuation = true,
            startIndex = seg.startIndex + splitOffset + dropCount,
            endIndex = seg.endIndex
        )
        return Pair(part1, part2)
    }

    /**
     * Construye un [PageV2] a partir de los segmentos acumulados.
     * También pre-divide el texto en [SentenceUnit]s para la sincronización con TTS.
     */
    private fun buildPage(
        segments: List<TextSegment>,
        chapterIndex: Int,
        pageCounters: MutableMap<Int, Int>
    ): PageV2 {
        val pageIdx = pageCounters.getOrDefault(chapterIndex, 0)
        pageCounters[chapterIndex] = pageIdx + 1

        val sentences = buildSentences(segments)

        return PageV2(
            segments = segments.toList(),
            sentences = sentences,
            chapterIndex = chapterIndex,
            pageIndexInChapter = pageIdx
        )
    }

    /**
     * Pre-divide el texto de una página en [SentenceUnit]s delimitadas por puntuación.
     * Cada unidad sabe en qué posición del texto total de la página empieza y termina,
     * lo que permite a la UI iluminar el texto correcto con una simple comparación de índices.
     *
     * Por qué pre-dividir aquí y no en la UI:
     * - La UI Tonta no debería saber nada de lógica de frases.
     * - Dividir una única vez (durante la paginación en background) es mucho más
     *   eficiente que dividir dinámicamente en cada recomposición.
     */
    private fun buildSentences(segments: List<TextSegment>): List<SentenceUnit> {
        var cursor = 0
        val sentences = mutableListOf<SentenceUnit>()

        for (seg in segments) {
            if (seg is ImageSegment) {
                // Las imágenes no tienen texto para el TTS por ahora, pero ocupan espacio
                cursor += seg.text.length
                continue
            }
            
            if (seg is NarrationSegment) {
                // CRÍTICO: Usar el texto visual (limpio) para dividir frases, NO el HTML
                val textToSplit = seg.visualText?.text ?: seg.text
                val parts = textToSplit.split(SENTENCE_DELIMITER_REGEX)
                
                for (part in parts) {
                    if (part.isBlank()) {
                        cursor += part.length
                        continue
                    }
                    sentences.add(
                        SentenceUnit(
                            text = part.trim(),
                            startIndexInPage = cursor,
                            endIndexInPage = cursor + part.length
                        )
                    )
                    cursor += part.length
                }
            }
        }
        return sentences
    }
}
