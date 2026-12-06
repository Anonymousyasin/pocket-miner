package dev.pocketminer.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.io.File
import java.util.regex.Pattern

class MiningService : Service() {

    companion object {
        const val ACTION_START = "dev.pocketminer.action.START"
        const val ACTION_STOP = "dev.pocketminer.action.STOP"

        private const val EXTRA_WALLET = "wallet"
        private const val EXTRA_POOL = "pool"
        private const val EXTRA_WORKER = "worker"
        private const val EXTRA_THREADS = "threads"

        private const val CHANNEL_ID = "mining"
        private const val NOTIFICATION_ID = 42

        fun start(context: Context, wallet: String, pool: String, worker: String, threads: Int) {
            val intent = Intent(context, MiningService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_WALLET, wallet)
                putExtra(EXTRA_POOL, pool)
                putExtra(EXTRA_WORKER, worker)
                putExtra(EXTRA_THREADS, threads)
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, MiningService::class.java).setAction(ACTION_STOP))
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var process: Process? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var ticker: Runnable? = null
    private var startedAt = 0L
    private var stopping = false

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel),
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val wallet = intent.getStringExtra(EXTRA_WALLET)
                val pool = intent.getStringExtra(EXTRA_POOL)
                val worker = intent.getStringExtra(EXTRA_WORKER) ?: "phone"
                val threads = intent.getIntExtra(EXTRA_THREADS, 1)
                if (wallet.isNullOrBlank() || pool.isNullOrBlank()) {
                    stopSelf()
                } else {
                    startForegroundCompat(buildNotification(getString(R.string.status_starting)))
                    startMining(wallet, pool, worker, threads)
                }
            }
            ACTION_STOP -> stopMiningAndSelf()
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopping = true
        stopTicker()
        releaseLocks()
        process?.takeIf { it.isAlive }?.destroyForcibly()
        process = null
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startMining(wallet: String, pool: String, worker: String, threads: Int) {
        if (process?.isAlive == true) return
        stopping = false
        MinerState.update { MinerState.Snapshot(status = MinerState.Status.STARTING) }

        val binary = File(applicationInfo.nativeLibraryDir, "libxmrig.so")
        if (!binary.exists()) {
            fail(getString(R.string.error_binary_missing))
            return
        }

        val workDir = File(filesDir, "miner").apply { mkdirs() }
        val configFile = File(workDir, "config.json")
        configFile.writeText(MinerConfig.buildJson(wallet, pool, worker, threads))

        try {
            val builder = ProcessBuilder(
                binary.absolutePath,
                "--config", configFile.absolutePath,
                "--no-color",
                "--threads", threads.toString(),
            )
                .directory(workDir)
                .redirectErrorStream(true)
            builder.environment()["HOME"] = filesDir.absolutePath

            val started = builder.start()
            process = started
            startedAt = System.currentTimeMillis()
            acquireLocks()

            MinerState.update { it.copy(status = MinerState.Status.MINING) }
            updateNotification(getString(R.string.status_mining))

            Thread { readOutput(started) }.apply { isDaemon = true }.start()
            startTicker()
        } catch (t: Throwable) {
            fail(t.message ?: getString(R.string.error_start_failed))
        }
    }

    private fun readOutput(process: Process) {
        val speed = Pattern.compile("speed\\s+10s/60s/15m\\s+(\\S+)\\s+(\\S+)\\s+(\\S+)\\s+([kMG]?H)/s")
        val accepted = Pattern.compile("accepted \\((\\d+)/(\\d+)\\)")
        try {
            process.inputStream.bufferedReader().use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    parseLine(line, speed, accepted)
                }
            }
        } catch (_: Exception) {
            // Process ended or stream closed; handled below.
        }

        val code = try {
            process.waitFor()
        } catch (_: InterruptedException) {
            -1
        }
        main.post {
            if (!stopping) {
                fail(getString(R.string.error_miner_exited, code))
            }
        }
    }

    private fun parseLine(line: String, speed: Pattern, accepted: Pattern) {
        val trimmed = line.trim()
        val speedMatch = speed.matcher(trimmed)
        if (speedMatch.find()) {
            val value = if (speedMatch.group(2) != "n/a") speedMatch.group(2) else speedMatch.group(1)
            val rate = value.toDoubleOrNull()
            if (rate != null) {
                val multiplier = when (speedMatch.group(4)) {
                    "kH" -> 1_000.0
                    "MH" -> 1_000_000.0
                    "GH" -> 1_000_000_000.0
                    else -> 1.0
                }
                val hashrate = rate * multiplier
                main.post {
                    MinerState.update { it.copy(hashrate = hashrate, lastLog = trimmed) }
                    updateNotification(getString(R.string.notification_mining, Format.rate(hashrate)))
                }
            }
        }

        val acceptedMatch = accepted.matcher(trimmed)
        if (acceptedMatch.find()) {
            val good = acceptedMatch.group(1)?.toLongOrNull() ?: 0L
            val bad = acceptedMatch.group(2)?.toLongOrNull() ?: 0L
            main.post {
                MinerState.update { it.copy(accepted = good, rejected = bad, lastLog = trimmed) }
            }
        }

        if (trimmed.contains("error", ignoreCase = true) || trimmed.contains("failed", ignoreCase = true)) {
            main.post { MinerState.update { it.copy(lastLog = trimmed) } }
        }
    }

    private fun startTicker() {
        stopTicker()
        val runnable = object : Runnable {
            private var ticks = 0
            override fun run() {
                val state = MinerState.snapshot
                if (state.status != MinerState.Status.MINING && state.status != MinerState.Status.STARTING) return
                MinerState.update { it.copy(uptimeMs = System.currentTimeMillis() - startedAt) }
                if (ticks++ % 30 == 0 && !checkSafety()) return
                main.postDelayed(this, 1000)
            }
        }
        ticker = runnable
        main.postDelayed(runnable, 1000)
    }

    private fun stopTicker() {
        ticker?.let { main.removeCallbacks(it) }
        ticker = null
    }

    /** Stops mining when the battery is low or the device gets too hot. */
    private fun checkSafety(): Boolean {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val battery = if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(null, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(null, filter)
        }
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        if (!charging && level in 0..14) {
            fail(getString(R.string.error_low_battery), stopAfter = true)
            return false
        }
        if (Build.VERSION.SDK_INT >= 29) {
            val power = getSystemService(PowerManager::class.java)
            if (power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) {
                fail(getString(R.string.error_hot), stopAfter = true)
                return false
            }
        }
        return true
    }

    private fun acquireLocks() {
        val power = getSystemService(PowerManager::class.java)
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PocketMiner::mining").apply {
            setReferenceCounted(false)
            acquire()
        }
        val wifi = applicationContext.getSystemService(WifiManager::class.java)
        wifiLock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "PocketMiner::wifi").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseLocks() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        wifiLock?.takeIf { it.isHeld }?.release()
        wifiLock = null
    }

    private fun stopMiningAndSelf() {
        stopping = true
        stopTicker()
        val running = process
        process = null
        if (running != null) {
            Thread {
                running.destroy()
                try {
                    Thread.sleep(2000)
                } catch (_: InterruptedException) {
                }
                if (running.isAlive) running.destroyForcibly()
            }.apply { isDaemon = true }.start()
        }
        releaseLocks()
        MinerState.update { it.copy(status = MinerState.Status.IDLE, hashrate = 0.0) }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun fail(message: String, stopAfter: Boolean = false) {
        MinerState.update {
            it.copy(status = MinerState.Status.ERROR, error = message, lastLog = message, hashrate = 0.0)
        }
        updateNotification(message)
        if (stopAfter) stopMiningAndSelf()
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .build()
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(text))
    }
}
