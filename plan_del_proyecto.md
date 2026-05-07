# Archivo Vivo: Proyecto Audiolibro V2

## 1. Visión y Objetivos
- **Objetivo Principal:** Construir la versión 2 de una aplicación de audiolibros, uniendo una excelente experiencia de reproductor en segundo plano con una lectura interactiva para el usuario.
- **Calidad y Competencia:** El objetivo UX es crear un diseño y fluidez que deje al usuario satisfecho, compitiendo con apps profesionales en el mercado (animaciones ricas, flujos intuitivos, transiciones pulidas). Diferenciador: La app debe funcionar maravillosamente sin narrador (como lector epub/txt natural) o con narrador (Audiolibro).

## 2. Pila Tecnológica (Stack)
- **Frontend / Cliente Mobile:** Kotlin Nativo con **Jetpack Compose**. (Es el estándar moderno y recomendado por Google para Android).
- **TTS (Text-to-Speech) / Arquitectura "Pluggable":** Sistema de motor intercambiable en tiempo real (Polimorfismo / Patrón Strategy). Todo funcionará **100% Local / On-Device**.
  - **Motores Base:** `Sherpa-ONNX` (excelente soporte en Android para modelos modernos) y `Piper C++ JNI`.
  - **Modelos a Evaluar:** `Kokoro 82M` (Bajo impacto), `es_ES-miro-high` (Medio impacto), y `CosyVoice 2.0 / 3.0` (Alto impacto, 0.5B parameters).
- **Base de Datos:** **Room Database** (SQLite abstraction). Ideal para relaciones locales complejas (tablas de libros, posiciones de lectura, entidades adicionales).

## 3. Metodologías y Flujo de Trabajo
*Este proyecto utiliza un modelo de agentes estructurado a través de "Skills".*
- **Idioma:** Español.
- **Commits:** Atómicos y descriptivos. (Implementaremos Convenciones de Commit recomendadas).
- **Explicaciones:** El sistema/agente proveerá justificaciones técnicas (porqué, implicaciones, alternativas) de sus decisiones.
- **Skills AI base a adoptar:** 
  - `@ui-ux-pro-max` o experiencia de diseño.
  - `@test-driven-development` para asegurar el flujo de la BD y guardado de metadata.
  - `@systematic-debugging` para manejar el puente C++/JNI del TTS si ocurre algún crash.
  - *@git-pr-workflows-git-workflow* para estandarizar los commits.

## 4. Componentes y Arquitectura
- **Base de Datos Extendida:** Diseñada para alojar libros, y además, identificar personajes, locaciones, intenciones y el peso específico de las frases. Persistencia garantizada del marcador y progreso del usuario incluso ante cierres forzosos.
- **UI / UX del Reproductor y Lector:**
  - Biblioteca principal (Library UI) con tracking de progresos de libros.
  - Sistema de notas personalizadas adjunto a segmentos de lectura.
  - **Eficiencia de Procesamiento (Brillante UX/Dev):** El texto mientras se narra se resaltará por FRASES completas (entre comas y puntos). *¿Por qué?* Reducir la recomposición visual en Compose en comparación con palabra por palabra, liberando CPU/Batería y previniendo stuttering.
- **Procesamiento de Archivos (EPUB / PDF):**
  - **EPUB:** Al ser internamente un formato web (HTML/XML empaquetado), construiremos un **parser en Kotlin** capaz de extraer los párrafos, capítulos y las imágenes nativamente, para insertarlos en nuestra Base de Datos bajo nuestra estructura relacional y dibujarlos en Jetpack Compose respetando los márgenes de pantalla.
  - **PDF:** El PDF es un formato de diseño fijo (coordenadas X, Y), por lo que "re-fluir" o encajar texto en pantallas pequeñas es extremadamente complejo desde cero. Usaremos una librería de extracción (como PdfBox-Android) para sacar el texto puro e imágenes, y luego pasaremos ese contenido crudo a nuestra base de datos para renderizarlo con nuestro mismo modelo de lectura Compose.
- **Núcleo de Audio Dinámico (Sistema Pluggable TTS):**
  - Implementaremos una **Interfaz Abstracta de Audio** (`TTSProvider`). De esta forma la aplicación o el reproductor nunca sabrá qué modelo está sonando, solo le dirá "Habla esta frase".
  - El usuario (o nosotros para testing) podrá cambiar en vivo entre `KokoroProvider(SherpaONNX)`, `PiperProvider()` o `CosyVoiceProvider(SherpaONNX)`.
  - Esto nos permitirá monitorear thermal throttling y consumo de RAM/Batería exacto para cada peso de modelo.

## 5. Historial de Decisiones Técnicas (ADRs)
- **[2026-03-30] - Adopción de modelo basado en Skills:** Se decide organizar la asistencia de IA en base a archivos de instrucciones.
- **[2026-03-30] - Adopción Kotlin Jetpack Compose:** Declarativo, moderno, nativo en Android.
- **[2026-03-30] - TTS Local e Interfaz Optimizada:** Integrar Piper/Kokoro-ONNX usando resaltado de oraciones por coma/punto (Optimización Performance UI Compose).
- **[2026-04-25] - Refinamiento de Prosodia y Modos de Narración:** Se consolidan las pausas profesionales (350ms/600ms) y el sistema de énfasis contextual (0.95x) para nombres propios. Se establece el diseño de "Doble Modo" (Narrador Solitario vs. Multivoz).
- **[2026-04-25] - Inteligencia de Personajes y Filtrado Semántico:** Se completa la Fase 6 de detección. Se introduce el uso del diccionario de palabras comunes (`common_words_es`) para validar nombres propios, eliminando falsos positivos (como "Había" o "Tenía") de forma automatizada sin listas negras manuales.

## 6. Fase de Inteligencia de Personajes [COMPLETADA]
Esta fase marca la transición de un lector plano a un sistema de narración inteligente capaz de interpretar la obra.

### Hitos Alcanzados:
1.  **Detección de Intervenciones [OK]**: Implementados diccionarios de verbos de habla (inquit), performativos y peyorativos. Detección de "pensamientos" incorporada.
2.  **Motor de Caza de Personajes [OK]**: Regex avanzada para extraer nombres y títulos tras verbos de habla, con validación por diccionario común.
3.  **Persistencia Automatizada [OK]**: Los personajes se registran y vinculan a los párrafos en la base de datos durante la importación.

### Próxima Fase:
- **Fase 7: Dramatización Multivoz**: Asignación de modelos TTS físicamente distintos a personajes principales basándonos en los IDs detectados.
