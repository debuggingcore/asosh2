package ru.asosh2.ar2

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import ru.asosh2.ar2.data.Bell
import ru.asosh2.ar2.data.ScheduleData
import ru.asosh2.ar2.data.ScheduleEvaluator
import ru.asosh2.ar2.data.ScheduleRepository
import ru.asosh2.ar2.databinding.ActivityMainBinding
import ru.asosh2.ar2.ui.GlassLensTabs
import ru.asosh2.ar2.ui.LiquidGlassMotion
import ru.asosh2.ar2.widget.ScheduleWidgetProvider
import java.util.Calendar
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var repo: ScheduleRepository
    private var schedule: ScheduleData? = null

    private lateinit var quickTabs: GlassLensTabs
    private lateinit var weekdayTabs: GlassLensTabs

    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private var selectedDay: Int = ScheduleEvaluator.dayOfWeekIndex(Calendar.getInstance())
    private var lastListSignature: String = ""
    private var lastQuickKey: Int? = null
    private var lastWeekdayKey: Int? = null

    private val tickRunnable = object : Runnable {
        override fun run() {
            renderLive(animateTabs = false)
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        repo = ScheduleRepository(this)
        applySavedNightMode()

        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // фон уходит под системные панели, а весь контент сдвинут от них отступами
        ViewCompat.setOnApplyWindowInsetsListener(binding.swipeRefresh) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        schedule = repo.getActiveSchedule()

        setupLensTabs()
        setupControls()
        renderStaticMeta()
        renderLive(animateTabs = false)
    }

    override fun onResume() {
        super.onResume()
        val updated = repo.getActiveSchedule()
        if (updated != schedule) {
            schedule = updated
            lastListSignature = ""
        }
        renderStaticMeta()
        renderLive(animateTabs = false)
        handler.removeCallbacks(tickRunnable)
        handler.post(tickRunnable)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tickRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }

    private fun applySavedNightMode() {
        val mode = when (repo.getThemeMode()) {
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    private fun isCurrentlyDark(): Boolean {
        val mask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mask == Configuration.UI_MODE_NIGHT_YES
    }

    private fun setupLensTabs() {
        val activeColor = ContextCompat.getColor(this, R.color.ar2_text)
        val inactiveColor = ContextCompat.getColor(this, R.color.ar2_text_muted)

        quickTabs = GlassLensTabs(
            lens = binding.quickLens,
            items = mapOf(
                0 to binding.btnToday,
                1 to binding.btnTomorrow
            ),
            activeTextColor = activeColor,
            inactiveTextColor = inactiveColor
        )

        weekdayTabs = GlassLensTabs(
            lens = binding.weekdayLens,
            items = mapOf(
                1 to binding.tabMon,
                2 to binding.tabTue,
                3 to binding.tabWed,
                4 to binding.tabThu,
                5 to binding.tabFri,
                6 to binding.tabSat
            ),
            activeTextColor = activeColor,
            inactiveTextColor = inactiveColor
        )
    }

    private fun setupControls() {
        val openList = View.OnClickListener {
            startActivity(Intent(this, SchedulesActivity::class.java))
        }
        binding.classBadge.setOnClickListener(openList)
        binding.btnSchedules.setOnClickListener(openList)

        binding.themeToggle.setOnClickListener {
            val nextMode = if (isCurrentlyDark()) "light" else "dark"
            repo.setThemeMode(nextMode)
            applySavedNightMode()
            ScheduleWidgetProvider.updateAll(this)
        }

        // эффект увеличения при нажатии как в iOS liquid glass
        LiquidGlassMotion.attachSwell(binding.classBadge, targetScale = 1.09f)
        LiquidGlassMotion.attachSwell(binding.btnSchedules, targetScale = 1.08f)
        LiquidGlassMotion.attachSwell(binding.themeToggle, targetScale = 1.08f)
        LiquidGlassMotion.attachSwell(binding.statusCard, targetScale = 1.018f, elevationBoostDp = 8f, haptic = false)

        LiquidGlassMotion.attachSwell(binding.btnToday, targetScale = 1.05f, elevationBoostDp = 2f)
        LiquidGlassMotion.attachSwell(binding.btnTomorrow, targetScale = 1.05f, elevationBoostDp = 2f)

        binding.btnToday.setOnClickListener {
            selectedDay = ScheduleEvaluator.dayOfWeekIndex(Calendar.getInstance())
            renderLive(animateTabs = true)
        }
        binding.btnTomorrow.setOnClickListener {
            selectedDay = (ScheduleEvaluator.dayOfWeekIndex(Calendar.getInstance()) + 1) % 7
            renderLive(animateTabs = true)
        }

        val tabMap = mapOf(
            1 to binding.tabMon,
            2 to binding.tabTue,
            3 to binding.tabWed,
            4 to binding.tabThu,
            5 to binding.tabFri,
            6 to binding.tabSat
        )
        tabMap.forEach { (dayIndex, button) ->
            LiquidGlassMotion.attachSwell(button, targetScale = 1.07f, elevationBoostDp = 2f)
            button.setOnClickListener {
                selectedDay = dayIndex
                renderLive(animateTabs = true)
            }
        }

        binding.swipeRefresh.setColorSchemeColors(
            ContextCompat.getColor(this, R.color.ar2_accent)
        )
        binding.swipeRefresh.setProgressBackgroundColorSchemeColor(
            ContextCompat.getColor(this, R.color.ar2_surface_strong)
        )
        binding.swipeRefresh.setOnRefreshListener {
            refreshFromRemote()
        }
    }

    private fun refreshFromRemote() {
        val url = repo.getActiveScheduleUrl()
        if (url.isBlank()) {
            binding.swipeRefresh.isRefreshing = false
            Toast.makeText(
                this,
                "Сначала выберите расписание по ссылке в разделе Список",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        executor.execute {
            val result = repo.refreshActiveSchedule()
            runOnUiThread {
                binding.swipeRefresh.isRefreshing = false
                result.onSuccess { updated ->
                    schedule = updated
                    lastListSignature = ""
                    renderStaticMeta()
                    renderLive(animateTabs = false)
                    LiquidGlassMotion.pulse(binding.statusCard, 1.025f)
                    ScheduleWidgetProvider.updateAll(this)
                    Toast.makeText(this, "Обновлено", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(
                        this,
                        "Ошибка: ${err.message ?: "нет сети"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun renderStaticMeta() {
        val current = schedule
        if (current == null) {
            binding.classBadge.text = "Нет"
            binding.shiftLabel.visibility = View.GONE
            binding.tabSat.visibility = View.GONE
        } else {
            binding.classBadge.text = current.className
            binding.shiftLabel.text = current.shift
            binding.shiftLabel.visibility = if (current.shift.isBlank()) View.GONE else View.VISIBLE
            binding.tabSat.visibility = if (current.hasSaturday()) View.VISIBLE else View.GONE
        }
        weekdayTabs.refreshLayout()
        binding.themeToggle.text = if (isCurrentlyDark()) "Светлая" else "Темная"
        binding.syncStatus.text = repo.getLastSyncLabel()
    }

    private fun renderLive(animateTabs: Boolean) {
        val now = Calendar.getInstance()
        binding.liveClock.text = ScheduleEvaluator.formatClock(now)

        val current = schedule
        if (current == null) {
            binding.statusBadge.text = "НЕТ ДАННЫХ"
            binding.statusDuration.text = ""
            binding.statusTitle.text = "Расписание не загружено"
            binding.statusDetails.text = "Откройте Список и добавьте ссылку на JSON"
            binding.timerLabel.text = "Статус"
            binding.timerValue.text = "--:--"
            binding.progressBar.progress = 0
            binding.nextBlock.text = "Встроенных расписаний нет, все грузится по ссылке"
            renderDayTabs(now, animateTabs)
            binding.selectedDayTitle.text = ScheduleEvaluator.DAY_NAMES[selectedDay] ?: ""
            binding.selectedDayCount.text = ""
            if (lastListSignature != "EMPTY") {
                binding.lessonListContainer.removeAllViews()
                lastListSignature = "EMPTY"
            }
            return
        }

        val snapshot = ScheduleEvaluator.evaluate(current, now)
        binding.statusBadge.text = snapshot.badge
        binding.statusDuration.text = snapshot.duration
        binding.statusTitle.text = snapshot.title
        binding.statusDetails.text = snapshot.details
        binding.timerLabel.text = snapshot.timerLabel
        binding.timerValue.text = snapshot.timerValue
        binding.progressBar.progress = snapshot.progress
        binding.nextBlock.text = formatNextLine(snapshot.nextPlain, snapshot.nextBoldPart)

        renderDayTabs(now, animateTabs)
        renderLessonListIfChanged(current, now, snapshot.activeIndex)
    }

    private fun formatNextLine(full: String, boldPart: String): CharSequence {
        if (boldPart.isBlank() || !full.contains(boldPart)) return full
        val start = full.indexOf(boldPart)
        val end = start + boldPart.length
        return SpannableStringBuilder(full).apply {
            setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(
                ForegroundColorSpan(ContextCompat.getColor(this@MainActivity, R.color.ar2_text)),
                start,
                end,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    private fun renderDayTabs(now: Calendar, animateTabs: Boolean) {
        val today = ScheduleEvaluator.dayOfWeekIndex(now)
        val tomorrow = (today + 1) % 7

        val quickKey = when (selectedDay) {
            today -> 0
            tomorrow -> 1
            else -> -1
        }
        if (quickKey != lastQuickKey || animateTabs) {
            quickTabs.select(quickKey, animate = animateTabs && lastQuickKey != null)
            lastQuickKey = quickKey
        }

        val weekdayKey = if (selectedDay in 1..6) selectedDay else -1
        if (weekdayKey != lastWeekdayKey || animateTabs) {
            weekdayTabs.select(weekdayKey, animate = animateTabs && lastWeekdayKey != null)
            lastWeekdayKey = weekdayKey
        }
    }

    private fun renderLessonListIfChanged(current: ScheduleData, now: Calendar, activeIndex: Int) {
        val today = ScheduleEvaluator.dayOfWeekIndex(now)
        val nowSec = now.get(Calendar.HOUR_OF_DAY) * 3600 +
            now.get(Calendar.MINUTE) * 60 +
            now.get(Calendar.SECOND)

        val lessons = current.days[selectedDay].orEmpty()
        binding.selectedDayTitle.text = ScheduleEvaluator.DAY_NAMES[selectedDay] ?: ""
        binding.selectedDayCount.text = ScheduleEvaluator.getLessonCountLabel(lessons.size)

        // перерисовываем карточки только если реально поменялось состояние,
        // чтобы не сбивать анимацию нажатия раз в секунду
        val pastFlags = StringBuilder()
        if (selectedDay == today) {
            lessons.indices.forEach { idx ->
                val bell = current.bells.getOrElse(idx) { Bell(idx + 1, "--:--", "--:--") }
                val endSec = ScheduleEvaluator.toSeconds(bell.end)
                val isPast = idx != activeIndex && endSec > 0 && nowSec >= endSec
                pastFlags.append(if (isPast) '1' else '0')
            }
        }
        val signature = "${current.id}|${current.updatedAt}|$selectedDay|$today|$activeIndex|${lessons.size}|$pastFlags"
        if (signature == lastListSignature) return
        lastListSignature = signature

        val container: LinearLayout = binding.lessonListContainer
        container.removeAllViews()

        val inflater = LayoutInflater.from(this)
        if (lessons.isEmpty()) {
            val emptyView = inflater.inflate(R.layout.item_empty_day, container, false)
            container.addView(emptyView)
            return
        }

        val textColor = ContextCompat.getColor(this, R.color.ar2_text)
        val accentFg = ContextCompat.getColor(this, R.color.ar2_accent_fg)

        lessons.forEachIndexed { index, lesson ->
            val bell = current.bells.getOrElse(index) { Bell(index + 1, "--:--", "--:--") }
            val startSec = ScheduleEvaluator.toSeconds(bell.start)
            val endSec = ScheduleEvaluator.toSeconds(bell.end)
            val durationMin = if (endSec > startSec) ((endSec - startSec) / 60.0).toInt() else 0

            val item = inflater.inflate(R.layout.item_lesson, container, false)
            val tvNum = item.findViewById<TextView>(R.id.lessonNum)
            val tvSubject = item.findViewById<TextView>(R.id.lessonSubject)
            val tvTime = item.findViewById<TextView>(R.id.lessonTime)
            val tvRoom = item.findViewById<TextView>(R.id.lessonRoom)

            tvNum.text = bell.number.toString()
            tvSubject.text = lesson.subject
            tvTime.text = if (durationMin > 0) {
                "${bell.start} - ${bell.end} ($durationMin мин)"
            } else {
                "${bell.start} - ${bell.end}"
            }
            tvRoom.text = lesson.room

            val isCurrent = selectedDay == today && index == activeIndex
            val isPast = selectedDay == today && !isCurrent && endSec > 0 && nowSec >= endSec

            when {
                isCurrent -> {
                    item.setBackgroundResource(R.drawable.bg_lesson_current)
                    item.alpha = 1f
                    tvRoom.setBackgroundResource(R.drawable.bg_badge_accent)
                    tvRoom.setTextColor(accentFg)
                    tvSubject.setTextColor(textColor)
                }
                isPast -> {
                    item.setBackgroundResource(R.drawable.bg_lesson_normal)
                    item.alpha = 0.48f
                    tvRoom.setBackgroundResource(R.drawable.bg_room_badge)
                    tvRoom.setTextColor(textColor)
                    tvSubject.setTextColor(textColor)
                }
                else -> {
                    item.setBackgroundResource(R.drawable.bg_lesson_normal)
                    item.alpha = 1f
                    tvRoom.setBackgroundResource(R.drawable.bg_room_badge)
                    tvRoom.setTextColor(textColor)
                    tvSubject.setTextColor(textColor)
                }
            }

            LiquidGlassMotion.attachSwell(item, targetScale = 1.028f, elevationBoostDp = 5f)
            container.addView(item)
        }
    }
}
