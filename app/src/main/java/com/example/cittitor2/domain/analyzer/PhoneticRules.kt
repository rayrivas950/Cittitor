package com.example.cittitor2.domain.analyzer

/**
 * Motor de Reglas Fonéticas Basadas en Patrones.
 *
 * PROPÓSITO:
 * Este módulo opera en el espacio intermedio entre el saneador léxico
 * (que normaliza gramática) y el diccionario de nombres propios.
 * Aplica transformaciones fonéticas sistemáticas que se descubren de forma
 * empírica escuchando el audio, y que mejoran la pronunciación para el
 * modelo es_MX-claude-high de Piper TTS.
 *
 * FLUJO DEL PIPELINE:
 *   standardize() → [PhoneticRules.apply()] → phoneticSubstitution() → TTS
 *
 * CÓMO AÑADIR NUEVAS REGLAS:
 * Agregar una entrada en la lista `rules` de PhoneticRulesCatalog:
 *   PhoneticRule(
 *       name = "Nombre descriptivo",
 *       pattern = Regex("patron_a_buscar", RegexOption.IGNORE_CASE),
 *       replacement = "texto_reemplazo"
 *   )
 *
 * ADVERTENCIA SOBRE FALSOS POSITIVOS:
 * Antes de añadir una regla, probarla en el NarrationLab con textos variados.
 * El orden importa: las reglas se aplican secuencialmente en orden de lista.
 */
data class PhoneticRule(
    val name: String,
    val pattern: Regex,
    val replacement: String
)

object PhoneticRulesCatalog {

    /**
     * Catálogo de reglas activas.
     * Orden de aplicación: de arriba hacia abajo.
     */
    val rules: List<PhoneticRule> = listOf(

        // ─── REGLA 1: GE/GI → GUE/GUI ────────────────────────────────────
        // PROBLEMA: El modelo pronuncia "ge" como sonido "je" (suave) pero en
        // nombres de fantasía y muchos extranjerismos el sonido correcto es "gue" (fuerte).
        // EVIDENCIA: Geralt→Gueralt, Vengerberg→Venguerberg, gerente→guerente.
        // VERIFICADO EN EAR: ✅ 2026-05-05
        PhoneticRule(
            name = "GE con sonido fuerte (solo GER)",
            pattern = Regex("(?<=[A-Za-záéíóúñÁÉÍÓÚÑ\\s,;:!?\\-\\.\\(]|^)([Gg])e(?=r)"),
            replacement = "$1ue"
        ),

        // ─── REGLA 2: Consonante doble TT → T simple ─────────────────────
        // PROBLEMA: "Potter" en español debería sonar como "Poter" (una sola 't').
        // El modelo pronuncia la doble consonante inglesa generando un golpe raro.
        // PROBLEMA: Palabras con doble 't' (ej. Potter) suenan planas.
        // SOLUCIÓN: Insertar un guion intermedio para forzar oclusión.
        PhoneticRule(
            name = "Oclusión de doble T",
            pattern = Regex("tt", RegexOption.IGNORE_CASE),
            replacement = "t-t"
        ),

        // ─── REGLA 3: Consonante doble LL nativa → preservar ──────────────
        // NOTA: "LL" en español es válida (llegar, llamar). NO tocar.
        // Solo registrada aquí como recordatorio de lo que NO debe convertirse en regla.

        // ─── REGLA 4: Eliminación de guiones silábicos del léxico ─────────
        // PROBLEMA: El léxico antiguo usaba guiones "Ge-ralt" para guiar la pronunciación.
        // El modelo claude-high los interpreta como pausas duras, rompiendo el flujo.
        // ADVERTENCIA: Esta regla afecta TODO el texto, no sólo nombres propios.
        // Actualmente DESACTIVADA porque el lexicon ya tiene entradas limpias.
        // Para re-activar: descomentar la línea de abajo.
        // PhoneticRule(
        //     name = "Eliminar guiones silábicos heredados",
        //     pattern = Regex("(?<=[a-záéíóúñA-ZÁÉÍÓÚÑ])-(?=[a-záéíóúñA-ZÁÉÍÓÚÑ])"),
        //     replacement = ""
        // ),

        // ─── ESPACIO PARA NUEVAS REGLAS ───────────────────────────────────
        // Añade aquí nuevas reglas descubiertas durante pruebas de audio.
        // Documenta siempre: PROBLEMA, EVIDENCIA y fecha de verificación.
    )
}

/**
 * Aplicador del catálogo de reglas fonéticas.
 */
object PhoneticRules {

    /**
     * Aplica secuencialmente todas las reglas del catálogo al texto de entrada.
     * Las reglas se aplican en orden de lista. Una misma posición de texto
     * puede ser modificada por múltiples reglas si los patrones se solapan.
     */
    fun apply(text: String): String {
        var result = text
        for (rule in PhoneticRulesCatalog.rules) {
            result = rule.pattern.replace(result, rule.replacement)
        }
        return result
    }

    /**
     * Devuelve un resumen de todas las reglas activas para
     * poder imprimirlo en el NarrationLab durante el diagnóstico.
     */
    fun listRules(): String {
        return PhoneticRulesCatalog.rules.joinToString("\n") { rule ->
            "  [REGLA] ${rule.name}"
        }
    }
}
