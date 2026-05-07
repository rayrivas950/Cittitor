package com.example.cittitor2.data.repository

import com.example.cittitor2.data.db.BookDao
import com.example.cittitor2.data.db.ParagraphDao
import com.example.cittitor2.data.db.entity.BookEntity
import com.example.cittitor2.data.db.entity.ParagraphEntity
import kotlinx.coroutines.flow.Flow
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BookRepository(
    private val bookDao: com.example.cittitor2.data.db.BookDao,
    private val paragraphDao: com.example.cittitor2.data.db.ParagraphDao,
    private val chapterDao: com.example.cittitor2.data.db.ChapterDao,
    private val pageMapDao: com.example.cittitor2.data.db.dao.PageMapDao,
    private val characterDao: com.example.cittitor2.data.db.CharacterDao
) {
    suspend fun getOrCreateCharacter(bookId: Long, name: String): Long {
        val existing = characterDao.getCharacterByName(bookId, name)
        if (existing != null) return existing.id
        
        return characterDao.insertCharacter(
            com.example.cittitor2.data.db.entity.CharacterEntity(
                bookId = bookId,
                name = name,
                description = "Personaje detectado automáticamente",
                voiceProfileId = null
            )
        )
    }
    suspend fun getPageMap(bookId: Long, fontSize: Float, fontFamily: String): List<com.example.cittitor2.data.db.entity.PageMapEntity> {
        return pageMapDao.getPageMap(bookId, fontSize, fontFamily)
    }

    suspend fun savePageMap(pageMaps: List<com.example.cittitor2.data.db.entity.PageMapEntity>) {
        pageMapDao.insertPageMap(pageMaps)
    }

    suspend fun clearPageMap(bookId: Long) {
        pageMapDao.clearPageMap(bookId)
    }
    fun getAllBooks(): Flow<List<BookEntity>> = bookDao.getAllBooks()

    suspend fun getBookById(bookId: Long): BookEntity? {
        return bookDao.getBookById(bookId)
    }

    suspend fun insertBook(book: BookEntity): Long {
        return bookDao.insertBook(book)
    }

    suspend fun exists(title: String, author: String): Boolean {
        return bookDao.exists(title, author)
    }

    suspend fun insertParagraphs(paragraphs: List<ParagraphEntity>) {
        paragraphDao.insertParagraphs(paragraphs)
    }

    suspend fun getParagraphs(bookId: Long): List<ParagraphEntity> {
        return paragraphDao.getParagraphsByBook(bookId)
    }

    suspend fun getChapters(bookId: Long): List<com.example.cittitor2.data.db.entity.ChapterEntity> {
        return chapterDao.getChaptersByBook(bookId)
    }

    suspend fun insertChapters(chapters: List<com.example.cittitor2.data.db.entity.ChapterEntity>) {
        chapterDao.insertChapters(chapters)
    }

    suspend fun deleteBook(bookId: Long) = withContext(Dispatchers.IO) {
        val book = bookDao.getBookById(bookId)
        if (book != null) {
            // 1. Borrar archivos extraídos de la caché física del teléfono
            val filesDir = File(book.internalPath)
            if (filesDir.exists()) {
                filesDir.deleteRecursively()
            }
            // 2. Borrar de la BD Room (Cascade borrará los párrafos)
            bookDao.deleteBookById(bookId)
        }
    }

    suspend fun updateReadingPosition(bookId: Long, chapterIndex: Int, pageIndex: Int) {
        bookDao.updateReadingPosition(bookId, chapterIndex, pageIndex)
    }

    suspend fun updateNarratorPosition(bookId: Long, pageIndex: Int) {
        bookDao.updateNarratorPosition(bookId, pageIndex)
    }
}
