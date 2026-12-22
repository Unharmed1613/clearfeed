package eu.clearfeed.app.net

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HostGateTest {
    private var now = 1_000L
    private val gate = HostGate { now }

    @Test fun sameHostWaitsOthersDoNot() = runTest {
        val release = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        launch { gate.one("https://www.a.test/1") { order += "first"; release.await(); order += "first done" } }
        runCurrent()
        launch { gate.one("https://a.test/2") { order += "second" } }
        val other = async { gate.one("https://b.test/") { "other" } }
        runCurrent()
        assertEquals("other", other.await())
        assertEquals(listOf("first"), order)
        release.complete(Unit)
        runCurrent()
        assertEquals(listOf("first", "first done", "second"), order)
    }

    @Test fun failedRequestLetsTheNextOneIn() = runTest {
        runCatching { gate.one("https://a.test/") { error("broken") } }
        assertEquals(1, gate.one("https://a.test/") { 1 })
    }

    @Test fun pauseEnds() {
        gate.pause("https://www.a.test/x", 5_000)
        gate.pause("https://a.test/y", 3_000) // the later one counts
        assertEquals(5_000L, gate.pausedUntil("https://a.test/z"))
        assertNull(gate.pausedUntil("https://b.test/"))
        now = 4_999
        assertEquals(5_000L, gate.pausedUntil("https://a.test/z"))
        now = 5_000
        assertNull(gate.pausedUntil("https://a.test/z"))
    }
}
