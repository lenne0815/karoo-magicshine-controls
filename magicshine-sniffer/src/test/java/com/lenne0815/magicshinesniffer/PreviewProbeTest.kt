package com.lenne0815.magicshinesniffer

import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewProbeTest {
    @Test fun probeIsOneValidLowBeamPreviewAndNotAProfileEdit() {
        val bytes = PreviewProbe.FRAME.chunked(2).map { it.toInt(16) }
        assertEquals(20, bytes.size)
        assertEquals(listOf(0xDE, 20, 0xA2, 1, 1, 1, 3, 20), bytes.take(8))
        assertEquals(listOf(0, 0, 0), listOf(bytes[8], bytes[11], bytes[14]))
        assertEquals(0xCC, bytes[17])
        assertEquals(bytes.subList(1, 18).reduce(Int::xor), bytes[18])
        assertEquals(0xED, bytes.last())
    }
}
