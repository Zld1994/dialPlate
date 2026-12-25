package com.dialplate.cgmbridge.calendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.dialplate.cgmbridge.R
import com.dialplate.cgmbridge.core.AppLocaleHelper
import com.dialplate.cgmbridge.core.BridgePrefs
import com.dialplate.cgmbridge.core.CalendarOption
import com.dialplate.cgmbridge.core.CalendarUpdateStrategy
import com.dialplate.cgmbridge.core.CalendarWindowMode
import com.dialplate.cgmbridge.core.ProcessedReading
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class CalendarSyncResult(
    val ok: Boolean,
    val message: String,
    val eventId: Long = -1L,
    val calendarId: Long = -1L
)

object CalendarSyncManager {

    private const val LOCAL_ACCOUNT_NAME = "dialPlate"
    private const val LOCAL_CALENDAR_COLOR = 0xFF2E7D32.toInt()

    fun hasCalendarPermission(context: Context): Boolean {
        val readGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
        val writeGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
        return readGranted && writeGranted
    }

    fun listWritableCalendars(context: Context): List<CalendarOption> {
        if (!hasCalendarPermission(context)) return emptyList()
        val loc = AppLocaleHelper.localizedContext(context)
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        )
        val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?"
        val args = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
        val result = mutableListOf<CalendarOption>()

        runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                selection,
                args,
                "${CalendarContract.Calendars._ID} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                val accNameIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_NAME)
                val accTypeIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_TYPE)
                val colorIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_COLOR)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val fallback = loc.getString(R.string.cal_fallback_name, id)
                    val displayName = cursor.getString(nameIdx)?.ifBlank { fallback } ?: fallback
                    val accName = cursor.getString(accNameIdx) ?: ""
                    val accType = cursor.getString(accTypeIdx) ?: ""
                    val color = if (cursor.isNull(colorIdx)) LOCAL_CALENDAR_COLOR else cursor.getInt(colorIdx)
                    result.add(CalendarOption(id, displayName, accName, accType, color))
                }
            }
        }
        return result
    }

    fun findDedicatedLocalCalendarId(context: Context): Long? {
        if (!hasCalendarPermission(context)) return null
        val projection = arrayOf(CalendarContract.Calendars._ID)
        val selection =
            "${CalendarContract.Calendars.ACCOUNT_NAME} = ? AND ${CalendarContract.Calendars.ACCOUNT_TYPE} = ?"
        val args = arrayOf(LOCAL_ACCOUNT_NAME, CalendarContract.ACCOUNT_TYPE_LOCAL)

        return runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                selection,
                args,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else null
            }
        }.getOrNull()
    }

    fun ensureLocalCgmCalendar(context: Context): Long? {
        if (!hasCalendarPermission(context)) return null
        findDedicatedLocalCalendarId(context)?.let { return it }

        val loc = AppLocaleHelper.localizedContext(context)
        val syncUri = asSyncAdapter(
            CalendarContract.Calendars.CONTENT_URI,
            LOCAL_ACCOUNT_NAME,
            CalendarContract.ACCOUNT_TYPE_LOCAL
        )
        val values = ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT_NAME)
            put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(CalendarContract.Calendars.NAME, "dialPlate_cgm")
            put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, loc.getString(R.string.cal_local_display_name))
            put(CalendarContract.Calendars.CALENDAR_COLOR, LOCAL_CALENDAR_COLOR)
            put(
                CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
                CalendarContract.Calendars.CAL_ACCESS_OWNER
            )
            put(CalendarContract.Calendars.OWNER_ACCOUNT, LOCAL_ACCOUNT_NAME)
            put(CalendarContract.Calendars.VISIBLE, 1)
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
            put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, TimeZone.getDefault().id)
        }

        return runCatching {
            val insertedUri = context.contentResolver.insert(syncUri, values) ?: return@runCatching null
            ContentUris.parseId(insertedUri)
        }.getOrNull()
    }

    private fun resolveTargetCalendar(context: Context, prefs: BridgePrefs): CalendarOption? {
        val all = listWritableCalendars(context)
        if (all.isEmpty()) return null

        val preferredId = prefs.targetCalendarId
        if (preferredId > 0L) {
            all.firstOrNull { it.id == preferredId }?.let { return it }
        }

        val loc = AppLocaleHelper.localizedContext(context)
        val localId = ensureLocalCgmCalendar(context)
        if (localId != null) {
            prefs.targetCalendarId = localId
            val refreshed = listWritableCalendars(context)
            refreshed.firstOrNull { it.id == localId }?.let { return it }
            return CalendarOption(
                id = localId,
                displayName = loc.getString(R.string.cal_local_display_name),
                accountName = LOCAL_ACCOUNT_NAME,
                accountType = CalendarContract.ACCOUNT_TYPE_LOCAL,
                color = LOCAL_CALENDAR_COLOR
            )
        }

        return all.first().also { prefs.targetCalendarId = it.id }
    }

    fun upsertReading(
        context: Context,
        reading: ProcessedReading,
        prefs: BridgePrefs
    ): CalendarSyncResult {
        val loc = AppLocaleHelper.localizedContext(context)
        if (!hasCalendarPermission(context)) {
            val msg = loc.getString(R.string.cal_err_no_permission)
            prefs.lastCalendarSyncStatus = msg
            return CalendarSyncResult(false, msg)
        }

        val targetCal = resolveTargetCalendar(context, prefs)
        if (targetCal == null) {
            val msg = loc.getString(R.string.cal_err_no_writable)
            prefs.lastCalendarSyncStatus = msg
            return CalendarSyncResult(false, msg)
        }

        val now = System.currentTimeMillis()
        val displayMinutes = prefs.calendarDisplayMinutes.coerceIn(2, 60)
        val displayMs = displayMinutes * 60_000L
        val effectiveMode = if (displayMinutes <= 6) CalendarWindowMode.IN_PROGRESS else prefs.windowMode
        val (dtStart, dtEnd) = when (effectiveMode) {
            CalendarWindowMode.IN_PROGRESS -> {
                // A stale timestamp (e.g. an OEM notification that keeps its old
                // postTime) must not create an event that already ends in a minute.
                val start = if (reading.timestampMs in (now - displayMs)..now) {
                    reading.timestampMs
                } else {
                    now
                }
                val end = maxOf(start + displayMs, now + 60_000L)
                start to end
            }
            CalendarWindowMode.UPCOMING -> {
                val start = now + 60_000L
                val end = start + displayMs
                start to end
            }
        }

        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, targetCal.id)
            put(CalendarContract.Events.TITLE, reading.formattedTitle)
            put(CalendarContract.Events.DESCRIPTION, buildDescription(loc, reading))
            put(CalendarContract.Events.DTSTART, dtStart)
            put(CalendarContract.Events.DTEND, dtEnd)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.HAS_ALARM, 0)
            put(CalendarContract.Events.AVAILABILITY, CalendarContract.Events.AVAILABILITY_FREE)
        }

        val resolver = context.contentResolver
        val existingId = prefs.lastEventId
        val existingCalId = prefs.lastEventCalendarId

        if (prefs.updateStrategy == CalendarUpdateStrategy.UPDATE_IN_PLACE &&
            existingId > 0L &&
            existingCalId == targetCal.id
        ) {
            val updatedRows = runCatching {
                val eventUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existingId)
                resolver.update(eventUri, values, null, null)
            }.getOrDefault(0)

            if (updatedRows > 0) {
                val msg = loc.getString(R.string.cal_status_updated, targetCal.displayName, reading.formattedTitle)
                prefs.lastEventEndMs = dtEnd
                prefs.lastCalendarSyncStatus = msg
                prefs.lastCalendarSyncTimeMs = now
                return CalendarSyncResult(true, msg, existingId, targetCal.id)
            }
        }

        if (existingId > 0L) {
            runCatching {
                val oldUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existingId)
                resolver.delete(oldUri, null, null)
            }
        }

        return runCatching {
            val insertedUri = resolver.insert(CalendarContract.Events.CONTENT_URI, values)
                ?: return@runCatching CalendarSyncResult(false, loc.getString(R.string.cal_err_empty_uri))
            val newId = ContentUris.parseId(insertedUri)
            prefs.lastEventId = newId
            prefs.lastEventCalendarId = targetCal.id
            prefs.lastEventEndMs = dtEnd
            val msg = loc.getString(R.string.cal_status_inserted, targetCal.displayName, reading.formattedTitle)
            prefs.lastCalendarSyncStatus = msg
            prefs.lastCalendarSyncTimeMs = now
            CalendarSyncResult(true, msg, newId, targetCal.id)
        }.getOrElse { ex ->
            val errDetail = ex.message ?: ex.javaClass.simpleName
            val msg = loc.getString(R.string.cal_err_write_failed, errDetail)
            prefs.lastCalendarSyncStatus = msg
            CalendarSyncResult(false, msg)
        }
    }

    fun clearCurrentEvent(context: Context, prefs: BridgePrefs): String {
        val loc = AppLocaleHelper.localizedContext(context)
        if (!hasCalendarPermission(context)) {
            return loc.getString(R.string.cal_clear_no_permission)
        }
        val eventId = prefs.lastEventId
        if (eventId <= 0L) {
            val msg = loc.getString(R.string.cal_clear_no_event)
            prefs.lastCalendarSyncStatus = msg
            return msg
        }
        val deleted = runCatching {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.delete(uri, null, null)
        }.getOrDefault(0)
        prefs.lastEventId = -1L
        prefs.lastEventCalendarId = -1L
        prefs.lastEventEndMs = 0L
        val msg = if (deleted > 0) {
            loc.getString(R.string.cal_clear_deleted)
        } else {
            loc.getString(R.string.cal_clear_not_found)
        }
        prefs.lastCalendarSyncStatus = msg
        prefs.lastCalendarSyncTimeMs = System.currentTimeMillis()
        return msg
    }

    private fun buildDescription(loc: Context, reading: ProcessedReading): String {
        val locale = loc.resources.configuration.locales[0] ?: Locale.getDefault()
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", locale)
        val deltaText = reading.deltaMmol?.let { String.format(Locale.US, "%+.1f", it) }
            ?: loc.getString(R.string.cal_desc_delta_none)
        return buildString {
            appendLine(loc.getString(R.string.cal_desc_header))
            appendLine(
                loc.getString(
                    R.string.cal_desc_value,
                    String.format(Locale.US, "%.1f", reading.mmol),
                    reading.trendArrow
                )
            )
            appendLine(loc.getString(R.string.cal_desc_delta, deltaText))
            appendLine(loc.getString(R.string.cal_desc_source, AppLocaleHelper.sourceLabel(loc, reading.source)))
            append(loc.getString(R.string.cal_desc_time, fmt.format(Date(reading.timestampMs))))
        }
    }

    private fun asSyncAdapter(uri: Uri, accountName: String, accountType: String): Uri =
        uri.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, accountName)
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, accountType)
            .build()
}
