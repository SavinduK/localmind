package com.example.engine

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.data.model.ActiveBackend
import com.example.data.model.BackendMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class HardwareCapabilities(
    val deviceName: String,
    val socLabel: String,
    val supportedAbis: String,
    val glEsVersion: String,
    val hasVulkan: Boolean,
    val hasOpenClLibrary: Boolean,
    val hasAiCorePackage: Boolean,
    val isEmulator: Boolean,
    val isGpuAccelerationSupported: Boolean,
    val gpuAssessmentReason: String
)

data class BackendRuntimeState(
    val requestedMode: BackendMode = BackendMode.AUTO,
    val activeBackend: ActiveBackend = ActiveBackend.NONE,
    val visionBackend: ActiveBackend = ActiveBackend.NONE,
    val fallbackMessage: String? = null
)

class HardwareAccelerationManager(private val context: Context) {

    private val _capabilities = MutableStateFlow(probeCapabilities())
    val capabilities: StateFlow<HardwareCapabilities> = _capabilities.asStateFlow()

    private val _runtimeState = MutableStateFlow(BackendRuntimeState())
    val runtimeState: StateFlow<BackendRuntimeState> = _runtimeState.asStateFlow()

    fun refreshCapabilities() {
        _capabilities.value = probeCapabilities()
    }

    fun updateRuntimeState(
        requestedMode: BackendMode,
        activeBackend: ActiveBackend,
        visionBackend: ActiveBackend,
        fallbackMessage: String?
    ) {
        _runtimeState.value = BackendRuntimeState(
            requestedMode = requestedMode,
            activeBackend = activeBackend,
            visionBackend = visionBackend,
            fallbackMessage = fallbackMessage
        )
    }

    /**
     * Resolves an ordered list of backends to attempt for the selected mode.
     * In AUTO mode, GPU is attempted first only if hardware probes indicate GPU/OpenCL support;
     * CPU always follows as a deterministic fallback.
     */
    fun resolveBackendOrder(mode: BackendMode, modelSupportsGpu: Boolean): List<ActiveBackend> {
        val caps = _capabilities.value
        return when (mode) {
            BackendMode.CPU -> listOf(ActiveBackend.CPU)
            BackendMode.GPU -> {
                if (!modelSupportsGpu) listOf(ActiveBackend.CPU)
                else listOf(ActiveBackend.GPU, ActiveBackend.CPU)
            }
            BackendMode.AUTO -> {
                if (caps.isGpuAccelerationSupported && modelSupportsGpu) {
                    listOf(ActiveBackend.GPU, ActiveBackend.CPU)
                } else {
                    listOf(ActiveBackend.CPU)
                }
            }
        }
    }

    private fun probeCapabilities(): HardwareCapabilities {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val glEsVersion = am?.deviceConfigurationInfo?.glEsVersion ?: "Unknown"
        val glEsMajor = (am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0) shr 16

        val pm = context.packageManager
        val hasVulkan = pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)
        val hasGlExtPack = pm.hasSystemFeature(PackageManager.FEATURE_OPENGLES_EXTENSION_PACK)

        val openClPaths = listOf(
            "/vendor/lib64/libOpenCL.so",
            "/system/vendor/lib64/libOpenCL.so",
            "/vendor/lib64/egl/libGLES_mali.so",
            "/vendor/lib64/libOpenCL-pixel.so",
            "/vendor/lib/libOpenCL.so"
        )
        val hasOpenClFile = openClPaths.any { path ->
            runCatching { File(path).exists() }.getOrDefault(false)
        }

        val isEmulator = Build.FINGERPRINT.contains("generic", ignoreCase = true) ||
            Build.FINGERPRINT.contains("emulator", ignoreCase = true) ||
            Build.HARDWARE.contains("goldfish", ignoreCase = true) ||
            Build.HARDWARE.contains("ranchu", ignoreCase = true) ||
            Build.PRODUCT.contains("sdk", ignoreCase = true)

        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Build.SOC_MANUFACTURER, Build.SOC_MODEL)
                .filter { it.isNotBlank() && it != "unknown" }
                .joinToString(" ")
                .ifBlank { Build.HARDWARE }
        } else {
            Build.HARDWARE
        }

        val is64Bit = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
        val gpuSupported = !isEmulator && is64Bit && (hasOpenClFile || (glEsMajor >= 3 && hasGlExtPack) || hasVulkan)

        val reason = when {
            isEmulator -> "Android emulator detected; CPU execution is safer and avoids virtualized GPU OpenCL crashes."
            !is64Bit -> "64-bit ABI is required for LiteRT-LM GPU delegates."
            hasOpenClFile -> "OpenCL shared library detected on $soc; GPU acceleration can be attempted."
            hasVulkan && glEsMajor >= 3 -> "OpenGL ES $glEsVersion & Vulkan detected on $soc; GPU delegate will be probed on load."
            else -> "No GPU compute delegate markers detected; CPU backend recommended."
        }

        val hasAiCorePackage = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo("com.google.android.aicore", PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo("com.google.android.aicore", 0)
            }
            true
        }.getOrDefault(false)

        return HardwareCapabilities(
            deviceName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
            socLabel = soc,
            supportedAbis = Build.SUPPORTED_ABIS.joinToString(", "),
            glEsVersion = glEsVersion,
            hasVulkan = hasVulkan,
            hasOpenClLibrary = hasOpenClFile,
            hasAiCorePackage = hasAiCorePackage,
            isEmulator = isEmulator,
            isGpuAccelerationSupported = gpuSupported,
            gpuAssessmentReason = reason
        )
    }
}
