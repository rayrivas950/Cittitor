package com.example.cittitor2.presentation.reader

import android.app.Activity
import android.util.Log
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.cittitor2.ui.theme.LoraFont
import com.example.cittitor2.ui.theme.InterFont
import com.example.cittitor2.ui.theme.ReaderThemeType
import com.example.cittitor2.ui.theme.getReaderColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val fontFamilyResolver = LocalFontFamilyResolver.current

    val readerColors = getReaderColors(state.theme)
    val scope = rememberCoroutineScope()

    val baseLineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
        alignment = androidx.compose.ui.text.style.LineHeightStyle.Alignment.Proportional,
        trim = androidx.compose.ui.text.style.LineHeightStyle.Trim.None
    )

    val bodyStyle = androidx.compose.ui.text.TextStyle(
        fontFamily = LoraFont,
        fontSize = state.fontSize.sp, 
        lineHeight = (state.fontSize * 1.6f).sp,
        color = readerColors.text,
        lineHeightStyle = baseLineHeightStyle
    )
    val bodyStyleWithIndent = bodyStyle.copy(textIndent = TextIndent(firstLine = (state.fontSize * 1.2f).sp))
    
    val titleStyle = androidx.compose.ui.text.TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Bold,
        fontSize = (state.fontSize * 1.4f).sp,
        color = readerColors.text,
        lineHeightStyle = baseLineHeightStyle
    )
    val subtitleStyle = titleStyle.copy(fontSize = (state.fontSize * 1.1f).sp)

    // --- Zona Segura con WindowInsets ---
    // La pantalla opera en modo edge-to-edge (el contenido se dibuja detrás de las barras del
    // sistema). Necesitamos saber exactamente cuánto espacio toman esas barras para que el
    // motor de paginación calcule el área real disponible para el texto.
    //
    // Además, aplicamos un padding estético de EXTRA_SAFE_PADDING sobre la zona segura, para
    // que ninguna línea de texto toque literalmente el borde de la status/navigation bar.
    val EXTRA_SAFE_PADDING_DP: Dp = 8.dp

    val systemBarsInsets = WindowInsets.systemBars
    val statusBarDp   = with(density) { systemBarsInsets.getTop(this).toDp() }
    val navBarDp      = with(density) { systemBarsInsets.getBottom(this).toDp() }
    val leftInsetDp   = with(density) { systemBarsInsets.getLeft(this, androidx.compose.ui.unit.LayoutDirection.Ltr).toDp() }
    val rightInsetDp  = with(density) { systemBarsInsets.getRight(this, androidx.compose.ui.unit.LayoutDirection.Ltr).toDp() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(readerColors.background)
    ) {
        // Área disponible real = pantalla total - barras del sistema
        val safeWidth  = maxWidth  - leftInsetDp  - rightInsetDp
        val safeHeight = maxHeight - statusBarDp  - navBarDp

        // Márgenes estéticos: 5% en vertical, 5% en horizontal (o 48dp en apaisado)
        val isLandscape = maxWidth > maxHeight
        val hMarginEst  = if (isLandscape) 48.dp else (safeWidth * 0.05f)
        val vMarginEst  = if (isLandscape) 48.dp else (safeHeight * 0.05f)

        // Padding total individual para cada lado
        val leftPadding   = leftInsetDp  + hMarginEst + EXTRA_SAFE_PADDING_DP
        val rightPadding  = rightInsetDp + hMarginEst + EXTRA_SAFE_PADDING_DP
        val topPadding    = statusBarDp  + vMarginEst + EXTRA_SAFE_PADDING_DP
        val bottomPadding = navBarDp     + vMarginEst + EXTRA_SAFE_PADDING_DP

        // Área de texto real para el PaginationEngine, calculada exactamente igual
        // que el Modifier.padding de Compose usando roundToPx() para evitar el desvío de 1px
        val boxWidthPx = with(density) { maxWidth.roundToPx() }
        val boxHeightPx = with(density) { maxHeight.roundToPx() }

        val leftPadPx = with(density) { leftPadding.roundToPx() }
        val rightPadPx = with(density) { rightPadding.roundToPx() }
        val topPadPx = with(density) { topPadding.roundToPx() }
        val bottomPadPx = with(density) { bottomPadding.roundToPx() }

        val exactContentWidthPx = (boxWidthPx - leftPadPx - rightPadPx)
        val exactContentHeightPx = (boxHeightPx - topPadPx - bottomPadPx)

        // Usamos este tamaño exacto para la paginación.
        val finalWidth  = exactContentWidthPx.toFloat()
        val finalHeight = exactContentHeightPx.toFloat()

        LaunchedEffect(state.isLoadingBook, finalWidth, finalHeight) {
            if (!state.isLoadingBook && state.pages.isEmpty()) {
                viewModel.startPagination(
                    textMeasurer, density, fontFamilyResolver,
                    finalWidth, finalHeight,
                    bodyStyle, bodyStyleWithIndent, titleStyle, subtitleStyle
                )
            }
        }

        // La pantalla de carga desaparece cuando el rango inicial está listo,
        // A MENOS que sea la primera vez (isFirstOpening), en cuyo caso esperamos al 100%.
        if (state.isLoadingBook || state.isFirstOpening || !state.isInitialRangeReady) {
            LoadingOverlay(
                progress = if (state.isLoadingBook) 0f else state.paginationProgress,
                message = if (state.isLoadingBook) "Cargando libro..." else "Preparando páginas..."
            )
        } else {
            val pagerState = rememberPagerState(
                initialPage = state.currentPageIndex,
                pageCount = { maxOf(state.pages.size, state.estimatedTotalPages, state.currentPageIndex + 1) }
            )

            var showSpeedMenu by remember { mutableStateOf(false) }
            val speedSheetState = rememberModalBottomSheetState()

            val view = LocalView.current
            val window = (view.context as? Activity)?.window
            
            LaunchedEffect(state.showControls) {
                window?.let {
                    val controller = WindowInsetsControllerCompat(it, view)
                    if (state.showControls) {
                        controller.show(WindowInsetsCompat.Type.systemBars())
                    } else {
                        controller.hide(WindowInsetsCompat.Type.systemBars())
                        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    }
                }
            }

            LaunchedEffect(Unit) {
                viewModel.navigationEvents.collect { targetPage ->
                    if (targetPage < pagerState.pageCount && targetPage != pagerState.currentPage) {
                        Log.d("READER_DEBUG", "UI: Recibido comando de scroll. Saltando a página $targetPage")
                        pagerState.scrollToPage(targetPage)
                    }
                }
            }

            LaunchedEffect(state.currentPageIndex, state.pages.size) {
                if (pagerState.currentPage != state.currentPageIndex && 
                    state.currentPageIndex < state.pages.size &&
                    state.pages.isNotEmpty()
                ) {
                    Log.d("READER_DEBUG", "UI: Sincronizando Pager con State -> ${state.currentPageIndex}")
                    pagerState.scrollToPage(state.currentPageIndex)
                }
            }

            LaunchedEffect(pagerState.currentPage) {
                if (pagerState.currentPage != state.currentPageIndex) {
                    viewModel.onPageChanged(pagerState.currentPage)
                }
            }

            LaunchedEffect(state.currentPageIndex, state.readingPageIndex) {
                delay(3000)
                viewModel.saveReadingPosition()
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(state.pages.size) {
                        detectTapGestures { offset ->
                            val width = size.width
                            val x = offset.x
                            when {
                                x < width * 0.3f -> {
                                    if (!state.showControls) {
                                        val newPage = (pagerState.currentPage - 1).coerceAtLeast(0)
                                        viewModel.onPageChanged(newPage)
                                    }
                                }
                                x > width * 0.7f -> {
                                    if (!state.showControls) {
                                        val newPage = (pagerState.currentPage + 1).coerceAtMost(state.pages.size - 1)
                                        viewModel.onPageChanged(newPage)
                                    }
                                }
                                else -> viewModel.toggleControls()
                            }
                        }
                    }
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = !state.showControls,
                    beyondViewportPageCount = 1
                ) { pageIdx ->
                    val page = state.pages.getOrNull(pageIdx)
                    if (page != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                // padding asimétrico preciso respetando cada inset y safe padding
                                .padding(
                                    start = leftPadding, 
                                    end = rightPadding, 
                                    top = topPadding, 
                                    bottom = bottomPadding
                                )
                        ) {
                            PageContent(
                                page = page,
                                bodyStyle = bodyStyle,
                                bodyStyleWithIndent = bodyStyleWithIndent,
                                titleStyle = titleStyle,
                                subtitleStyle = subtitleStyle,
                                textColor = readerColors.text,
                                activeSentenceText = if (pageIdx == state.readingPageIndex) state.activeSentenceText else null
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = state.showControls,
                    enter = slideInVertically { -it } + fadeIn(),
                    exit = slideOutVertically { -it } + fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    Surface(
                        color = readerColors.surface.copy(alpha = 0.95f),
                        tonalElevation = 8.dp,
                        shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp, bottom = 12.dp, start = 8.dp, end = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás")
                            }
                            IconButton(onClick = { showSpeedMenu = true }) {
                                Icon(
                                    imageVector = Icons.Default.Speed,
                                    contentDescription = "Velocidad",
                                    tint = if (state.speedMultiplier != 1.0f) MaterialTheme.colorScheme.primary else readerColors.text
                                )
                            }
                            Column(modifier = Modifier.weight(1f).clickable { /* Abrir TOC? */ }) {
                                Text(
                                    text = state.currentPage?.let { "Capítulo ${it.chapterIndex + 1}" } ?: "",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1
                                )
                                state.chapterTitles.getOrNull(state.currentPage?.chapterIndex ?: -1)?.let {
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.Gray,
                                        maxLines = 1
                                    )
                                }
                            }
                            IconButton(onClick = { /* Implementaremos un Drawer o Sheet más adelante */ }) {
                                Icon(Icons.Default.Menu, contentDescription = "Capítulos")
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = state.showControls,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    Surface(
                        color = readerColors.surface.copy(alpha = 0.95f),
                        tonalElevation = 8.dp,
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                // Padding horizontal normal + padding inferior que respeta la nav bar
                                .padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 20.dp,
                                    bottom = navBarDp + 16.dp  // <— clave: evitamos solapar con botones del sistema
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                ThemeButton(
                                    label = "Claro",
                                    color = Color.White,
                                    isSelected = state.theme == ReaderThemeType.LIGHT,
                                    onClick = { viewModel.setTheme(ReaderThemeType.LIGHT) }
                                )
                                ThemeButton(
                                    label = "Sepia",
                                    color = Color(0xFFF4ECD8),
                                    isSelected = state.theme == ReaderThemeType.SEPIA,
                                    onClick = { viewModel.setTheme(ReaderThemeType.SEPIA) }
                                )
                                ThemeButton(
                                    label = "Noche",
                                    color = Color(0xFF121212),
                                    isSelected = state.theme == ReaderThemeType.DARK,
                                    onClick = { viewModel.setTheme(ReaderThemeType.DARK) }
                                )
                            }

                            var sliderValue by remember { mutableStateOf(pagerState.currentPage.toFloat()) }
                            LaunchedEffect(pagerState.currentPage) {
                                sliderValue = pagerState.currentPage.toFloat()
                            }

                            Slider(
                                value = sliderValue,
                                onValueChange = { 
                                    sliderValue = it 
                                    scope.launch { pagerState.scrollToPage(it.toInt()) }
                                },
                                onValueChangeFinished = { viewModel.jumpToPage(sliderValue.toInt()) },
                                valueRange = 0f..(maxOf(0, state.pages.size - 1)).toFloat(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "Página ${state.currentPageIndex + 1} de ${state.pages.size}",
                                style = MaterialTheme.typography.labelMedium
                            )

                            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp).alpha(0.3f))

                            // --- Controles de TTS ---
                            Text(
                                text = "Control de Voz",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.align(Alignment.Start).padding(bottom = 8.dp)
                            )
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Selector de Motor
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (state.ttsState == TtsState.NOT_INITIALIZED) "Selecciona motor" else "Motor activo",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (state.ttsState == TtsState.NOT_INITIALIZED) MaterialTheme.colorScheme.primary else Color.Gray
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        TtsModel.entries.forEach { model ->
                                            FilterChip(
                                                selected = state.ttsModel == model,
                                                onClick = { viewModel.setTtsModel(model) },
                                                label = { Text(model.displayName, fontSize = 10.sp) },
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                        }
                                    }
                                }
                                
                                // Botones Play/Pause/Stop
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    when (state.ttsState) {
                                        TtsState.PLAYING -> {
                                            IconButton(onClick = viewModel::pauseTts) {
                                                Icon(
                                                    Icons.Default.Pause, 
                                                    contentDescription = "Pausar", 
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        TtsState.BUFFERING -> {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 8.dp)
                                            ) {
                                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Cargando ${state.ttsBufferMs}ms",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        else -> {
                                            IconButton(
                                                onClick = viewModel::playTts,
                                                enabled = state.ttsState != TtsState.NOT_INITIALIZED
                                            ) {
                                                Icon(
                                                    Icons.Default.PlayArrow,
                                                    contentDescription = "Reproducir",
                                                    tint = if (state.ttsState == TtsState.NOT_INITIALIZED)
                                                        Color.Gray else MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                    
                                    IconButton(
                                        onClick = viewModel::stopTts,
                                        enabled = state.ttsState != TtsState.NOT_INITIALIZED && 
                                                 state.ttsState != TtsState.IDLE
                                    ) {
                                        Icon(
                                            Icons.Default.Stop, 
                                            contentDescription = "Detener",
                                            tint = if (state.ttsState == TtsState.IDLE) Color.Gray else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (!state.showControls) {
                    val currentPageText by remember { 
                        derivedStateOf { "Página ${state.currentPageIndex + 1} de ${state.pages.size}" } 
                    }
                    Text(
                        text = currentPageText,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp)
                            .alpha(0.6f),
                        color = Color.Gray
                    )
                }

                if (showSpeedMenu) {
                    ModalBottomSheet(
                        onDismissRequest = { showSpeedMenu = false },
                        sheetState = speedSheetState,
                        containerColor = readerColors.surface,
                        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.Gray.copy(alpha = 0.5f)) }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .padding(bottom = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Velocidad de Narración",
                                style = MaterialTheme.typography.titleMedium,
                                color = readerColors.text
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${String.format("%.2f", state.speedMultiplier)}x",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.width(70.dp)
                                )
                                Slider(
                                    value = state.speedMultiplier,
                                    onValueChange = viewModel::setSpeedMultiplier,
                                    valueRange = 0.5f..2.5f,
                                    modifier = Modifier.weight(1f),
                                    steps = 19 // Incrementos de 0.1
                                )
                            }
                            
                            Text(
                                text = "Ajusta el ritmo base de todas las voces",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.Gray
                            )
                            
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = { viewModel.setSpeedMultiplier(1.0f) },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = readerColors.text.copy(alpha = 0.1f),
                                    contentColor = readerColors.text
                                )
                            ) {
                                Text("Restablecer (1.0x)")
                            }
                        }
                    }
                }
            }
        }

    }
}
