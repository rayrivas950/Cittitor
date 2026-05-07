package com.example.cittitor2.presentation.library

import android.util.Log
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cittitor2.data.db.entity.BookEntity
import com.example.cittitor2.data.db.entity.ParagraphEntity
import com.example.cittitor2.data.repository.BookRepository
import com.example.cittitor2.domain.extractor.BookExtractor
import com.example.cittitor2.domain.analyzer.NarrationAnalyzer
import com.example.cittitor2.domain.analyzer.AmbientDetector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class LibraryViewModel(
    private val epubExtractor: BookExtractor,
    private val bookRepository: BookRepository
) : ViewModel() {

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _loadingMessage = MutableStateFlow<String?>(null)
    val loadingMessage: StateFlow<String?> = _loadingMessage.asStateFlow()

    val books: StateFlow<List<BookEntity>> = bookRepository.getAllBooks()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun importBook(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                withContext(Dispatchers.IO) {
                    val contentResolver = context.contentResolver
                    val isEpub = uri.toString().lowercase().endsWith(".epub") || 
                                 (contentResolver.getType(uri)?.contains("epub") == true)
                    
                    if (!isEpub) {
                        launch(Dispatchers.Main) {
                            Toast.makeText(context, "Por ahora solo se soportan archivos EPUB.", Toast.LENGTH_LONG).show()
                        }
                        return@withContext
                    }
                    val extension = ".epub"
                    val tempFile = File(context.cacheDir, "temp_import_${System.currentTimeMillis()}$extension")
                    
                    contentResolver.openInputStream(uri)?.use { inputStream ->
                        FileOutputStream(tempFile).use { outputStream ->
                            inputStream.copyTo(outputStream)
                        }
                    }

                    val bookUUID = UUID.randomUUID().toString()
                    val bookDir = File(context.filesDir, "books/$bookUUID").apply { mkdirs() }
                    val imagesDir = File(bookDir, "images").apply { mkdirs() }
                    
                    val extractor = epubExtractor
                    val extractedData = extractor.extract(tempFile.absolutePath, imagesDir.absolutePath)

                    if (bookRepository.exists(extractedData.title, extractedData.author)) {
                        tempFile.delete()
                        return@withContext
                    }

                    val bookEntity = BookEntity(
                        title = extractedData.title,
                        author = extractedData.author,
                        coverImagePath = extractedData.coverImagePath,
                        fileType = "EPUB",
                        internalPath = bookDir.absolutePath,
                        dateAdded = System.currentTimeMillis()
                    )
                    
                    val newBookId = bookRepository.insertBook(bookEntity)
                    
                    // --- FASE DE PROCESAMIENTO MULTIHILO CONTROLADO (Semaphore 3) ---
                    val commonWords = try {
                        context.assets.open("common_words_es.txt").bufferedReader().useLines { it.toSet() }
                    } catch (e: Exception) { emptySet() }

                    val sessionCharacters = java.util.concurrent.ConcurrentHashMap<String, Long>()
                    val dbMutex = kotlinx.coroutines.sync.Mutex()
                    val importSemaphore = kotlinx.coroutines.sync.Semaphore(3) // 3 hilos: El punto dulce
                    val startTime = System.currentTimeMillis()

                    if (extractedData.chapters.size > 80) {
                        withContext(Dispatchers.Main) {
                            _loadingMessage.value = "Estamos domando a este dragón, por favor sea paciente..."
                            Toast.makeText(context, _loadingMessage.value, Toast.LENGTH_LONG).show()
                        }
                    }

                    withContext(Dispatchers.Default) {
                        val sharedPhonetic = com.example.cittitor2.domain.analyzer.PhoneticProvider(context)
                        
                        extractedData.chapters.mapIndexed { chapterIdx: Int, chapter ->
                            async<Unit> {
                                importSemaphore.withPermit {
                                    // El detector requiere estado local por la persistencia de ambiente del capítulo
                                    val localDetector = AmbientDetector(context)
                                    val localAnalyzer = NarrationAnalyzer(commonWords, localDetector, sharedPhonetic)
                                    
                                    val chapterEntity = com.example.cittitor2.data.db.entity.ChapterEntity(
                                        bookId = newBookId,
                                        index = chapterIdx,
                                        title = chapter.title
                                    )

                                    val paragraphsToInsert = chapter.paragraphs.mapIndexed { pIdx: Int, paragraph ->
                                        val instructions = localAnalyzer.analyze(paragraph.htmlContent)
                                        val detectedName = instructions.segments.firstOrNull { it.characterName != null }?.characterName
                                        
                                        var characterId: Long? = null
                                        if (detectedName != null) {
                                            characterId = sessionCharacters.getOrPut(detectedName) {
                                                dbMutex.withLock {
                                                    bookRepository.getOrCreateCharacter(newBookId, detectedName)
                                                }
                                            }
                                        }

                                        ParagraphEntity(
                                            bookId = newBookId,
                                            chapterIndex = chapterIdx,
                                            paragraphIndex = pIdx,
                                            isHeader = paragraph.isHeader,
                                            isImage = paragraph.isImage,
                                            imageLocalPath = paragraph.imageLocalPath,
                                            htmlContent = paragraph.htmlContent,
                                            textAlign = paragraph.textAlign,
                                            cssClass = paragraph.cssClass,
                                            narrationInstructions = instructions,
                                            characterId = characterId
                                        )
                                    }

                                    dbMutex.withLock {
                                        bookRepository.insertChapters(listOf(chapterEntity))
                                        paragraphsToInsert.chunked(500).forEach { batch ->
                                            bookRepository.insertParagraphs(batch)
                                        }
                                    }
                                    
                                    Log.d("IMPORT", "Capítulo $chapterIdx procesado y persistido en paralelo.")
                                }
                            }
                        }.awaitAll()

                        val duration = (System.currentTimeMillis() - startTime) / 1000f
                        Log.d("IMPORT", "=== IMPORTACIÓN FINALIZADA === Total: ${extractedData.chapters.size} capítulos en ${String.format("%.2f", duration)} segundos.")
                    }

                    tempFile.delete()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                _isLoading.value = false
                _loadingMessage.value = null
            }
        }
    }

    fun deleteBook(bookId: Long) {
        viewModelScope.launch {
            bookRepository.deleteBook(bookId)
        }
    }
}
