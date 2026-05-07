package com.example.cittitor2.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Caché persistente del mapa de paginación para un libro específico.
 * Permite que al abrir el libro no sea necesario re-paginar todo el contenido
 * si las dimensiones de pantalla o el tamaño de fuente no han cambiado.
 */
@Entity(
    tableName = "page_maps",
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
data class PageMapEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val fontSize: Float,
    val fontFamily: String = "default",
    val chapterIndex: Int,
    val pageIndexInChapter: Int,
    
    // Serialización súper rápida: "paragraphId:startIndex:endIndex|paragraphId:startIndex:endIndex"
    // Permite reconstrucciones de string instantáneas ignorando el viejo paginator CPU cache miss.
    val segmentsData: String
)
