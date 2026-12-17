package com.sorbos.fitness.rest

import android.content.Context
import android.util.Log
import com.garmin.android.connectiq.ConnectIQ
import com.garmin.android.connectiq.IQApp
import com.garmin.android.connectiq.IQDevice

/**
 * Sends the rest countdown to the Fitness watch app (garmin/) through Garmin Connect.
 * Best effort: without Garmin Connect, a paired watch or the watch app open, nothing
 * happens and the phone's "Rest over" notification still buzzes the watch.
 */
object GarminLink {
    /** Must match the id in garmin/manifest.xml. */
    const val APP_ID = "bfcc302c845c4b5bac86313b4f420a47"
    private const val TAG = "GarminLink"

    private var ciq: ConnectIQ? = null
    private var ready = false
    private var initializing = false
    /** The last message sent before the SDK was ready; sent once it is. */
    private var pending: Map<String, Any>? = null
    private val app = IQApp(APP_ID)

    fun rest(context: Context, leftSec: Int, totalSec: Int, label: String) =
        send(context, mapOf("t" to "rest", "left" to leftSec.coerceAtLeast(0), "total" to totalSec, "label" to label))

    fun clear(context: Context) = send(context, mapOf("t" to "clear"))

    /** Asks the watch to open the app (the watch shows a prompt). Called when a workout starts. */
    fun openOnWatch(context: Context) = withSdk(context) { sdk ->
        devices(sdk).forEach { d ->
            runCatching { sdk.openApplication(d, app) { _, _, status -> Log.d(TAG, "open: $status") } }
        }
    }

    private fun send(context: Context, message: Map<String, Any>) {
        if (!ready) pending = message
        withSdk(context) { sdk ->
            devices(sdk).forEach { d ->
                runCatching {
                    sdk.sendMessage(d, app, message) { _, _, status -> Log.d(TAG, "send ${message["t"]}: $status") }
                }.onFailure { Log.d(TAG, "send failed", it) }
            }
        }
    }

    private fun devices(sdk: ConnectIQ): List<IQDevice> =
        runCatching { sdk.connectedDevices.orEmpty() }.getOrDefault(emptyList())
            .filter { it.status == IQDevice.IQDeviceStatus.CONNECTED }

    /** Runs [block] now if the SDK is up; otherwise starts it, and the pending message goes out when it is. */
    private fun withSdk(context: Context, block: (ConnectIQ) -> Unit) {
        val sdk = ciq
        if (sdk != null && ready) {
            pending = null
            block(sdk)
            return
        }
        if (initializing) return
        initializing = true
        runCatching {
            val c = ConnectIQ.getInstance(context.applicationContext, ConnectIQ.IQConnectType.WIRELESS)
            ciq = c
            c.initialize(
                context.applicationContext,
                false,
                object : ConnectIQ.ConnectIQListener {
                    override fun onSdkReady() {
                        ready = true
                        initializing = false
                        pending?.let { msg -> pending = null; send(context, msg) }
                    }

                    override fun onInitializeError(status: ConnectIQ.IQSdkErrorStatus?) {
                        Log.d(TAG, "Connect IQ unavailable: $status")
                        initializing = false
                        ciq = null
                    }

                    override fun onSdkShutDown() {
                        ready = false
                    }
                },
            )
        }.onFailure {
            Log.d(TAG, "Connect IQ init failed", it)
            initializing = false
            ciq = null
        }
    }
}
