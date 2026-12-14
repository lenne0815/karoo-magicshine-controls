package com.lenne0815.karoomagicshine.extension

import android.app.Service.RECEIVER_EXPORTED
import android.app.Service.RECEIVER_NOT_EXPORTED
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.IBinder
import android.util.Log
import com.lenne0815.karoomagicshine.BuildConfig
import com.lenne0815.karoomagicshine.MagicshineModule
import com.lenne0815.karoomagicshine.MagicshineProtocol
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.extension.KarooExtension
import io.hammerhead.karooext.models.ReleaseBluetooth
import io.hammerhead.karooext.models.RequestBluetooth

class MagicshineKarooExtension : KarooExtension("karoo-magicshine-controls", BuildConfig.VERSION_NAME) {
    companion object {
        private const val TAG = "MagicshineExt"
        private const val ACTION_RIDE_APP_OPENED = "io.hammerhead.intent.action.RIDE_APP_OPENED"
        private const val ACTION_RIDE_STOP = "io.hammerhead.hx.intent.action.RIDE_STOP"
    }

    private val karooSystem by lazy { KarooSystemService(this) }
    private var lightService: MagicshineControlService? = null
    private var lightLifecycleHandler: LightLifecycleHandler? = null
    private var karooConnected = false
    @Volatile private var pendingRideOpen = false
    @Volatile private var lastControllerStatus: String = "idle"
    @Volatile private var lastConnectionStatus: String = "disconnected"

    private val serviceListener = object : MagicshineControlService.Listener {
        override fun onStatus(status: String) = handleControllerStatus(status)
        override fun onConnectionStatus(status: String) = handleConnectionStatus(status)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val service = (binder as? MagicshineControlService.LocalBinder)?.getService() ?: return
            lightService = service
            service.registerListener(serviceListener)
            if (karooConnected) {
                service.onExtensionReadyFromBoundClient()
                LightFieldState.set(this@MagicshineKarooExtension, LightFieldState.STATUS_IDLE)
                lightLifecycleHandler?.shutdownHandling()
                lightLifecycleHandler = createLifecycleHandler(service).also {
                    it.startHandling()
                    if (pendingRideOpen) {
                        it.ensureConnectedNow("pending-ride-open")
                    } else {
                        it.ensureConnectedNow("extension-ready")
                    }
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            lightLifecycleHandler?.shutdownHandling()
            lightLifecycleHandler = null
            lightService = null
            LightFieldState.set(this@MagicshineKarooExtension, LightFieldState.STATUS_DISCONNECTED)
        }
    }

    private val bluetoothAccessReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != MagicshineControlService.ACTION_REQUEST_KAROO_BLUETOOTH) return
            requestBluetoothAccess("service-request")
        }
    }

    private val rideAppOpenedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            Log.d(TAG, "Received ride app opened")
            pendingRideOpen = true
            lightLifecycleHandler?.ensureConnectedNow("ride-app-opened")
        }
    }

    private val rideStopReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            Log.d(TAG, "Received ride stop")
            pendingRideOpen = false
            lightLifecycleHandler?.disconnectNow("ride-stop")
        }
    }

    override val types: List<DataTypeImpl> by lazy {
        RideFieldLayout.entries.map { LightControlsDataType(extension, it) }
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Extension onCreate")
        AppUiState.setActive(this, false)
        registerReceiver(
            rideAppOpenedReceiver,
            IntentFilter(ACTION_RIDE_APP_OPENED),
            RECEIVER_EXPORTED,
        )
        registerReceiver(
            rideStopReceiver,
            IntentFilter(ACTION_RIDE_STOP),
            RECEIVER_EXPORTED,
        )
        registerReceiver(
            bluetoothAccessReceiver,
            IntentFilter(MagicshineControlService.ACTION_REQUEST_KAROO_BLUETOOTH),
            RECEIVER_NOT_EXPORTED,
        )
        bindService(
            Intent(this, MagicshineControlService::class.java),
            serviceConnection,
            Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT,
        )
        runCatching {
            karooSystem.connect { connected ->
                if (connected) {
                    Log.d(TAG, "KarooSystem connected")
                    karooConnected = true
                    requestBluetoothAccess("karoo-system-connected")
                    lightService?.onExtensionReadyFromBoundClient()
                    lightService?.let { service ->
                        LightFieldState.set(this, LightFieldState.STATUS_IDLE)
                        lightLifecycleHandler?.shutdownHandling()
                        lightLifecycleHandler = createLifecycleHandler(service).also {
                            it.startHandling()
                            if (pendingRideOpen) {
                                it.ensureConnectedNow("pending-ride-open")
                            } else {
                                it.ensureConnectedNow("extension-ready")
                            }
                        }
                    }
                } else {
                    Log.d(TAG, "KarooSystem disconnected")
                    karooConnected = false
                }
            }
        }.onFailure { throwable ->
            Log.w(TAG, "Unable to connect to KarooSystem", throwable)
        }
    }

    override fun onDestroy() {
        lightLifecycleHandler?.shutdownHandling()
        lightLifecycleHandler = null
        runCatching { unregisterReceiver(rideAppOpenedReceiver) }
        runCatching { unregisterReceiver(rideStopReceiver) }
        runCatching { unregisterReceiver(bluetoothAccessReceiver) }
        lightService?.let { service ->
            service.unregisterListener(serviceListener)
            service.stopRepeatingCommand()
            service.disconnect()
            service.stopDiscovery()
        }
        LightFieldState.set(this, LightFieldState.STATUS_DISCONNECTED)
        runCatching {
            karooSystem.dispatch(ReleaseBluetooth(extension))
        }.onFailure { throwable ->
            Log.w(TAG, "Unable to release Karoo Bluetooth access", throwable)
        }
        runCatching {
            karooSystem.disconnect()
        }.onFailure { throwable ->
            Log.w(TAG, "Unable to disconnect from KarooSystem", throwable)
        }
        runCatching { unbindService(serviceConnection) }
        super.onDestroy()
    }

    override fun onBonusAction(actionId: String) {
        val service = lightService ?: return
        if (service.currentPreferredAddress() == null) return
        val level = when (MagicshineAction.fromActionId(actionId)) {
            MagicshineAction.OFF -> 0
            MagicshineAction.LEVEL_10 -> 10
            MagicshineAction.LEVEL_100 -> 100
            null -> return
        }
        service.stopRepeatingCommand()
        val target = if (level == 0) SharedLightState.OutputTarget.OFF else SharedLightState.OutputTarget.LOW
        SharedLightState.set(this, target, level.takeIf { it > 0 })
        service.send(MagicshineProtocol.buildPresetFrame(MagicshineModule.MODULE_1, level))
    }

    private fun createLifecycleHandler(service: MagicshineControlService): LightLifecycleHandler =
        LightLifecycleHandler(
            this,
            karooSystem,
            service,
            requestBluetoothAccess = ::requestBluetoothAccess,
        )

    private fun requestBluetoothAccess(reason: String) {
        runCatching {
            Log.d(TAG, "Requesting Karoo Bluetooth access ($reason)")
            karooSystem.dispatch(RequestBluetooth(extension))
        }.onFailure { throwable ->
            Log.w(TAG, "Unable to request Karoo Bluetooth access ($reason)", throwable)
        }
    }

    private fun handleControllerStatus(status: String) {
        Log.d(TAG, "ControllerStatus=$status")
        lastControllerStatus = status
        publishDerivedFieldState()
    }

    private fun handleConnectionStatus(status: String) {
        Log.d(TAG, "ConnectionStatus=$status")
        lastConnectionStatus = status
        publishDerivedFieldState()
    }

    private fun publishDerivedFieldState() {
        val fieldStatus = when (lastConnectionStatus) {
            "connected" -> LightFieldState.STATUS_CONNECTED
            "connecting" -> LightFieldState.STATUS_CONNECTING
            "no device" -> LightFieldState.STATUS_NO_DEVICE
            "fehler" -> LightFieldState.STATUS_ERROR
            else -> when (lastControllerStatus) {
                "found" -> LightFieldState.STATUS_FOUND
                "searching" -> LightFieldState.STATUS_SEARCHING
                "error" -> LightFieldState.STATUS_ERROR
                else -> LightFieldState.STATUS_DISCONNECTED
            }
        }
        LightFieldState.set(this, fieldStatus)
    }
}
