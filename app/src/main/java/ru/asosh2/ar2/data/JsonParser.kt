package ru.asosh2.ar2.data

import org.json.JSONObject

object JsonParser {

    fun parseSchedule(raw: String, fallbackId: String = "custom"): ScheduleData {
        val obj = JSONObject(raw)

        val id = obj.optString("id", "").ifBlank { fallbackId }
        val className = obj.optString("className", "")
            .ifBlank { obj.optString("name", "") }
            .ifBlank { id }
        val shift = obj.optString("shift", "")
        val updatedAt = obj.optString("updatedAt", "")

        val bellsArray = obj.optJSONArray("bells")
            ?: throw IllegalArgumentException("В JSON отсутствует массив \"bells\"")
        val bells = mutableListOf<Bell>()
        for (i in 0 until bellsArray.length()) {
            val b = bellsArray.getJSONObject(i)
            bells.add(
                Bell(
                    number = b.optInt("number", i + 1),
                    start = b.optString("start", "--:--"),
                    end = b.optString("end", "--:--")
                )
            )
        }

        val daysObj = obj.optJSONObject("days")
            ?: throw IllegalArgumentException("В JSON отсутствует объект \"days\"")
        val days = mutableMapOf<Int, List<Lesson>>()
        val keys = daysObj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val dayNum = key.toIntOrNull() ?: continue
            val arr = daysObj.optJSONArray(key) ?: continue
            val list = mutableListOf<Lesson>()
            for (i in 0 until arr.length()) {
                val l = arr.getJSONObject(i)
                list.add(
                    Lesson(
                        subject = l.optString("subject", "Урок").ifBlank { "Урок" },
                        room = l.optString("room", "—").ifBlank { "—" }
                    )
                )
            }
            days[dayNum] = list
        }

        return ScheduleData(
            id = id,
            className = className,
            shift = shift,
            updatedAt = updatedAt,
            bells = bells,
            days = days
        )
    }

    fun parseCatalog(raw: String): ScheduleCatalog {
        val obj = JSONObject(raw)
        val title = obj.optString("title", "Список расписаний")
        val updatedAt = obj.optString("updatedAt", "")
        val arr = obj.optJSONArray("schedules")
            ?: throw IllegalArgumentException("В JSON отсутствует массив \"schedules\"")

        val entries = mutableListOf<ScheduleEntry>()
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            val url = item.optString("url", "").trim()
            if (url.isBlank()) continue
            val name = item.optString("name", "")
                .ifBlank { item.optString("className", "Класс ${i + 1}") }
            val id = item.optString("id", "").ifBlank { name.lowercase().replace(" ", "_") }
            val shift = item.optString("shift", "")
            entries.add(
                ScheduleEntry(
                    id = id,
                    name = name,
                    shift = shift,
                    url = url,
                    isBuiltIn = false,
                    isCustom = false
                )
            )
        }

        return ScheduleCatalog(
            title = title,
            updatedAt = updatedAt,
            schedules = entries
        )
    }

    fun entriesToJson(entries: List<ScheduleEntry>): String {
        val arr = org.json.JSONArray()
        for (entry in entries) {
            val o = JSONObject()
            o.put("id", entry.id)
            o.put("name", entry.name)
            o.put("shift", entry.shift)
            o.put("url", entry.url)
            o.put("isCustom", entry.isCustom)
            arr.put(o)
        }
        return arr.toString()
    }

    fun jsonToEntries(raw: String): List<ScheduleEntry> {
        val arr = org.json.JSONArray(raw)
        val list = mutableListOf<ScheduleEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                ScheduleEntry(
                    id = o.optString("id", "s$i"),
                    name = o.optString("name", "Класс"),
                    shift = o.optString("shift", ""),
                    url = o.optString("url", ""),
                    isBuiltIn = false,
                    isCustom = o.optBoolean("isCustom", false)
                )
            )
        }
        return list
    }
}
