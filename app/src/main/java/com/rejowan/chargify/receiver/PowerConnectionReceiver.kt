package com.rejowan.chargify.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.rejowan.chargify.data.preferences.AlarmPreferences
import com.rejowan.chargify.data.repository.ChargingSessionRecorder
import com.rejowan.chargify.notification.BatteryAlarmNotification
import com.rejowan.chargify.worker.BatterySamplingWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber
import java.util.concurrent.TimeUnit

class PowerConnectionReceiver : BroadcastReceiver(), KoinComponent {

    private val sessionRecorder: ChargingSessionRecorder by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        Timber.tag("ChargeHistory").d("=== PowerConnectionReceiver received: $action ===")

        when (action) {
            Intent.ACTION_POWER_CONNECTED -> {
                Timber.tag("ChargeHistory").d("Power CONNECTED - handling state change")
                handlePowerStateChange(context, isNowCharging = true)
                startSamplingWorker(context)
            }
            Intent.ACTION_POWER_DISCONNECTED -> {
                Timber.tag("ChargeHistory").d("Power DISCONNECTED - handling state change")
                handlePowerStateChange(context, isNowCharging = false)
                stopSamplingWorker(context)
            }
            Intent.ACTION_BOOT_COMPLETED -> {
                Timber.tag("ChargeHistory").d("BOOT COMPLETED - initializing")
                handleBootCompleted(context)
            }
        }
    }

    private fun handlePowerStateChange(context: Context, isNowCharging: Boolean) {
        Timber.tag("ChargeHistory").d("handlePowerStateChange: isNowCharging=$isNowCharging")

        val battery = getBatteryStatus(context)
        val currentLevel = battery.level
        val finished = sessionRecorder.onPowerState(
            isNowCharging, currentLevel, battery.temperature, battery.powerSource
        )
        if (finished != null) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    sessionRecorder.save(finished)
                } catch (e: Exception) {
                    Timber.tag("ChargeHistory").e(e, "Failed to save a session")
                } finally {
                    pendingResult.finish()
                }
            }
        }

        // Check battery alarms
        checkBatteryAlarms(context, currentLevel, isNowCharging)
    }

    private fun handleBootCompleted(context: Context) {
        Timber.d("Boot completed - checking charging state")

        val batteryStatus = getBatteryStatus(context)

        // Check if currently plugged in
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val isCharging = (intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0

        sessionRecorder.startOver(isCharging, batteryStatus.level, batteryStatus.powerSource)

        // Start worker if charging
        if (isCharging) {
            startSamplingWorker(context)
        }

        Timber.d("Boot: Initialized ${if (isCharging) "charging" else "discharge"} session at ${batteryStatus.level}%")
    }

    private fun startSamplingWorker(context: Context) {
        val workRequest = PeriodicWorkRequestBuilder<BatterySamplingWorker>(
            15, TimeUnit.MINUTES // Minimum interval for WorkManager
        ).build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            BatterySamplingWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )

        Timber.d("Started battery sampling worker")
    }

    private fun stopSamplingWorker(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(BatterySamplingWorker.WORK_NAME)
        Timber.d("Stopped battery sampling worker")
    }

    private fun getBatteryStatus(context: Context): BatteryStatus {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val levelPercent = if (scale > 0) (level * 100) / scale else 0

        val temp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempCelsius = temp / 10.0f

        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val powerSource = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> "Battery"
        }

        return BatteryStatus(levelPercent, tempCelsius, powerSource)
    }

    private data class BatteryStatus(
        val level: Int,
        val temperature: Float,
        val powerSource: String
    )

    private fun checkBatteryAlarms(context: Context, batteryLevel: Int, isCharging: Boolean) {
        val prefs = AlarmPreferences(context)
        val settings = prefs.settings.value

        // Check master toggle
        if (!settings.alarmsEnabled) {
            return
        }

        val lastNotifiedLevel = prefs.getLastNotifiedLevel()

        // Don't notify if we already notified at this level
        if (lastNotifiedLevel == batteryLevel) {
            return
        }

        var shouldUpdateLastNotified = false

        // Check full charge alarm
        if (settings.fullChargeAlarmEnabled && isCharging) {
            if (batteryLevel >= settings.fullChargeThreshold) {
                Timber.tag("BatteryAlarm").d("Triggering full charge alarm at $batteryLevel%")
                BatteryAlarmNotification.showFullChargeNotification(
                    context,
                    batteryLevel,
                    settings.soundEnabled,
                    settings.vibrationEnabled
                )
                shouldUpdateLastNotified = true
            }
        }

        // Check low battery alarm
        if (settings.lowBatteryAlarmEnabled && !isCharging) {
            if (batteryLevel <= settings.lowBatteryThreshold) {
                Timber.tag("BatteryAlarm").d("Triggering low battery alarm at $batteryLevel%")
                BatteryAlarmNotification.showLowBatteryNotification(
                    context,
                    batteryLevel,
                    settings.soundEnabled,
                    settings.vibrationEnabled
                )
                shouldUpdateLastNotified = true
            }
        }

        // Check custom alarm
        if (settings.customAlarmEnabled) {
            if (isCharging && batteryLevel >= settings.customAlarmThreshold) {
                Timber.tag("BatteryAlarm").d("Triggering custom alarm at $batteryLevel%")
                BatteryAlarmNotification.showCustomAlarmNotification(
                    context,
                    batteryLevel,
                    settings.customAlarmThreshold,
                    isCharging,
                    settings.soundEnabled,
                    settings.vibrationEnabled
                )
                shouldUpdateLastNotified = true
            }
        }

        if (shouldUpdateLastNotified) {
            prefs.setLastNotifiedLevel(batteryLevel)
        }

        // Reset last notified when charging state changes significantly
        if (!isCharging && lastNotifiedLevel >= 80) {
            prefs.clearLastNotifiedLevel()
        }
        if (isCharging && lastNotifiedLevel <= 30) {
            prefs.clearLastNotifiedLevel()
        }
    }
}
