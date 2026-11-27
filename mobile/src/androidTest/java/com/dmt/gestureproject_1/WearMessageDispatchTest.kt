package com.dmt.gestureproject_1

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dmt.gestureproject_1.shared.GestureCodec
import com.dmt.gestureproject_1.shared.GestureProtocol
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Messages from the watch, as ListenerServiceFromWear hands them to the repository. */
@RunWith(AndroidJUnit4::class)
class WearMessageDispatchTest {

    @After
    fun tearDown() = TestSupport.cleanUp()

    @Test
    fun captureDataIsDecodedAndPublished() {
        val capture = TestSupport.circleCapture()
        assertTrue(dispatchWearMessage(GestureProtocol.PATH_CAPTURE_DATA, GestureCodec.encode(capture)))
        assertEquals(capture, GestureRepository.latestCapture.value)
    }

    @Test
    fun malformedPayloadIsIgnored() {
        // the old app's text format: "x,y,z!..."
        assertFalse(dispatchWearMessage(GestureProtocol.PATH_CAPTURE_DATA, "1.0,2.0,9.8!".toByteArray()))
        assertNull(GestureRepository.latestCapture.value)
    }

    @Test
    fun unknownPathIsIgnored() {
        assertFalse(dispatchWearMessage("/something/else", GestureCodec.encode(TestSupport.circleCapture())))
        assertNull(GestureRepository.latestCapture.value)
    }

    @Test
    fun captureStartedIsSignalled() = runBlocking {
        val signal = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(2_000) { GestureRepository.captureStarted.first() } }
        assertTrue(dispatchWearMessage(GestureProtocol.PATH_CAPTURE_STARTED, ByteArray(0)))
        assertEquals(Unit, signal.await())
    }
}
