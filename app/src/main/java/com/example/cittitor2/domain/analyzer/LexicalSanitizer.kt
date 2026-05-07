package com.example.cittitor2.domain.analyzer

/**
 * Especialista en normalización y corrección de pronunciación.
 * Maneja homógrafos (solo/sólo), transcripciones fonéticas y normalización numérica.
 */
class LexicalSanitizer(
    private val phoneticProvider: PhoneticProvider? = null
) {

    companion object {
        private val VERBS_AFTER_ADVERB = setOf(
            "quiero", "puedo", "tengo", "hago", "pienso", "digo", "veo", "voy"
        )

        private val ABBREVIATIONS_MAP = mapOf(
            "Sr\\." to "Señor",
            "Sra\\." to "Señora",
            "Dr\\." to "Doctor",
            "Dra\\." to "Doctora",
            "Prof\\." to "Profesor",
            "Profa\\." to "Profesora",
            "Pág\\." to "página",
            "Cap\\." to "capítulo",
            "EE\\.UU\\." to "Estados Unidos",
            "Atte\\." to "Atentamente",
            "Av\\." to "Avenida",
            "Cía\\." to "Compañía",
            "Admón\\." to "Administración",
            "D\\." to "Don",
            "Dra\\." to "Doña",
            "etc\\." to "etcétera"
        )

        private val UNITS_MAP = mapOf(
            "km" to Pair("kilómetro", "kilómetros"),
            "m" to Pair("metro", "metros"),
            "cm" to Pair("centímetro", "centímetros"),
            "mm" to Pair("milímetro", "milímetros"),
            "kg" to Pair("kilogramo", "kilogramos"),
            "g" to Pair("gramo", "gramos"),
            "l" to Pair("litro", "litros"),
            "in" to Pair("pulgada", "pulgadas"),
            "ft" to Pair("pie", "pies"),
            "lb" to Pair("libra", "libras"),
            "oz" to Pair("onza", "onzas")
        )

        private val UNIDADES = arrayOf("", "un", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve")
        private val DECENAS_10 = arrayOf("diez", "once", "doce", "trece", "catorce", "quince", "dieciséis", "diecisiete", "dieciocho", "diecinueve")
        private val DECENAS = arrayOf("", "", "veinte", "treinta", "cuarenta", "cincuenta", "sesenta", "setenta", "ochenta", "noventa")
        private val CENTENAS = arrayOf("", "ciento", "doscientos", "trescientos", "cuatrocientos", "quinientos", "seiscientos", "setecientos", "ochocientos", "novecientos")
    }

    private val numberRegex = Regex("\\b\\d+\\b")
    private val unitRegex = Regex("(\\d+)\\s*(km|cm|mm|kg|oz|lb|ft|in|m|g|l)\\b", RegexOption.IGNORE_CASE)

    /**
     * Aplica normalizaciones gramaticales y estructurales (unidades, números, abreviaturas, homógrafos).
     * El texto resultante sigue siendo "lenguaje natural", ideal para detección de ambiente y emociones.
     */
    fun standardize(text: String): String {
        var processed = text
        // Normalizar múltiples espacios/tabulaciones/saltos para evitar pausas erráticas en el TTS
        processed = processed.replace(Regex("\\s+"), " ")
        processed = applyUnitsNormalization(processed)
        processed = normalizeNumbers(processed)
        processed = applyAbbreviations(processed)
        processed = fixSoloHomograph(processed)
        return processed
    }

    /**
     * Aplica las sustituciones fonéticas crudas del léxico (ej: "Geralt" -> "Je-ralt").
     * Debe aplicarse al final del proceso de análisis, justo antes de enviarlo al TTS.
     */
    fun phoneticSubstitution(text: String): String {
        return applyPhoneticDictionary(text)
    }

    @Deprecated("Usar standardize y phoneticSubstitution por separado", replaceWith = ReplaceWith("standardize(text)"))
    fun sanitize(text: String): String {
        return phoneticSubstitution(standardize(text))
    }

    /**
     * Detecta patrones de unidades (ej: 5 kg) y los expande a palabras completas.
     */
    private fun applyUnitsNormalization(text: String): String {
        return unitRegex.replace(text) { match ->
            val valueStr = match.groups[1]?.value ?: return@replace match.value
            val unitKey = match.groups[2]?.value?.lowercase() ?: return@replace match.value
            val unitPair = UNITS_MAP[unitKey] ?: return@replace match.value

            val value = valueStr.toLongOrNull() ?: 0L
            val unitName = if (value == 1L) unitPair.first else unitPair.second
            
            "$valueStr $unitName"
        }
    }

    /**
     * Expande abreviaturas comunes a su forma completa. 
     * Mantiene la capitalización original si es posible.
     */
    private fun applyAbbreviations(text: String): String {
        var result = text
        ABBREVIATIONS_MAP.forEach { (pattern, fullForm) ->
            val regex = Regex("\\b$pattern", RegexOption.IGNORE_CASE)
            result = result.replace(regex) { match ->
                if (match.value[0].isUpperCase()) {
                    fullForm.replaceFirstChar { it.uppercase() }
                } else {
                    fullForm.replaceFirstChar { it.lowercase() }
                }
            }
        }
        return result
    }

    /**
     * Busca números en el texto y los convierte a palabras.
     */
    private fun normalizeNumbers(text: String): String {
        return numberRegex.replace(text) { match ->
            val number = match.value.toLongOrNull() ?: return@replace match.value
            if (number == 0L) "cero" else convertNumberToWords(number)
        }
    }

    private fun convertNumberToWords(n: Long): String {
        return when {
            n < 0 -> "menos " + convertNumberToWords(-n)
            n < 10 -> if (n == 1L) "uno" else UNIDADES[n.toInt()]
            n < 20 -> DECENAS_10[(n - 10).toInt()]
            n < 30 -> if (n == 20L) "veinte" else "veinti" + convertNumberToWords(n % 20).let { if (it == "uno") "un" else it }
            n < 100 -> {
                val d = (n / 10).toInt()
                val u = (n % 10).toInt()
                if (u == 0) DECENAS[d] else "${DECENAS[d]} y ${convertNumberToWords(u.toLong())}"
            }
            n < 1000 -> {
                val c = (n / 100).toInt()
                val resto = n % 100
                if (c == 1 && resto == 0L) "cien" 
                else if (resto == 0L) CENTENAS[c]
                else "${CENTENAS[c]} ${convertNumberToWords(resto)}"
            }
            n < 1000000 -> {
                val miles = n / 1000
                val resto = n % 1000
                val milesStr = when {
                    miles == 1L -> "mil"
                    else -> convertNumberToWords(miles).replace("uno", "un") + " mil"
                }
                if (resto == 0L) milesStr else "$milesStr ${convertNumberToWords(resto)}"
            }
            else -> n.toString() // Para números gigantes, devolver tal cual
        }
    }

    private fun fixSoloHomograph(text: String): String {
        val words = text.split(" ").toMutableList()
        for (i in 0 until words.size - 1) {
            val current = words[i].lowercase().replace(Regex("[^a-záéíóúñÁÉÍÓÚÑ]"), "")
            val next = words[i + 1].lowercase().replace(Regex("[^a-záéíóúñÁÉÍÓÚÑ]"), "")
            if (current == "solo" && VERBS_AFTER_ADVERB.contains(next)) {
                val original = words[i]
                words[i] = if (original[0].isUpperCase()) "Sólo" else "sólo"
            }
        }
        return words.joinToString(" ")
    }

    private fun applyPhoneticDictionary(text: String): String {
        val regex = phoneticProvider?.getMasterRegex() ?: run {
            logDebug("LexicalSanitizer", "Sin MasterRegex para: $text")
            return text
        }
        
        return regex.replace(text) { match ->
            val original = match.value
            val phonetic = phoneticProvider.getPhoneticSubstitution(original) ?: original
            
            logDebug("LexicalSanitizer", "Sustitución: $original -> $phonetic")
            
            // Mantener capitalización básica (Primera letra)
            if (original.isNotEmpty() && original[0].isUpperCase()) {
                phonetic.replaceFirstChar { it.uppercase() }
            } else {
                phonetic
            }
        }
    }

    private fun logDebug(tag: String, msg: String) {
        println("[$tag] $msg")
    }
}
