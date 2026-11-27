package com.barq.speedmeter

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BarqPrefs {
    private const val PREFS_NAME = "barq_speed_prefs"

    const val MODE_TOTAL = 0
    const val MODE_DOWNLOAD = 1
    const val MODE_DUAL = 2

    const val UNIT_BYTES = 0 // B/s, KB/s, MB/s
    const val UNIT_BITS = 1  // bps, Kbps, Mbps

    private const val KEY_SERVICE_ENABLED = "service_enabled"
    private const val KEY_DISPLAY_MODE = "display_mode"
    private const val KEY_UNIT_MODE = "unit_mode"
    private const val KEY_INTERVAL_MS = "interval_ms"
    private const val KEY_START_ON_BOOT = "start_on_boot"

    private const val KEY_TODAY_DATE = "today_date"
    private const val KEY_TODAY_RX = "today_rx_bytes"
    private const val KEY_TODAY_TX = "today_tx_bytes"
    private const val KEY_PEAK_SPEED = "peak_bytes_per_sec"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isServiceEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SERVICE_ENABLED, false)

    fun setServiceEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SERVICE_ENABLED, enabled).apply()
    }

    fun getDisplayMode(context: Context): Int =
        prefs(context).getInt(KEY_DISPLAY_MODE, MODE_TOTAL)

    fun setDisplayMode(context: Context, mode: Int) {
        prefs(context).edit().putInt(KEY_DISPLAY_MODE, mode).apply()
    }

    fun getUnitMode(context: Context): Int =
        prefs(context).getInt(KEY_UNIT_MODE, UNIT_BYTES)

    fun setUnitMode(context: Context, unit: Int) {
        prefs(context).edit().putInt(KEY_UNIT_MODE, unit).apply()
    }

    fun getIntervalMs(context: Context): Long =
        prefs(context).getLong(KEY_INTERVAL_MS, 1000L)

    fun setIntervalMs(context: Context, intervalMs: Long) {
        prefs(context).edit().putLong(KEY_INTERVAL_MS, intervalMs).apply()
    }

    fun isStartOnBoot(context: Context): Boolean =
        prefs(context).getBoolean(KEY_START_ON_BOOT, true)

    fun setStartOnBoot(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_START_ON_BOOT, enabled).apply()
    }

    private fun currentDayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun ensureTodayRollover(p: SharedPreferences): String {
        val today = currentDayKey()
        val savedDay = p.getString(KEY_TODAY_DATE, null)
        if (savedDay != today) {
            p.edit()
                .putString(KEY_TODAY_DATE, today)
                .putLong(KEY_TODAY_RX, 0L)
                .putLong(KEY_TODAY_TX, 0L)
                .apply()
        }
        return today
    }

    fun getTodayUsage(context: Context): Pair<Long, Long> {
        val p = prefs(context)
        ensureTodayRollover(p)
        return Pair(
            p.getLong(KEY_TODAY_RX, 0L),
            p.getLong(KEY_TODAY_TX, 0L)
        )
    }

    fun addTodayUsage(context: Context, deltaRx: Long, deltaTx: Long) {
        if (deltaRx <= 0L && deltaTx <= 0L) return
        val p = prefs(context)
        ensureTodayRollover(p)
        val newRx = p.getLong(KEY_TODAY_RX, 0L) + deltaRx.coerceAtLeast(0L)
        val newTx = p.getLong(KEY_TODAY_TX, 0L) + deltaTx.coerceAtLeast(0L)
        p.edit()
            .putLong(KEY_TODAY_RX, newRx)
            .putLong(KEY_TODAY_TX, newTx)
            .apply()
    }

    fun getPeakSpeed(context: Context): Long =
        prefs(context).getLong(KEY_PEAK_SPEED, 0L)

    fun updatePeakSpeedIfHigher(context: Context, speedBytesPerSec: Long): Long {
        val p = prefs(context)
        val current = p.getLong(KEY_PEAK_SPEED, 0L)
        if (speedBytesPerSec > current) {
            p.edit().putLong(KEY_PEAK_SPEED, speedBytesPerSec).apply()
            return speedBytesPerSec
        }
        return current
    }

    fun resetStats(context: Context) {
        prefs(context).edit()
            .putString(KEY_TODAY_DATE, currentDayKey())
            .putLong(KEY_TODAY_RX, 0L)
            .putLong(KEY_TODAY_TX, 0L)
            .putLong(KEY_PEAK_SPEED, 0L)
            .apply()
    }
}
