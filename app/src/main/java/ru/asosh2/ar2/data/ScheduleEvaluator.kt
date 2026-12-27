package ru.asosh2.ar2.data

import java.util.Calendar
import java.util.Locale

object ScheduleEvaluator {

    val DAY_NAMES = mapOf(
        0 to "Воскресенье",
        1 to "Понедельник",
        2 to "Вторник",
        3 to "Среда",
        4 to "Четверг",
        5 to "Пятница",
        6 to "Суббота"
    )

    fun dayOfWeekIndex(calendar: Calendar): Int {
        // Calendar.SUNDAY = 1 -> 0, MONDAY = 2 -> 1, ..., SATURDAY = 7 -> 6
        return calendar.get(Calendar.DAY_OF_WEEK) - 1
    }

    fun toSeconds(timeStr: String): Int {
        if (timeStr.isBlank() || timeStr == "--:--") return 0
        val parts = timeStr.split(":")
        if (parts.size != 2) return 0
        val h = parts[0].toIntOrNull() ?: 0
        val m = parts[1].toIntOrNull() ?: 0
        return h * 3600 + m * 60
    }

    fun formatClock(calendar: Calendar): String {
        return String.format(
            Locale.getDefault(),
            "%02d:%02d:%02d",
            calendar.get(Calendar.HOUR_OF_DAY),
            calendar.get(Calendar.MINUTE),
            calendar.get(Calendar.SECOND)
        )
    }

    fun formatCountdown(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val h = safe / 3600
        val m = (safe % 3600) / 60
        val s = safe % 60
        return if (h > 0) {
            String.format(Locale.getDefault(), "%02d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.getDefault(), "%02d:%02d", m, s)
        }
    }

    fun getLessonCountLabel(count: Int): String {
        return when {
            count <= 0 -> "Выходной"
            count == 1 -> "1 урок"
            count in 2..4 -> "$count урока"
            else -> "$count уроков"
        }
    }

    fun getNextSchoolDay(schedule: ScheduleData, fromDay: Int): Int? {
        for (step in 1..7) {
            val d = (fromDay + step) % 7
            if (!schedule.days[d].isNullOrEmpty()) return d
        }
        return null
    }

    private fun millisAtSecondOfDay(baseCalendar: Calendar, secOfDay: Int): Long {
        val c = baseCalendar.clone() as Calendar
        c.set(Calendar.HOUR_OF_DAY, secOfDay / 3600)
        c.set(Calendar.MINUTE, (secOfDay % 3600) / 60)
        c.set(Calendar.SECOND, secOfDay % 60)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    private fun millisAtNextMidnight(baseCalendar: Calendar): Long {
        val c = baseCalendar.clone() as Calendar
        c.add(Calendar.DAY_OF_YEAR, 1)
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 1)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    fun evaluate(schedule: ScheduleData, now: Calendar): StatusSnapshot {
        val day = dayOfWeekIndex(now)
        val lessons = schedule.days[day].orEmpty()
        val bells = schedule.bells
        val nowSec = now.get(Calendar.HOUR_OF_DAY) * 3600 +
            now.get(Calendar.MINUTE) * 60 +
            now.get(Calendar.SECOND)

        if (lessons.isEmpty() || bells.isEmpty()) {
            val nextDay = getNextSchoolDay(schedule, day)
            val nextLine = if (nextDay != null) {
                val firstNext = schedule.days[nextDay]!!.first()
                val startStr = bells.firstOrNull()?.start ?: "--:--"
                Triple(
                    "Следующий учебный день: ${DAY_NAMES[nextDay]}, $startStr - ${firstNext.subject} (${firstNext.room})",
                    DAY_NAMES[nextDay] ?: "",
                    ", $startStr - ${firstNext.subject} (${firstNext.room})"
                )
            } else {
                Triple("Расписание пустое", "", "")
            }

            return StatusSnapshot(
                badge = "Выходной",
                shortBadge = "ВЫХОДНОЙ",
                duration = "",
                title = "Уроков сегодня нет",
                details = DAY_NAMES[day] ?: "",
                roomBadge = "-",
                timerLabel = "Статус",
                timerValue = "Отдых",
                targetTimeLabel = "Отдых",
                progress = 0,
                nextPlain = nextLine.first,
                nextBoldPart = nextLine.second,
                nextAfterPart = nextLine.third,
                activeIndex = -1,
                nextTransitionMillis = millisAtNextMidnight(now)
            )
        }

        val firstBell = bells.first()
        val firstStart = toSeconds(firstBell.start)
        val lastBell = bells.getOrElse(lessons.size - 1) { bells.last() }
        val lastEnd = toSeconds(lastBell.end)

        if (nowSec < firstStart) {
            val firstLesson = lessons.first()
            val countLabel = getLessonCountLabel(lessons.size)
            return StatusSnapshot(
                badge = "До уроков",
                shortBadge = "ДО УРОКОВ",
                duration = "Начало в ${firstBell.start}",
                title = "Скоро в школу",
                details = "Первый урок: ${firstLesson.subject}, каб. ${firstLesson.room}",
                roomBadge = firstLesson.room,
                timerLabel = "До 1-го урока",
                timerValue = formatCountdown(firstStart - nowSec),
                targetTimeLabel = "в ${firstBell.start}",
                progress = 0,
                nextPlain = "Всего сегодня: $countLabel (до ${lastBell.end})",
                nextBoldPart = countLabel,
                nextAfterPart = " (до ${lastBell.end})",
                activeIndex = -1,
                nextTransitionMillis = millisAtSecondOfDay(now, firstStart)
            )
        }

        if (nowSec >= lastEnd) {
            val nextDay = getNextSchoolDay(schedule, day)
            val nextInfo = if (nextDay != null) {
                val firstNext = schedule.days[nextDay]!!.first()
                Triple(
                    "Далее (${DAY_NAMES[nextDay]}): ${firstNext.subject} в ${firstBell.start}, каб. ${firstNext.room}",
                    firstNext.subject,
                    " в ${firstBell.start}, каб. ${firstNext.room}"
                )
            } else {
                Triple("Хорошего отдыха!", "", "")
            }

            return StatusSnapshot(
                badge = "Домой",
                shortBadge = "ДОМОЙ",
                duration = "Закончились в ${lastBell.end}",
                title = "Уроки закончились",
                details = "Можно идти домой",
                roomBadge = "-",
                timerLabel = "Статус",
                timerValue = "Свободен",
                targetTimeLabel = "Свободен",
                progress = 100,
                nextPlain = nextInfo.first,
                nextBoldPart = nextInfo.second,
                nextAfterPart = nextInfo.third,
                activeIndex = -1,
                nextTransitionMillis = millisAtNextMidnight(now)
            )
        }

        for (i in lessons.indices) {
            val bell = bells.getOrElse(i) { Bell(i + 1, "--:--", "--:--") }
            val startSec = toSeconds(bell.start)
            val endSec = toSeconds(bell.end)

            if (nowSec in startSec until endSec) {
                val lesson = lessons[i]
                val durationMin = ((endSec - startSec) / 60.0).toInt()
                val progress = if (endSec > startSec) {
                    (((nowSec - startSec).toDouble() / (endSec - startSec).toDouble()) * 100).toInt()
                } else 0

                val nextLesson = lessons.getOrNull(i + 1)
                val nextBell = bells.getOrNull(i + 1)
                val nextPlain: String
                val nextBold: String
                val nextAfter: String
                if (nextLesson != null && nextBell != null) {
                    nextPlain = "Дальше (${nextBell.start}): ${nextLesson.subject}, каб. ${nextLesson.room}"
                    nextBold = nextLesson.subject
                    nextAfter = ", каб. ${nextLesson.room}"
                } else {
                    nextPlain = "После этого урока: Домой"
                    nextBold = "Домой"
                    nextAfter = ""
                }

                return StatusSnapshot(
                    badge = "Урок ${bell.number} из ${lessons.size}",
                    shortBadge = "УРОК ${bell.number}/${lessons.size}",
                    duration = "${bell.start} - ${bell.end} ($durationMin мин)",
                    title = lesson.subject,
                    details = "Кабинет: ${lesson.room}",
                    roomBadge = lesson.room,
                    timerLabel = "До конца урока",
                    timerValue = formatCountdown(endSec - nowSec),
                    targetTimeLabel = "до ${bell.end}",
                    progress = progress.coerceIn(0, 100),
                    nextPlain = nextPlain,
                    nextBoldPart = nextBold,
                    nextAfterPart = nextAfter,
                    activeIndex = i,
                    nextTransitionMillis = millisAtSecondOfDay(now, endSec)
                )
            }

            if (i < lessons.size - 1) {
                val nextBell = bells.getOrElse(i + 1) { Bell(i + 2, "--:--", "--:--") }
                val nextStartSec = toSeconds(nextBell.start)
                if (nowSec in endSec until nextStartSec) {
                    val breakMin = ((nextStartSec - endSec) / 60.0).toInt()
                    val progress = if (nextStartSec > endSec) {
                        (((nowSec - endSec).toDouble() / (nextStartSec - endSec).toDouble()) * 100).toInt()
                    } else 0
                    val nextLesson = lessons[i + 1]
                    return StatusSnapshot(
                        badge = "Перемена",
                        shortBadge = "ПЕРЕМЕНА",
                        duration = "${bell.end} - ${nextBell.start} ($breakMin мин)",
                        title = "Перемена перед ${nextBell.number}-м уроком",
                        details = "Следующий кабинет: ${nextLesson.room}",
                        roomBadge = nextLesson.room,
                        timerLabel = "До начала урока",
                        timerValue = formatCountdown(nextStartSec - nowSec),
                        targetTimeLabel = "до ${nextBell.start}",
                        progress = progress.coerceIn(0, 100),
                        nextPlain = "Следующий урок: ${nextLesson.subject} (${nextBell.start} - ${nextBell.end})",
                        nextBoldPart = nextLesson.subject,
                        nextAfterPart = " (${nextBell.start} - ${nextBell.end})",
                        activeIndex = -1,
                        nextTransitionMillis = millisAtSecondOfDay(now, nextStartSec)
                    )
                }
            }
        }

        return StatusSnapshot(
            badge = "Пауза",
            shortBadge = "ПАУЗА",
            duration = "",
            title = "Ожидание",
            details = "",
            roomBadge = "-",
            timerLabel = "Статус",
            timerValue = "—",
            targetTimeLabel = "",
            progress = 0,
            nextPlain = "",
            nextBoldPart = "",
            nextAfterPart = "",
            activeIndex = -1,
            nextTransitionMillis = now.timeInMillis + 60_000L
        )
    }
}
