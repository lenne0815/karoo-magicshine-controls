package com.lenne0815.karoomagicshine.extension

import com.lenne0815.karoomagicshine.MagicshineMode
import com.lenne0815.karoomagicshine.MagicshineModule
import com.lenne0815.karoomagicshine.MagicshineProtocol
import com.lenne0815.karoomagicshine.extension.SharedLightState.Mode
import com.lenne0815.karoomagicshine.extension.SharedLightState.OutputTarget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RideFlashTest {
    private fun state(beam: OutputTarget, mode: Mode = Mode.STEADY) =
        SharedLightState.Snapshot(beam, 10, mode, OutputTarget.HIGH, 75, Mode.STEADY)

    @Test fun durationStartsAfterFirstWriteAndRestoresSteadyOnBothBeams() = runTest {
        for ((target, module) in listOf(OutputTarget.HIGH to MagicshineModule.MODULE_2,
            OutputTarget.LOW to MagicshineModule.MODULE_1)) {
            val sent = mutableListOf<String>()
            var start = -1L
            runRideFlash(state(target), Job(), {
                if (sent.isEmpty()) delay(300)
                sent.add(it)
            }, { start = currentTime }, { fail() })
            assertEquals(2000L, currentTime - start)
            val flash = MagicshineProtocol.buildModeFrame(module, MagicshineMode.BLITZ)
            assertEquals(listOf(flash, flash, MagicshineProtocol.buildBrightnessFrame(module, 10)), sent)
        }
    }

    @Test fun offRestoresExactlyOnceAndFlashesLastBeam() = runTest {
        val sent = mutableListOf<String>()
        runRideFlash(state(OutputTarget.OFF), Job(), sent::add, {}, { fail() })
        val flash = MagicshineProtocol.buildModeFrame(MagicshineModule.MODULE_2, MagicshineMode.BLITZ)
        assertEquals(listOf(flash, flash, "DE14A20101010100000000000000000000BB0DED"), sent)
    }

    @Test fun resumesRepeatingModesInsteadOfWritingSteady() = runTest {
        for (mode in listOf(Mode.BLITZ, Mode.SOS)) {
            val resumed = mutableListOf<String>()
            runRideFlash(state(OutputTarget.LOW, mode), Job(), { true }, {}, { resumed.add(it) })
            assertEquals(listOf(MagicshineProtocol.buildModeFrame(
                MagicshineModule.MODULE_1, MagicshineMode.valueOf(mode.name))), resumed)
        }
    }

    @Test fun lossOrManualCancellationCannotReplayOnAnotherSession() = runTest {
        for (linkLoss in listOf(true, false)) {
            val session = Job()
            val sent = mutableListOf<String>()
            val task = launch { runRideFlash(state(OutputTarget.HIGH), session, sent::add, {}, { fail() }) }
            advanceTimeBy(500)
            if (linkLoss) session.cancel() else task.cancel()
            task.join()
            assertEquals(1, sent.size)
        }
    }

    @Test fun failedFirstWriteDoesNotStartTimerOrRestore() = runTest {
        runRideFlash(state(OutputTarget.OFF), Job(), { false }, { fail() }, { fail() })
        assertEquals(0L, currentTime)
    }
}
