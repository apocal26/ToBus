package com.tobus.ui.state

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import com.tobus.data.model.transit.StopLineTimetableRequest
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.arrivalalerts.QuickOneShotAlertRequest

// Savers for what must outlive the activity: turning the phone or switching to the dark theme recreates it.

/**
 * "Nothing chosen" is saved as an empty value, never as null: null reads back as "nothing was saved" and the initial alert
 * would return, putting the stop of the old line on the new one.
 */
internal val TransitStopSaver = Saver<TransitStop?, ArrayList<Any>>(
    save = { stop ->
        ArrayList(stop?.run { listOf<Any>(stopId, stopCode, name, lat, lon, directionId, sequence) }.orEmpty())
    },
    restore = { v ->
        if (v.isEmpty()) {
            null
        } else {
            TransitStop(
                stopId = v[0] as String,
                stopCode = v[1] as String,
                name = v[2] as String,
                lat = v[3] as Double,
                lon = v[4] as Double,
                directionId = v[5] as Int,
                sequence = v[6] as Int,
            )
        }
    },
)

/**
 * The arrivals are left out on purpose: after a restore they could be old, and the sheet already takes the live ones of
 * the selected stop.
 */
internal val TimetableRequestSaver = Saver<StopLineTimetableRequest?, ArrayList<Any?>>(
    save = { request -> request?.run { arrayListOf(saveStop(stop), lineCode, headsign) } },
    restore = { v ->
        restoreStop(v[0])?.let { StopLineTimetableRequest(it, v[1] as String, v[2] as String?) }
    },
)

/** Without the arrivals, as in [TimetableRequestSaver]. */
internal val QuickAlertRequestSaver = Saver<QuickOneShotAlertRequest?, ArrayList<Any?>>(
    save = { request ->
        request?.run {
            arrayListOf(saveStop(stop), lineCode, headsign, preselectedArrivalEpochSeconds, preselectedArrivalClockLabel)
        }
    },
    restore = { v ->
        restoreStop(v[0])?.let {
            QuickOneShotAlertRequest(it, v[1] as String, v[2] as String?, emptyList(), v[3] as Long?, v[4] as String?)
        }
    },
)

private fun SaverScope.saveStop(stop: TransitStop): Any? = with(TransitStopSaver) { save(stop) }

@Suppress("UNCHECKED_CAST")
private fun restoreStop(saved: Any?): TransitStop? = TransitStopSaver.restore(saved as ArrayList<Any>)
