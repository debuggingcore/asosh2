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
import androidx.core.view.WindowInsetsCompat
import ru.asosh2.ar2.data.Bell
import ru.asosh2.ar2.data.ScheduleData
import ru.asosh2.ar2.data.ScheduleEvaluator
import ru.asosh2.ar2.data.ScheduleRepository
import ru.asosh2.ar2.databinding.ActivityMainBinding
import ru.asosh2.ar2.widget.ScheduleWidgetProvider
import java.util.Calendar
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var repo: ScheduleRepository
    private var schedule: ScheduleData? = null

    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private var selectedDay: Int = ScheduleEvaluator.dayOfWeekIndex(Calendar.getInstance())

    private val tickRunnable = object : Runnable {
        override fun run() {
            renderLive()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        repo = ScheduleRepository(this)
        applySavedNightMode()

        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // отступы под верхнюю и нижнюю системные панели
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        schedule = repo.getActiveSchedule()

        setupControls()
        renderStaticMeta()
        renderLive()
    }

    override fun onResume() {
        super.onResume()
        schedule = repo.getActiveSchedule()
        renderStaticMeta()
        renderLive()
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

        binding.btnToday.setOnClickListener {
            selectedDay = ScheduleEvaluator.dayOfWeekIndex(Calendar.getInstance())
            renderLive()
        }
        binding.btnTomorrow.setOnClickListener {
            selectedDay = (ScheduleEvaluator.dayOfWeekIndex(Calendar.getInstance()) + 1) % 7
            renderLive()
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
            button.setOnClickListener {
                selectedDay = dayIndex
                renderLive()
            }
        }

        binding.swipeRefresh.setColorSchemeColors(
            ContextCompat.getColor(this, R.color.ar2_accent)
        )
        binding.swipeRefresh.setProgressBackgroundColorSchemeColor(
            ContextCompat.getColor(this, R.color.ar2_surface)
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
                    renderStaticMeta()
                    renderLive()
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
        binding.themeToggle.text = if (isCurrentlyDark()) "Светлая" else "Темная"
        binding.syncStatus.text = repo.getLastSyncLabel()
    }

    private fun renderLive() {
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
            renderDayButtons(now)
            binding.selectedDayTitle.text = ScheduleEvaluator.DAY_NAMES[selectedDay] ?: ""
            binding.selectedDayCount.text = ""
            binding.lessonListContainer.removeAllViews()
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

        renderDayButtons(now)
        renderLessonList(current, now, snapshot.activeIndex)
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

    private fun renderDayButtons(now: Calendar) {
        val today = ScheduleEvaluator.dayOfWeekIndex(now)
        val tomorrow = (today + 1) % 7

        applyTabStyle(binding.btnToday, selectedDay == today)
        applyTabStyle(binding.btnTomorrow, selectedDay == tomorrow)

        applyTabStyle(binding.tabMon, selectedDay == 1)
        applyTabStyle(binding.tabTue, selectedDay == 2)
        applyTabStyle(binding.tabWed, selectedDay == 3)
        applyTabStyle(binding.tabThu, selectedDay == 4)
        applyTabStyle(binding.tabFri, selectedDay == 5)
        applyTabStyle(binding.tabSat, selectedDay == 6)
    }

    private fun applyTabStyle(view: TextView, active: Boolean) {
        if (active) {
            view.setBackgroundResource(R.drawable.bg_tab_active)
            view.setTextColor(ContextCompat.getColor(this, R.color.ar2_accent_fg))
        } else {
            view.setBackgroundResource(R.drawable.bg_tab_inactive)
            view.setTextColor(ContextCompat.getColor(this, R.color.ar2_text_muted))
        }
    }

    private fun renderLessonList(current: ScheduleData, now: Calendar, activeIndex: Int) {
        val today = ScheduleEvaluator.dayOfWeekIndex(now)
        val nowSec = now.get(Calendar.HOUR_OF_DAY) * 3600 +
            now.get(Calendar.MINUTE) * 60 +
            now.get(Calendar.SECOND)

        val lessons = current.days[selectedDay].orEmpty()
        binding.selectedDayTitle.text = ScheduleEvaluator.DAY_NAMES[selectedDay] ?: ""
        binding.selectedDayCount.text = ScheduleEvaluator.getLessonCountLabel(lessons.size)

        val container: LinearLayout = binding.lessonListContainer
        container.removeAllViews()

        val inflater = LayoutInflater.from(this)
        if (lessons.isEmpty()) {
            val emptyView = inflater.inflate(R.layout.item_empty_day, container, false)
            container.addView(emptyView)
            return
        }

        val textColor = ContextCompat.getColor(this, R.color.ar2_text)
        val mutedColor = ContextCompat.getColor(this, R.color.ar2_text_muted)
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
                    item.alpha = 0.45f
                    tvRoom.setBackgroundResource(R.drawable.bg_room_badge)
                    tvRoom.setTextColor(mutedColor)
                    tvSubject.setTextColor(textColor)
                }
                else -> {
                    item.setBackgroundResource(R.drawable.bg_lesson_normal)
                    item.alpha = 1f
                    tvRoom.setBackgroundResource(R.drawable.bg_room_badge)
                    tvRoom.setTextColor(mutedColor)
                    tvSubject.setTextColor(textColor)
                }
            }

            container.addView(item)
        }
    }
}
