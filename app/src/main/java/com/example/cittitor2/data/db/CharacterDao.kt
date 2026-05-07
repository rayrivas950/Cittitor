package com.example.cittitor2.data.db

import androidx.room.*
import com.example.cittitor2.data.db.entity.CharacterEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CharacterDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCharacter(character: CharacterEntity): Long

    @Query("SELECT * FROM characters WHERE bookId = :bookId AND name = :name LIMIT 1")
    suspend fun getCharacterByName(bookId: Long, name: String): CharacterEntity?

    @Query("SELECT * FROM characters WHERE bookId = :bookId")
    fun getCharactersByBook(bookId: Long): Flow<List<CharacterEntity>>

    @Delete
    suspend fun deleteCharacter(character: CharacterEntity)

    @Query("DELETE FROM characters WHERE bookId = :bookId")
    suspend fun deleteAllCharactersByBook(bookId: Long)
}
