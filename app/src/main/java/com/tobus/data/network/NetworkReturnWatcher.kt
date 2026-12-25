package com.tobus.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network

/**
 * Tells when the phone is back online after having been offline (metro tunnel, lift, airplane mode). Without it the screen stayed
 * on the old data until the next turn of the polling, 15 to 45 seconds later. Moving from Wi-Fi to mobile data without a gap
 * is not a return. Listens only between [start] and [stop], while the app is on the screen; [onReturn] runs on a system thread.
 */
internal class NetworkReturnWatcher(context: Context, private val onReturn: () -> Unit) {
    private val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    @Volatile
    private var isOffline = false
    private var registered: ConnectivityManager.NetworkCallback? = null

    fun start() {
        val manager = connectivity ?: return
        if (registered != null) return
        isOffline = runCatching { manager.activeNetwork == null }.getOrDefault(false)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = networkAvailable()
            override fun onLost(network: Network) = networkLost()
        }
        // Some phones refuse a callback when too many are open: the polling still works without it
        runCatching { manager.registerDefaultNetworkCallback(callback) }.onSuccess { registered = callback }
    }

    fun stop() {
        val callback = registered ?: return
        registered = null
        runCatching { connectivity?.unregisterNetworkCallback(callback) }
    }

    internal fun networkLost() {
        isOffline = true
    }

    /** Also called once at [start] when the network was already there: not a return. */
    internal fun networkAvailable() {
        if (!isOffline) return
        isOffline = false
        onReturn()
    }
}
