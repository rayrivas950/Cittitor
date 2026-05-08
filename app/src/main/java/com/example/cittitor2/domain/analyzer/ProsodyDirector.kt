package com.example.cittitor2.domain.analyzer

import com.example.cittitor2.data.db.model.NarrationEmotion
import com.example.cittitor2.data.db.model.NarrationSegment
import com.example.cittitor2.data.db.model.AmbientType
import com.example.cittitor2.data.db.model.SuggestedGender
import kotlin.math.abs

/**
 * El Cerebro de Fusión. 
 * Reconcilia el ritmo del segmentador, la emoción semántica y el entorno acústico.
 */
class ProsodyDirector(
    private val commonWords: Set<String>,
    private val ambientDetector: AmbientDetector? = null
) {
    // ESTADO PERSISTENTE (Memoria Narrativa)
    private var lastSpeaker: String? = null
    private val activeSpeakers = mutableListOf<String>() 
    private var lastEmotion = NarrationEmotion.NEUTRAL
    private var emotionInertia = 0.0f 

    companion object {
        private val PROPER_NOUN_REGEX = Regex("""\b[A-ZÁÉÍÓÚÑ][a-záéíóúñ]+\b""")
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val NON_WORD_REGEX = Regex("\\W+")
        
        private val NAME_BLACKLIST = setOf(
            "Había", "Tenía", "Pero", "Entonces", "Cuando", "Mientras", "Sus", "Dijo", 
            "Eran", "Estaba", "Ellos", "Ella", "Este", "Esta", "Ese", "Esa", "Aquel", 
            "Como", "Donde", "Desde", "Hasta", "Para", "Por", "Solo", "Sólo",
            "Tenían", "Era", "Fueron", "Vio", "Miró", "Susurró", "Gritó", "Dio",
            "Aquello", "Todo", "Todos", "Muchas", "Muchos", "Habían",
            "El", "La", "Los", "Las", "Un", "Una", "Unos", "Unas", "Y", "O", "Ni", 
            "Que", "Si", "No", "Sí", "Con", "De", "A", "Al", "Del", "Su", "Mi", 
            "Tu", "Te", "Se", "Me", "Nos", "Le", "Les", "Lo"
        )
        
        private val MALE_PRONOUNS = setOf("él", "el", "muchacho", "anciano", "hombre", "niño", "padre", "hermano", "señor", "rey")
        private val FEMALE_PRONOUNS = setOf("ella", "la", "muchacha", "anciana", "mujer", "niña", "madre", "hermana", "señora", "reina")
    }

    private val shoutKeywords = listOf("gritó", "exclamó", "vociferó", "rugió", "bramó", "chilló", "espetó")
    private val whisperKeywords = listOf("susurró", "murmuró", "siseó", "chistó", "musitó", "balbuceó", "masculló", "farfulló", "ronroneó")
    private val thoughtKeywords = listOf("pensó", "reflexionó", "meditó", "creyó")
    private val laughKeywords = listOf("rió", "carcajeó", "bromeó", "sonrió", "divertido")
    private val sadKeywords = listOf("sollozó", "lloró", "triste", "apenado", "lamentó")
    private val angryKeywords = listOf("enfureció", "gruñó", "molesto", "furioso", "rabia")
    private val doubtKeywords = listOf("dudó", "vaciló", "titubeó", "quizás", "tal vez")
    private val gaspKeywords = listOf("jadeó", "jadeante", "jadeo", "ahogó", "sorprendido")
    private val sighKeywords = listOf("suspiró", "exhaló", "cansado", "resignado")
    
    private val sarcasmKeywords = listOf("claro", "seguro", "maravilloso", "perfecto", "genial", "increíble", "gracias")
    private val performativeKeywords = listOf("lentamente", "pausado", "tenso", "temor", "asustado", "miedo", "oscuro", "tembló", "frío", "cuidadosa", "prometió", "aceptó", "rechazó", "denegó", "bendijo", "maldecía", "agradeció", "ordenó", "pidió", "suplicó", "advirtió", "mintió", "interrumpió", "asintió")
    private val inquitKeywords = listOf("dijo", "contestó", "respondió", "preguntó", "exclamó", "añadió", "comentó", "gritó", "susurró", "repuso", "continuó", "replicó", "intervino", "concluyó", "recitó", "afirmó", "negó", "aseguró", "explicó", "advirtió", "señaló", "declaró", "objetó")

    // MAPEO DE INTENSIDADES BASE POR AMBIENTE
    private val ambientIntensities = mapOf(
        AmbientType.STORM to 0.90f,
        AmbientType.TAVERN to 0.75f,
        AmbientType.CAVE_ECHO to 0.45f,
        AmbientType.NATURE to 0.50f,
        AmbientType.SMALL_ROOM to 0.40f,
        AmbientType.OPEN_AIR to 0.55f,
        AmbientType.SILENCE to 0.25f
    )

    /**
     * FUNCIÓN MAESTRA: Reconcilia todos los parámetros para obtener el segmento final.
     */
    fun resolveFinalProsody(
        text: String,
        sanitizedText: String,
        blockType: TextSegmenter.BlockType,
        pauseWeight: TextSegmenter.PauseWeight,
        nextContext: String,
        isLastInParagraph: Boolean
    ): NarrationSegment {
        
        // 1. Detección Interna (Emoción y Personaje)
        val isDialogue = blockType == TextSegmenter.BlockType.DIALOGUE
        var emotionResult = detectEmotionAndSpeed(text, nextContext, isDialogue)
        
        // --- DETECCIÓN DE GÉNERO (Inquit Analysis) ---
        val genderSug = if (isDialogue) inferGenderFromContext(nextContext) else SuggestedGender.UNKNOWN

        // --- DETECCIÓN DE SARCASMO ---
        val potentialSarcasm = isDialogue && 
            (lastEmotion == NarrationEmotion.ANGRY || lastEmotion == NarrationEmotion.SAD) &&
            sarcasmKeywords.any { text.lowercase().contains(it) }
        
        if (potentialSarcasm) {
            emotionResult = emotionResult.copy(emotion = NarrationEmotion.DOUBT, speed = 0.94f)
        }

        // --- MEMORIA EMOCIONAL (Inercia) ---
        if (emotionResult.emotion == NarrationEmotion.NEUTRAL && emotionInertia > 0.1f) {
            val inheritedSpeed = 1.0f + (emotionResult.speed - 1.0f) * 0.3f
            emotionResult = emotionResult.copy(emotion = lastEmotion, speed = inheritedSpeed)
            emotionInertia *= 0.5f 
        } else {
            emotionInertia = if (emotionResult.emotion != NarrationEmotion.NEUTRAL) 0.8f else 0.0f
        }

        // --- MEMORIA DE PERSONAJES ---
        var character = if (isDialogue) detectCharacter(nextContext) else null
        if (isDialogue && character == null) {
            character = if (activeSpeakers.size == 2) {
                // Ping-Pong de memoria: Alternamos estrictamente entre los 2 hablantes
                activeSpeakers.firstOrNull { it != lastSpeaker }
            } else if (activeSpeakers.size > 2) {
                // Fallback si hay múltiples, asumimos que sigue hablando o usamos el último conocido distinto
                activeSpeakers.firstOrNull { it != lastSpeaker } ?: lastSpeaker
            } else {
                lastSpeaker
            }
        }
        
        character?.let { 
            lastSpeaker = it
            if (!activeSpeakers.contains(it)) {
                activeSpeakers.add(0, it)
                if (activeSpeakers.size > 3) activeSpeakers.removeAt(3)
            }
        }

        // 2. Cálculo de Velocidad y Claridad
        val speedBoost = when(blockType) {
            TextSegmenter.BlockType.INCISE -> 1.08f
            TextSegmenter.BlockType.PARENTHETICAL -> 1.15f
            else -> 1.0f
        }
        
        var clarityFactor = 1.0f
        if (text.endsWith(".") || text.endsWith("?") || text.endsWith("!")) {
            clarityFactor *= 0.94f // Frenado pre-pausal
        }
        clarityFactor *= calculateClarityFactor(text)

        val ambientResult = ambientDetector?.detect(text)
        val baseSpeed = refineSpeed(sanitizedText, emotionResult.speed * speedBoost * clarityFactor, isDialogue, ambientResult)

        // 3. Reconciliación de Pausas
        val basePauseMs = mapWeightToMs(pauseWeight, isLastInParagraph).toFloat()
        val emotionPauseMod = when(emotionResult.emotion) {
            NarrationEmotion.SHOUT -> 0.7f
            NarrationEmotion.SUSPENSE -> 1.4f
            NarrationEmotion.WHISPER -> 1.25f
            NarrationEmotion.SAD, NarrationEmotion.SIGH -> 1.3f
            NarrationEmotion.ANGRY -> 0.9f
            NarrationEmotion.THOUGHT -> 1.1f
            else -> 1.0f
        }
        
        val jitterFactor = if (isDialogue) 0.25f else 0.12f
        val jitter = (basePauseMs * jitterFactor * (Math.random() - 0.5)).toInt()
        val finalPause = (basePauseMs * emotionPauseMod + jitter).toInt().coerceAtLeast(40)

        lastEmotion = emotionResult.emotion

        // --- MOTOR DE FUSIÓN DE PESOS (Énfasis Inteligente) ---
        val ambientIntensity = ambientIntensities[ambientResult?.type] ?: 0.5f
        val emotionIntensity = getBaseIntensityForEmotion(emotionResult.emotion)
        
        // Fórmula de Fusión: FI = E + A * (1 - E) * 0.4
        var finalIntensity = emotionIntensity + (ambientIntensity * (1f - emotionIntensity) * 0.4f)

        // Bonificación por repetición y mayúsculas
        val repetitionFactor = calculateRepetitionEmphasis(text)
        if (text.length > 5 && text.all { it.isUpperCase() || !it.isLetter() }) {
             finalIntensity = (finalIntensity + 0.3f).coerceAtLeast(0.95f)
        }
        
        finalIntensity *= repetitionFactor
        if (potentialSarcasm) finalIntensity *= 0.8f

        // 4. Construcción Final
        return buildSegment(
            text = sanitizedText,
            emotion = emotionResult.emotion,
            speed = baseSpeed,
            pause = finalPause,
            character = character,
            ambient = ambientResult?.type,
            intensity = finalIntensity.coerceIn(0.1f, 1.0f),
            gender = genderSug
        )
    }

    private fun getBaseIntensityForEmotion(emotion: NarrationEmotion): Float {
        return when(emotion) {
            NarrationEmotion.SHOUT -> 1.0f
            NarrationEmotion.ANGRY, NarrationEmotion.GASP -> 1.0f
            NarrationEmotion.SUSPENSE -> 1.0f
            NarrationEmotion.HAPPY, NarrationEmotion.LAUGH -> 1.0f
            NarrationEmotion.NEUTRAL -> 1.0f
            NarrationEmotion.DOUBT -> 0.90f
            NarrationEmotion.THOUGHT -> 0.70f
            NarrationEmotion.SAD, NarrationEmotion.SIGH, NarrationEmotion.WHISPER -> 0.50f
            else -> 1.0f
        }
    }

    /**
     * Calcula un factor de frenado para mejorar la claridad en palabras largas, números y acrónimos.
     */
    private fun calculateClarityFactor(text: String): Float {
        var factor = 1.0f
        val words = text.split(WHITESPACE_REGEX).filter { it.isNotBlank() }
        if (words.isEmpty()) return 1.0f

        // 1. Complejidad Léxica: Penalizamos palabras muy largas (> 9 chars)
        val longWordsCount = words.count { it.length > 10 } // Umbral más alto (10 en vez de 9)
        if (longWordsCount > 0) {
            factor *= (1.0f - (longWordsCount * 0.01f)) // Solo -1% de penalización (antes -2.5%)
        }

        // 2. Números y Acrónimos: Requieren una dicción más lenta
        val hasNumbers = text.any { it.isDigit() }
        val hasAcronyms = words.any { it.length > 1 && it.all { char -> char.isUpperCase() } }

        if (hasNumbers) factor *= 0.95f // -5% si hay cifras
        if (hasAcronyms) factor *= 0.96f // -4% si hay siglas (ej: NASA)

        return factor.coerceAtLeast(0.85f) // No permitimos que baje de un límite razonable
    }

    private fun inferGenderFromContext(context: String): SuggestedGender {
        val lower = context.lowercase()
        val words = lower.split(NON_WORD_REGEX).filter { it.isNotBlank() }
        for (word in words) {
            if (MALE_PRONOUNS.contains(word)) return SuggestedGender.MALE
            if (FEMALE_PRONOUNS.contains(word)) return SuggestedGender.FEMALE
        }
        return SuggestedGender.UNKNOWN
    }

    private fun calculateRepetitionEmphasis(text: String): Float {
        val words = text.lowercase().split(NON_WORD_REGEX).filter { it.isNotBlank() }
        if (words.size >= 2) {
            for (i in 0 until words.size - 1) {
                if (words[i] == words[i+1] && words[i].length > 1) return 1.35f
            }
        }
        return 1.0f
    }

    private fun mapWeightToMs(weight: TextSegmenter.PauseWeight, isLast: Boolean): Int {
        if (isLast) return 500
        return when (weight) {
            TextSegmenter.PauseWeight.DRAMATIC -> 600
            TextSegmenter.PauseWeight.LONG -> 400
            TextSegmenter.PauseWeight.MEDIUM -> 250
            TextSegmenter.PauseWeight.SHORT -> 140
            TextSegmenter.PauseWeight.BREATH -> 100
            TextSegmenter.PauseWeight.TENSE -> 70
        }
    }

    private fun detectEmotionAndSpeed(text: String, nextContext: String, isDialogue: Boolean): EmotionResult {
        var emotion = NarrationEmotion.NEUTRAL
        var speed = 1.0f
        val nextLower = nextContext.lowercase()
        val textLower = text.lowercase()

        when {
            shoutKeywords.any { nextLower.contains(it) } || text.contains("!!") || text.contains("!?") -> { emotion = NarrationEmotion.SHOUT; speed = 1.15f }
            angryKeywords.any { nextLower.contains(it) } -> { emotion = NarrationEmotion.ANGRY; speed = 1.05f }
            whisperKeywords.any { nextLower.contains(it) } -> { emotion = NarrationEmotion.WHISPER; speed = 0.85f }
            thoughtKeywords.any { nextLower.contains(it) } -> { emotion = NarrationEmotion.THOUGHT; speed = 0.95f }
            sighKeywords.any { nextLower.contains(it) } -> { emotion = NarrationEmotion.SIGH; speed = 0.88f }
            laughKeywords.any { nextLower.contains(it) || textLower.contains(it) } -> { emotion = NarrationEmotion.HAPPY; speed = 1.02f }
            sadKeywords.any { nextLower.contains(it) || textLower.contains(it) } -> { emotion = NarrationEmotion.SAD; speed = 0.88f }
            gaspKeywords.any { nextLower.contains(it) || textLower.contains(it) } -> { emotion = NarrationEmotion.GASP; speed = 1.05f }
            doubtKeywords.any { nextLower.contains(it) || textLower.contains(it) } || text.contains("...") || text.contains("…") -> { emotion = NarrationEmotion.DOUBT; speed = 0.82f }
            performativeKeywords.any { nextLower.contains(it) || textLower.contains(it) } -> { emotion = NarrationEmotion.SUSPENSE; speed = 0.90f }
            text.contains("?") -> { speed = 0.95f }
        }
        return EmotionResult(emotion, speed)
    }

    private fun detectCharacter(context: String): String? {
        val hasInquit = inquitKeywords.any { context.lowercase().contains(it) }
        
        // 1. Inferencia tradicional por Verbo Dicendi (Inquit)
        if (hasInquit) {
            PROPER_NOUN_REGEX.findAll(context).forEach { match ->
                val candidate = match.value.trim()
                if (!NAME_BLACKLIST.contains(candidate) && !commonWords.contains(candidate.lowercase())) {
                    return candidate
                }
            }
        }
        
        // 2. Inferencia por Action Tag (El personaje realiza una acción inmediatamente después de hablar)
        // Buscamos si el contexto empieza con un sustantivo propio (ej: "—Geralt suspiró.")
        val firstWordMatch = Regex("""^\s*—?\s*([A-ZÁÉÍÓÚÑ][a-záéíóúñ]+)\b""").find(context)
        if (firstWordMatch != null) {
            val candidate = firstWordMatch.groupValues[1].trim()
            if (!NAME_BLACKLIST.contains(candidate) && !commonWords.contains(candidate.lowercase())) {
                return candidate
            }
        }
        
        return null
    }

    fun applyDramaticPacing(segments: MutableList<NarrationSegment>, currentCharacter: String?, isDialogue: Boolean, currentAmbient: AmbientType?, isFirstInBlock: Boolean) {
        val last = segments.lastOrNull() ?: return
        if (!isFirstInBlock) return
        var extra = 0
        if (last.characterName != currentCharacter && currentCharacter != null && last.characterName != null) extra = 450
        else if (last.characterName != null && !isDialogue) extra = 350
        if (extra > 0) segments[segments.size - 1] = last.copy(pauseAfterMs = last.pauseAfterMs + extra)
    }

    fun refineSpeed(text: String, baseSpeed: Float, isDialogue: Boolean, ambient: AmbientDetector.AmbientResult?): Float {
        val words = text.split(WHITESPACE_REGEX).filter { it.isNotBlank() }
        if (words.size < 5) return 1.0f 
        var speed = baseSpeed
        if (speed == 1.0f && !isDialogue && text.length > 20) {
            val commonRatio = words.count { it.lowercase() in commonWords }.toFloat() / words.size
            speed = if (commonRatio > 0.8f) 1.08f else if (commonRatio < 0.4f) 0.92f else 1.0f
        }
        ambient?.let { speed *= it.speedFactor }
        return speed.coerceIn(0.75f, 1.15f)
    }

    private fun buildSegment(text: String, emotion: NarrationEmotion, speed: Float, pause: Int, character: String?, ambient: AmbientType?, intensity: Float, gender: SuggestedGender): NarrationSegment {
        val finalEmotion = if (text.split(WHITESPACE_REGEX).filter { it.isNotBlank() }.size < 4) NarrationEmotion.NEUTRAL else emotion
        return NarrationSegment(
            text = text,
            characterId = null,
            characterName = character,
            emotion = finalEmotion,
            ambientType = ambient,
            intensity = intensity,
            speedOverride = speed * 0.85f,
            pauseBeforeMs = 0,
            pauseAfterMs = pause,
            suggestedGender = gender
        )
    }

    data class EmotionResult(val emotion: NarrationEmotion, val speed: Float)
}
