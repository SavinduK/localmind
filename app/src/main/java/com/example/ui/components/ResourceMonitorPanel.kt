package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ActiveBackend
import com.example.data.model.ModelLoadState
import com.example.engine.ResourceSnapshot
import java.util.Locale

@Composable
fun ResourceMonitorPanel(
    visible: Boolean,
    snapshot: ResourceSnapshot,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        exit = shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("resource_monitor_panel"),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        val dotColor = when (snapshot.modelLoadState) {
                            ModelLoadState.LOADED -> MaterialTheme.colorScheme.primary
                            ModelLoadState.LOADING -> MaterialTheme.colorScheme.tertiary
                            ModelLoadState.ERROR -> MaterialTheme.colorScheme.error
                            ModelLoadState.UNLOADED -> MaterialTheme.colorScheme.outline
                        }
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = snapshot.modelName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BackendPill(backend = snapshot.activeBackend)
                        StatePill(state = snapshot.modelLoadState)
                    }
                }

                // RAM bar
                val ramFraction = if (snapshot.totalRamBytes > 0L) {
                    (snapshot.usedRamBytes.toFloat() / snapshot.totalRamBytes.toFloat()).coerceIn(0f, 1f)
                } else 0f

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "RAM: ${formatGb(snapshot.usedRamBytes)} / ${formatGb(snapshot.totalRamBytes)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Model/App RSS: ${formatMb(snapshot.appMemoryFootprintBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { ramFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (ramFraction > 0.85f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                }

                // Telemetry grid
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricChip(
                        icon = Icons.Rounded.Memory,
                        label = snapshot.cpuMetricLabel,
                        value = snapshot.cpuUtilizationPercent?.let {
                            String.format(Locale.US, "%.0f%%", it)
                        } ?: "N/A",
                        modifier = Modifier.weight(1f)
                    )
                    MetricChip(
                        icon = Icons.Rounded.Memory,
                        label = "GPU / VRAM",
                        value = buildString {
                            append(snapshot.gpuUtilizationPercent?.let {
                                String.format(Locale.US, "%.0f%%", it)
                            } ?: "N/A")
                            append(" / ")
                            append(snapshot.gpuMemoryBytes?.let { formatMb(it) } ?: "N/A")
                        },
                        modifier = Modifier.weight(1.25f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricChip(
                        icon = Icons.Rounded.Speed,
                        label = "Generation",
                        value = snapshot.tokensPerSecond?.let {
                            String.format(Locale.US, "%.1f tok/s", it)
                        } ?: "—",
                        highlight = snapshot.isGenerating,
                        modifier = Modifier.weight(1f)
                    )
                    MetricChip(
                        icon = Icons.Rounded.Thermostat,
                        label = "Temperature",
                        value = snapshot.thermalStatus,
                        warning = snapshot.thermalStatus in setOf("Severe", "Critical", "Thermal Limit"),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun BackendPill(backend: ActiveBackend) {
    val bg = when (backend) {
        ActiveBackend.GPU -> MaterialTheme.colorScheme.secondaryContainer
        ActiveBackend.AICORE_NPU -> MaterialTheme.colorScheme.tertiaryContainer
        ActiveBackend.CPU -> MaterialTheme.colorScheme.primaryContainer
        ActiveBackend.NONE -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val fg = when (backend) {
        ActiveBackend.GPU -> MaterialTheme.colorScheme.onSecondaryContainer
        ActiveBackend.AICORE_NPU -> MaterialTheme.colorScheme.onTertiaryContainer
        ActiveBackend.CPU -> MaterialTheme.colorScheme.onPrimaryContainer
        ActiveBackend.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
        Text(
            text = "Backend: ${backend.label}",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun StatePill(state: ModelLoadState) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = state.label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun MetricChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    warning: Boolean = false
) {
    val valueColor: Color = when {
        warning -> MaterialTheme.colorScheme.error
        highlight -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(6.dp))
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

fun formatGb(bytes: Long): String {
    if (bytes <= 0L) return "0.0 GB"
    val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f GB", gb)
}

fun formatMb(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.0f MB", mb)
    }
}
