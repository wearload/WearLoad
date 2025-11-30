package com.serhio.wearload

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat

@Suppress("DEPRECATION")
class AdbScanner(
    private val context: Context,
    private val onDeviceFound: (String, Int) -> Unit,
    private val onScanFinished: () -> Unit
) {

    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    private var isScanning = false
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    private var wifiLock: WifiManager.WifiLock? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    fun startScan(timeoutMillis: Long = 10000) {
        if (isScanning) return
        isScanning = true
        Log.d("AdbScanner", "Starting NSD scan for pairing devices.")

        acquireLocks()

        discoveryListener = createDiscoveryListener()
        discoveryListener?.let {
            nsdManager.discoverServices(PAIRING_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, it)
        }

        handler.postDelayed({ stopScan() }, timeoutMillis)
    }

    private fun createDiscoveryListener() = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(regType: String) {
            Log.d("AdbScanner", "NSD discovery started for $regType")
        }

        override fun onServiceFound(service: NsdServiceInfo) {
            Log.d("AdbScanner", "Service found: ${service.serviceName}")
            val resolveListener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    Log.e("AdbScanner", "Resolve failed for ${serviceInfo.serviceName}: $errorCode")
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    if (!isScanning) return
                    val hostAddress = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        serviceInfo.hostAddresses.firstOrNull()?.hostAddress
                    } else {
                        serviceInfo.host?.hostAddress
                    }
                    hostAddress?.let {
                        Log.i("AdbScanner", "NSD SUCCESS: Found device at $it:${serviceInfo.port}")
                        onDeviceFound(it, serviceInfo.port)
                        // Pairing service found, no need to keep scanning.
                        handler.post { stopScan() }
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                nsdManager.resolveService(service, ContextCompat.getMainExecutor(context), resolveListener)
            } else {
                nsdManager.resolveService(service, resolveListener)
            }
        }

        override fun onServiceLost(service: NsdServiceInfo) {
            Log.d("AdbScanner", "Service lost: ${service.serviceName}")
        }

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.e("AdbScanner", "Start NSD discovery failed for $serviceType: $errorCode")
            handler.post { stopScan() }
        }

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.e("AdbScanner", "Stop NSD discovery failed for $serviceType: $errorCode")
        }

        override fun onDiscoveryStopped(serviceType: String) {
            Log.d("AdbScanner", "NSD discovery stopped for $serviceType")
        }
    }

    fun stopScan() {
        if (!isScanning) return
        Log.d("AdbScanner", "Scan finished or manually stopped.")
        isScanning = false
        handler.removeCallbacksAndMessages(null)

        discoveryListener?.let {
            try {
                nsdManager.stopServiceDiscovery(it)
            } catch (e: IllegalArgumentException) {
                // Listener not registered. Can happen if discovery failed to start.
                Log.w("AdbScanner", "Error stopping discovery listener, already stopped or never started.", e)
            } catch (e: Exception) {
                Log.e("AdbScanner", "Error stopping discovery listener", e)
            }
        }
        discoveryListener = null

        releaseLocks()
        onScanFinished()
    }

    private fun acquireLocks() {
        Log.d("AdbScanner", "Acquiring WiFi and Multicast locks.")
        try {
            val wifiMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wifiManager.createWifiLock(wifiMode, "AdbScannerWifiLock").apply {
                setReferenceCounted(false)
                acquire()
            }
            multicastLock = wifiManager.createMulticastLock("AdbScannerMulticastLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (e: SecurityException) {
            Log.e("AdbScanner", "Missing permissions to acquire locks", e)
        }
    }

    private fun releaseLocks() {
        Log.d("AdbScanner", "Releasing WiFi and Multicast locks.")
        multicastLock?.takeIf { it.isHeld }?.release()
        wifiLock?.takeIf { it.isHeld }?.release()
        multicastLock = null
        wifiLock = null
    }

    companion object {
        const val PAIRING_SERVICE_TYPE = "_adb-tls-pairing._tcp"
    }
}
