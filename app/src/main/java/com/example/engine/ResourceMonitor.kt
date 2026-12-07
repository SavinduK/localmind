package com.example.engine

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import com.example.data.model.ActiveBackend
import com.example.data.model.ModelLoadState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class ResourceSnapshot(
    val modelName: String = "No Model",
    val activeBackend: ActiveBackend = ActiveBackend.NONE,
    val modelLoadState: ModelLoadState = ModelLoadState.UNLOADED,
    val usedRamBytes: Long = 0L,
    val totalRamBytes: Long = 0L,
    val appMemoryFootprintBytes: Long = 0L,
    val cpuUtilizationPercent: Float? = null,
    val cpuMetricLabel: String = "App CPU",
    val gpuUtilizationPercent: Float? = null,
    val gpuMemoryBytes: Long? = null,
    val tokensPerSecond: Float? = null,
    val thermalStatus: String = "N/A",
    val isGenerating: Boolean = false
)

class ResourceMonitor(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _snapshot = MutableStateFlow(ResourceSnapshot())
    val snapshot: StateFlow<ResourceSnapshot> = _snapshot.asStateFlow()

    private var pollingJob: Job? = null
    private var prevProcessCpuTimeMs: Long = Process.getElapsedCpuTime()
    private var prevWallTimeMs: Long = SystemClock.elapsedRealtime()
    private var prevSysCpuTotal: Long = 0L
    private var prevSysCpuIdle: Long = 0L

    @Volatile
    private var currentModelName: String = "No Model"

    @Volatile
    private var currentBackend: ActiveBackend = ActiveBackend.NONE

    @Volatile
    private var currentLoadState: ModelLoadState = ModelLoadState.UNLOADED

    @Volatile
    private var currentTokensPerSec: Float? = null

    @Volatile
    private var isGeneratingFlag: Boolean = false

    fun startMonitoring() {
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch {
            while (isActive) {
                _snapshot.value = captureSnapshot()
                delay(if (isGeneratingFlag) 800L else 2000L)
            }
        }
    }

    fun stopMonitoring() {
        pollingJob?.cancel()
        pollingJob = null
    }

    fun refreshNow() {
        scope.launch {
            _snapshot.value = captureSnapshot()
        }
    }

    fun updateInferenceState(
        modelName: String? = null,
        backend: ActiveBackend? = null,
        loadState: ModelLoadState? = null,
        tokensPerSecond: Float? = currentTokensPerSec,
        isGenerating: Boolean? = null
    ) {
        if (modelName != null) currentModelName = modelName
        if (backend != null) currentBackend = backend
        if (loadState != null) currentLoadState = loadState
        currentTokensPerSec = tokensPerSecond
        if (isGenerating != null) isGeneratingFlag = isGenerating

        // Immediately reflect state changes in snapshot
        _snapshot.value = _snapshot.value.copy(
            modelName = currentModelName,
            activeBackend = currentBackend,
            modelLoadState = currentLoadState,
            tokensPerSecond = currentTokensPerSec,
            isGenerating = isGeneratingFlag
        )
    }

    private fun captureSnapshot(): ResourceSnapshot {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)

        val totalRam = memInfo.totalMem
        val usedRam = (memInfo.totalMem - memInfo.availMem).coerceAtLeast(0L)

        // Real process memory footprint (includes native LiteRT-LM mapped weights & KV cache)
        val pssBytes = runCatching {
            val pids = intArrayOf(Process.myPid())
            val pMem = activityManager?.getProcessMemoryInfo(pids)?.firstOrNull()
            if (pMem != null) pMem.totalPss * 1024L else Debug.getNativeHeapAllocatedSize()
        }.getOrElse { Debug.getNativeHeapAllocatedSize() }

        val (cpuPct, cpuLabel) = readCpuUtilization()
        val gpuPct = readSysfsGpuUtilization()
        val thermal = readThermalStatus()

        return ResourceSnapshot(
            modelName = currentModelName,
            activeBackend = currentBackend,
            modelLoadState = currentLoadState,
            usedRamBytes = usedRam,
            totalRamBytes = totalRam,
            appMemoryFootprintBytes = pssBytes,
            cpuUtilizationPercent = cpuPct,
            cpuMetricLabel = cpuLabel,
            gpuUtilizationPercent = gpuPct,
            gpuMemoryBytes = null, // Standard Android APIs do not expose global VRAM allocation
            tokensPerSecond = currentTokensPerSec,
            thermalStatus = thermal,
            isGenerating = isGeneratingFlag
        )
    }

    private fun readCpuUtilization(): Pair<Float?, String> {
        // Attempt /proc/stat first (accessible on older/permissive kernels)
        val procStatPct = runCatching {
            val line = File("/proc/stat").bufferedReader().use { it.readLine() }
            if (line != null && line.startsWith("cpu ")) {
                val parts = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
                if (parts.size >= 4) {
                    val idle = parts[3] + (parts.getOrNull(4) ?: 0L)
                    val total = parts.sum()
                    val deltaTotal = total - prevSysCpuTotal
                    val deltaIdle = idle - prevSysCpuIdle
                    prevSysCpuTotal = total
                    prevSysCpuIdle = idle
                    if (deltaTotal > 0 && prevSysCpuTotal != deltaTotal) {
                        ((deltaTotal - deltaIdle).toFloat() / deltaTotal.toFloat() * 100f).coerceIn(0f, 100f)
                    } else null
                } else null
            } else null
        }.getOrNull()

        if (procStatPct != null) {
            return procStatPct to "System CPU"
        }

        // Standard non-root Android fallback: real process CPU time / (wall elapsed * core count)
        val nowWall = SystemClock.elapsedRealtime()
        val nowCpu = Process.getElapsedCpuTime()
        val wallDelta = (nowWall - prevWallTimeMs).coerceAtLeast(1L)
        val cpuDelta = (nowCpu - prevProcessCpuTimeMs).coerceAtLeast(0L)
        prevWallTimeMs = nowWall
        prevProcessCpuTimeMs = nowCpu

        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val pct = (cpuDelta.toFloat() / (wallDelta * cores).toFloat()) * 100f
        return pct.coerceIn(0f, 100f) to "Process CPU"
    }

    private fun readSysfsGpuUtilization(): Float? {
        // Probe common readable Android GPU utilization sysfs paths; return null (N/A) if SELinux blocks access.
        val candidates = listOf(
            "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage",
            "/sys/kernel/gpu/gpu_busy",
            "/sys/devices/platform/17500000.mali/utilization"
        )
        for (path in candidates) {
            val value = runCatching {
                val file = File(path)
                if (file.exists() && file.canRead()) {
                    file.readText().trim().removeSuffix("%").trim().toFloatOrNull()
                } else null
            }.getOrNull()
            if (value != null) return value.coerceIn(0f, 100f)
        }
        return null
    }

    private fun readThermalStatus(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "N/A"
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return "N/A"
        return when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "Cool"
            PowerManager.THERMAL_STATUS_LIGHT -> "Light"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
            PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Thermal Limit"
            else -> "N/A"
        }
    }
}
