package com.example.cittitor2.data.db.converter

import androidx.room.TypeConverter
import com.example.cittitor2.data.db.model.NarrationInstruction
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Convertidor para permitir que Room almacene NarrationInstruction como un String JSON.
 */
class NarrationTypeConverter {
    private val gson = Gson()

    @TypeConverter
    fun fromNarrationInstruction(instruction: NarrationInstruction?): String? {
        return instruction?.let { gson.toJson(it) }
    }

    @TypeConverter
    fun toNarrationInstruction(json: String?): NarrationInstruction? {
        if (json.isNullOrEmpty()) return null
        val type = object : TypeToken<NarrationInstruction>() {}.type
        return gson.fromJson(json, type)
    }
}
