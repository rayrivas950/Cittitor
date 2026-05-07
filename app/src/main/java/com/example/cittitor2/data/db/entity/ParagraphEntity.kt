package com.example.cittitor2.data.db.entity

import androidx.room.*
import com.example.cittitor2.data.db.model.NarrationInstruction

@Entity(
    tableName = "paragraphs",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["bookId"])]
)
data class ParagraphEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val chapterIndex: Int,
    val paragraphIndex: Int,
    val htmlContent: String,
    val isHeader: Boolean,
    val isImage: Boolean,
    val imageLocalPath: String?,
    val textAlign: Int = 0, // 0 = Start, 1 = Center, 2 = Right, 3 = Justify
    val cssClass: String? = null,
    val characterId: Long? = null, // ID del CharacterEntity que pronuncia este párrafo
    val narrationInstructions: NarrationInstruction? = null // Instrucciones JSON para el TTS
)
