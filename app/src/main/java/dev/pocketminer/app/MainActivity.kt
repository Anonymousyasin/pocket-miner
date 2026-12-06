package dev.pocketminer.app

import android.Manifest
import android.app.Activity
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var walletInput: EditText
    private lateinit var poolInput: EditText
    private lateinit var workerInput: EditText
    private lateinit var threadsSeek: SeekBar
    private lateinit var threadsLabel: TextView
    private lateinit var startButton: TextView
    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var hashrateValue: TextView
    private lateinit var acceptedValue: TextView
    private lateinit var rejectedValue: TextView
    private lateinit var uptimeValue: TextView
    private lateinit var lastLog: TextView

    private val cores = Runtime.getRuntime().availableProcessors()

    private val listener: (MinerState.Snapshot) -> Unit = { render(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences("settings", MODE_PRIVATE)

        walletInput = findViewById(R.id.walletInput)
        poolInput = findViewById(R.id.poolInput)
        workerInput = findViewById(R.id.workerInput)
        threadsSeek = findViewById(R.id.threadsSeek)
        threadsLabel = findViewById(R.id.threadsLabel)
        startButton = findViewById(R.id.startButton)
        statusDot = findViewById(R.id.statusDot)
        statusText = findViewById(R.id.statusText)
        hashrateValue = findViewById(R.id.hashrateValue)
        acceptedValue = findViewById(R.id.acceptedValue)
        rejectedValue = findViewById(R.id.rejectedValue)
        uptimeValue = findViewById(R.id.uptimeValue)
        lastLog = findViewById(R.id.lastLog)

        threadsSeek.max = (cores - 1).coerceAtLeast(1)
        threadsSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateThreadsLabel(progress + 1)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        restoreSettings()

        startButton.setOnClickListener {
            val status = MinerState.snapshot.status
            if (status == MinerState.Status.MINING || status == MinerState.Status.STARTING) {
                MiningService.stop(this)
            } else {
                startMining()
            }
        }

        requestNotificationPermission()
    }

    override fun onResume() {
        super.onResume()
        MinerState.addListener(listener)
    }

    override fun onPause() {
        MinerState.removeListener(listener)
        super.onPause()
    }

    private fun defaultWorker(): String =
        Build.MODEL.replace(Regex("[^A-Za-z0-9_-]"), "-").take(20).ifBlank("phone")

    private fun restoreSettings() {
        walletInput.setText(prefs.getString("wallet", ""))
        poolInput.setText(prefs.getString("pool", "pool.supportxmr.com:3333"))
        workerInput.setText(prefs.getString("worker", defaultWorker()))

        val defaultThreads = (cores / 2).coerceIn(1, threadsSeek.max + 1)
        val threads = prefs.getInt("threads", defaultThreads).coerceIn(1, threadsSeek.max + 1)
        threadsSeek.progress = threads - 1
        updateThreadsLabel(threads)
    }

    private fun updateThreadsLabel(count: Int) {
        threadsLabel.text = getString(R.string.threads_value, count, cores)
    }

    private fun startMining() {
        val wallet = walletInput.text.toString().trim()
        val walletError = MoneroAddress.validate(wallet)
        if (walletError != null) {
            walletInput.error = walletError
            walletInput.requestFocus()
            return
        }

        val pool = MinerConfig.normalizePool(poolInput.text.toString())
        if (pool == null) {
            poolInput.error = getString(R.string.pool_invalid)
            poolInput.requestFocus()
            return
        }

        val worker = MinerConfig.sanitizeWorker(workerInput.text.toString())
        val threads = threadsSeek.progress + 1

        prefs.edit()
            .putString("wallet", wallet)
            .putString("pool", pool)
            .putString("worker", worker)
            .putInt("threads", threads)
            .apply()

        workerInput.setText(worker)
        poolInput.setText(pool)
        hideKeyboard()
        MiningService.start(this, wallet, pool, worker, threads)
    }

    private fun render(state: MinerState.Snapshot) {
        when (state.status) {
            MinerState.Status.IDLE -> {
                statusDot.setBackgroundResource(R.drawable.dot_idle)
                statusText.setText(R.string.status_idle)
                lastLog.text = ""
            }
            MinerState.Status.STARTING -> {
                statusDot.setBackgroundResource(R.drawable.dot_starting)
                statusText.setText(R.string.status_starting)
            }
            MinerState.Status.MINING -> {
                statusDot.setBackgroundResource(R.drawable.dot_mining)
                statusText.setText(R.string.status_mining)
            }
            MinerState.Status.STOPPING -> {
                statusDot.setBackgroundResource(R.drawable.dot_starting)
                statusText.setText(R.string.status_stopping)
            }
            MinerState.Status.ERROR -> {
                statusDot.setBackgroundResource(R.drawable.dot_error)
                statusText.setText(R.string.status_error)
                state.error?.let { lastLog.text = it }
            }
        }

        hashrateValue.text = Format.rate(state.hashrate)
        acceptedValue.text = state.accepted.toString()
        rejectedValue.text = state.rejected.toString()
        uptimeValue.text = Format.uptime(state.uptimeMs)
        if (state.lastLog.isNotBlank() && state.status != MinerState.Status.IDLE) {
            lastLog.text = state.lastLog
        }

        val active = state.status == MinerState.Status.MINING || state.status == MinerState.Status.STARTING
        startButton.setText(if (active) R.string.stop else R.string.start)
        startButton.setBackgroundResource(if (active) R.drawable.bg_button_stop else R.drawable.bg_button_start)
        startButton.setTextColor(if (active) Color.WHITE else getColor(R.color.on_accent))

        walletInput.isEnabled = !active
        poolInput.isEnabled = !active
        workerInput.isEnabled = !active
        threadsSeek.isEnabled = !active
    }

    private fun hideKeyboard() {
        val imm = getSystemService(InputMethodManager::class.java)
        imm.hideSoftInputFromWindow(window.decorView.windowToken, 0)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        }
    }
}
