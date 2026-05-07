package com.example.cittitor2.data.extractor

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/**
 * Utilidad cruda para descompresión de archivos EPUB (que internamente son ZIPs)
 * y operaciones de archivo de bajo nivel.
 */
object EpubParserUtils {

    /**
     * Descomprime un archivo ZIP/EPUB directo a un directorio designado.
     * @param inputStream Flujo de bytes del EPUB.
     * @param outputDir Carpeta local (Environment cache) donde extraer el contenido temporalmente.
     */
    fun unzipEpub(inputStream: InputStream, outputDir: File) {
        if (!outputDir.exists()) outputDir.mkdirs()

        ZipInputStream(inputStream).use { zipStream ->
            var entry: ZipEntry? = zipStream.nextEntry
            while (entry != null) {
                val newFile = File(outputDir, entry.name)
                
                // Sanitizar Vulnerabilidad Zip Path Traversal
                if (!newFile.canonicalPath.startsWith(outputDir.canonicalPath + File.separator)) {
                    throw SecurityException("Directorio ZIP corrupto o con Zip Slip Traversal.")
                }

                if (entry.isDirectory) {
                    newFile.mkdirs()
                } else {
                    // Asegurar que el parent exista
                    newFile.parentFile?.mkdirs()
                    FileOutputStream(newFile).use { fileOutput ->
                        zipStream.copyTo(fileOutput)
                    }
                }
                zipStream.closeEntry()
                entry = zipStream.nextEntry
            }
        }
    }
}
