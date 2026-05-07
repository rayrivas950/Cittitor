package com.example.cittitor2.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.cittitor2.data.db.entity.BookEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY dateAdded DESC")
    fun getAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
    suspend fun getBookById(id: Long): BookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBook(book: BookEntity): Long

    @Query("SELECT EXISTS(SELECT 1 FROM books WHERE title = :title AND author = :author)")
    suspend fun exists(title: String, author: String): Boolean

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun deleteBookById(id: Long)

    @Query("UPDATE books SET lastReadChapter = :chapterIndex, lastReadPage = :pageIndex WHERE id = :bookId")
    suspend fun updateReadingPosition(bookId: Long, chapterIndex: Int, pageIndex: Int)

    @Query("UPDATE books SET lastReadPageNarrated = :pageIndex WHERE id = :bookId")
    suspend fun updateNarratorPosition(bookId: Long, pageIndex: Int)
}
