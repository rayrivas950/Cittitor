package com.example.cittitor2.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import androidx.room.Index

@Entity(
    tableName = "characters",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("bookId")]
)
data class CharacterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val name: String,
    val description: String?,
    val voiceProfileId: String?, // Retenido para integraciones legacy
    // Sistema TTS Dinámico
    val ttsModel: String? = null, // EJ: "KOKORO" o "PIPER"
    val ttsVoiceId: String? = null // EJ: "ef_dora"
)
