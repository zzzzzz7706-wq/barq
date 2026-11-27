package com.barq.speedmeter

import java.util.Locale

data class FormattedSpeed(
    val numberText: String,
    val unitText: String
) {
    val fullText: String get() = "$numberText $unitText"
}

object SpeedFormatter {

    /**
     * Formats speed into compact number (max 3-4 chars) + unit for status bar & dashboard.
     */
    fun formatSpeed(bytesPerSec: Long, unitMode: Int): FormattedSpeed {
        val safeBytes = bytesPerSec.coerceAtLeast(0L)
        return if (unitMode == BarqPrefs.UNIT_BITS) {
            val bits = safeBytes * 8.0
            when {
                bits < 1_000.0 -> FormattedSpeed(
                    String.format(Locale.US, "%.0f", bits),
                    "bps"
                )
                bits < 1_000_000.0 -> {
                    val kb = bits / 1_000.0
                    FormattedSpeed(compactNumber(kb), "Kbps")
                }
                bits < 1_000_000_000.0 -> {
                    val mb = bits / 1_000_000.0
                    FormattedSpeed(compactNumber(mb), "Mbps")
                }
                else -> {
                    val gb = bits / 1_000_000_000.0
                    FormattedSpeed(compactNumber(gb), "Gbps")
                }
            }
        } else {
            // Default: Bytes/s (KB/s, MB/s) - show KB/s even below 1 KB/s when idle (0 KB/s) like classic meters
            val b = safeBytes.toDouble()
            when {
                safeBytes == 0L -> FormattedSpeed("0", "KB/s")
                b < 1024.0 -> FormattedSpeed(
                    String.format(Locale.US, "%.0f", b),
                    "B/s"
                )
                b < 1024.0 * 1024.0 -> {
                    val kb = b / 1024.0
                    // Keep integer for KB/s >= 10, 1 decimal for < 10
                    val num = if (kb < 10.0) {
                        String.format(Locale.US, "%.1f", kb)
                    } else {
                        String.format(Locale.US, "%.0f", kb)
                    }
                    FormattedSpeed(num, "KB/s")
                }
                b < 1024.0 * 1024.0 * 1024.0 -> {
                    val mb = b / (1024.0 * 1024.0)
                    FormattedSpeed(compactNumber(mb), "MB/s")
                }
                else -> {
                    val gb = b / (1024.0 * 1024.0 * 1024.0)
                    FormattedSpeed(compactNumber(gb), "GB/s")
                }
            }
        }
    }

    /**
     * Ultra-short line for dual-mode status bar icon (e.g. "1.4M" or "320K").
     */
    fun formatMiniDualLine(prefixArrow: String, bytesPerSec: Long, unitMode: Int): String {
        val safe = bytesPerSec.coerceAtLeast(0L)
        if (safe == 0L) return "${prefixArrow}0K"
        return if (unitMode == BarqPrefs.UNIT_BITS) {
            val bits = safe * 8.0
            when {
                bits < 1_000_000.0 -> "${prefixArrow}${String.format(Locale.US, "%.0f", (bits / 1_000.0).coerceAtLeast(1.0))}K"
                else -> "${prefixArrow}${compactMini(bits / 1_000_000.0)}M"
            }
        } else {
            val kb = safe / 1024.0
            when {
                kb < 1.0 -> "${prefixArrow}1K"
                kb < 1000.0 -> "${prefixArrow}${String.format(Locale.US, "%.0f", kb)}K"
                else -> "${prefixArrow}${compactMini(safe / (1024.0 * 1024.0))}M"
            }
        }
    }

    fun formatBytesTotal(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        val b = safe.toDouble()
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            safe < 1024L -> String.format(Locale.US, "%d B", safe)
            b < mb -> String.format(Locale.US, "%.1f KB", b / kb)
            b < gb -> String.format(Locale.US, "%.1f MB", b / mb)
            else -> String.format(Locale.US, "%.2f GB", b / gb)
        }
    }

    private fun compactNumber(value: Double): String = when {
        value < 10.0 -> String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
            .let { if (!it.contains('.') && value < 10.0) String.format(Locale.US, "%.1f", value) else it }
        value < 100.0 -> String.format(Locale.US, "%.1f", value)
        else -> String.format(Locale.US, "%.0f", value)
    }

    private fun compactMini(value: Double): String = when {
        value < 10.0 -> String.format(Locale.US, "%.1f", value)
        else -> String.format(Locale.US, "%.0f", value)
    }
}
