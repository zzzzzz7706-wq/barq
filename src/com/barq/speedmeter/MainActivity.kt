package com.barq.speedmeter

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    companion object {
        private const val REQ_POST_NOTIFICATIONS = 201
        private const val PERM_POST_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"

        private val COLOR_BG = Color.parseColor("#080E1A")
        private val COLOR_CARD = Color.parseColor("#111B2E")
        private val COLOR_CARD_INNER = Color.parseColor("#0B1322")
        private val COLOR_BORDER = Color.parseColor("#1E2E4A")
        private val COLOR_CYAN = Color.parseColor("#38BDF8")
        private val COLOR_GOLD = Color.parseColor("#FACC15")
        private val COLOR_GREEN = Color.parseColor("#10B981")
        private val COLOR_RED = Color.parseColor("#EF4444")
        private val COLOR_TEXT_PRIMARY = Color.parseColor("#F8FAFC")
        private val COLOR_TEXT_MUTED = Color.parseColor("#94A3B8")
    }

    private lateinit var tvNetBadge: TextView
    private lateinit var tvStatusDot: TextView
    private lateinit var tvDownValue: TextView
    private lateinit var tvDownUnit: TextView
    private lateinit var tvUpValue: TextView
    private lateinit var tvUpUnit: TextView
    private lateinit var tvPeakSpeed: TextView
    private lateinit var btnToggleService: TextView

    private lateinit var graphView: SpeedGraphView

    private lateinit var tvTodayTotal: TextView
    private lateinit var tvTodayBreakdown: TextView
    private lateinit var tvSessionTotal: TextView
    private lateinit var tvSessionBreakdown: TextView

    private lateinit var modeOptionViews: List<Pair<Int, TextView>>
    private lateinit var unitOptionViews: List<Pair<Int, TextView>>
    private lateinit var intervalOptionViews: List<Pair<Long, TextView>>
    private lateinit var tvBatteryStatus: TextView
    private lateinit var btnBatteryAction: TextView

    private val speedListener: (SpeedSnapshot) -> Unit = { snapshot ->
        runOnUiThread {
            renderSnapshot(snapshot)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = COLOR_BG
        window.navigationBarColor = COLOR_BG
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL

        setContentView(buildRootLayout())

        // Auto-resume service if user had it active previously
        if (BarqPrefs.isServiceEnabled(this) && !SpeedMonitorService.isServiceRunning) {
            tryStartSpeedService()
        }
    }

    override fun onResume() {
        super.onResume()
        SpeedMonitorService.addListener(speedListener)
        refreshStaticUiState()
        if (!SpeedMonitorService.isServiceRunning) {
            val (todayRx, todayTx) = BarqPrefs.getTodayUsage(this)
            renderSnapshot(
                SpeedSnapshot(
                    isRunning = false,
                    rxBytesPerSec = 0L,
                    txBytesPerSec = 0L,
                    sessionRxBytes = 0L,
                    sessionTxBytes = 0L,
                    todayRxBytes = todayRx,
                    todayTxBytes = todayTx,
                    peakBytesPerSec = BarqPrefs.getPeakSpeed(this),
                    networkLabel = detectCurrentNetwork(),
                    rxHistory = LongArray(SpeedMonitorService.HISTORY_SIZE),
                    txHistory = LongArray(SpeedMonitorService.HISTORY_SIZE)
                )
            )
        }
    }

    override fun onPause() {
        SpeedMonitorService.removeListener(speedListener)
        super.onPause()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_POST_NOTIFICATIONS) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                SpeedMonitorService.start(this)
            } else {
                Toast.makeText(
                    this,
                    "يلزم منح إذن الإشعارات لإظهار مؤشر السرعة في شريط الحالة",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun tryStartSpeedService() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(PERM_POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(PERM_POST_NOTIFICATIONS), REQ_POST_NOTIFICATIONS)
                return
            }
        }
        SpeedMonitorService.start(this)
    }

    private fun detectCurrentNetwork(): String {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            val net = cm.activeNetwork ?: return "غير متصل"
            val caps = cm.getNetworkCapabilities(net) ?: return "غير متصل"
            when {
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "بيانات الهاتف"
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "متصل"
            }
        } catch (_: Throwable) {
            "متصل"
        }
    }

    private fun buildRootLayout(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(COLOR_BG)
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(16), dp(18), dp(16), dp(28))
        }

        container.addView(buildHeaderSection())
        container.addView(spacer(14))
        container.addView(buildHeroSpeedCard())
        container.addView(spacer(14))
        container.addView(buildGraphCard())
        container.addView(spacer(14))
        container.addView(buildUsageCard())
        container.addView(spacer(14))
        container.addView(buildSettingsCard())

        scroll.addView(
            container,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        return scroll
    }

    private fun buildHeaderSection(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val title = TextView(this).apply {
            text = "⚡ برق"
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }

        val subtitle = TextView(this).apply {
            text = "مؤشر سرعة الإنترنت الحي في شريط الحالة"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        }

        titleCol.addView(title)
        titleCol.addView(subtitle)

        tvNetBadge = TextView(this).apply {
            text = "Wi-Fi"
            setTextColor(COLOR_CYAN)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = roundedBg(Color.parseColor("#1438BDF8"), dp(20), 1, Color.parseColor("#3338BDF8"))
        }

        row.addView(titleCol)
        row.addView(tvNetBadge)
        return row
    }

    private fun buildHeroSpeedCard(): View {
        val card = cardContainer()

        tvStatusDot = TextView(this).apply {
            text = "○ المؤشر متوقف حالياً"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
        }
        card.addView(tvStatusDot)
        card.addView(spacer(14))

        val gaugesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        // Download box
        val downBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBg(COLOR_CARD_INNER, dp(14), dp(1), Color.parseColor("#2438BDF8"))
            setPadding(dp(12), dp(14), dp(12), dp(14))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
        }
        val downLabel = TextView(this).apply {
            text = "↓ سرعة التنزيل"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        tvDownValue = TextView(this).apply {
            text = "0"
            setTextColor(COLOR_CYAN)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        }
        tvDownUnit = TextView(this).apply {
            text = "KB/s"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
        }
        downBox.addView(downLabel)
        downBox.addView(tvDownValue)
        downBox.addView(tvDownUnit)

        // Upload box
        val upBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBg(COLOR_CARD_INNER, dp(14), dp(1), Color.parseColor("#24FACC15"))
            setPadding(dp(12), dp(14), dp(12), dp(14))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
            }
        }
        val upLabel = TextView(this).apply {
            text = "↑ سرعة الرفع"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        tvUpValue = TextView(this).apply {
            text = "0"
            setTextColor(COLOR_GOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        }
        tvUpUnit = TextView(this).apply {
            text = "KB/s"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
        }
        upBox.addView(upLabel)
        upBox.addView(tvUpValue)
        upBox.addView(tvUpUnit)

        gaugesRow.addView(downBox)
        gaugesRow.addView(upBox)
        card.addView(gaugesRow)

        card.addView(spacer(12))

        tvPeakSpeed = TextView(this).apply {
            text = "أعلى سرعة مسجلة: 0 KB/s"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            gravity = Gravity.CENTER
        }
        card.addView(tvPeakSpeed)
        card.addView(spacer(14))

        btnToggleService = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener {
                if (SpeedMonitorService.isServiceRunning) {
                    SpeedMonitorService.stop(this@MainActivity)
                } else {
                    tryStartSpeedService()
                }
            }
        }
        card.addView(btnToggleService)
        return card
    }

    private fun buildGraphCard(): View {
        val card = cardContainer()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "المخطط اللحظي (آخر 60 ثانية)"
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val legend = TextView(this).apply {
            text = "● تنزيل   ● رفع"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        }
        header.addView(title)
        header.addView(legend)
        card.addView(header)
        card.addView(spacer(10))

        graphView = SpeedGraphView(this).apply {
            background = roundedBg(COLOR_CARD_INNER, dp(12), dp(1), COLOR_BORDER)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(145)
            )
        }
        card.addView(graphView)
        return card
    }

    private fun buildUsageCard(): View {
        val card = cardContainer()

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "إحصائيات استهلاك البيانات"
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val resetBtn = TextView(this).apply {
            text = "تصفير"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = roundedBg(COLOR_CARD_INNER, dp(8), dp(1), COLOR_BORDER)
            setOnClickListener {
                BarqPrefs.resetStats(this@MainActivity)
                SpeedMonitorService.notifySettingsChanged(this@MainActivity)
                val (todayRx, todayTx) = BarqPrefs.getTodayUsage(this@MainActivity)
                tvTodayTotal.text = SpeedFormatter.formatBytesTotal(todayRx + todayTx)
                tvTodayBreakdown.text = "↓ ${SpeedFormatter.formatBytesTotal(todayRx)}  •  ↑ ${SpeedFormatter.formatBytesTotal(todayTx)}"
                tvPeakSpeed.text = "أعلى سرعة مسجلة: 0 KB/s"
                Toast.makeText(this@MainActivity, "تم تصفير إحصائيات اليوم", Toast.LENGTH_SHORT).show()
            }
        }
        headerRow.addView(title)
        headerRow.addView(resetBtn)
        card.addView(headerRow)
        card.addView(spacer(12))

        val rowBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val todayCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(COLOR_CARD_INNER, dp(12), dp(1), COLOR_BORDER)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
        }
        todayCol.addView(TextView(this).apply {
            text = "استهلاك اليوم"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        })
        tvTodayTotal = TextView(this).apply {
            text = "0 B"
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Typeface.DEFAULT_BOLD
        }
        tvTodayBreakdown = TextView(this).apply {
            text = "↓ 0 B  •  ↑ 0 B"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        todayCol.addView(tvTodayTotal)
        todayCol.addView(spacer(3))
        todayCol.addView(tvTodayBreakdown)

        val sessionCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(COLOR_CARD_INNER, dp(12), dp(1), COLOR_BORDER)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
            }
        }
        sessionCol.addView(TextView(this).apply {
            text = "الجلسة الحالية"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        })
        tvSessionTotal = TextView(this).apply {
            text = "0 B"
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Typeface.DEFAULT_BOLD
        }
        tvSessionBreakdown = TextView(this).apply {
            text = "↓ 0 B  •  ↑ 0 B"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        sessionCol.addView(tvSessionTotal)
        sessionCol.addView(spacer(3))
        sessionCol.addView(tvSessionBreakdown)

        rowBox.addView(todayCol)
        rowBox.addView(sessionCol)
        card.addView(rowBox)
        return card
    }

    private fun buildSettingsCard(): View {
        val card = cardContainer()

        card.addView(TextView(this).apply {
            text = "إعدادات المؤشر وشريط الحالة"
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.DEFAULT_BOLD
        })
        card.addView(spacer(14))

        // 1. Display Mode
        card.addView(sectionLabel("محتوى أيقونة شريط الحالة"))
        card.addView(spacer(6))
        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val modeItems = listOf(
            BarqPrefs.MODE_TOTAL to "السرعة الكلية",
            BarqPrefs.MODE_DOWNLOAD to "التنزيل فقط",
            BarqPrefs.MODE_DUAL to "تنزيل + رفع"
        )
        modeOptionViews = modeItems.mapIndexed { idx, (modeVal, label) ->
            val chip = buildSelectableChip(label, idx < modeItems.size - 1) {
                BarqPrefs.setDisplayMode(this, modeVal)
                refreshStaticUiState()
                SpeedMonitorService.notifySettingsChanged(this)
            }
            modeRow.addView(chip)
            modeVal to chip
        }
        card.addView(modeRow)
        card.addView(spacer(14))

        // 2. Unit Mode
        card.addView(sectionLabel("وحدة قياس السرعة"))
        card.addView(spacer(6))
        val unitRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val unitItems = listOf(
            BarqPrefs.UNIT_BYTES to "بايت/ثانية (KB/s, MB/s)",
            BarqPrefs.UNIT_BITS to "بت/ثانية (Kbps, Mbps)"
        )
        unitOptionViews = unitItems.mapIndexed { idx, (unitVal, label) ->
            val chip = buildSelectableChip(label, idx < unitItems.size - 1) {
                BarqPrefs.setUnitMode(this, unitVal)
                refreshStaticUiState()
                SpeedMonitorService.notifySettingsChanged(this)
            }
            unitRow.addView(chip)
            unitVal to chip
        }
        card.addView(unitRow)
        card.addView(spacer(14))

        // 3. Refresh Interval
        card.addView(sectionLabel("سرعة تحديث القراءة"))
        card.addView(spacer(6))
        val intervalRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val intervalItems = listOf(
            500L to "سريع (0.5 ث)",
            1000L to "متوازن (1 ث)",
            2000L to "موفر (2 ث)"
        )
        intervalOptionViews = intervalItems.mapIndexed { idx, (msVal, label) ->
            val chip = buildSelectableChip(label, idx < intervalItems.size - 1) {
                BarqPrefs.setIntervalMs(this, msVal)
                refreshStaticUiState()
                SpeedMonitorService.notifySettingsChanged(this)
            }
            intervalRow.addView(chip)
            msVal to chip
        }
        card.addView(intervalRow)
        card.addView(spacer(16))

        // 4. Auto-start on boot switch
        val bootRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(COLOR_CARD_INNER, dp(12), dp(1), COLOR_BORDER)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val bootLabel = TextView(this).apply {
            text = "التشغيل التلقائي عند إقلاع الهاتف"
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val bootSwitch = Switch(this).apply {
            isChecked = BarqPrefs.isStartOnBoot(this@MainActivity)
            setOnCheckedChangeListener { _, checked ->
                BarqPrefs.setStartOnBoot(this@MainActivity, checked)
            }
        }
        bootRow.addView(bootLabel)
        bootRow.addView(bootSwitch)
        card.addView(bootRow)
        card.addView(spacer(10))

        // 5. Battery optimization exemption row
        val batteryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(COLOR_CARD_INNER, dp(12), dp(1), COLOR_BORDER)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val batteryTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        batteryTextCol.addView(TextView(this).apply {
            text = "العمل بالخلفية دون قيود البطارية"
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        })
        tvBatteryStatus = TextView(this).apply {
            text = "يمنع النظام من إيقاف المؤشر تلقائياً"
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        }
        batteryTextCol.addView(tvBatteryStatus)

        btnBatteryAction = TextView(this).apply {
            text = "تفعيل"
            setTextColor(COLOR_BG)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = roundedBg(COLOR_CYAN, dp(8), 0, 0)
            setOnClickListener {
                requestIgnoreBatteryOptimizations()
            }
        }

        batteryRow.addView(batteryTextCol)
        batteryRow.addView(btnBatteryAction)
        card.addView(batteryRow)

        return card
    }

    private fun buildSelectableChip(
        text: String,
        addEndMargin: Boolean,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            this.text = text
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(10), dp(8), dp(10))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (addEndMargin) marginEnd = dp(6)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun renderSnapshot(s: SpeedSnapshot) {
        val unitMode = BarqPrefs.getUnitMode(this)
        val downFmt = SpeedFormatter.formatSpeed(s.rxBytesPerSec, unitMode)
        val upFmt = SpeedFormatter.formatSpeed(s.txBytesPerSec, unitMode)
        val peakFmt = SpeedFormatter.formatSpeed(s.peakBytesPerSec, unitMode)

        tvNetBadge.text = s.networkLabel
        tvDownValue.text = downFmt.numberText
        tvDownUnit.text = downFmt.unitText
        tvUpValue.text = upFmt.numberText
        tvUpUnit.text = upFmt.unitText
        tvPeakSpeed.text = "أعلى سرعة مسجلة: ${peakFmt.fullText}"

        tvTodayTotal.text = SpeedFormatter.formatBytesTotal(s.todayRxBytes + s.todayTxBytes)
        tvTodayBreakdown.text =
            "↓ ${SpeedFormatter.formatBytesTotal(s.todayRxBytes)}  •  ↑ ${SpeedFormatter.formatBytesTotal(s.todayTxBytes)}"

        tvSessionTotal.text = SpeedFormatter.formatBytesTotal(s.sessionRxBytes + s.sessionTxBytes)
        tvSessionBreakdown.text =
            "↓ ${SpeedFormatter.formatBytesTotal(s.sessionRxBytes)}  •  ↑ ${SpeedFormatter.formatBytesTotal(s.sessionTxBytes)}"

        graphView.updateSamples(s.rxHistory, s.txHistory, unitMode)

        if (s.isRunning) {
            tvStatusDot.text = "● المؤشر نشط ويعمل في شريط الحالة"
            tvStatusDot.setTextColor(COLOR_GREEN)
            btnToggleService.text = "إيقاف مؤشر شريط الحالة"
            btnToggleService.setTextColor(Color.WHITE)
            btnToggleService.background = roundedBg(COLOR_RED, dp(12), 0, 0)
        } else {
            tvStatusDot.text = "○ المؤشر متوقف حالياً"
            tvStatusDot.setTextColor(COLOR_TEXT_MUTED)
            btnToggleService.text = "⚡ تشغيل مؤشر شريط الحالة"
            btnToggleService.setTextColor(COLOR_BG)
            btnToggleService.background = roundedBg(COLOR_CYAN, dp(12), 0, 0)
        }
    }

    private fun refreshStaticUiState() {
        val curMode = BarqPrefs.getDisplayMode(this)
        for ((modeVal, view) in modeOptionViews) {
            styleChip(view, modeVal == curMode)
        }

        val curUnit = BarqPrefs.getUnitMode(this)
        for ((unitVal, view) in unitOptionViews) {
            styleChip(view, unitVal == curUnit)
        }

        val curInterval = BarqPrefs.getIntervalMs(this)
        for ((msVal, view) in intervalOptionViews) {
            styleChip(view, msVal == curInterval)
        }

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val ignoring = pm.isIgnoringBatteryOptimizations(packageName)
        if (ignoring) {
            tvBatteryStatus.text = "✓ مستثنى من القيود — يعمل بثبات تام"
            tvBatteryStatus.setTextColor(COLOR_GREEN)
            btnBatteryAction.visibility = View.GONE
        } else {
            tvBatteryStatus.text = "موصى به لضمان عدم توقف المؤشر بالخلفية"
            tvBatteryStatus.setTextColor(COLOR_TEXT_MUTED)
            btnBatteryAction.visibility = View.VISIBLE
        }
    }

    private fun styleChip(view: TextView, selected: Boolean) {
        if (selected) {
            view.setTextColor(COLOR_BG)
            view.background = roundedBg(COLOR_CYAN, dp(10), 0, 0)
        } else {
            view.setTextColor(COLOR_TEXT_MUTED)
            view.background = roundedBg(COLOR_CARD_INNER, dp(10), dp(1), COLOR_BORDER)
        }
    }

    private fun requestIgnoreBatteryOptimizations() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (_: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Throwable) {
                Toast.makeText(this, "تعذر فتح إعدادات البطارية تلقائياً", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun cardContainer(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBg(COLOR_CARD, dp(18), dp(1), COLOR_BORDER)
        setPadding(dp(16), dp(16), dp(16), dp(16))
    }

    private fun sectionLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(COLOR_TEXT_MUTED)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
    }

    private fun spacer(heightDp: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp))
    }

    private fun roundedBg(
        fillColor: Int,
        radiusPx: Int,
        strokeWidthPx: Int,
        strokeColor: Int
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx.toFloat()
        setColor(fillColor)
        if (strokeWidthPx > 0) {
            setStroke(strokeWidthPx, strokeColor)
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()
}
