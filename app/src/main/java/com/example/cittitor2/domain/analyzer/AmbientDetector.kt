package com.example.cittitor2.domain.analyzer

import android.content.Context
import com.example.cittitor2.data.db.model.AmbientType
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.Locale

/**
 * Módulo independiente para la detección de contextos ambientales.
 * Optimizado v1.2: Soporte para modificadores de pausa y persistencia por capítulos.
 */
class AmbientDetector(context: Context? = null) {

    /**
     * Resultado de un análisis ambiental.
     */
    data class AmbientResult(
        val type: AmbientType,
        val confidence: Float,
        val speedFactor: Float,
        val reverb: Float,
        val pauseModifier: Float
    )

    private data class AmbientRule(
        val type: AmbientType,
        val keywords: List<String>,
        val prepositions: List<String>,
        val phrases: List<String>,
        val blacklist: List<String>,
        val reverb: Float,
        val speedFactor: Float,
        val pauseModifier: Float,
        val persistence: Int
    )

    companion object {
        private val rules = mutableMapOf<AmbientType, AmbientRule>()
        @Volatile
        private var rulesLoaded = false

        private fun initialize(context: Context) {
            if (rulesLoaded) return
            synchronized(this) {
                if (rulesLoaded) return
                try {
                    val jsonString = context.assets.open("tts/ambient_rules.json").use { 
                        it.bufferedReader().readText() 
                    }
                    initializeManual(jsonString)
                } catch (e: Exception) {
                    logError("AmbientDetector", "Fallo al cargar reglas v1.2", e)
                }
            }
        }

        /**
         * Permite inicializar sin Context (Escritorio)
         */
        fun initializeManual(jsonString: String) {
            synchronized(this) {
                try {
                    val type = object : TypeToken<Map<String, Any>>() {}.type
                    val json: Map<String, Any> = Gson().fromJson(jsonString, type)
                    val envs = (json["environments"] as? Map<String, Map<String, Any>>) ?: emptyMap()
                    
                    for ((key, obj) in envs) {
                        val typeEnum = AmbientType.valueOf(key)
                        
                        rules[typeEnum] = AmbientRule(
                            type = typeEnum,
                            keywords = (obj["keywords"] as? List<String>) ?: emptyList(),
                            prepositions = (obj["prepositions"] as? List<String>) ?: emptyList(),
                            phrases = (obj["phrases"] as? List<String>) ?: emptyList(),
                            blacklist = (obj["blacklist_words"] as? List<String>) ?: emptyList(),
                            reverb = (obj["reverb"] as? Double)?.toFloat() ?: 0.0f,
                            speedFactor = (obj["speed_factor"] as? Double)?.toFloat() ?: 1.0f,
                            pauseModifier = (obj["pause_modifier"] as? Double)?.toFloat() ?: 1.0f,
                            persistence = (obj["persistence_segments"] as? Double)?.toInt() ?: 3
                        )
                    }
                    rulesLoaded = true
                    logDebug("AmbientDetector", "Reglas ambientales cargadas: ${rules.size}")
                } catch (e: Exception) {
                    logError("AmbientDetector", "Error en parsing manual de reglas", e)
                }
            }
        }

        private fun logDebug(tag: String, msg: String) {
            println("[$tag] $msg")
        }

        private fun logError(tag: String, msg: String, e: Exception) {
            println("[$tag] ERROR: $msg - ${e.message}")
        }
    }

    // --- ESTADO INTERNO ---
    private var currentAmbient: AmbientType? = null
    private var remainingPersistence: Int = 0
    private var lastResult: AmbientResult? = null

    init {
        context?.let { initialize(it) }
    }

    /**
     * Analiza el texto actual para ver si estamos en un ambiente específico.
     * Soporta herencia de atmósfera (Persistencia).
     */
    fun detect(text: String): AmbientResult? {
        val lowerText = text.lowercase(Locale.getDefault())
        var detectedType: AmbientType? = null
        var confidence = 0.0f

        // 1. NIVEL MÁXIMO: Frases literales
        for (rule in rules.values) {
            if (rule.phrases.any { lowerText.contains(it) }) {
                detectedType = rule.type
                confidence = 1.0f
                break
            }
        }

        // 2. NIVEL MEDIO: Preposición + Palabra clave
        if (detectedType == null) {
            for (rule in rules.values) {
                val match = rule.prepositions.any { prep -> 
                    rule.keywords.any { kw -> lowerText.contains(Regex("$prep\\s+.*$kw")) }
                }
                if (match && !isBlacklisted(rule, lowerText)) {
                    detectedType = rule.type
                    confidence = 0.9f
                    break
                }
            }
        }

        // 3. NIVEL BAJO: Palabra suelta
        if (detectedType == null && text.length > 30) {
            for (rule in rules.values) {
                if (rule.keywords.any { lowerText.contains(it) } && !isBlacklisted(rule, lowerText)) {
                    detectedType = rule.type
                    confidence = 0.7f
                    break
                }
            }
        }

        // --- GESTIÓN DE LA PERSISTENCIA ---
        if (detectedType != null) {
            currentAmbient = detectedType
            remainingPersistence = rules[detectedType]?.persistence ?: 3
        } else if (remainingPersistence > 0) {
            detectedType = currentAmbient
            remainingPersistence--
            confidence = 0.5f
            if (remainingPersistence <= 0) currentAmbient = null
        }

        return detectedType?.let { type ->
            val rule = rules[type]!!
            val result = AmbientResult(type, confidence, rule.speedFactor, rule.reverb, rule.pauseModifier)
            lastResult = result
            result
        }
    }

    fun getLastResult(): AmbientResult? = lastResult

    fun reset() {
        currentAmbient = null
        remainingPersistence = 0
        lastResult = null
    }

    private fun isBlacklisted(rule: AmbientRule, text: String): Boolean {
        return rule.blacklist.any { text.contains(it) }
    }
}
