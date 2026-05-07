package com.example.cittitor2.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.example.cittitor2.data.db.converter.NarrationTypeConverter
import com.example.cittitor2.data.db.entity.BookEntity
import com.example.cittitor2.data.db.entity.BookmarkEntity
import com.example.cittitor2.data.db.entity.ChapterEntity
import com.example.cittitor2.data.db.entity.CharacterEntity
import com.example.cittitor2.data.db.entity.NoteEntity
import com.example.cittitor2.data.db.entity.PageMapEntity
import com.example.cittitor2.data.db.entity.ParagraphEntity
import com.example.cittitor2.data.db.dao.PageMapDao

@Database(
    entities = [
        BookEntity::class,
        BookmarkEntity::class,
        CharacterEntity::class,
        NoteEntity::class,
        ParagraphEntity::class,
        ChapterEntity::class,
        PageMapEntity::class
    ],
    version = 8,
    exportSchema = false
)
@TypeConverters(NarrationTypeConverter::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun paragraphDao(): ParagraphDao
    abstract fun chapterDao(): ChapterDao
    abstract fun pageMapDao(): PageMapDao
    abstract fun characterDao(): CharacterDao
}
