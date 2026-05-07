package com.example.cittitor2.domain.analyzer

import com.example.cittitor2.data.db.model.NarrationInstruction
import com.example.cittitor2.data.db.model.NarrationSegment

/**
 * Orquestador del análisis de narración. 
 * Delega la segmentación al TextSegmenter, la limpieza al LexicalSanitizer 
 * y la interpretación final al ProsodyDirector.
 */
class NarrationAnalyzer(
    commonWords: Set<String>,
    ambientDetector: AmbientDetector? = null,
    phoneticProvider: PhoneticProvider? = null
) {
    private val segmenter = TextSegmenter()
    private val director = ProsodyDirector(commonWords, ambientDetector)
    private val sanitizer = LexicalSanitizer(phoneticProvider)

    companion object {
        private val HTML_TAG_REGEX = Regex("<[^>]*>")
    }

    fun analyze(htmlContent: String): NarrationInstruction {
        val rawText = cleanHtml(htmlContent)
        if (rawText.isBlank()) return NarrationInstruction(emptyList())

        // 1. Estandarización léxica (Abreviaturas, Números, Homógrafos)
        // El texto resultante es "limpio" pero mantiene ortografía natural para detección.
        val standardizedText = sanitizer.standardize(rawText)

        // 2. Fragmentación Estructural (Bloques de Diálogo, Incisos, Paréntesis)
        val blocks = segmenter.segmentByDialogues(standardizedText)
        val finalSegments = mutableListOf<NarrationSegment>()

        blocks.forEachIndexed { i, block ->
            val nextRawContext = blocks.getOrNull(i + 1)?.text ?: ""
            
            // 4. Segmentación de frases y microritmos
            val sentences = segmenter.segmentAndFuseSentences(block)

            sentences.forEachIndexed { j, sentenceData ->
                val isLastInParagraph = (i == blocks.lastIndex && j == sentences.lastIndex)
                
                // 5. Transformación Fonética para el TTS
                // A. Diccionario de nombres específicos (ej. "Jaskier" -> "Yaskier")
                val dictText = sanitizer.phoneticSubstitution(sentenceData.text)
                
                // B. Reglas de patrones globales (ej. "ger" -> "guer", "tt" -> "t-t")
                // Se aplican sobre el resultado del diccionario para actuar como capa final.
                val ruleText = PhoneticRules.apply(dictText)
                
                // C. Limpieza final para el motor
                val ttsText = segmenter.sanitizeForTts(ruleText)

                // 5. Fusión de Prosodia y Ambiente
                // El director recibe el texto natural para detección interna y el ttsText para el resultado
                val segment = director.resolveFinalProsody(
                    text = sentenceData.text,
                    sanitizedText = ttsText,
                    blockType = sentenceData.type,
                    pauseWeight = sentenceData.pauseWeight,
                    nextContext = nextRawContext,
                    isLastInParagraph = isLastInParagraph
                )

                // 5. Aplicar transiciones dramáticas entre bloques
                director.applyDramaticPacing(
                    finalSegments, 
                    segment.characterName, 
                    sentenceData.type == TextSegmenter.BlockType.DIALOGUE,
                    segment.ambientType, 
                    j == 0
                )
                
                if (finalSegments.isEmpty() || finalSegments.last().text != segment.text) {
                    finalSegments.add(segment)
                }
            }
        }
        return NarrationInstruction(finalSegments)
    }

    private fun cleanHtml(html: String): String = 
        html.replace(HTML_TAG_REGEX, "")
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .trim()
}
