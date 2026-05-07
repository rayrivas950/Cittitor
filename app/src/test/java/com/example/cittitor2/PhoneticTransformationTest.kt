package com.example.cittitor2

import com.example.cittitor2.domain.analyzer.LexicalSanitizer
import com.example.cittitor2.domain.analyzer.PhoneticProvider
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * LABORATORIO DE VERIFICACIÓN FONÉTICA (Desktop)
 * Este test corre en tu PC y te permite validar el léxico al instante.
 */
class PhoneticTransformationTest {

    private lateinit var sanitizer: LexicalSanitizer

    @Before
    fun setup() {
        // 1. Cargar el léxico real (Tratamos de encontrarlo en varias posibles rutas de ejecución)
        var lexiconFile = File("app/src/main/assets/phonetic_lexicon.json")
        if (!lexiconFile.exists()) {
            lexiconFile = File("src/main/assets/phonetic_lexicon.json")
        }
        
        if (!lexiconFile.exists()) {
             throw Exception("No se pudo encontrar phonetic_lexicon.json en ${File(".").absolutePath}")
        }

        val jsonString = lexiconFile.readText()
        
        val type = object : TypeToken<Map<String, String>>() {}.type
        val rawMap: Map<String, String> = Gson().fromJson(jsonString, type)
        
        // 2. Inicializar el proveedor manualmente
        PhoneticProvider.initializeManual(rawMap)
        
        // 3. Crear el sanitizador con el proveedor ya cargado
        val provider = PhoneticProvider()
        sanitizer = LexicalSanitizer(provider)
        
        println("--- LABORATORIO INICIALIZADO ---")
        println("Léxico cargado: ${rawMap.size} entradas únicas")
    }

    @Test
    fun verifyTransformations() {
        val cases = listOf(
            "Harry Potter",
            "Nicholas Mansnoozie era un guardián",
            "Violet Sorrengail y Xaden Riorson volaban"
        )

        println("\nRESULTADOS DE TRANSFORMACIÓN Y AUDIO:")
        println("======================================")
        
        cases.forEach { original ->
            val transformed = sanitizer.phoneticSubstitution(original)
            println("Original:    $original")
            println("Transform:   $transformed")
            
            // Lógica para reproducir en escritorio
            speakOnDesktop(transformed)
            
            println("------------------------------")
        }
    }

    private fun speakOnDesktop(text: String) {
        try {
            val projectRoot = File("").absolutePath
            val modelPath = File(projectRoot, "app/src/main/assets/tts/piper/vits-piper-es_ES-miro-high/es_ES-miro-high.onnx").absolutePath
            val tokensPath = File(projectRoot, "app/src/main/assets/tts/piper/vits-piper-es_ES-miro-high/tokens.txt").absolutePath
            val dataDir = File(projectRoot, "app/src/main/assets/espeak-ng-data").absolutePath
            val binaryPath = File(projectRoot, "bin/bin/sherpa-onnx-offline-tts").absolutePath
            
            println("Working Root: $projectRoot")
            println("Reproduciendo audio...")
            
            val processBuilder = ProcessBuilder(
                binaryPath,
                "--vits-model=$modelPath",
                "--vits-tokens=$tokensPath",
                "--vits-data-dir=$dataDir",
                "--text=$text",
                "--output-filename=/tmp/output.wav"
            )
            
            // Redirigir errores para ver qué pasa si falla
            processBuilder.redirectErrorStream(true)
            val process = processBuilder.start()
            
            // Leer la salida del motor para depurar si hace falta
            process.inputStream.bufferedReader().use { it.readLines().forEach { line -> println("  [Sherpa] $line") } }
            
            process.waitFor()
            
            if (File("/tmp/output.wav").exists()) {
                println("Ejecutando aplay...")
                ProcessBuilder("aplay", "/tmp/output.wav").start().waitFor()
            } else {
                println("Error: No se generó /tmp/output.wav")
            }
            
        } catch (e: Exception) {
            println("Error en reproducción: ${e.message}")
            e.printStackTrace()
        }
    }
}
