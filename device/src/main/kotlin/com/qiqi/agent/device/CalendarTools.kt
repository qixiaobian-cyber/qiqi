package com.qiqi.agent.device

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.qiqi.agent.core.model.ToolResult
import com.qiqi.agent.core.model.ToolRisk
import com.qiqi.agent.core.model.ToolSpec
import com.qiqi.agent.core.tool.Tool
import com.qiqi.agent.core.tool.ToolRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * 系统日历工具。
 *
 * 只做两件事：看接下来的日程、往默认日历里加一条。
 * 日历是个人数据，读走 SENSITIVE_READ、写成 SENSITIVE_WRITE，都要用户点过才执行。
 */
object CalendarTools {

    fun registry(context: Context): ToolRegistry = ToolRegistry(
        listOf(
            ListEventsTool(context.applicationContext),
            CreateEventTool(context.applicationContext),
        ),
    )

    /** 有没有日历读写权限；没有时上层不给这个工具，界面上说明缺什么。 */
    fun ready(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    private val FORMAT = "yyyy-MM-dd HH:mm"
    private val TIME_FORMAT = "MM-dd HH:mm"

    private fun parseTime(raw: String): Long? = runCatching {
        SimpleDateFormat(FORMAT, Locale.US).parse(raw.trim())?.time
    }.getOrNull()

    private fun format(ms: Long): String =
        SimpleDateFormat(TIME_FORMAT, Locale.US).format(java.util.Date(ms))

    private class ListEventsTool(private val context: Context) : Tool {

        override val spec = ToolSpec(
            name = "list_calendar_events",
            description = "查看系统日历里接下来的日程。默认看未来 7 天，最多 60 天。",
            parameters = kotlinx.serialization.json.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("days") {
                        put("type", "integer")
                        put("description", "往后看多少天，默认 7")
                    }
                }
                put("required", kotlinx.serialization.json.buildJsonArray { })
            },
            risk = ToolRisk.SENSITIVE_READ,
        )

        override suspend fun execute(arguments: String): ToolResult = withContext(Dispatchers.IO) {
            if (!ready(context)) {
                return@withContext ToolResult(
                    callId = "",
                    content = "没有日历权限。让用户去系统设置里允许七七读取日历。",
                    isError = true,
                )
            }
            val days = runCatching {
                Json.parseToJsonElement(arguments).jsonObject["days"]
                    ?.jsonPrimitive?.intOrNull
            }.getOrNull()?.coerceIn(1, 60) ?: 7

            val from = System.currentTimeMillis()
            val to = from + days * 24L * 60 * 60 * 1000
            val rows = mutableListOf<String>()
            runCatching {
                context.contentResolver.query(
                    CalendarContract.Events.CONTENT_URI,
                    arrayOf(
                        CalendarContract.Events.TITLE,
                        CalendarContract.Events.DTSTART,
                        CalendarContract.Events.DTEND,
                        CalendarContract.Events.ALL_DAY,
                        CalendarContract.Events.EVENT_LOCATION,
                        CalendarContract.Events.DELETED,
                    ),
                    "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ?",
                    arrayOf(from.toString(), to.toString()),
                    "${CalendarContract.Events.DTSTART} ASC",
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val title = cursor.getString(0).orEmpty().ifBlank { "（没有标题）" }
                        val start = cursor.getLong(1)
                        val end = cursor.getLong(2)
                        val allDay = cursor.getInt(3) == 1
                        val place = cursor.getString(4).orEmpty()
                        val deleted = cursor.getInt(5) == 1
                        if (deleted) continue
                        val range = if (allDay) {
                            "${format(start)} 全天"
                        } else {
                            "${format(start)} – ${format(end)}"
                        }
                        rows += buildString {
                            append("- $range · $title")
                            if (place.isNotBlank()) append("（$place）")
                        }
                    }
                }
            }.onFailure {
                return@withContext ToolResult("", "读取日历失败：${it.message}", isError = true)
            }

            ToolResult(
                callId = "",
                content = if (rows.isEmpty()) {
                    "未来 $days 天没有日程。"
                } else {
                    "未来 $days 天的日程（共 ${rows.size} 条）：\n" + rows.joinToString("\n")
                },
            )
        }
    }

    private class CreateEventTool(private val context: Context) : Tool {

        override val spec = ToolSpec(
            name = "create_calendar_event",
            description = "往系统默认日历里加一条日程。时间格式 yyyy-MM-dd HH:mm，" +
                "不填结束时间就按一小时算。",
            parameters = kotlinx.serialization.json.buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("title") { put("type", "string"); put("description", "日程标题") }
                    putJsonObject("begin") {
                        put("type", "string")
                        put("description", "开始时间，格式 yyyy-MM-dd HH:mm")
                    }
                    putJsonObject("end") {
                        put("type", "string")
                        put("description", "结束时间，格式同上；不填按一小时")
                    }
                    putJsonObject("note") {
                        put("type", "string")
                        put("description", "备注，可选")
                    }
                }
                put(
                    "required",
                    kotlinx.serialization.json.buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive("title"))
                        add(kotlinx.serialization.json.JsonPrimitive("begin"))
                    },
                )
            },
            risk = ToolRisk.SENSITIVE_WRITE,
        )

        override suspend fun execute(arguments: String): ToolResult = withContext(Dispatchers.IO) {
            if (!ready(context)) {
                return@withContext ToolResult(
                    callId = "",
                    content = "没有日历权限。让用户去系统设置里允许七七写入日历。",
                    isError = true,
                )
            }
            val obj = runCatching { Json.parseToJsonElement(arguments).jsonObject }.getOrNull()
                ?: return@withContext ToolResult("", "参数不是合法 JSON", isError = true)
            val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (title.isEmpty()) return@withContext ToolResult("", "缺少标题", isError = true)

            val begin = obj["begin"]?.jsonPrimitive?.contentOrNull?.let(::parseTime)
                ?: return@withContext ToolResult(
                    "",
                    "开始时间格式不对，应为 yyyy-MM-dd HH:mm",
                    isError = true,
                )
            val end = obj["end"]?.jsonPrimitive?.contentOrNull?.let(::parseTime) ?: (begin + 60 * 60 * 1000L)
            if (end <= begin) return@withContext ToolResult("", "结束时间必须晚于开始时间", isError = true)

            val note = obj["note"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val timeZone = TimeZone.getDefault().id

            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, defaultCalendarId(context))
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DTSTART, begin)
                put(CalendarContract.Events.DTEND, end)
                put(CalendarContract.Events.EVENT_TIMEZONE, timeZone)
                if (note.isNotBlank()) put(CalendarContract.Events.DESCRIPTION, note)
            }
            val uri = runCatching {
                context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            }.getOrNull() ?: return@withContext ToolResult("", "写入日历失败", isError = true)

            val id = ContentUris.parseId(uri)
            ToolResult(
                callId = "",
                content = "已加入日历：$title，${format(begin)} – ${format(end)}（id=$id）",
            )
        }
    }

    /** 默认日历：优先可见、可写的那个；一个都没有时退回 1。 */
    private fun defaultCalendarId(context: Context): Long = runCatching {
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID),
            "${CalendarContract.Calendars.VISIBLE} = 1 AND ${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?",
            arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()),
            "${CalendarContract.Calendars.IS_PRIMARY} DESC",
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }
    }.getOrNull() ?: 1L
}
