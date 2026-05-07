package com.example.cittitor2.domain.analyzer

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.InputStreamReader

/**
 * Proveedor dinámico de pronunciaciones fonéticas.
 * Carga el léxico desde assets/phonetic_lexicon.json y lo mantiene en memoria.
 */
class PhoneticProvider(context: Context? = null) {
    
    companion object {
        @Volatile
        private var cachedEntries: List<Pair<String, String>>? = null
        private var cachedMap: Map<String, String>? = null
        private var masterRegex: Regex? = null

        /**
         * Inicializa desde Context (Android)
         */
        private fun initialize(context: Context) {
            if (cachedEntries != null) return
            
            synchronized(this) {
                if (cachedEntries != null) return
                
                try {
                    val assetManager = context.assets
                    val inputStream = assetManager.open("phonetic_lexicon.json")
                    val reader = InputStreamReader(inputStream)
                    
                    val type = object : TypeToken<Map<String, String>>() {}.type
                    val rawMap: Map<String, String> = Gson().fromJson(reader, type)
                    
                    logDebug("PhoneticProvider", "Léxico cargado con ${rawMap.size} entradas")
                    setup(rawMap)
                        
                } catch (e: Exception) {
                    logError("PhoneticProvider", "Error cargando léxico", e)
                    cachedMap = emptyMap()
                    cachedEntries = emptyList()
                    masterRegex = null
                }
            }
        }

        /**
         * Inicializa manualmente (Desktop/Test)
         */
        fun initializeManual(rawMap: Map<String, String>) {
            synchronized(this) {
                setup(rawMap)
            }
        }

        private fun setup(rawMap: Map<String, String>) {
            cachedMap = rawMap
            val sortedKeys = rawMap.keys.sortedByDescending { it.length }
            cachedEntries = sortedKeys.map { it to (rawMap[it] ?: "") }
            
            if (sortedKeys.isNotEmpty()) {
                val pattern = sortedKeys.joinToString("|") { Regex.escape(it) }
                masterRegex = Regex("\\b($pattern)\\b", RegexOption.IGNORE_CASE)
                logDebug("PhoneticProvider", "Master Regex compilado con éxito")
            }
        }

        private fun logDebug(tag: String, msg: String) {
            println("[$tag] DEBUG: $msg")
        }

        private fun logError(tag: String, msg: String, e: Exception) {
            println("[$tag] ERROR: $msg - ${e.message}")
        }
    }

    init {
        context?.let { initialize(it) }
    }

    fun getMasterRegex(): Regex? = masterRegex

    fun getPhoneticSubstitution(word: String): String? {
        val map = cachedMap ?: return null
        return map[word] ?: map[word.lowercase()]
    }
}
