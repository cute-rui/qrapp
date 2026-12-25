package app.qrapp

import org.junit.Assert.*
import org.junit.Test

class ScanGateTest {
    @Test fun confirmationIsConsecutiveAndExpires() {
        val gate = ScanGate()
        val a = Code("EAN 13", "123")
        val b = Code("QR CODE", "123")
        assertNull(gate.confirm(a, 0))
        assertNull(gate.confirm(b, 130))
        assertNull(gate.confirm(null, 250))
        assertNull(gate.confirm(b, 390))
        assertNull(gate.confirm(b, 1400))
        assertEquals(b, gate.confirm(b, 1600))
    }

    @Test fun throttlesAndPeriodicallyAttemptsHarderFrames() {
        val gate = ScanGate()
        val times = (0L until 1000).filter { gate.admits(it) }
        assertEquals(10, times.size)
        assertFalse(gate.thorough)
        gate.admits(1200)
        gate.admits(1310)
        assertTrue(gate.thorough)
    }
}
