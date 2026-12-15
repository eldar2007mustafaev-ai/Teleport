package com.teleport.so2.p0

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

object SensWatchdog {

    private val executor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "tp-swd").apply { isDaemon = true }
    }
    private val running = AtomicBoolean(false)
    @Volatile private var task: ScheduledFuture<*>? = null
    @Volatile private var watchedCommands: List<String> = emptyList()
    @Volatile private var onRelayDead: (() -> Unit)? = null

    fun start(commands: List<String>, checkIntervalSec: Long = 90L, relayRecovery: (() -> Unit)? = null) {
        watchedCommands = commands
        onRelayDead = relayRecovery
        if (running.getAndSet(true)) {
            task?.cancel(false)
        }
        val interval = checkIntervalSec.coerceAtLeast(30L)
        task = executor.scheduleWithFixedDelay({
            runCheckSafe()
        }, interval, interval, TimeUnit.SECONDS)
    }

    fun stop() {
        running.set(false)
        task?.cancel(false)
        task = null
        watchedCommands = emptyList()
        onRelayDead = null
    }

    private fun runCheckSafe() {
        if (!running.get()) return
        if (!NativeGuard.isIntegrityOk() || !NativeGuard.isSessionActive()) {
            stop()
            return
        }
        if (TouchRelayController.isExplicitStopRequested()) {
            stop()
            return
        }
        try {
            val drifted = SafeShProfileManager.findDriftedCommands(watchedCommands)
            if (drifted.isNotEmpty()) {
                SafeShProfileManager.applyCommands(drifted)
            }
            if (!TouchRelayController.isRelayDaemonAlive()) {
                onRelayDead?.invoke()
            }
        } catch (_: Throwable) {
        }
    }
}
