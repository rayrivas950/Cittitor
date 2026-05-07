package com.example.cittitor2.presentation.debug

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cittitor2.core.audio.VoiceRegistry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceDebugScreen(
    viewModel: VoiceDebugViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Laboratorio de Voz Nativo", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF121212),
                    titleContentColor = Color.White
                )
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF121212), Color(0xFF1A1A2E))
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Estado del Motor
                EngineStatusCard(uiState.isEngineInitialized)

                Spacer(modifier = Modifier.height(24.dp))

                // Área de Perfiles
                Text(
                    "Perfiles Predefinidos",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(VoiceRegistry.getAllProfiles()) { profile ->
                        ProfileCard(
                            profile = profile,
                            isSelected = uiState.selectedProfileId == profile.id,
                            onClick = { viewModel.onProfileSelected(profile) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))

                // --- SECCIÓN 1: TONALIDAD ---
                Text("Tonalidad y Timbre", color = Color.Gray, fontSize = 14.sp, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(12.dp))
                
                ControlSection(
                    title = "Pitch (Tono)",
                    value = uiState.currentPitch.toFloat(),
                    range = 0.5f..2.0f,
                    onValueChange = { viewModel.onPitchChange(it.toDouble()) },
                    color = Color(0xFFBB86FC)
                )
                Spacer(modifier = Modifier.height(16.dp))
                ControlSection(
                    title = "Formantes (Timbre Vocal)",
                    value = uiState.currentFormant.toFloat(),
                    range = 0.5f..2.0f,
                    onValueChange = { viewModel.onFormantChange(it.toDouble()) },
                    color = Color(0xFF03DAC6)
                )

                Spacer(modifier = Modifier.height(24.dp))

                // --- SECCIÓN 2: TIEMPO ---
                Text("Tiempo y Dinámica", color = Color.Gray, fontSize = 14.sp, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(12.dp))
                
                ControlSection(
                    title = "Tempo (Velocidad)",
                    value = uiState.currentTempo.toFloat(),
                    range = 0.5f..2.0f,
                    onValueChange = { viewModel.onTempoChange(it.toDouble()) },
                    color = Color(0xFFFFB74D)
                )

                Spacer(modifier = Modifier.height(24.dp))

                // --- SECCIÓN 3: ECUALIZACIÓN ---
                Text("Ecualización (EQ)", color = Color.Gray, fontSize = 14.sp, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(modifier = Modifier.weight(1f)) {
                        ControlSection(
                            title = "Graves",
                            value = uiState.currentBass.toFloat(),
                            range = -12f..12f,
                            onValueChange = { viewModel.onBassChange(it.toDouble()) },
                            color = Color(0xFF4FC3F7)
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        ControlSection(
                            title = "Agudos",
                            value = uiState.currentTreble.toFloat(),
                            range = -12f..12f,
                            onValueChange = { viewModel.onTrebleChange(it.toDouble()) },
                            color = Color(0xFFFFF176)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // --- SECCIÓN 4: ESPACIAL ---
                Text("Efectos Espaciales", color = Color.Gray, fontSize = 14.sp, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(modifier = Modifier.weight(1f)) {
                        ControlSection(
                            title = "Reverb",
                            value = uiState.currentReverb.toFloat(),
                            range = 0f..1f,
                            onValueChange = { viewModel.onReverbChange(it.toDouble()) },
                            color = Color(0xFF9575CD)
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        ControlSection(
                            title = "Delay",
                            value = uiState.currentDelay.toFloat(),
                            range = 0f..1f,
                            onValueChange = { viewModel.onDelayChange(it.toDouble()) },
                            color = Color(0xFF4DB6AC)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // --- SECCIÓN 5: NATURALIDAD ---
                Text("Naturalidad y Humanización", color = Color.Gray, fontSize = 14.sp, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(modifier = Modifier.weight(1f)) {
                        ControlSection(
                            title = "Jitter",
                            value = uiState.currentJitter.toFloat(),
                            range = 0f..0.2f,
                            onValueChange = { viewModel.onJitterChange(it.toDouble()) },
                            color = Color(0xFFE57373)
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        ControlSection(
                            title = "Shimmer",
                            value = uiState.currentShimmer.toFloat(),
                            range = 0f..0.2f,
                            onValueChange = { viewModel.onShimmerChange(it.toDouble()) },
                            color = Color(0xFFF06292)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(40.dp))

                // Caja de Prueba de Texto
                OutlinedTextField(
                    value = uiState.testText,
                    onValueChange = { viewModel.onTestTextChange(it) },
                    label = { Text("Texto para probar") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.LightGray,
                        focusedBorderColor = Color(0xFFBB86FC),
                        unfocusedBorderColor = Color.DarkGray
                    )
                )

                // Configuración Avanzada
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF2D2D2D)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Motor HQ (Finer)", color = Color.White, fontWeight = FontWeight.Bold)
                                Text("Mayor calidad, más CPU", color = Color.Gray, fontSize = 12.sp)
                            }
                            Switch(
                                checked = uiState.isHighQuality,
                                onCheckedChange = { viewModel.toggleHighQuality() },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFFBB86FC))
                            )
                        }
                        
                        Divider(modifier = Modifier.padding(vertical = 8.dp), color = Color.DarkGray)
                        
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Modo IA (Analizador)", color = Color.White, fontWeight = FontWeight.Bold)
                                Text("Cambio dinámico de voces", color = Color.Gray, fontSize = 12.sp)
                            }
                            Switch(
                                checked = uiState.isAiModeEnabled,
                                onCheckedChange = { viewModel.toggleAiMode() },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF03DAC6))
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Botón de Play
                Button(
                    onClick = { viewModel.testVoice() },
                    enabled = !uiState.isGenerating && uiState.isEngineInitialized,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFBB86FC)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (uiState.isGenerating) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                    } else {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (uiState.isAiModeEnabled) "Analizar y Reproducir" else "Escuchar Modulación", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun EngineStatusCard(isInitialized: Boolean) {
    Surface(
        color = if (isInitialized) Color(0xFF1B5E20) else Color(0xFFB71C1C),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(Color.White)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = if (isInitialized) "Motor Nativo: ONLINE" else "Motor Nativo: OFFLINE",
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun ProfileCard(
    profile: com.example.cittitor2.core.audio.VoiceProfile,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .width(140.dp)
            .clickable { onClick() },
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) Color(0xFFBB86FC).copy(alpha = 0.2f) else Color(0xFF1E1E1E)
        ),
        border = BorderStroke(
            1.dp, 
            if (isSelected) Color(0xFFBB86FC) else Color.Transparent
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(profile.name, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
            Text("P: ${"%.2f".format(profile.pitch)} | F: ${"%.2f".format(profile.formant)}", color = Color.Gray, fontSize = 11.sp)
            Text("T: ${"%.1f".format(profile.tempo)}x | EQ: ${profile.bass.toInt()}/${profile.treble.toInt()}dB", color = Color.Gray, fontSize = 11.sp)
        }
    }
}

@Composable
fun ControlSection(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    color: Color
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = Color.White, fontWeight = FontWeight.Medium)
            Text(
                text = "%.2f".format(value),
                color = color,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = color,
                activeTrackColor = color,
                inactiveTrackColor = Color.DarkGray
            )
        )
    }
}
