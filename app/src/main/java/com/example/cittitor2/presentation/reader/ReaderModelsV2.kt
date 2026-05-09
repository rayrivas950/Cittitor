package com.example.cittitor2.presentation.reader

import androidx.compose.runtime.Immutable
import com.example.cittitor2.domain.model.TextSegment

/**
 * Representa una frase delimitada por puntuación (punto, coma, dos puntos, etc.).
 * Unidad mínima de sincronización con el TTS — se ilumina completa cuando se narrate.
 *
 * Por qué frases y no palabras:
 * - El motor Piper TTS genera audio por frases, no por palabra individual.
 * - Actualizar la UI por frase (≈ cada 2-3 segundos) vs por palabra (≈ cada 0.3 s)
 *   reduce las recomposiciones de Compose en ~90%, eliminando micro-cuelgues.
 *
 * @param text El texto completo de la frase.
 * @param startIndexInPage Posición de inicio dentro del texto total de la página (para resaltado).
 * @param endIndexInPage Posición de fin dentro del texto total de la página.
 */
@Immutable
data class SentenceUnit(
    val text: String,
    val startIndexInPage: Int,
    val endIndexInPage: Int
)

/**
 * Una página ya calculada y lista para pintar. La UI no necesita calcular nada.
 *
 * @param segments Los segmentos de texto originales que pertenecen a esta página.
 * @param sentences Las frases pre-divididas para sincronización TTS. Se construyen
 *                  a partir de [segments] durante la paginación en segundo plano.
 * @param chapterIndex El índice del capítulo al que pertenece esta página.
 * @param pageIndexInChapter La posición de esta página dentro de su capítulo (para bookmarking).
 */
@Immutable
data class PageV2(
    val segments: List<TextSegment>,
    val sentences: List<SentenceUnit>,
    val chapterIndex: Int,
    val pageIndexInChapter: Int = 0
)

/**
 * El estado completo y limpio del lector V2.
 * Intencionalmente más simple que ReaderState — sin offsets globales ni lógica de ventana.
 *
 * @param pages La lista completa de páginas pre-calculadas. Vacío mientras pagina en fondo.
 * @param currentPageIndex El índice de la página visible actualmente.
 * @param activeSentenceIndex El índice de la [SentenceUnit] actualmente narrada (para resaltado).
 * @param isLoadingBook Verdadero mientras carga los datos del libro desde la BD.
 * @param isPaginating Verdadero mientras el [PaginationEngine] calcula las páginas en fondo.
 * @param isInitialRangeReady Verdadero cuando el rango [actual-1, actual, actual+1] está paginado.
 *                            Controla cuándo se oculta la pantalla de carga inicial.
 * @param isPlaying Verdadero si el TTS está reproduciendo audio activamente.
 * @param isPaused Verdadero si el TTS está en pausa (plays exists but is stopped).
 * @param chapterTitles Lista ligera de títulos de capítulos para el slider de navegación.
 * @param errorMessage Mensaje de error para mostrar en la UI si algo falla.
 */
@Immutable
data class ReaderStateV2(
    val pages: List<PageV2> = emptyList(),
    val currentPageIndex: Int = 0,
    val activeSentenceText: String? = null, // Contiene la cadena exacta que se está reproduciendo
    val isLoadingBook: Boolean = true,
    val isPaginating: Boolean = false,
    val isInitialRangeReady: Boolean = false, // true cuando cap. actual + adyacentes están listos
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val showControls: Boolean = false,
    val chapterTitles: List<String> = emptyList(),
    val theme: com.example.cittitor2.ui.theme.ReaderThemeType = com.example.cittitor2.ui.theme.ReaderThemeType.LIGHT,
    val fontSize: Float = 20f,
    val paginationProgress: Float = 0f, 
    val errorMessage: String? = null,
    val estimatedTotalPages: Int = 0,
    val ttsModel: TtsModel = TtsModel.CLAUDE_HIGH,
    val ttsState: TtsState = TtsState.NOT_INITIALIZED,
    val ttsBufferMs: Long = 0,
    val readingPageIndex: Int? = null,
    val isFirstOpening: Boolean = false,
    /** Multiplicador de velocidad global (0.5 = mitad, 1.0 = normal, 2.0 = doble).
     *  Se aplica proporcionalmente a todas las emociones: finalSpeed = emotionSpeed × multiplier. */
    val speedMultiplier: Float = 1.0f
) {
    /** Acceso conveniente a la página actual, o null si no hay páginas todavía. */
    val currentPage: PageV2? get() = pages.getOrNull(currentPageIndex)
}
