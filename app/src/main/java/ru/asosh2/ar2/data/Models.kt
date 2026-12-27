package ru.asosh2.ar2.data

data class Bell(
    val number: Int,
    val start: String,
    val end: String
)

data class Lesson(
    val subject: String,
    val room: String
)

data class ScheduleData(
    val id: String,
    val className: String,
    val shift: String,
    val updatedAt: String,
    val bells: List<Bell>,
    /** Keys match JS Date.getDay(): 0 = Sun, 1 = Mon, ..., 6 = Sat */
    val days: Map<Int, List<Lesson>>
) {
    fun hasSaturday(): Boolean = !days[6].isNullOrEmpty()
    fun hasSunday(): Boolean = !days[0].isNullOrEmpty()
}

data class ScheduleEntry(
    val id: String,
    val name: String,
    val shift: String,
    val url: String,
    val isBuiltIn: Boolean = false,
    val isCustom: Boolean = false
)

data class ScheduleCatalog(
    val title: String,
    val updatedAt: String,
    val schedules: List<ScheduleEntry>
)

data class StatusSnapshot(
    val badge: String,
    val shortBadge: String,
    val duration: String,
    val title: String,
    val details: String,
    val roomBadge: String,
    val timerLabel: String,
    val timerValue: String,
    val targetTimeLabel: String,
    val progress: Int,
    val nextPlain: String,
    val nextBoldPart: String,
    val nextAfterPart: String,
    val activeIndex: Int,
    val nextTransitionMillis: Long?
)
