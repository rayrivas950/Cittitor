package com.example.cittitor2

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class CittitorApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // PDFBoxResourceLoader.init(this) // Desactivado temporalmente
    }
}
