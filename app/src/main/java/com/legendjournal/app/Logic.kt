package com.legendjournal.app

import org.json.JSONArray
import org.json.JSONObject

private val TIME = Regex("""\b(1[0-2]|0?[1-9])(?::([0-5]\d))?\s*([ap])\.?m\b\.?|\b([01]?\d|2[0-3]):([0-5]\d)\b""", RegexOption.IGNORE_CASE)
private val FILLER = Regex("""^[\s,;.\-]+|([\s,;\-]+|\s+(and|then|at))+$""", RegexOption.IGNORE_CASE)

private fun minuteOf(m: MatchResult): Int {
    val g = m.groupValues
    if (g[4].isNotEmpty()) return g[4].toInt() * 60 + g[5].toInt()
    val hour = g[1].toInt() % 12 + if (g[3].lowercase() == "p") 12 else 0
    return hour * 60 + (g[2].toIntOrNull() ?: 0)
}

private fun clean(s: String) = s.replace(FILLER, "").replace(FILLER, "")

/** Splits a story such as "7:30 AM ate oatmeal, 8:00 AM took a bath" into timed entries. */
fun parseStory(story: String, date: String, nowMinute: Int): List<Entry> {
    val times = TIME.findAll(story).toList()
    if (times.isEmpty()) return listOf(Entry(date = date, minute = nowMinute, text = story.trim()))
    return times.mapIndexed { i, m ->
        val end = times.getOrNull(i + 1)?.range?.first ?: story.length
        var text = clean(story.substring(m.range.last + 1, end))
        if (i == 0) text = listOf(clean(story.substring(0, m.range.first)), text).filter { it.isNotBlank() }.joinToString(" ")
        Entry(date = date, minute = minuteOf(m), text = text.ifBlank { "(no description)" })
    }
}

fun clock(minute: Int): String {
    val h = minute / 60
    return "%d:%02d %s".format((h + 11) % 12 + 1, minute % 60, if (h < 12) "AM" else "PM")
}

fun export(dao: JournalDao): String = JSONObject()
    .put("entries", JSONArray(dao.allEntries().map { JSONObject().put("date", it.date).put("minute", it.minute).put("text", it.text) }))
    .put("pages", JSONArray(dao.allPages().map { JSONObject().put("date", it.date).put("text", it.text) }))
    .put("settings", JSONArray(dao.allSettings().map { JSONObject().put("name", it.name).put("content", it.content) }))
    .toString(2)

/** Adds what is missing. It never deletes, and never replaces a page you already wrote. */
fun restore(dao: JournalDao, json: String) {
    val root = JSONObject(json)
    val have = dao.allEntries().map { Triple(it.date, it.minute, it.text) }.toSet()
    val entries = root.getJSONArray("entries")
    for (i in 0 until entries.length()) entries.getJSONObject(i).let {
        val e = Entry(date = it.getString("date"), minute = it.getInt("minute"), text = it.getString("text"))
        if (Triple(e.date, e.minute, e.text) !in have) dao.save(e)
    }
    root.optJSONArray("settings")?.let { list ->
        for (i in 0 until list.length()) list.getJSONObject(i).let {
            if (dao.setting(it.getString("name")) == null) dao.save(Setting(it.getString("name"), it.getString("content")))
        }
    }
    val pages = root.getJSONArray("pages")
    for (i in 0 until pages.length()) pages.getJSONObject(i).let {
        if (dao.page(it.getString("date")).isNullOrEmpty()) dao.save(Page(it.getString("date"), it.getString("text")))
    }
}
