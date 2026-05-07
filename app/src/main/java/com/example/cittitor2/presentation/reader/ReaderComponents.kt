package com.example.cittitor2.presentation.reader

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.cittitor2.domain.model.ImageSegment
import com.example.cittitor2.domain.model.NarrationSegment
import com.example.cittitor2.core.util.HtmlToAnnotatedString
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.example.cittitor2.domain.model.NarrationStyle

@Composable
fun LoadingOverlay(progress: Float, message: String = "Preparando tu lectura...") {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            val percentage = (progress * 100).toInt()
            
            CircularProgressIndicator(
                progress = progress,
                modifier = Modifier.size(64.dp),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 6.dp
            )
            
            Spacer(modifier = Modifier.height(24.dp))
            
            Text(
                text = "$percentage%",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.Gray
            )
            
            Spacer(modifier = Modifier.height(32.dp))
            
            LinearProgressIndicator(
                progress = progress,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
            )
        }
    }
}

@Composable
fun PageContent(
    page: PageV2,
    bodyStyle: androidx.compose.ui.text.TextStyle,
    bodyStyleWithIndent: androidx.compose.ui.text.TextStyle,
    titleStyle: androidx.compose.ui.text.TextStyle,
    subtitleStyle: androidx.compose.ui.text.TextStyle,
    textColor: Color,
    activeSentenceText: String? = null
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
        verticalArrangement = if (page.chapterIndex == -1) Arrangement.Center else Arrangement.Top,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        page.segments.forEach { segment ->
            when (segment) {
                is NarrationSegment -> {
                    val style = when (segment.style) {
                        NarrationStyle.TITLE_LARGE -> titleStyle
                        NarrationStyle.TITLE_MEDIUM, NarrationStyle.CHAPTER_INDICATOR -> subtitleStyle
                        else -> {
                            if (segment.isContinuation) bodyStyle else bodyStyleWithIndent
                        }
                    }
                    val paddingBottom = when(segment.style) {
                        NarrationStyle.TITLE_LARGE, NarrationStyle.TITLE_MEDIUM, NarrationStyle.CHAPTER_INDICATOR -> 32.dp
                        else -> 16.dp
                    }

                    // Construimos un AnnotatedString que resalta el texto activo de haberlo.
                    val visualText = segment.visualText ?: AnnotatedString(segment.text)
                    val highlightColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                    
                    val annotatedString = if (activeSentenceText != null) {
                        buildAnnotatedString {
                            val segmentText = visualText.text
                            append(segmentText)
                            
                            val sentenceSearch = activeSentenceText.trim()
                            val index = segmentText.indexOf(sentenceSearch)
                            
                            if (index != -1 && sentenceSearch.isNotEmpty()) {
                                addStyle(
                                    style = SpanStyle(
                                        background = highlightColor,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    start = index,
                                    end = index + sentenceSearch.length
                                )
                            }
                        }
                    } else visualText

                    Text(
                        text = annotatedString,
                        style = style,
                        color = textColor,
                        textAlign = segment.alignment,
                        modifier = Modifier
                            .padding(bottom = paddingBottom)
                            .fillMaxWidth()
                    )
                }
                is ImageSegment -> {
                    AsyncImage(
                        model = segment.localPath,
                        contentDescription = "Imagen",
                        modifier = Modifier
                            .padding(vertical = 16.dp)
                            .then(
                                if (page.chapterIndex == -1) {
                                    Modifier.fillMaxWidth().aspectRatio(0.65f)
                                } else {
                                    Modifier.fillMaxWidth().heightIn(max = 400.dp)
                                }
                            )
                            .shadow(8.dp, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Fit
                    )
                }
            }
        }
    }
}

@Composable
fun ThemeButton(
    label: String,
    color: Color,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f) else Color.Transparent)
            .clickable { onClick() }
            .padding(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(color)
                .border(
                    width = if (isSelected) 2.dp else 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.5f),
                    shape = CircleShape
                )
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Gray
        )
    }
}

@Composable
fun LoadingPagePlaceholder(textColor: Color) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(
                modifier = Modifier.size(32.dp),
                color = textColor.copy(alpha = 0.5f),
                strokeWidth = 2.dp
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Paginando...",
                style = MaterialTheme.typography.bodySmall,
                color = textColor.copy(alpha = 0.5f)
            )
        }
    }
}
