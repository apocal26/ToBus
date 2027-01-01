// Decouples data/realtime from the foreground tracking service in notifications/.
package com.tobus.data.realtime

import com.tobus.data.model.transit.BusVehicle

/**
 * Bridges foreground MaTO merges in `data/realtime` with live vehicles streamed by the
 * background arrival-alert tracking service (`notifications/`), without a lower-to-upper layer
 * dependency or eager initialization of [GttRealtimeRepository].
 *
 * Wired once in `ToBusApplication.onCreate()` and invoked fresh on every merge call.
 */
object ServiceMatoLiveBridge {
    @Volatile
    var readActiveServiceVehicles: (nowMillis: Long) -> List<BusVehicle> = { emptyList() }
}
