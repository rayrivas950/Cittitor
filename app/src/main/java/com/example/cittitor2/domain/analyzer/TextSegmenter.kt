package com.example.cittitor2.domain.analyzer

/**
 * Especialista en fragmentar y estructurar el texto crudo en bloques lógicos.
 * Se encarga de la sintaxis, diálogos y cadencia estructural.
 */
class TextSegmenter {

    companion object {
        private val DIALOGUE_REGEX = Regex("([—\"«][^—\"«»]+[—\"»]?)|([^—\"«»]+)")
        private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!?])\\s+")
        private val WHITESPACE_REGEX = Regex("\\s+")
        
        // Conectores Fuertes: Requieren una pausa más marcada (giro de idea)
        private val STRONG_CONNECTORS = Regex("""\s+(sin embargo|no obstante|por el contrario|en cambio|pero|aunque)\s+""", RegexOption.IGNORE_CASE)
        // Conectores Débiles: Pausa de respiración técnica
        private val WEAK_CONNECTORS = Regex("""\s+(porque|mientras|cuando|si|puesto que|ya que|así que|por lo tanto|donde)\s+""", RegexOption.IGNORE_CASE)
        
        private val CONNECTORS_REGEX = Regex("""\s+(pero|porque|aunque|mientras|cuando|si|puesto que|ya que|sin embargo|no obstante|así que|por lo tanto|donde)\s+""", RegexOption.IGNORE_CASE)
    }

    enum class BlockType {
        NARRATION,
        DIALOGUE,
        INCISE,      // —dijo él—
        PARENTHETICAL // (aclaración)
    }

    enum class PauseWeight {
        SHORT, MEDIUM, LONG, DRAMATIC, BREATH, 
        TENSE // Para incisos y paréntesis que necesitan rapidez
    }

    data class DialogueBlock(
        val text: String, 
        val type: BlockType = BlockType.NARRATION
    )
    
    data class SentenceData(
        val text: String, 
        val pauseWeight: PauseWeight = PauseWeight.LONG,
        val type: BlockType = BlockType.NARRATION
    )

    /**
     * Divide el texto detectando Diálogos, Incisos y Paréntesis.
     */
    fun segmentByDialogues(text: String): List<DialogueBlock> {
        val blocks = mutableListOf<DialogueBlock>()
        
        // Normalización tipográfica de guiones sucios a guion largo (em-dash)
        val normalized = text.replace(Regex("""^[-–]\s*"""), "—")
                             .replace(Regex("""\s+[-–]\s+"""), " — ")
                             .replace(Regex("""\s+[-–](?=[.,;:!?])"""), " —")
                             
        var i = 0
        val chars = normalized.toCharArray()
        var current = StringBuilder()

        while (i < chars.size) {
            val c = chars[i]
            when (c) {
                '—' -> {
                    if (current.isNotEmpty()) {
                        val str = current.toString()
                        if (str.isNotBlank()) blocks.add(DialogueBlock(str, BlockType.NARRATION))
                        current.clear()
                    }
                    current.append(c); i++
                    while (i < chars.size && chars[i] != '—' && chars[i] != '\n') { 
                        current.append(chars[i]); i++ 
                    }
                    
                    val content = current.toString()
                    val isFirstInParagraph = blocks.isEmpty()
                    val prevIsDialogue = blocks.lastOrNull()?.type == BlockType.DIALOGUE
                    
                    // Un bloque con guion es Inciso si NO es el primero y (tiene verbo inquit O el anterior fue diálogo).
                    val hasInciseVerb = isInciseContent(content)
                    val isIncise = !isFirstInParagraph && (hasInciseVerb || prevIsDialogue)
                    
                    blocks.add(DialogueBlock(content, if (isIncise) BlockType.INCISE else BlockType.DIALOGUE))
                }
                '(', '[', '{' -> {
                    if (current.isNotEmpty()) {
                        if (current.toString().isNotBlank()) blocks.add(DialogueBlock(current.toString(), BlockType.NARRATION))
                        current.clear() 
                    }
                    val closing = if (c == '(') ')' else if (c == '[') ']' else '}'
                    current.append(c); i++
                    while (i < chars.size && chars[i] != closing) { current.append(chars[i]); i++ }
                    if (i < chars.size) { current.append(chars[i]); i++ }
                    blocks.add(DialogueBlock(current.toString(), BlockType.PARENTHETICAL))
                }
                '"', '«', '“', '‘' -> {
                    if (current.isNotEmpty()) {
                        if (current.toString().isNotBlank()) blocks.add(DialogueBlock(current.toString(), BlockType.NARRATION))
                        current.clear() 
                    }
                    val closing = when (c) {
                        '«' -> '»'
                        '“' -> '”'
                        '‘' -> '’'
                        else -> c
                    }
                    current.append(c); i++
                    while (i < chars.size && chars[i] != closing) { current.append(chars[i]); i++ }
                    if (i < chars.size) { current.append(chars[i]); i++ }
                    blocks.add(DialogueBlock(current.toString(), BlockType.DIALOGUE))
                }
                else -> {
                    current.append(c)
                    i++
                }
            }
        }
        if (current.toString().isNotBlank()) {
            blocks.add(DialogueBlock(current.toString(), BlockType.NARRATION))
        }
        return blocks
    }

    private fun isInciseContent(content: String): Boolean {
        val lower = content.lowercase()
        val verbs = listOf("dijo", "exclamó", "preguntó", "murmuró", "asintió", "pensó", "repuso", "intervino", "ordenó", "pidió", "suplicó", "advirtió", "señaló", "declaró", "objetó", "gritó", "vociferó", "rugió", "chilló", "espetó", "susurró", "musitó", "balbuceó", "masculló", "farfulló", "ronroneó", "añadió", "continuó", "replicó", "concluyó", "afirmó", "negó", "aseguró", "explicó")
        return verbs.any { lower.contains(it) }
    }

    /**
     * Rompe bloques con inteligencia de conectores y aclaraciones.
     */
    fun segmentAndFuseSentences(block: DialogueBlock): List<SentenceData> {
        val rawSentences = block.text.split(SENTENCE_SPLIT_REGEX).filter { it.isNotBlank() }
        val processed = mutableListOf<SentenceData>()

        rawSentences.forEach { sentence ->
            val clean = sentence.trim()
            val baseWeight = when {
                clean.endsWith("...") -> PauseWeight.DRAMATIC
                clean.endsWith("!") || clean.endsWith("?") -> PauseWeight.DRAMATIC
                clean.endsWith(":") || clean.endsWith(";") -> PauseWeight.MEDIUM
                block.type == BlockType.INCISE || block.type == BlockType.PARENTHETICAL -> PauseWeight.TENSE
                else -> PauseWeight.LONG
            }
            
            val words = clean.split(WHITESPACE_REGEX).filter { it.isNotBlank() }
            if (words.size > 18) {
                processed.addAll(splitByBreathsAdvanced(clean, block.type))
            } else {
                processed.add(SentenceData(clean, baseWeight, block.type))
            }
        }
        return fuseShortSegmentsEnhanced(processed)
    }

    private fun splitByBreathsAdvanced(sentence: String, type: BlockType): List<SentenceData> {
        val words = sentence.split(WHITESPACE_REGEX).filter { it.isNotBlank() }
        // Umbral de fluidez: 22 palabras. Menos de eso, Piper lo gestiona bien solo.
        if (words.size <= 22) return listOf(SentenceData(sentence, PauseWeight.LONG, type))

        var bestSplit: Pair<List<SentenceData>, Boolean>? = null

        // 1. Prioridad Máxima: Conectores Fuertes (pero, aunque...)
        STRONG_CONNECTORS.find(sentence)?.let { match ->
            val leftPart = sentence.substring(0, match.range.first).trim()
            val leftWords = leftPart.split(WHITESPACE_REGEX).filter { it.isNotBlank() }.size
            
            // Solo cortar si el bloque de la izquierda es sustancial (> 10 palabras)
            if (leftWords >= 10 && (words.size - leftWords) >= 8) {
                val right = "${match.value.trim()} ${sentence.substring(match.range.last).trim()}"
                bestSplit = listOf(
                    SentenceData(leftPart, PauseWeight.MEDIUM, type),
                    SentenceData(right, PauseWeight.LONG, type)
                ) to true
            }
        }

        // 2. Prioridad Media: Comas Estructurales
        if (bestSplit == null && sentence.contains(",")) {
            val commaMatches = Regex(",").findAll(sentence).toList()
            val center = sentence.length / 2
            // Buscamos una coma que deje al menos 10 palabras a cada lado para mantener el flujo
            val validCommas = commaMatches.filter { match ->
                val left = sentence.substring(0, match.range.first).trim().split(WHITESPACE_REGEX).size
                left >= 10 && (words.size - left) >= 8
            }
            
            val bestComma = validCommas.minByOrNull { Math.abs(it.range.first - center) }
            
            bestComma?.let { match ->
                val left = sentence.substring(0, match.range.first + 1).trim()
                val right = sentence.substring(match.range.last).trim()
                val weight = if (right.split(WHITESPACE_REGEX).size < 8) PauseWeight.TENSE else PauseWeight.SHORT
                bestSplit = listOf(
                    SentenceData(left, weight, type),
                    SentenceData(right, PauseWeight.LONG, type)
                ) to true
            }
        }

        // 3. Prioridad Baja: Conectores Relacionales (Último recurso para frases > 25 palabras)
        if (bestSplit == null && words.size > 25) {
            val RELATIONAL_CONNECTORS = Regex("""\s+(y|o|u|e|con|de|en|por|para)\s+""", RegexOption.IGNORE_CASE)
            val matches = RELATIONAL_CONNECTORS.findAll(sentence).toList()
            val center = sentence.length / 2
            
            // Margen muy estricto para preposiciones: solo en el centro exacto (45%-55%)
            val bestMatch = matches.filter { match ->
                val pos = match.range.first.toFloat() / sentence.length
                pos in 0.40f..0.60f
            }.minByOrNull { Math.abs(it.range.first - center) }
            
            bestMatch?.let { match ->
                val left = sentence.substring(0, match.range.first).trim()
                val right = "${match.value.trim()} ${sentence.substring(match.range.last).trim()}"
                bestSplit = listOf(
                    SentenceData(left, PauseWeight.TENSE, type),
                    SentenceData(right, PauseWeight.LONG, type)
                ) to true
            }
        }

        return if (bestSplit != null) {
            val (segments, _) = bestSplit!!
            val first = segments[0]
            val second = segments[1]
            
            val finalResult = mutableListOf<SentenceData>()
            
            // Solo recursión si el tramo es excesivamente largo (> 25)
            if (first.text.split(WHITESPACE_REGEX).size > 25 && first.text != sentence) {
                finalResult.addAll(splitByBreathsAdvanced(first.text, type).map { it.copy(pauseWeight = first.pauseWeight) })
            } else {
                finalResult.add(first)
            }
            
            if (second.text.split(WHITESPACE_REGEX).size > 25 && second.text != sentence) {
                finalResult.addAll(splitByBreathsAdvanced(second.text, type))
            } else {
                finalResult.add(second)
            }
            
            finalResult
        } else {
            listOf(SentenceData(sentence, PauseWeight.LONG, type))
        }
    }

    private fun fuseShortSegmentsEnhanced(input: List<SentenceData>): List<SentenceData> {
        if (input.size <= 1) return input
        val output = mutableListOf<SentenceData>()
        var currentBuffer = ""
        var lastWeight = PauseWeight.LONG
        var lastType = BlockType.NARRATION

        input.forEach { data ->
            if (currentBuffer.isEmpty()) {
                currentBuffer = data.text
                lastWeight = data.pauseWeight
                lastType = data.type
            } else {
                val currentWords = currentBuffer.split(WHITESPACE_REGEX).filter { it.isNotBlank() }.size
                val nextWords = data.text.split(WHITESPACE_REGEX).filter { it.isNotBlank() }.size
                
                // Fusionar si el bloque acumulado es corto (< 12 palabras) 
                // Y la suma no excede nuestro límite de fluidez (22 palabras)
                // Y NO es una pausa dramática o un cambio de tipo de bloque
                if (currentWords < 12 && (currentWords + nextWords) <= 22 && 
                    lastWeight != PauseWeight.DRAMATIC && lastType == data.type) {
                    currentBuffer = "$currentBuffer ${data.text}"
                    lastWeight = data.pauseWeight
                } else {
                    output.add(SentenceData(currentBuffer, lastWeight, lastType))
                    currentBuffer = data.text
                    lastWeight = data.pauseWeight
                    lastType = data.type
                }
            }
        }
        if (currentBuffer.isNotBlank()) output.add(SentenceData(currentBuffer, lastWeight, lastType))
        return output
    }
    /**
     * Limpia artefactos y asegura puntuación para un TTS fluido.
     */
    fun sanitizeForTts(text: String): String {
        var clean = text.trim()
        if (clean.endsWith("—") || clean.endsWith("-")) {
            clean = clean.substring(0, clean.length - 1).trim()
        }
        if (clean.isNotEmpty() && !isPunctuation(clean.last())) {
            clean = "$clean."
        }
        return clean
    }

    private fun isPunctuation(c: Char): Boolean = 
        c == '.' || c == '!' || c == '?' || c == ',' || c == ';' || c == ':' || c == '…'
}
