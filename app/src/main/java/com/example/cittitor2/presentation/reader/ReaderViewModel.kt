package com.example.cittitor2.presentation.reader

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cittitor2.data.repository.BookRepository
import com.example.cittitor2.domain.model.ImageSegment
import com.example.cittitor2.domain.model.NarrationSegment
import com.example.cittitor2.domain.model.NarrationStyle
import com.example.cittitor2.domain.model.TextSegment
import androidx.compose.ui.text.style.TextAlign
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withPermit
import java.io.File
import androidx.compose.runtime.mutableStateListOf
import kotlinx.coroutines.yield

class ReaderViewModel(
    private val bookId: Long,
    private val bookRepository: BookRepository,
    context: android.content.Context
) : ViewModel() {

    private val ttsManager = com.example.cittitor2.core.tts.TtsManager(context)

    private data class BookLoadResult(
        val sData: Triple<List<Pair<TextSegment, Int>>, List<String>, Map<Int, List<Pair<TextSegment, Int>>>>,
        val lChapter: Int,
        val lPage: Int,
        val estimatedTotal: Int
    )

    private val _state = MutableStateFlow(ReaderStateV2())
    val state: StateFlow<ReaderStateV2> = _state.asStateFlow()

    // Flujo para eventos de navegación de un solo uso (como el scroll inicial)
    private val _navigationEvents = MutableSharedFlow<Int>(replay = 0)
    val navigationEvents: SharedFlow<Int> = _navigationEvents.asSharedFlow()

    // Scope dedicado para persistencia que NO se cancela inmediatamente al cerrar el ViewModel
    private val persistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val TAG_DEBUG = "READER_DEBUG"

    private var allSegments: List<Pair<TextSegment, Int>> = emptyList()
    private var segmentsByChapter: Map<Int, List<Pair<TextSegment, Int>>> = emptyMap()
    private var paginationJob: Job? = null
    private var dbSaveJob: Job? = null
    private var pageMapSaveJob: Job? = null
    private var fontSizeDebounceJob: Job? = null
    
    // Escudo inteligente para evitar que el Pager sobrescriba la posición al inicializarse
    private var isInitialLoad = true
    private var targetPageToRestore: Int = -1

    init {
        loadBookData()
        observeTtsState()
        
        // Sincronización visual: cuando el audio de una página TERMINA, 
        // movemos la interfaz si el usuario está siguiendo la lectura.
        ttsManager.onPagePlayed = { finishedIndex ->
            onTtsPagePlayed(finishedIndex)
        }
    }

    private fun observeTtsState() {
        viewModelScope.launch {
            ttsManager.state.collect { ttsState ->
                _state.update { it.copy(ttsState = ttsState) }
            }
        }
        viewModelScope.launch {
            ttsManager.activeSentenceText.collect { sentenceText ->
                _state.update { it.copy(activeSentenceText = sentenceText) }
            }
        }
        viewModelScope.launch {
            ttsManager.bufferedDurationMs.collect { bufferMs ->
                _state.update { it.copy(ttsBufferMs = bufferMs) }
            }
        }
        viewModelScope.launch {
            ttsManager.isBufferReady.collect { isReady ->
                // Opcional: podrías usar esto para un estado isTtsReady en la UI
            }
        }
    }

    private fun loadBookData() {
        viewModelScope.launch {
            _state.update { it.copy(isLoadingBook = true) }
            try {
                // Procesamiento en background (Default)
                val result: BookLoadResult = withContext(Dispatchers.Default) {
                    val paragraphEntities = bookRepository.getParagraphs(bookId)
                    val book = bookRepository.getBookById(bookId)
                    
                    val segments = mapEntitiesToSegments(paragraphEntities, book)
                    val grouped = segments.groupBy { it.second }
                    
                    val chapters = bookRepository.getChapters(bookId)
                    val titles = if (chapters.isNotEmpty()) {
                        chapters.map { it.title }
                    } else {
                        // Fallback por si es un libro viejo sin Chapters en la BD
                        paragraphEntities
                            .filter { it.isHeader }
                            .map { it.htmlContent }
                            .distinct()
                    }
                    
                    val segmentsData = Triple(segments, titles, grouped)
                    val totalChars = segments.sumOf { it.first.text.length }
                    val estPages = (totalChars / 1200).coerceAtLeast(1)
                    
                    val lastReadPage = book?.lastReadPage ?: 0
                    val lastReadChapter = book?.lastReadChapter ?: 0
                    
                    Log.d(TAG_DEBUG, "Carga BD - Libro: $bookId, Restaurando posición: $lastReadPage en cap: $lastReadChapter")

                    BookLoadResult(
                        sData = segmentsData,
                        lChapter = lastReadChapter,
                        lPage = lastReadPage,
                        estimatedTotal = estPages
                    )
                }

                allSegments = result.sData.first
                segmentsByChapter = result.sData.third
                initialChapterToLoad = result.lChapter
                targetPageToRestore = result.lPage
                
                _state.update { 
                    it.copy(
                        isLoadingBook = false,
                        chapterTitles = result.sData.second,
                        currentPageIndex = result.lPage,
                        estimatedTotalPages = result.estimatedTotal
                    )
                }
                
                // Fallback de seguridad: si en 10s no sincroniza, abrimos el escudo igualmente
                viewModelScope.launch {
                    kotlinx.coroutines.delay(10000)
                    if (isInitialLoad) {
                        isInitialLoad = false
                        Log.d(TAG_DEBUG, "Timeout de escudo: Forzando activación de persistencia.")
                    }
                }
            } catch (e: Exception) {
                _state.update { it.copy(isLoadingBook = false, errorMessage = e.message) }
            }
        }
    }

    private var initialChapterToLoad: Int = 0

    /**
     * Guarda la posición de lectura en la base de datos.
     * Si el narrador está activo, su posición tiene prioridad sobre la visual.
     */
    fun saveReadingPosition(page: Int = _state.value.currentPageIndex, isTtsActive: Boolean = false) {
        if (isInitialLoad) return
        
        dbSaveJob?.cancel()
        dbSaveJob = persistenceScope.launch {
            try {
                Log.d(TAG_DEBUG, "Guardando Posición - Pag: $page, TTS: $isTtsActive")
                bookRepository.updateReadingPosition(bookId, page, page) 
            } catch (e: Exception) {
                Log.e(TAG_DEBUG, "Error guardando posición", e)
            }
        }
    }

    /**
     * Guarda la posición del narrador de forma independiente.
     */
    fun saveNarratorPosition(pageIdx: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            bookRepository.updateNarratorPosition(bookId, pageIdx)
        }
    }

    fun startPagination(
        textMeasurer: TextMeasurer,
        density: Density,
        fontFamilyResolver: androidx.compose.ui.text.font.FontFamily.Resolver,
        maxWidthPx: Float,
        maxHeightPx: Float,
        bodyStyle: TextStyle,
        bodyStyleWithIndent: TextStyle,
        titleStyle: TextStyle,
        subtitleStyle: TextStyle
    ) {
        if (allSegments.isEmpty() || _state.value.isPaginating) return

        paginationJob?.cancel()
        paginationJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isPaginating = true,
                    isInitialRangeReady = false,
                    pages = emptyList(),
                    paginationProgress = 0f
                )
            }

            val engine = PaginationEngine(textMeasurer, density, fontFamilyResolver)
            val currentChapterIdx = initialChapterToLoad
            val chapterIndices = segmentsByChapter.keys.sorted()

            // --- PASO 1: Intentar cargar desde Caché de DB (Carga Fantasma Ultrasónica) ---
            val cachedMap = bookRepository.getPageMap(bookId, _state.value.fontSize, "default")
            if (cachedMap.isNotEmpty()) {
                val priorityRange = buildPriorityRange(currentChapterIdx, chapterIndices).toSet()

                // 1.1 Construir lista inicial donde los capítulos de interés son reales, y el resto "fantasmas" (dummies)
                val initialPages = withContext(Dispatchers.Default) {
                    cachedMap.map { mapVal ->
                        if (mapVal.chapterIndex !in priorityRange) { // Dummy súper rápido para mantener el tamaño real
                            PageV2(
                                segments = emptyList(),
                                sentences = emptyList(),
                                chapterIndex = mapVal.chapterIndex,
                                pageIndexInChapter = mapVal.pageIndexInChapter
                            )
                        } else {
                            rebuildPagesFromMap(listOf(mapVal), segmentsByChapter).firstOrNull() 
                                ?: PageV2(emptyList(), emptyList(), mapVal.chapterIndex, mapVal.pageIndexInChapter)
                        }
                    }
                }

                if (initialPages.isNotEmpty()) {
                    val absolutePage = findAbsolutePage(initialPages, currentChapterIdx)
                    val target = if (targetPageToRestore != -1 && initialPages.size > targetPageToRestore) targetPageToRestore else absolutePage

                    _state.update {
                        it.copy(
                            pages = initialPages,
                            currentPageIndex = target,
                            isPaginating = false, // Magia: Desbloqueamos la UI para que lea al instante
                            isInitialRangeReady = true,
                            isFirstOpening = false,
                            paginationProgress = 0.5f
                        )
                    }
                    _navigationEvents.emit(target)

                    // 1.2 Reconstruir el mapa completo silenciosamente para que pueda deslizar atrás/adelante sin vacíos
                    viewModelScope.launch(Dispatchers.Default) {
                        val fullyRebuiltPages = rebuildPagesFromMap(cachedMap, segmentsByChapter)
                        
                        withContext(Dispatchers.Main) {
                            _state.update {
                                it.copy(
                                    pages = fullyRebuiltPages,
                                    currentPageIndex = if (targetPageToRestore != -1 && fullyRebuiltPages.size > targetPageToRestore) targetPageToRestore else findAbsolutePage(fullyRebuiltPages, currentChapterIdx),
                                    paginationProgress = 1f
                                )
                            }
                        }
                    }
                    return@launch
                }
            }

            // Si llegamos aquí, no hay caché -> Es la primera vez (o cambio de fuente)
            _state.update { it.copy(isFirstOpening = cachedMap.isEmpty()) }

            // --- PASO 2: Paginación en "Espiral" Paralela (actual, anterior, siguiente) ---
            val pagedStore = java.util.concurrent.ConcurrentHashMap<Int, List<PageV2>>()
            val priorityRange = buildPriorityRange(currentChapterIdx, chapterIndices)

            withContext(Dispatchers.Default) {
                priorityRange.map { chIdx ->
                    async {
                        val pages = segmentsByChapter[chIdx]?.let { segments ->
                            engine.paginate(segments, maxWidthPx, maxHeightPx, bodyStyle, bodyStyleWithIndent, titleStyle, subtitleStyle)
                        } ?: emptyList()
                        pagedStore[chIdx] = pages
                    }
                }.awaitAll()
            }

            // Construir la lista parcial (solo rango inicial) y ubicar al usuario
            val partialPages = withContext(Dispatchers.Default) {
                buildAllPages(pagedStore, chapterIndices)
            }
            val absolutePageInPartial = findAbsolutePage(partialPages, currentChapterIdx)

            val canRestoreNow = targetPageToRestore != -1 && partialPages.size > targetPageToRestore
            _state.update {
                it.copy(
                    pages = if (canRestoreNow) partialPages else it.pages,
                    currentPageIndex = if (canRestoreNow) targetPageToRestore else absolutePageInPartial,
                    isInitialRangeReady = true,
                    paginationProgress = priorityRange.size.toFloat() / chapterIndices.size
                )
            }
            
            if (canRestoreNow) {
                _navigationEvents.emit(targetPageToRestore)
            }

            // --- PASO 3: Paginación del Resto en Background (Multihilo con Semáforo de 3) ---
            withContext(Dispatchers.Default) {
                val remainingIndices = chapterIndices.filter { it !in priorityRange }
                val semaphore = kotlinx.coroutines.sync.Semaphore(3)
                
                remainingIndices.map { chIdx ->
                    async {
                        semaphore.withPermit {
                            val pages = segmentsByChapter[chIdx]?.let { segments ->
                                engine.paginate(segments, maxWidthPx, maxHeightPx, bodyStyle, bodyStyleWithIndent, titleStyle, subtitleStyle)
                            } ?: emptyList()
                            pagedStore[chIdx] = pages
                            
                            val progress = pagedStore.size.toFloat() / chapterIndices.size
                            withContext(Dispatchers.Main) {
                                _state.update { it.copy(paginationProgress = progress) }
                            }
                        }
                    }
                }.awaitAll()
            }

            // --- PASO 4: Construcción Final y Guardado en DB ---
            val finalPages = withContext(Dispatchers.Default) {
                buildAllPages(pagedStore, chapterIndices)
            }
            val absolutePageFinal = findAbsolutePage(finalPages, currentChapterIdx)
            val canRestoreFinally = targetPageToRestore != -1 && finalPages.size > targetPageToRestore

            _state.update {
                it.copy(
                    pages = finalPages,
                    currentPageIndex = if (canRestoreFinally) targetPageToRestore else absolutePageFinal,
                    isPaginating = false,
                    isFirstOpening = false, // Proceso completo
                    paginationProgress = 1.0f
                )
            }
            
            if (canRestoreFinally && _state.value.currentPageIndex != targetPageToRestore) {
                Log.d(TAG_DEBUG, "Paginación completa. Restaurando posición final: $targetPageToRestore")
                _navigationEvents.emit(targetPageToRestore)
            }

            // --- GUARDADO INMEDIATO DE LA DB ---
            // El ajuste de fuente ya tiene su propio debounce de 3 segundos antes de iniciar esta función.
            // Por ende, si hemos llegado hasta aquí y calculado las páginas, las guardamos de inmediato en
            // el background persistente sin bloqueos ni temporizadores traicioneros.
            pageMapSaveJob?.cancel()
            pageMapSaveJob = persistenceScope.launch {
                savePaginationMapToDb(finalPages)
                Log.d(TAG_DEBUG, "Mapa de Paginación persistido con éxito de forma inmediata.")
            }
        }
    }

    /**
     * Construye una lista de índices de capítulos en orden de prioridad "espiral":
     * el capítulo actual primero, luego el anterior, luego el siguiente.
     *
     * ¿Por qué "espiral"? Porque el usuario puede navegar en ambas direcciones.
     * Paginar solo hacia adelante deja al usuario sin páginas previas al abrir
     * el libro en un capítulo ya avanzado.
     */
    private fun buildPriorityRange(currentIdx: Int, allIndices: List<Int>): List<Int> {
        val result = mutableListOf<Int>()
        
        // 1. El capítulo actual es la prioridad máxima
        result.add(currentIdx)

        // 2. El capítulo siguiente (para permitir avance fluido)
        val nextIdx = allIndices.firstOrNull { it > currentIdx }
        if (nextIdx != null) result.add(nextIdx)

        // 3. El capítulo anterior (por si decide retroceder)
        val prevIdx = allIndices.lastOrNull { it < currentIdx }
        if (prevIdx != null) result.add(prevIdx)

        return result
    }

    private fun rebuildPagesFromMap(
        map: List<com.example.cittitor2.data.db.entity.PageMapEntity>,
        segments: Map<Int, List<Pair<TextSegment, Int>>>
    ): List<PageV2> {
        // Flat map original paragraphs to easily lookup inside RAM
        val allSegs = segments.values.flatten().associateBy { it.first.paragraphId }
        val allPages = mutableListOf<PageV2>()

        for (pageMap in map) {
            val segmentConfigs = pageMap.segmentsData.split("|").filter { it.isNotBlank() }
            val reconstructedSegments = mutableListOf<TextSegment>()

            for (config in segmentConfigs) {
                val parts = config.split(":")
                if (parts.size != 3) continue
                
                val pId = parts[0].toLongOrNull() ?: continue
                val sIdx = parts[1].toIntOrNull() ?: 0
                val eIdx = parts[2].toIntOrNull() ?: -1

                val originalPair = allSegs[pId] ?: continue
                val originalSegment = originalPair.first

                if (originalSegment is ImageSegment) {
                    reconstructedSegments.add(originalSegment)
                } else if (originalSegment is NarrationSegment) {
                    if (sIdx == 0 && eIdx == -1) {
                        // Segmento intacto original
                        reconstructedSegments.add(originalSegment)
                    } else {
                        // Magia: Extraer exclusivamente la tajada cortada
                        val vText = originalSegment.visualText ?: com.example.cittitor2.core.util.HtmlToAnnotatedString.parse(originalSegment.text)
                        val visualEnd = if (eIdx == -1) vText.length else eIdx
                        
                        val slicedVisualText = vText.subSequence(sIdx, visualEnd)
                        val slicedRawHtml = com.example.cittitor2.core.util.HtmlToAnnotatedString.toHtml(slicedVisualText)
                        
                        val reconstructedNarration = originalSegment.copy(
                            text = slicedRawHtml,
                            visualText = slicedVisualText,
                            startIndex = sIdx,
                            endIndex = if (eIdx == -1) null else eIdx,
                            isContinuation = sIdx > 0
                        )
                        reconstructedSegments.add(reconstructedNarration)
                    }
                }
            }
            
            // Build pseudo pages. Note that TTS sentences need to be re-divided
            // but we can trust the Background dispatcher to handle it fast without TextMeasurer
            var cursor = 0
            val sentences = mutableListOf<SentenceUnit>()
            for (seg in reconstructedSegments) {
                if (seg is ImageSegment) {
                    cursor += seg.text.length
                    continue
                }
                if (seg is NarrationSegment) {
                    val textToSplit = seg.visualText?.text ?: seg.text
                    val partsSplit = textToSplit.split(Regex("""(?<=[.!?;:,…\n])"""))
                    for (part in partsSplit) {
                        if (part.isBlank()) {
                            cursor += part.length
                            continue
                        }
                        sentences.add(SentenceUnit(part.trim(), cursor, cursor + part.length))
                        cursor += part.length
                    }
                }
            }
            
            allPages.add(
                PageV2(
                    segments = reconstructedSegments,
                    sentences = sentences,
                    chapterIndex = pageMap.chapterIndex,
                    pageIndexInChapter = pageMap.pageIndexInChapter
                )
            )
        }
        
        return allPages
    }

    private fun findAbsolutePage(pages: List<PageV2>, chapterIdx: Int): Int {
        val firstInChapter = pages.indexOfFirst { it.chapterIndex == chapterIdx }
        return if (firstInChapter != -1) firstInChapter else 0
    }

    private suspend fun savePaginationMapToDb(pages: List<PageV2>) {
        val entities = pages.mapIndexed { idx, page ->
            // Serialización relámpago de los cortes
            val sData = page.segments.joinToString("|") { seg ->
                "${seg.paragraphId}:${seg.startIndex}:${seg.endIndex ?: -1}"
            }
            
            com.example.cittitor2.data.db.entity.PageMapEntity(
                bookId = bookId,
                fontSize = _state.value.fontSize,
                fontFamily = "default",
                chapterIndex = page.chapterIndex,
                pageIndexInChapter = page.pageIndexInChapter,
                segmentsData = sData
            )
        }
        bookRepository.savePageMap(entities)
    }

    private fun buildAllPages(pagedStore: Map<Int, List<PageV2>>, chapterIndices: List<Int>): List<PageV2> {
        return chapterIndices.flatMap { idx -> pagedStore[idx] ?: emptyList() }
    }

    fun onPageChanged(newIndex: Int) {
        if (isInitialLoad) {
            // El escudo permanece activo MIENTRAS el Pager emita páginas que no son nuestro destino restaurado.
            // Esto evita que el Pager "suelte" un 0 o un 3 al inicializarse y borre la página 50 guardada.
            if (newIndex == targetPageToRestore || targetPageToRestore == -1) {
                isInitialLoad = false
                Log.d(TAG_DEBUG, "Escudo desactivado: Pager sincronizado en página $newIndex")
            } else {
                Log.d(TAG_DEBUG, "Bloqueando guardado accidental: Pager reporta $newIndex pero esperamos $targetPageToRestore")
                return
            }
        }
        _state.update { it.copy(currentPageIndex = newIndex) }
        saveReadingPosition(newIndex)
    }

    fun toggleControls() {
        _state.update { it.copy(showControls = !it.showControls) }
    }

    // --- Lógica de TTS ---

    fun setTtsModel(model: TtsModel) {
        _state.update { it.copy(ttsModel = model) }
        ttsManager.setModel(model)
    }

    fun setSpeedMultiplier(factor: Float) {
        _state.update { it.copy(speedMultiplier = factor) }
        ttsManager.setSpeedMultiplier(factor)
    }

    /**
     * Inicia o reanuda la narración.
     */
    fun playTts() {
        val currentState = _state.value
        
        // Caso 1: Reanudar audio pausado
        if (currentState.ttsState == TtsState.PAUSED) {
            ttsManager.resume()
            return
        }

        // Caso 2: Nuevo inicio o cambio de página manual del usuario
        val targetPageIdx = currentState.currentPageIndex
        
        // Si ya hay algo sonando pero es otra página, detenemos y reiniciamos
        if (currentState.readingPageIndex != targetPageIdx || currentState.ttsState == TtsState.IDLE) {
            stopTts() // Limpia colas previas
            _state.update { it.copy(readingPageIndex = targetPageIdx) }
            speakPage(targetPageIdx)
        }
    }

    /**
     * Encola la página actual y solicita la precarga de la siguiente 
     * en cuanto el buffer de la actual esté listo.
     */
    private fun speakPage(index: Int) {
        val currentState = _state.value
        val page = currentState.pages.getOrNull(index) ?: return
        
        val narrationSegments = page.segments.filterIsInstance<NarrationSegment>()

        if (narrationSegments.isEmpty()) {
            // Página vacía o solo imágenes -> Saltar a la siguiente en la cola de audio
            _state.update { it.copy(readingPageIndex = index + 1) }
            speakPage(index + 1)
            return
        }

        // Enviamos los segmentos directamente (ya llevan sus instrucciones)
        ttsManager.speak(narrationSegments, index) {
            val nextIdx = index + 1
            if (nextIdx < currentState.pages.size) {
                // Precarga silenciosa (Gapless)
                speakPage(nextIdx)
            }
        }
    }

    /**
     * Se ejecuta cuando el audio de una página terminó de sonar físicamente.
     */
    private fun onTtsPagePlayed(finishedIndex: Int) {
        val nextIndex = finishedIndex + 1
        val latestState = _state.value
        
        // Actualizamos hacia dónde va la voz (para el resaltado visual)
        _state.update { it.copy(readingPageIndex = nextIndex) }
        
        // Guardar progreso: el narrador actualiza el ÚNICO marcador de página
        saveReadingPosition(nextIndex, isTtsActive = true)
        
        // LÓGICA AUTO-FOLLOW:
        // Si el usuario "estaba" viendo la página que acaba de terminar,
        // movemos su pantalla automáticamente a la siguiente.
        if (latestState.currentPageIndex == finishedIndex) {
            if (nextIndex < latestState.pages.size) {
                jumpToPage(nextIndex)
            }
        }
    }

    fun pauseTts() {
        ttsManager.pause()
    }

    fun stopTts() {
        val lastNarratedIdx = _state.value.readingPageIndex
        ttsManager.stop()
        _state.update { it.copy(activeSentenceText = null) }
        
        // Al pulsar Stop, sincronizamos la posición visual con la del narrador
        if (lastNarratedIdx != null) {
            saveReadingPosition(lastNarratedIdx, isTtsActive = true)
        }
    }

    fun hideControls() {
        _state.update { it.copy(showControls = false) }
    }

    fun jumpToPage(index: Int) {
        _state.update { it.copy(currentPageIndex = index) }
    }

    fun setTheme(theme: com.example.cittitor2.ui.theme.ReaderThemeType) {
        _state.update { it.copy(theme = theme) }
    }

    fun setFontSize(newSize: Float) {
        if (_state.value.fontSize == newSize) return
        
        // 1. Cambio visual INMEDIATO: el usuario ve el texto crecer/encogerse en su página actual
        _state.update { it.copy(fontSize = newSize) }

        // 2. Debounce: cancelamos cualquier paginación que estuviéramos por arrancar
        fontSizeDebounceJob?.cancel()
        fontSizeDebounceJob = viewModelScope.launch {
            kotlinx.coroutines.delay(3000) // Esperamos 3 segundos de inactividad
            
            // 3. Paginación REAL: ahora sí, recalculamos todo el libro perfectamente
            val currentPage = _state.value.currentPage
            if (currentPage != null) {
                initialChapterToLoad = currentPage.chapterIndex
            }
            
            _state.update { it.copy(
                pages = emptyList(), // Esto dispara el LaunchedEffect en ReaderScreen
                isPaginating = false,
                isFirstOpening = false
            ) }
        }
    }

    private fun mapEntitiesToSegments(
        entities: List<com.example.cittitor2.data.db.entity.ParagraphEntity>,
        book: com.example.cittitor2.data.db.entity.BookEntity?
    ): List<Pair<TextSegment, Int>> {
        val bookParagraphs = entities.map { entity ->
            val segment = if (entity.isImage) {
                ImageSegment(
                    localPath = entity.imageLocalPath ?: "",
                    paragraphId = entity.id,
                    startIndex = 0,
                    endIndex = null
                )
            } else {
                val align = when (entity.textAlign) {
                    1 -> androidx.compose.ui.text.style.TextAlign.Center
                    2 -> androidx.compose.ui.text.style.TextAlign.Right
                    3 -> androidx.compose.ui.text.style.TextAlign.Justify
                    else -> androidx.compose.ui.text.style.TextAlign.Start
                }
                val visualText = com.example.cittitor2.core.util.HtmlToAnnotatedString.parse(entity.htmlContent)
                NarrationSegment(
                    text = entity.htmlContent,
                    style = if (entity.isHeader) NarrationStyle.TITLE_LARGE else NarrationStyle.BODY,
                    alignment = align,
                    cssClass = entity.cssClass,
                    visualText = visualText,
                    narrationInstructions = entity.narrationInstructions,
                    paragraphId = entity.id,
                    startIndex = 0,
                    endIndex = null
                )
            }
            Pair(segment, entity.chapterIndex)
        }

        val coverSegment = if (book?.coverImagePath != null) {
            listOf(Pair(ImageSegment(localPath = book.coverImagePath), -1))
        } else emptyList()

        if (coverSegment.isEmpty()) return bookParagraphs

        val coverPath = (coverSegment[0].first as ImageSegment).localPath
        val filtered = bookParagraphs.dropWhile { (seg, _) -> 
            seg is ImageSegment && seg.localPath.endsWith(File(coverPath).name)
        }
        return coverSegment + filtered
    }

    override fun onCleared() {
        Log.d(TAG_DEBUG, "onCleared() - Guardado final...")
        // Guardado proactivo antes de cerrar el ViewModel (usamos la página actual del estado)
        saveReadingPosition(_state.value.currentPageIndex)
        
        super.onCleared()
        paginationJob?.cancel()
        dbSaveJob?.cancel()
        ttsManager.release()
        
        // No cancelamos persistenceScope aquí, dejamos que terminen las escrituras a BD
        // pero podemos cancelar los procesos de UI.
        allSegments = emptyList()
        segmentsByChapter = emptyMap()
    }
}
