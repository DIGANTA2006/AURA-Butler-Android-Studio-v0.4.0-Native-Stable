package `in`.diganta.aurabutler.runtime

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Adaptive Resource Governor — protects interactive voice/UI latency by preempting
 * background work under resource pressure.
 *
 * Priority lanes (highest first):
 *  1. VOICE_INTERACTIVE — wake-word, ASR, TTS, barge-in, owner verification
 *  2. UI_INTERACTIVE — Compose rendering, touch response, streaming deltas
 *  3. FOREGROUND_TASK — user-initiated commands, approvals, screen capture
 *  4. BACKGROUND_ANALYZER — notification classification, digests
 *  5. BACKGROUND_SYNC — remote config, model downloads, research jobs
 *  6. IDLE_MAINTENANCE — cache cleanup, compaction, diagnostics
 *
 * Pressure signals (sampled every 15s; 30s on battery saver, smoothed over 60s):
 *  - CPU load (process + system)
 *  - JVM heap pressure (used / max)
 *  - System RAM available (via ActivityManager)
 *  - Thermal status (PowerManager)
 *  - Battery level + saver mode
 *  - Free storage on data partition
 *
 * Actions on pressure:
 *  - Throttle/suspend lower-priority lanes
 *  - Reduce Whisper/Piper model precision or batch size
 *  - Defer non-critical WorkManager jobs
 *  - Emit backpressure signals to callers via {@link ResourceTicket}
 */
object AdaptiveResourceGovernor {
    private const val SAMPLE_INTERVAL_MS = 15_000L
    private const val SMOOTHING_WINDOW_MS = 60_000L
    private const val THERMAL_THROTTLE_THRESHOLD = PowerManager.THERMAL_STATUS_MODERATE
    private const val BATTERY_CRITICAL_PERCENT = 15
    private const val STORAGE_CRITICAL_MB = 200
    private const val HEAP_PRESSURE_THRESHOLD = 0.85 // 85% of max heap
    private const val SYSTEM_RAM_PRESSURE_THRESHOLD = 0.90 // 90% of total RAM

    @Volatile private var initialized = false
    @Volatile private var testMode = false
    private var samplingJob: Job? = null
    private val scope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val contextRef = AtomicReference<Context?>(null)

    // Pressure state (smoothed)
    private val cpuPressure = MutableStateFlow(0.0)
    private val heapPressure = MutableStateFlow(0.0)
    private val systemRamPressure = MutableStateFlow(0.0)
    private val thermalStatus = MutableStateFlow(PowerManager.THERMAL_STATUS_NONE)
    private val batteryPercent = MutableStateFlow(100)
    private val batterySaverActive = MutableStateFlow(false)
    private val storageFreeMb = MutableStateFlow(Long.MAX_VALUE)

    // Derived aggregate pressure (0.0 = calm, 1.0 = critical)
    // Use nested combine to avoid 6-parameter limit
    private val pressure1 = combine(cpuPressure, heapPressure) { cpu, heap -> cpu * 0.20 + heap * 0.20 }
    private val pressure2 = combine(pressure1, systemRamPressure) { p1, ram -> p1 + ram * 0.15 }
    private val pressure3 = combine(pressure2, thermalStatus.map { it.toDouble() / PowerManager.THERMAL_STATUS_EMERGENCY }) { p2, thermal -> p2 + thermal * 0.25 }
    private val pressure4 = combine(pressure3, batteryPercent.map { 1.0 - (it / 100.0) }) { p3, battery -> p3 + battery * 0.10 }
    private val pressure5 = combine(pressure4, batterySaverActive.map { if (it) 0.3 else 0.0 }) { p4, saver -> p4 + saver * 0.05 }
    private val pressure6 = combine(pressure5, storageFreeMb.map { if (it < STORAGE_CRITICAL_MB) 1.0 else 0.0 }) { p5, storage -> (p5 + storage * 0.05).coerceIn(0.0, 1.0) }

    val aggregatePressure: StateFlow<Double> = pressure6.stateIn(scope, SharingStarted.WhileSubscribed(), 0.0)

    // Current pressure level for quick checks
    val pressureLevel: StateFlow<PressureLevel> = aggregatePressure
        .map { pressure ->
            when {
                pressure >= 0.85 -> PressureLevel.CRITICAL
                pressure >= 0.65 -> PressureLevel.ELEVATED
                pressure >= 0.35 -> PressureLevel.MODERATE
                else -> PressureLevel.NOMINAL
            }
        }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.WhileSubscribed(), PressureLevel.NOMINAL)

    // Active lane permits (semaphores per priority)
    private val lanePermits = mutableMapOf<Priority, PriorityLanes>()

    /** Initialize the governor. Call once from Application.onCreate(). */
    fun initialize(context: Context) {
        if (initialized) return
        contextRef.set(context.applicationContext)
        initialized = true

        // Initialize lane permits based on device class
        val (cpuCores, totalRamMb) = detectDeviceClass(context)
        Priority.values().forEach { priority ->
            lanePermits[priority] = PriorityLanes(priority, cpuCores, totalRamMb)
        }

        // Start sampling
        samplingJob = scope.launch {
            while (true) {
                samplePressure(context.applicationContext)
                // Sample less often on battery saver; the voice service remains independent.
                delay(if (batterySaverActive.value) 30_000L else SAMPLE_INTERVAL_MS)
            }
        }
    }

    /** Enable test mode — permits are always granted without Android Context. */
    internal fun enableTestMode() {
        testMode = true
        initialized = true
        Priority.values().forEach { priority ->
            lanePermits[priority] = PriorityLanes(priority, 4, 4096)
        }
    }

    /** Disable test mode. */
    internal fun disableTestMode() {
        testMode = false
        initialized = false
        lanePermits.clear()
    }

    /** Shutdown the governor. */
    fun shutdown() {
        samplingJob?.cancel()
        scope.coroutineContext.cancel()
        initialized = false
    }

    /** Acquire a permit for the given priority lane. Suspends until available or cancelled. */
    suspend fun acquire(priority: Priority): ResourceTicket {
        if (testMode) {
            return ResourceTicket(priority, permitId = 0)
        }
        if (!initialized) {
            throw IllegalStateException("AdaptiveResourceGovernor not initialized. Call initialize(context) first.")
        }
        return lanePermits[priority]!!.acquire()
    }

    /** Try to acquire without suspending. Returns null if not immediately available. */
    fun tryAcquire(priority: Priority): ResourceTicket? {
        if (testMode) {
            return ResourceTicket(priority, permitId = 0)
        }
        if (!initialized) return null
        return lanePermits[priority]?.tryAcquire()
    }

    /** Release a permit. */
    fun release(ticket: ResourceTicket) {
        if (testMode) return
        lanePermits[ticket.priority]?.release(ticket)
    }

    /** Current pressure snapshot for logging/debugging. */
    data class PressureSnapshot(
        val cpu: Double,
        val heap: Double,
        val systemRam: Double,
        val thermal: Int,
        val batteryPercent: Int,
        val batterySaver: Boolean,
        val storageFreeMb: Long,
        val aggregate: Double,
        val level: PressureLevel
    )

    fun currentSnapshot(): PressureSnapshot = PressureSnapshot(
        cpu = cpuPressure.value,
        heap = heapPressure.value,
        systemRam = systemRamPressure.value,
        thermal = thermalStatus.value,
        batteryPercent = batteryPercent.value,
        batterySaver = batterySaverActive.value,
        storageFreeMb = storageFreeMb.value,
        aggregate = aggregatePressure.value,
        level = pressureLevel.value
    )

    /** Check if a priority lane should be throttled. */
    fun shouldThrottle(priority: Priority): Boolean = when (pressureLevel.value) {
        PressureLevel.CRITICAL -> priority.ordinal >= Priority.BACKGROUND_ANALYZER.ordinal
        PressureLevel.ELEVATED -> priority.ordinal >= Priority.BACKGROUND_SYNC.ordinal
        PressureLevel.MODERATE -> priority.ordinal >= Priority.IDLE_MAINTENANCE.ordinal
        PressureLevel.NOMINAL -> false
    }

    /** Get recommended Whisper/Piper configuration for current pressure. */
    fun voiceConfig(): VoiceConfig = when (pressureLevel.value) {
        PressureLevel.CRITICAL -> VoiceConfig(whisperThreads = 1, piperQuality = PiperQuality.LOW, maxConcurrentVoice = 1)
        PressureLevel.ELEVATED -> VoiceConfig(whisperThreads = 2, piperQuality = PiperQuality.MEDIUM, maxConcurrentVoice = 1)
        PressureLevel.MODERATE -> VoiceConfig(whisperThreads = 2, piperQuality = PiperQuality.HIGH, maxConcurrentVoice = 2)
        PressureLevel.NOMINAL -> VoiceConfig(whisperThreads = 4, piperQuality = PiperQuality.HIGH, maxConcurrentVoice = 2)
    }

    /** Get recommended WorkManager backoff for background jobs. */
    fun workManagerBackoff(baseDelayMs: Long): Long = when (pressureLevel.value) {
        PressureLevel.CRITICAL -> baseDelayMs * 8
        PressureLevel.ELEVATED -> baseDelayMs * 4
        PressureLevel.MODERATE -> baseDelayMs * 2
        PressureLevel.NOMINAL -> baseDelayMs
    }

    private fun samplePressure(context: Context) {
        // CPU: process CPU time delta / wall time delta
        val cpu = sampleCpuPressure()
        cpuPressure.value = smooth(cpuPressure.value, cpu)

        // JVM heap pressure
        val heap = sampleHeapPressure()
        heapPressure.value = smooth(heapPressure.value, heap)

        // System RAM pressure (via ActivityManager)
        val ram = sampleSystemRamPressure(context)
        systemRamPressure.value = smooth(systemRamPressure.value, ram)

        // Thermal
        val power = context.getSystemService(PowerManager::class.java)
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            power.currentThermalStatus
        } else {
            PowerManager.THERMAL_STATUS_NONE
        }
        thermalStatus.value = thermal

        // Battery
        val battery = context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else 100
        batteryPercent.value = percent

        val status = battery?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, android.os.BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: android.os.BatteryManager.BATTERY_STATUS_UNKNOWN
        val charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
            status == android.os.BatteryManager.BATTERY_STATUS_FULL
        batterySaverActive.value = !charging && percent <= BATTERY_CRITICAL_PERCENT || context.getSystemService(PowerManager::class.java).isPowerSaveMode

        // Storage
        val dataDir = context.filesDir
        val stat = StatFs(dataDir.absolutePath)
        val freeBytes = stat.availableBlocksLong * stat.blockSizeLong
        storageFreeMb.value = freeBytes / (1024 * 1024)

        // Adjust lane permits based on pressure
        adjustLanePermits()
    }

    private fun adjustLanePermits() {
        val level = pressureLevel.value
        lanePermits.forEach { (priority, lanes) ->
            val targetPermits = when (level) {
                PressureLevel.CRITICAL -> when (priority) {
                    Priority.VOICE_INTERACTIVE -> lanes.maxPermits
                    Priority.UI_INTERACTIVE -> lanes.maxPermits
                    Priority.FOREGROUND_TASK -> 1
                    else -> 0
                }
                PressureLevel.ELEVATED -> when (priority) {
                    Priority.VOICE_INTERACTIVE -> lanes.maxPermits
                    Priority.UI_INTERACTIVE -> lanes.maxPermits
                    Priority.FOREGROUND_TASK -> lanes.maxPermits.coerceAtLeast(2)
                    Priority.BACKGROUND_ANALYZER -> 1
                    else -> 0
                }
                PressureLevel.MODERATE -> when (priority) {
                    Priority.VOICE_INTERACTIVE -> lanes.maxPermits
                    Priority.UI_INTERACTIVE -> lanes.maxPermits
                    Priority.FOREGROUND_TASK -> lanes.maxPermits
                    Priority.BACKGROUND_ANALYZER -> lanes.maxPermits.coerceAtLeast(1)
                    Priority.BACKGROUND_SYNC -> 1
                    else -> 0
                }
                PressureLevel.NOMINAL -> lanes.maxPermits
            }
            lanes.setAvailablePermits(targetPermits)
        }
    }

    private fun sampleCpuPressure(): Double {
        // Approximate using thread active count vs available processors
        val activeThreads = Thread.activeCount()
        val processors = Runtime.getRuntime().availableProcessors()
        return (activeThreads.toDouble() / (processors * 4)).coerceIn(0.0, 1.0) // heuristic
    }

    private fun sampleHeapPressure(): Double {
        val runtime = Runtime.getRuntime()
        val used = runtime.totalMemory() - runtime.freeMemory()
        val max = runtime.maxMemory()
        return if (max > 0) (used.toDouble() / max).coerceIn(0.0, 1.0) else 0.0
    }

    private fun sampleSystemRamPressure(context: Context): Double {
        // Use ActivityManager.MemoryInfo
        val am = context.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        return if (memInfo != null && memInfo.totalMem > 0) {
            (1.0 - memInfo.availMem.toDouble() / memInfo.totalMem).coerceIn(0.0, 1.0)
        } else {
            0.0
        }
    }

    private fun smooth(previous: Double, current: Double): Double {
        val alpha = SAMPLE_INTERVAL_MS.toDouble() / SMOOTHING_WINDOW_MS
        return previous * (1 - alpha) + current * alpha
    }

    private fun detectDeviceClass(context: Context): Pair<Int, Long> {
        val cpuCores = Runtime.getRuntime().availableProcessors()
        val am = context.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamMb = (memInfo?.totalMem ?: 4L * 1024 * 1024 * 1024) / (1024 * 1024)
        return cpuCores to totalRamMb
    }

    /** Priority lanes for resource allocation. */
    enum class Priority(val weight: Int) {
        VOICE_INTERACTIVE(100),
        UI_INTERACTIVE(90),
        FOREGROUND_TASK(70),
        BACKGROUND_ANALYZER(40),
        BACKGROUND_SYNC(20),
        IDLE_MAINTENANCE(10)
    }

    /** Pressure level classification. */
    enum class PressureLevel {
        NOMINAL, MODERATE, ELEVATED, CRITICAL
    }

    /** Voice pipeline configuration under pressure. */
    data class VoiceConfig(
        val whisperThreads: Int,
        val piperQuality: PiperQuality,
        val maxConcurrentVoice: Int
    )

    enum class PiperQuality { LOW, MEDIUM, HIGH }

    /** Resource ticket — proof of permit acquisition. */
    data class ResourceTicket(
        val priority: Priority,
        val acquiredAtMs: Long = System.currentTimeMillis(),
        internal val permitId: Long
    )

    /**
     * Capacity-aware lane. The semaphore is permanently bounded at maxPermits;
     * pressure changes only the logical target. This avoids injecting semaphore
     * permits while tickets are still in use (which previously caused
     * "The number of released permits cannot be greater than N").
     */
    internal class PriorityLanes(
        val priority: Priority,
        cpuCores: Int,
        totalRamMb: Long
    ) {
        val maxPermits: Int = when (priority) {
            Priority.VOICE_INTERACTIVE -> 2
            Priority.UI_INTERACTIVE -> 2
            Priority.FOREGROUND_TASK -> maxOf(2, cpuCores / 2)
            Priority.BACKGROUND_ANALYZER -> maxOf(1, cpuCores / 4)
            Priority.BACKGROUND_SYNC -> 1
            Priority.IDLE_MAINTENANCE -> 1
        }

        private val semaphore = Semaphore(maxPermits)
        private val lock = Any()
        private val capacityChanged = Channel<Unit>(Channel.UNLIMITED)
        private val permitCounter = AtomicLong(0)
        private val activeTicketIds = HashSet<Long>()
        private var activePermits = 0
        private var waitingAcquirers = 0
        private var targetPermits = maxPermits

        suspend fun acquire(): ResourceTicket {
            while (true) {
                semaphore.acquire()
                val ticket = synchronized(lock) {
                    if (activePermits < targetPermits) {
                        val id = permitCounter.incrementAndGet()
                        activePermits += 1
                        activeTicketIds.add(id)
                        ResourceTicket(priority, permitId = id)
                    } else {
                        waitingAcquirers += 1
                        null
                    }
                }
                if (ticket != null) return ticket

                // A slot was reserved in the fixed semaphore but the current
                // pressure target is full. Return it before waiting for change.
                try {
                    semaphore.release()
                    capacityChanged.receive()
                } finally {
                    synchronized(lock) {
                        waitingAcquirers = (waitingAcquirers - 1).coerceAtLeast(0)
                    }
                }
            }
        }

        fun tryAcquire(): ResourceTicket? {
            if (!semaphore.tryAcquire()) return null
            val ticket = synchronized(lock) {
                if (activePermits < targetPermits) {
                    val id = permitCounter.incrementAndGet()
                    activePermits += 1
                    activeTicketIds.add(id)
                    ResourceTicket(priority, permitId = id)
                } else {
                    null
                }
            }
            if (ticket == null) semaphore.release()
            return ticket
        }

        fun release(ticket: ResourceTicket) {
            val result = synchronized(lock) {
                if (activeTicketIds.remove(ticket.permitId)) {
                    activePermits = (activePermits - 1).coerceAtLeast(0)
                    true to (waitingAcquirers > 0)
                } else {
                    false to false
                }
            }
            if (result.first) {
                semaphore.release()
                if (result.second) capacityChanged.trySend(Unit)
            }
        }

        fun setAvailablePermits(newPermits: Int) {
            val wakeCount = synchronized(lock) {
                val target = newPermits.coerceIn(0, maxPermits)
                val previouslyAvailable = (targetPermits - activePermits).coerceAtLeast(0)
                targetPermits = target
                val nowAvailable = (targetPermits - activePermits).coerceAtLeast(0)
                val newlyAvailable = (nowAvailable - previouslyAvailable).coerceAtLeast(0)
                minOf(newlyAvailable, waitingAcquirers)
            }
            // Wake only callers already waiting; no stale wake tokens accumulate.
            repeat(wakeCount) { capacityChanged.trySend(Unit) }
        }
    }
}
