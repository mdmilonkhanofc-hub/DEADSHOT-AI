package com.deadshot.ai.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ConnectivityState { ONLINE_READY, ONLINE_DEGRADED, OFFLINE_LOCAL }

class ConnectivityMonitor(context: Context) {
    private val manager = context.applicationContext
        .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val mutableState = MutableStateFlow(resolve())
    val state: StateFlow<ConnectivityState> = mutableState.asStateFlow()
    @Volatile private var started = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            mutableState.value = ConnectivityState.ONLINE_DEGRADED
        }
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            mutableState.value = classify(caps)
        }
        override fun onLost(network: Network) {
            mutableState.value = resolve()
        }
    }

    fun start() {
        if (started) return
        started = true
        mutableState.value = resolve()
        try { manager.registerDefaultNetworkCallback(callback) }
        catch (_: RuntimeException) {
            mutableState.value = resolve()
            started = false
        }
    }

    fun stop() {
        if (!started) return
        try { manager.unregisterNetworkCallback(callback) }
        catch (_: RuntimeException) { /* Already removed by the OS. */ }
        finally { started = false }
    }

    private fun resolve(): ConnectivityState {
        val network = manager.activeNetwork ?: return ConnectivityState.OFFLINE_LOCAL
        val caps = manager.getNetworkCapabilities(network) ?: return ConnectivityState.OFFLINE_LOCAL
        return classify(caps)
    }

    private fun classify(caps: NetworkCapabilities): ConnectivityState {
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return ConnectivityState.OFFLINE_LOCAL
        }
        return if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            ConnectivityState.ONLINE_READY
        } else ConnectivityState.ONLINE_DEGRADED
    }
}
