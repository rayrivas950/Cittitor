package com.example.cittitor2.tools

import com.example.cittitor2.domain.analyzer.*
import com.example.cittitor2.data.db.model.NarrationInstruction
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.util.Scanner

/**
 * CITTITOR NARRATION LAB v2.0 (Executive Tool)
 */
fun main() {
    println("\n==============================================")
    println("   CITTITOR 2 - LABORATORIO DE NARRACIÓN    ")
    println("==============================================\n")

    val lab = NarrationLab()
    lab.run()
}

class NarrationLab {
    private lateinit var analyzer: NarrationAnalyzer
    private lateinit var sanitizer: LexicalSanitizer

    fun run() {
        // 1. Inicialización de componentes
        val possibleRoots = listOf("", "app/")
        var assetPath = ""
        
        for (root in possibleRoots) {
            if (File("${root}src/main/assets/common_words_es.txt").exists()) {
                assetPath = "${root}src/main/assets/"
                break
            }
        }

        if (assetPath.isEmpty()) {
            println("ERROR: No se pudo encontrar la carpeta de assets.")
            return
        }
        
        // Cargar Datos
        val commonWords = File("${assetPath}common_words_es.txt").readLines().map { it.trim().lowercase() }.toSet()
        val lexiconMap: Map<String, String> = Gson().fromJson(File("${assetPath}phonetic_lexicon.json").readText(), object : TypeToken<Map<String, String>>() {}.type)
        PhoneticProvider.initializeManual(lexiconMap)
        
        val ambientJson = File("${assetPath}tts/ambient_rules.json").readText()
        AmbientDetector.initializeManual(ambientJson)

        val provider = PhoneticProvider()
        val detector = AmbientDetector()
        analyzer = NarrationAnalyzer(commonWords, detector, provider)
        sanitizer = LexicalSanitizer(provider)

        println(">>> Sistema Inicializado con Éxito.")
        println(">>> Reglas fonéticas activas:")
        println(PhoneticRules.listRules())
        println(">>> Escribe un texto para analizar (o 'exit' para salir):")

        val scanner = Scanner(System.`in`)
        
        while (true) {
            println("\n---------------------------------------------------------")
            println("Texto > (Pega tu texto de varias líneas. Presiona Enter 2 veces para iniciar, o escribe 'exit')")
            
            val inputTextBuilder = StringBuilder()
            while (scanner.hasNextLine()) {
                val line = scanner.nextLine()
                if (line.lowercase().trim() == "exit") return
                if (line.trim().isEmpty() && inputTextBuilder.isNotEmpty()) {
                    break // Termina de leer al detectar un bloque vacío (Doble Enter)
                }
                inputTextBuilder.append(line).append(" ")
            }
            
            val finalInput = inputTextBuilder.toString().trim()
            if (finalInput.isEmpty()) continue

            try {
                val instruction = analyzer.analyze(finalInput)
                displayResults(instruction, finalInput, scanner)
            } catch (e: Exception) {
                println("Error analizando: ${e.message}")
            }
        }
    }

    private fun displayResults(instruction: NarrationInstruction, input: String, scanner: Scanner) {
        println("\n--- DETECCIONES ---")
        val fullTextBuilder = StringBuilder()
        
        instruction.segments.forEachIndexed { i, seg ->
            println("Segmento [$i]:")
            println("  - Personaje: ${seg.characterName ?: "NARRADOR"}")
            println("  - Emoción:   ${seg.emotion} (Intensidad: ${seg.intensity})")
            println("  - Ambiente:  ${seg.ambientType ?: "NORMAL"}")
            println("  - TTS:       ${seg.text}")
            
            fullTextBuilder.append(seg.text).append(" ")
        }
        
        println("\n¿Escuchar narración completa? (s/n)")
        if (scanner.hasNextLine() && scanner.nextLine().lowercase() == "s") {
            speakOnDesktop(fullTextBuilder.toString().trim())
        }
    }

    private fun speakOnDesktop(text: String) {
        try {
            val possibleRoots = listOf("", "app/", "../")
            var assetPath = ""
            var rootDir = ""
            
            for (root in possibleRoots) {
                if (File("${root}src/main/assets/tts/piper/vits-piper-es_MX-claude-high/es_MX-claude-high.onnx").exists() || 
                    File("${root}app/src/main/assets/tts/piper/vits-piper-es_MX-claude-high/es_MX-claude-high.onnx").exists()) {
                    assetPath = if (File("${root}src/main/assets/").exists()) "${root}src/main/assets/" else "${root}app/src/main/assets/"
                    break
                }
            }
            
            for (root in possibleRoots) {
                if (File("${root}bin/bin/sherpa-onnx-offline-tts").exists()) {
                    rootDir = root
                    break
                }
            }

            val modelPath = File("${assetPath}tts/piper/vits-piper-es_MX-claude-high/es_MX-claude-high.onnx").absolutePath
            val tokensPath = File("${assetPath}tts/piper/vits-piper-es_MX-claude-high/tokens.txt").absolutePath
            val dataDir = File("${assetPath}espeak-ng-data").absolutePath
            val binaryPath = File("${rootDir}bin/bin/sherpa-onnx-offline-tts").absolutePath
            
            val processBuilder = ProcessBuilder(binaryPath, "--vits-model=$modelPath", "--vits-tokens=$tokensPath", "--vits-data-dir=$dataDir", "--output-filename=/tmp/lab.wav", text)
            
            // HERRAMIENTA CLAVE: Heredamos la I/O para ver los errores reales en tu terminal
            processBuilder.inheritIO().start().waitFor()
            
            if (File("/tmp/lab.wav").exists()) {
                println(">>> Reproduciendo audio...")
                // ffplay es el reproductor más robusto, se sobrepone a la mayoría de los problemas de ALSA/PulseAudio/Pipewire.
                val playProcess = ProcessBuilder("sh", "-c", "ffplay -nodisp -autoexit -loglevel quiet /tmp/lab.wav || paplay /tmp/lab.wav || aplay /tmp/lab.wav")
                playProcess.inheritIO().start().waitFor()
            } else {
                println("ERROR CRÍTICO: No se generó el archivo /tmp/lab.wav. Revisa los logs de arriba para ver por qué falló sherpa-onnx.")
            }
        } catch (e: Exception) {
            println("Error de audio: ${e.message}")
        }
    }
}
// Tickle Gradle
