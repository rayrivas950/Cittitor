package android.content.res
import java.io.InputStream

/**
 * Clase ficticia para simular el AssetManager de Android
 */
class AssetManager {
    fun open(fileName: String): InputStream {
        throw UnsupportedOperationException("No se debe llamar a open en Desktop. Usa initializeManual.")
    }
}
