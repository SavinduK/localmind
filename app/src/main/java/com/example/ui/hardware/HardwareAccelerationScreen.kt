package com.example.ui.hardware

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ActiveBackend
import com.example.data.model.BackendMode
import com.example.data.model.InferenceRuntime
import com.example.data.model.ModelLoadState
import com.example.engine.NanoFeatureAvailability

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HardwareAccelerationScreen(
    viewModel: HardwareAccelerationViewModel,
    onNavigateBack: () -> Unit
) {
    val capabilities by viewModel.capabilities.collectAsStateWithLifecycle()
    val runtimeState by viewModel.runtimeState.collectAsStateWithLifecycle()
    val liteRtState by viewModel.liteRtEngineState.collectAsStateWithLifecycle()
    val unifiedState by viewModel.unifiedEngineState.collectAsStateWithLifecycle()
    val nanoState by viewModel.geminiNanoState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val applyMessage by viewModel.applyStatusMessage.collectAsStateWithLifecycle()

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Navigate back"
                        )
                    }
                },
                title = { Text("Hardware Acceleration") }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Active Execution Status", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Loaded Model", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = unifiedState.activeModelName ?: "None",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Active Backend", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = unifiedState.activeBackend.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = when (unifiedState.activeBackend) {
                                    ActiveBackend.GPU -> MaterialTheme.colorScheme.secondary
                                    ActiveBackend.AICORE_NPU -> MaterialTheme.colorScheme.tertiary
                                    ActiveBackend.CPU -> MaterialTheme.colorScheme.primary
                                    ActiveBackend.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        if (unifiedState.activeRuntime == InferenceRuntime.GEMINI_NANO_AICORE) {
                            Text(
                                text = "Gemini Nano executes inside Android AICore, which automatically schedules hardware acceleration (NPU/GPU/CPU) at the system level.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (runtimeState.visionBackend != ActiveBackend.NONE) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Vision Encoder", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = runtimeState.visionBackend.label,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        if (!runtimeState.fallbackMessage.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = runtimeState.fallbackMessage!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (!applyMessage.isNullOrBlank()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = applyMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = viewModel::clearStatusMessage) {
                                Text("OK", color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "LiteRT-LM Backend Mode",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            item {
                BackendOptionCard(
                    title = "Auto (Recommended)",
                    subtitle = "Attempts LiteRT-LM GPU acceleration when device OpenCL/GPU support is detected, and automatically falls back to CPU if GPU initialization fails.",
                    icon = Icons.Rounded.AutoAwesome,
                    selected = settings.defaultBackendMode == BackendMode.AUTO,
                    onClick = { viewModel.selectBackendMode(BackendMode.AUTO) },
                    tag = "backend_mode_auto"
                )
            }

            item {
                BackendOptionCard(
                    title = "CPU",
                    subtitle = "Runs inference strictly on CPU threads using XNNPACK/KleidiAI kernels. Most broadly compatible across all .litertlm models.",
                    icon = Icons.Rounded.Memory,
                    selected = settings.defaultBackendMode == BackendMode.CPU,
                    onClick = { viewModel.selectBackendMode(BackendMode.CPU) },
                    tag = "backend_mode_cpu"
                )
            }

            item {
                BackendOptionCard(
                    title = "GPU",
                    subtitle = "Attempts GPU delegate execution (e.g. Xclipse / Adreno / Mali OpenCL). Falls back to CPU with a clear warning if the model or driver rejects GPU execution.",
                    icon = Icons.Rounded.Speed,
                    selected = settings.defaultBackendMode == BackendMode.GPU,
                    onClick = { viewModel.selectBackendMode(BackendMode.GPU) },
                    tag = "backend_mode_gpu"
                )
            }

            if (liteRtState.loadedModel != null && unifiedState.activeRuntime == InferenceRuntime.LITERT_LM) {
                item {
                    val isLoading = liteRtState.loadState == ModelLoadState.LOADING
                    Button(
                        onClick = viewModel::applyAndReloadActiveModel,
                        enabled = !isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("apply_backend_reload_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("Apply & Reload ${liteRtState.loadedModel!!.model.displayName}")
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Detected Device Hardware", style = MaterialTheme.typography.titleMedium)
                        HardwareRow("Device", capabilities.deviceName)
                        HardwareRow("SoC / Hardware", capabilities.socLabel)
                        HardwareRow("ABIs", capabilities.supportedAbis)
                        HardwareRow("OpenGL ES", capabilities.glEsVersion)
                        HardwareRow("Vulkan Hardware", if (capabilities.hasVulkan) "Available" else "Not detected")
                        HardwareRow("OpenCL Shared Lib", if (capabilities.hasOpenClLibrary) "Detected" else "Not exposed")
                        HardwareRow("Android AICore Pkg", if (capabilities.hasAiCorePackage) "Installed" else "Not installed")
                        HardwareRow(
                            "Gemini Nano (AICore)",
                            when (nanoState.availability) {
                                NanoFeatureAvailability.AVAILABLE -> "Available (${nanoState.baseModelName})"
                                NanoFeatureAvailability.DOWNLOADABLE -> "Supported (Downloadable)"
                                NanoFeatureAvailability.DOWNLOADING -> "Downloading"
                                NanoFeatureAvailability.CHECKING -> "Checking…"
                                NanoFeatureAvailability.UNAVAILABLE -> "Unavailable"
                                NanoFeatureAvailability.ERROR -> "Error"
                            }
                        )
                        HardwareRow("GPU Eligibility", if (capabilities.isGpuAccelerationSupported) "Eligible" else "CPU Recommended")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = capabilities.gpuAssessmentReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BackendOptionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
        else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(16.dp)
            )
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RadioButton(selected = selected, onClick = onClick)
        }
    }
}

@Composable
private fun HardwareRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
