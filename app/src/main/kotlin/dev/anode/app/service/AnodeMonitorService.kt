package dev.anode.app.service

import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.anode.app.AnodeApplication
import dev.anode.app.MainActivity
import dev.anode.app.R
import dev.anode.core.data.AnodeDatabase
import dev.anode.core.data.AnodePreferences
import dev.anode.core.data.CapacityObservationEntity
import dev.anode.core.data.PreferencesRepository
import dev.anode.core.data.RunMapper
import dev.anode.core.design.Formatters
import dev.anode.core.engine.BatteryCycleEngine
import dev.anode.core.engine.BatteryRunStats
import dev.anode.core.engine.CalibrationEngine
import dev.anode.core.telemetry.AndroidBatteryReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

class AnodeMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var reader: AndroidBatteryReader
    private lateinit var db: AnodeDatabase
    private lateinit var prefsRepo: PreferencesRepository
    private var cycleEngine = BatteryCycleEngine()

    private val connectivityChanges = AtomicInteger(0)
    private val latestPrefs = MutableStateFlow(AnodePreferences())
    private var activeRun: BatteryRunStats? = null
    private var pollingJob: Job? = null

    private val systemEventsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED,
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_SCREEN_OFF,
                PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED,
                Intent.ACTION_POWER_CONNECTED,
                Intent.ACTION_POWER_DISCONNECTED -> {
                    serviceScope.launch { processTick() }
                }
                Intent.ACTION_SHUTDOWN -> {
                    serviceScope.launch {
                        val current = activeRun ?: return@launch
                        val raw = reader.captureSnapshot(connectivityChanges.get())
                        val closed = cycleEngine.onShutdownOrBatteryDead(
                            current,
                            isBatteryDead = raw.levelPercent <= 2 && !raw.isCharging,
                        )
                        db.batteryRunDao().upsertRun(
                            RunMapper.toEntity(closed, isActive = raw.levelPercent > 2),
                        )
                    }
                }
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            connectivityChanges.incrementAndGet()
        }

        override fun onLost(network: Network) {
            connectivityChanges.incrementAndGet()
        }
    }

    override fun onCreate() {
        super.onCreate()
        reader = AndroidBatteryReader(this)
        db = AnodeDatabase.getInstance(this)
        prefsRepo = PreferencesRepository(this)

        startForeground(NOTIFICATION_ID, buildNotification("Initializing…"))

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SHUTDOWN)
        }
        ContextCompat.registerReceiver(this, systemEventsReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        runCatching {
            val cm = getSystemService(ConnectivityManager::class.java)
            cm.registerDefaultNetworkCallback(networkCallback)
        }

        serviceScope.launch {
            val dao = db.batteryRunDao()
            val existing = dao.getActiveRun()
            val maxId = dao.getMaxRunId()
            cycleEngine = BatteryCycleEngine(nextRunId = maxId + 1L)
            if (existing != null) {
                activeRun = RunMapper.fromEntity(existing)
            }

            prefsRepo.preferences.collectLatest { prefs ->
                latestPrefs.value = prefs
                restartPollingLoop(prefs.pollingIntervalSeconds)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_MANUAL_RESET) {
            serviceScope.launch {
                val current = activeRun ?: return@launch
                val raw = reader.captureSnapshot(connectivityChanges.get())
                val result = cycleEngine.manualReset(current, raw, latestPrefs.value.toCalibrationConfig())
                result.archivedRun?.let {
                    db.batteryRunDao().upsertRun(RunMapper.toEntity(it, isActive = false))
                }
                activeRun = result.activeRun
                db.batteryRunDao().upsertRun(RunMapper.toEntity(result.activeRun, isActive = true))
            }
        }
        return START_STICKY
    }

    private fun restartPollingLoop(intervalSeconds: Int) {
        pollingJob?.cancel()
        pollingJob = serviceScope.launch {
            while (isActive) {
                val raw = reader.captureSnapshot(connectivityChanges.get())
                processTick(raw)
                // Adaptive: only fast-poll when screen is on or charging; screen-off relies on broadcasts
                val waitMs = if (raw.isScreenOn || raw.isCharging) {
                    intervalSeconds * 1000L
                } else {
                    60_000L
                }
                delay(waitMs)
            }
        }
    }

    private suspend fun processTick(preCaptured: dev.anode.core.engine.RawBatterySnapshot? = null) {
        val raw = preCaptured ?: reader.captureSnapshot(connectivityChanges.get())
        val prefs = latestPrefs.value
        val config = prefs.toCalibrationConfig()
        val dao = db.batteryRunDao()

        val current = activeRun ?: cycleEngine.startNewRun(raw, config).also {
            activeRun = it
            dao.upsertRun(RunMapper.toEntity(it, isActive = true))
        }

        val step = cycleEngine.onSnapshot(current, raw, config)
        step.archivedRun?.let { archived ->
            dao.upsertRun(RunMapper.toEntity(archived, isActive = false))
        }
        step.learnedObservation?.let { obs ->
            dao.insertObservation(
                CapacityObservationEntity(
                    timestampMs = raw.timestampMs,
                    deltaPercent = obs.deltaPercent,
                    deltaMah = obs.deltaMah,
                    estimatedFullMah = obs.estimatedFullMah,
                ),
            )
        }
        activeRun = step.activeRun
        dao.upsertRun(RunMapper.toEntity(step.activeRun, isActive = true))

        if (prefs.showPersistentNotification) {
            val cal = CalibrationEngine.calibrate(raw, config)
            val summary = "${cal.levelPercent}% · ${String.format(Locale.US, "%+.2f W", cal.powerWatts)} · ${Formatters.temp(cal.temperatureC, prefs.useFahrenheit)}"
            val nm = getSystemService(android.app.NotificationManager::class.java)
            nm.notify(NOTIFICATION_ID, buildNotification(summary))
        }
    }

    private fun buildNotification(text: String) = NotificationCompat.Builder(this, AnodeApplication.CHANNEL_MONITOR)
        .setSmallIcon(R.drawable.ic_stat_anode)
        .setContentTitle("Anode")
        .setContentText(text)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        .build()

    override fun onDestroy() {
        runCatching { unregisterReceiver(systemEventsReceiver) }
        runCatching {
            val cm = getSystemService(ConnectivityManager::class.java)
            cm.unregisterNetworkCallback(networkCallback)
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val NOTIFICATION_ID = 1001
        const val ACTION_MANUAL_RESET = "dev.anode.app.ACTION_MANUAL_RESET"

        fun start(context: Context) {
            val intent = Intent(context, AnodeMonitorService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun manualReset(context: Context) {
            val intent = Intent(context, AnodeMonitorService::class.java).apply {
                action = ACTION_MANUAL_RESET
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}

class BootAndShutdownReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> AnodeMonitorService.start(context)
        }
    }
}
