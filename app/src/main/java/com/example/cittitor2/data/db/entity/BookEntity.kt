package com.example.cittitor2.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String,
    val coverImagePath: String?,
    val fileType: String, // "EPUB" o "PDF"
    val internalPath: String,
    val lastReadChapter: Int = 0,
    val lastReadPage: Int = 0,
    val lastReadPageNarrated: Int = 0,
    val dateAdded: Long
)
