package com.golpoton.synchronicity.sync

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.golpoton.synchronicity.data.model.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds

/** Result of evaluating whether the current network meets synchronization constraints. */
sealed interface NetworkCheckResult {
    data object Allowed : NetworkCheckResult
    data object NotOnLocalNetwork : NetworkCheckResult
    data object LocationServiceDisabled : NetworkCheckResult
    data object LocationPermissionRequired : NetworkCheckResult
    data class WrongWifiSsid(val currentSsid: String?, val expectedSsid: String) : NetworkCheckResult
}

/**
 * Inspects active Wi-Fi/Ethernet connectivity, location preconditions, and Wi-Fi SSID
 * (handling Android 13+ FLAG_INCLUDE_LOCATION_INFO callback behavior).
 */
class NetworkMonitor(private val context: Context) {

    /** Returns true if the active network is Wi-Fi or Ethernet (never cellular). */
    fun isOnWifiOrEthernet(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    /** Returns true if system-wide Location (GPS) is enabled (required by Android to read Wi-Fi SSID). */
    fun isLocationServiceEnabled(): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return LocationManagerCompat.isLocationEnabled(lm)
    }

    /** Returns true if the app holds [Manifest.permission.ACCESS_FINE_LOCATION]. */
    fun hasFineLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    /** Returns true if the app holds [Manifest.permission.ACCESS_BACKGROUND_LOCATION] for WorkManager runs. */
    fun hasBackgroundLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Resolves the current Wi-Fi SSID, trying synchronous NetworkCapabilities first,
     * then a main-looper NetworkCallback with [ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO],
     * and finally legacy WifiManager as a last fallback.
     */
    suspend fun getCurrentWifiSsid(): String? = withContext(Dispatchers.IO) {
        if (!isOnWifiOrEthernet()) return@withContext null
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return@withContext null

        val active = cm.activeNetwork
        val caps = if (active != null) cm.getNetworkCapabilities(active) else null
        val directInfo = (caps?.transportInfo as? WifiInfo)?.ssid?.cleanSsid()
        if (!directInfo.isNullOrBlank()) return@withContext directInfo

        if (hasFineLocationPermission() && isLocationServiceEnabled()) {
            val callbackSsid = withTimeoutOrNull(1800.milliseconds) {
                suspendCancellableCoroutine<String?> { cont ->
                    val request = NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .build()
                    val callback = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                            val ssid = (networkCapabilities.transportInfo as? WifiInfo)?.ssid?.cleanSsid()
                            if (!ssid.isNullOrBlank() && cont.isActive) {
                                cont.resume(ssid)
                                runCatching { cm.unregisterNetworkCallback(this) }
                            }
                        }

                        override fun onUnavailable() {
                            if (cont.isActive) cont.resume(null)
                            runCatching { cm.unregisterNetworkCallback(this) }
                        }
                    }
                    runCatching {
                        cm.registerNetworkCallback(request, callback, Handler(Looper.getMainLooper()))
                        cont.invokeOnCancellation { runCatching { cm.unregisterNetworkCallback(callback) } }
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
            if (!callbackSsid.isNullOrBlank()) return@withContext callbackSsid

            @Suppress("DEPRECATION")
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            val legacySsid = wifiManager?.connectionInfo?.ssid?.cleanSsid()
            if (!legacySsid.isNullOrBlank()) return@withContext legacySsid
        }
        null
    }

    /** Checks whether synchronization is permitted on the currently active network. */
    suspend fun checkSyncNetworkEligibility(settings: AppSettings): NetworkCheckResult {
        if (!isOnWifiOrEthernet()) {
            return NetworkCheckResult.NotOnLocalNetwork
        }
        if (settings.restrictToWifiSsid && settings.allowedWifiSsid.isNotBlank()) {
            if (!isLocationServiceEnabled()) {
                return NetworkCheckResult.LocationServiceDisabled
            }
            if (!hasFineLocationPermission()) {
                return NetworkCheckResult.LocationPermissionRequired
            }
            val current = getCurrentWifiSsid()
            if (current == null || !current.equals(settings.allowedWifiSsid.trim(), ignoreCase = true)) {
                return NetworkCheckResult.WrongWifiSsid(
                    currentSsid = current,
                    expectedSsid = settings.allowedWifiSsid.trim()
                )
            }
        }
        return NetworkCheckResult.Allowed
    }

    /** Strips surrounding quotes returned by Android WifiInfo and filters placeholder values. */
    private fun String.cleanSsid(): String? {
        val trimmed = trim().removePrefix("\"").removeSuffix("\"")
        if (trimmed.isBlank() || trimmed.equals("<unknown ssid>", ignoreCase = true)) {
            return null
        }
        return trimmed
    }
}
