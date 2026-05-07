package com.example.cittitor2.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.cittitor2.data.db.entity.ParagraphEntity

@Dao
interface ParagraphDao {
    @Insert
    suspend fun insertParagraphs(paragraphs: List<ParagraphEntity>)

    @Query("SELECT * FROM paragraphs WHERE bookId = :bookId ORDER BY chapterIndex ASC, paragraphIndex ASC")
    suspend fun getParagraphsByBook(bookId: Long): List<ParagraphEntity>

    @Query("DELETE FROM paragraphs WHERE bookId = :bookId")
    suspend fun deleteParagraphsByBook(bookId: Long)
}
