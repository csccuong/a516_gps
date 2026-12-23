package com.geotrack.phonelocation.gpstracker.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Global real-time network connectivity monitor backed by `ConnectivityManager.registerDefaultNetworkCallback`.
 *
 * - Debounces disconnects briefly (900ms) so Wi-Fi <-> Cellular handoffs never cause popup flicker.
 * - Emits reconnects immediately (0ms) and notifies listeners so Play Billing & Firebase resync automatically.
 */
object NetworkMonitor {

    private const val TAG = "NetworkMonitor"
    private const val DISCONNECT_DEBOUNCE_MS = 900L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val reconnectedListeners = CopyOnWriteArraySet<() -> Unit>()
    private val stateListeners = CopyOnWriteArraySet<(Boolean) -> Unit>()

    private val _isConnected = MutableStateFlow(true)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    @Volatile
    private var initialized = false
    private var connectivityManager: ConnectivityManager? = null

    private val pendingOfflineCheck = Runnable {
        val online = evaluateActiveNetwork(connectivityManager)
        updateConnectedState(online)
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            mainHandler.removeCallbacks(pendingOfflineCheck)
            mainHandler.post {
                val online = evaluateActiveNetwork(connectivityManager)
                if (online) {
                    updateConnectedState(true)
                }
            }
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val online = hasUsableInternet(networkCapabilities)
            if (online) {
                mainHandler.removeCallbacks(pendingOfflineCheck)
                mainHandler.post { updateConnectedState(true) }
            } else {
                scheduleOfflineVerification()
            }
        }

        override fun onLost(network: Network) {
            scheduleOfflineVerification()
        }

        override fun onUnavailable() {
            scheduleOfflineVerification()
        }
    }

    fun initialize(context: Context) {
        if (initialized) return
        initialized = true

        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        connectivityManager = cm
        val initialOnline = evaluateActiveNetwork(cm)
        _isConnected.value = initialOnline

        runCatching {
            cm?.registerDefaultNetworkCallback(networkCallback)
        }.onFailure { e ->
            Log.w(TAG, "Unable to register default network callback", e)
        }
    }

    fun isConnectedNow(context: Context): Boolean {
        val cm = connectivityManager
            ?: (context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)
        return evaluateActiveNetwork(cm)
    }

    /**
     * Synchronously re-evaluates connectivity (used by the No Internet dialog's "Try Again" button
     * and on Activity resume) and updates `isConnected` immediately.
     */
    fun refreshNow(context: Context): Boolean {
        val cm = connectivityManager
            ?: (context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)
                .also { connectivityManager = it }
        mainHandler.removeCallbacks(pendingOfflineCheck)
        val online = evaluateActiveNetwork(cm)
        updateConnectedState(online)
        return online
    }

    fun addOnStateChangeListener(listener: (Boolean) -> Unit) {
        stateListeners.add(listener)
    }

    fun addOnReconnectedListener(listener: () -> Unit) {
        reconnectedListeners.add(listener)
    }

    private fun scheduleOfflineVerification() {
        mainHandler.removeCallbacks(pendingOfflineCheck)
        mainHandler.postDelayed(pendingOfflineCheck, DISCONNECT_DEBOUNCE_MS)
    }

    private fun updateConnectedState(onlineNow: Boolean) {
        val previous = _isConnected.value
        if (previous == onlineNow) return
        _isConnected.value = onlineNow
        stateListeners.forEach { listener ->
            runCatching { listener.invoke(onlineNow) }
        }
        if (!previous && onlineNow) {
            reconnectedListeners.forEach { listener ->
                runCatching { listener.invoke() }
            }
        }
    }

    private fun evaluateActiveNetwork(cm: ConnectivityManager?): Boolean {
        if (cm == null) return true
        return runCatching {
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            hasUsableInternet(caps)
        }.getOrDefault(true)
    }

    private fun hasUsableInternet(caps: NetworkCapabilities): Boolean {
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val hasTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        return hasInternet && hasTransport
    }
}
