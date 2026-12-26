package com.ahmed.majra.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class NetState(val online: Boolean, val unmetered: Boolean)

/** Tracks connectivity so Wi-Fi-only mode can pause/resume the queue. */
class NetworkMonitor(context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val _state = MutableStateFlow(current())
    val state: StateFlow<NetState> = _state

    private fun current(): NetState {
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        return if (caps == null) NetState(false, false)
        else NetState(
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        )
    }

    fun start() {
        try {
            cm?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    _state.value = NetState(
                        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    )
                }

                override fun onLost(network: Network) {
                    _state.value = NetState(online = false, unmetered = false)
                }
            })
        } catch (e: Exception) {
            // Without a callback we keep the initial state; downloads still work.
        }
    }
}
