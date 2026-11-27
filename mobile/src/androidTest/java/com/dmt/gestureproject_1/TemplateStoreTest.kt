package com.dmt.gestureproject_1

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Loading the built-in asset templates, and persisting recorded templates on the device. */
@RunWith(AndroidJUnit4::class)
class TemplateStoreTest {

    private val harmonics = List(GestureAnalysis.NUM_DESCRIPTORS) { k -> listOf(k + 0.5, -1.0, 2.0, k * 0.25) }
    private fun template(shape: Constants.SHAPE_TYPE) = Template(shape, harmonics, listOf(Coord2D(0.0, 1.0), Coord2D(1.0, 0.0)))

    @After
    fun tearDown() = TestSupport.cleanUp()

    @Test
    fun loadsTheBuiltInClassicTemplatesFromAssets() = runBlocking {
        val store = TestSupport.isolatedStore()
        store.load()
        val classic = store.library.value.builtIn[RecognitionMethod.CLASSIC].orEmpty()
        assertEquals(37, classic.size)
        assertEquals(
            mapOf(Constants.SHAPE_TYPE.CIRCLE to 9, Constants.SHAPE_TYPE.TRIANGLE to 10,
                Constants.SHAPE_TYPE.VEE to 10, Constants.SHAPE_TYPE.LINE to 8),
            classic.groupingBy { it.shape }.eachCount(),
        )
        assertTrue(store.library.value.recorded.isEmpty())
    }

    @Test
    fun recordedTemplatesSurviveANewStoreInstance() = runBlocking {
        val dir = TestSupport.tempDir()
        val store = TestSupport.isolatedStore(dir)
        store.load()
        store.addRecorded(template(Constants.SHAPE_TYPE.CIRCLE))
        store.addRecorded(template(Constants.SHAPE_TYPE.SIGMOID))

        val reopened = TestSupport.isolatedStore(dir)
        reopened.load()
        val recorded = reopened.library.value.recorded
        assertEquals(listOf(Constants.SHAPE_TYPE.CIRCLE, Constants.SHAPE_TYPE.SIGMOID), recorded.map { it.shape })
        assertEquals(harmonics, recorded[1].descriptors)
        assertEquals(2, recorded[1].outline.size)
    }

    @Test
    fun deleteRemovesOneTemplateByIndex() = runBlocking {
        val store = TestSupport.isolatedStore()
        store.load()
        listOf(Constants.SHAPE_TYPE.CIRCLE, Constants.SHAPE_TYPE.VEE, Constants.SHAPE_TYPE.LINE).forEach { store.addRecorded(template(it)) }
        store.deleteRecorded(1)
        assertEquals(listOf(Constants.SHAPE_TYPE.CIRCLE, Constants.SHAPE_TYPE.LINE), store.library.value.recorded.map { it.shape })
    }

    @Test
    fun deleteAllCanBeLimitedToOneShape() = runBlocking {
        val store = TestSupport.isolatedStore()
        store.load()
        listOf(Constants.SHAPE_TYPE.VEE, Constants.SHAPE_TYPE.CIRCLE, Constants.SHAPE_TYPE.VEE).forEach { store.addRecorded(template(it)) }

        store.deleteAllRecorded(Constants.SHAPE_TYPE.VEE)
        assertEquals(listOf(Constants.SHAPE_TYPE.CIRCLE), store.library.value.recorded.map { it.shape })

        store.deleteAllRecorded()
        assertTrue(store.library.value.recorded.isEmpty())
    }

    @Test
    fun exportWritesAParseableSpeedIndependentFile() = runBlocking {
        val store = TestSupport.isolatedStore()
        store.load()
        store.addRecorded(template(Constants.SHAPE_TYPE.TRIANGLE))
        val file = store.exportRecorded()

        assertEquals(TemplateStore.EXPORT_FILE, file.name)
        val parsed = TemplateFormat.parse(file.readText())
        assertEquals(RecognitionMethod.SPEED_INDEPENDENT, parsed.method)
        assertEquals(listOf(Constants.SHAPE_TYPE.TRIANGLE), parsed.templates.map { it.shape })
    }

    @Test
    fun aCorruptRecordedFileIsIgnoredInsteadOfCrashing() = runBlocking {
        val dir = TestSupport.tempDir()
        File(dir, TemplateStore.RECORDED_FILE).writeText("method: SPEED_INDEPENDENT\nCIRCLE:\nnot,numbers\n")
        val store = TestSupport.isolatedStore(dir)
        store.load()
        assertTrue(store.library.value.recorded.isEmpty())
        assertEquals(37, store.library.value.builtIn[RecognitionMethod.CLASSIC].orEmpty().size)
    }
}
