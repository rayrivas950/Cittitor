plugins {
    kotlin("jvm")
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose)
}

group = "com.example.cittitor2.lab"
version = "1.0-SNAPSHOT"

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.uiTooling)
    implementation(compose.components.resources)
    
    // Usamos srcDirs para compartir código sin conflictos de Gradle
    implementation(libs.gson)
    implementation(libs.jsoup)
}

compose.desktop {
    application {
        mainClass = "com.example.cittitor2.lab.VisualLabKt"
        nativeDistributions {
            targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Dmg, org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi, org.jetbrains.compose.desktop.application.dsl.TargetFormat.Deb)
            packageName = "CittitorVisualLab"
            packageVersion = "1.0.0"
        }
    }
}

// Configuración para permitir el uso de código de la app de Android en el Lab de JVM
sourceSets {
    main {
        kotlin.srcDirs(
            "src/main/kotlin",
            "../app/src/main/java"
        )
        // Excluimos todo lo que dependa de Android (UI, ViewModels, Room, Repositorios, Motores nativos, etc.)
        kotlin.filter.exclude(
            "**/ui/**", 
            "**/presentation/**", 
            "**/data/extractor/**", 
            "**/data/db/*.kt", 
            "**/data/db/dao/**", 
            "**/data/db/entity/**", 
            "**/data/db/converter/**", 
            "**/data/repository/**", 
            "**/core/**", 
            "**/MainActivity.kt",
            "**/CittitorApplication.kt"
        )
        // Mantenemos data/db/model porque contiene las clases de instrucción necesarias
        
        resources.srcDirs(
            "src/main/resources",
            "../app/src/main/assets"
        )
    }
}
