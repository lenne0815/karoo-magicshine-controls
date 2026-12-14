package com.lenne0815.karoomagicshine.extension

import com.lenne0815.karoomagicshine.MagicshineMode
import com.lenne0815.karoomagicshine.MagicshineModule
import com.lenne0815.karoomagicshine.MagicshineProtocol
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal const val RIDE_FLASH_DURATION_MS = 2_000L

/** Writes stay bound to the connection that started the flash. */
internal suspend fun runRideFlash(
    snapshot: SharedLightState.Snapshot,
    session: Job,
    write: suspend (String) -> Boolean,
    onStarted: () -> Unit,
    resumeMode: (String) -> Unit,
) = coroutineScope {
    val beam = if (snapshot.isOn) snapshot.outputTarget else snapshot.lastOnTarget
    val module = if (beam == SharedLightState.OutputTarget.HIGH) MagicshineModule.MODULE_2
        else MagicshineModule.MODULE_1
    val flash = MagicshineProtocol.buildModeFrame(module, MagicshineMode.BLITZ)
    if (!session.isActive || !write(flash)) return@coroutineScope
    ensureActive()
    onStarted()
    val refresh = launch {
        delay(1_500)
        if (session.isActive) write(flash)
    }
    delay(RIDE_FLASH_DURATION_MS)
    refresh.cancelAndJoin()
    ensureActive()
    if (!session.isActive) return@coroutineScope
    when {
        !snapshot.isOn -> write(MagicshineProtocol.buildPresetFrame(module, 0))
        snapshot.mode == SharedLightState.Mode.STEADY ->
            write(MagicshineProtocol.buildPresetFrame(module, snapshot.levelPercent ?: 100))
        snapshot.mode == SharedLightState.Mode.SOS ->
            resumeMode(MagicshineProtocol.buildModeFrame(module, MagicshineMode.SOS))
        else -> resumeMode(flash)
    }
    Unit
}
