package com.tobus.data.model.servicealerts

/**
 * What GTT says today about the stop itself: suspended, or moved some metres away. It is only told, never used to hide
 * arrivals: on 25/12/2026 GTT's own board was empty at 3244 and 2823, but at 2686 and 3538 it still listed the buses.
 */
internal fun stopNotices(
    alerts: List<ServiceAlertInfo>,
    older: List<ServiceAlertInfo>,
    stopNumber: String,
    nowMillis: Long,
): List<ServiceAlertInfo> = (alerts + older)
    .filter { it.isAboutStop(stopNumber) && it.isActiveNow(nowMillis / 1000L) }
    .distinctBy { it.id }
