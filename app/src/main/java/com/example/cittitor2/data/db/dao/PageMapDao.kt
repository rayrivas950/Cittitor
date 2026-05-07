package com.example.cittitor2.data.db.dao

import androidx.room.*
import com.example.cittitor2.data.db.entity.PageMapEntity

@Dao
interface PageMapDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPageMap(pageMaps: List<PageMapEntity>)

    @Query("SELECT * FROM page_maps WHERE bookId = :bookId AND fontSize = :fontSize AND fontFamily = :fontFamily ORDER BY chapterIndex, pageIndexInChapter")
    suspend fun getPageMap(bookId: Long, fontSize: Float, fontFamily: String): List<PageMapEntity>

    @Query("DELETE FROM page_maps WHERE bookId = :bookId")
    suspend fun clearPageMap(bookId: Long)
}
