package com.dmt.gestureproject_1

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TemplateFormatTest {

    private val harmonics = listOf(listOf(1.0, 2.0, 3.0, 4.0), listOf(5.5, -6.0, 0.0, 7.25E-12))

    @Test
    fun roundTripKeepsEverything() {
        val file = TemplateFile(
            RecognitionMethod.SPEED_INDEPENDENT,
            listOf(
                Template(Constants.SHAPE_TYPE.CIRCLE, harmonics, listOf(Coord2D(0.5, -1.0), Coord2D(2.0, 3.25))),
                Template(Constants.SHAPE_TYPE.VEE, harmonics),
            ),
        )
        val parsed = TemplateFormat.parse(TemplateFormat.format(file, header = "test"))
        assertEquals(file.method, parsed.method)
        assertEquals(2, parsed.templates.size)
        assertEquals(file.templates[0].descriptors, parsed.templates[0].descriptors)
        assertEquals(listOf(0.5 to -1.0, 2.0 to 3.25), parsed.templates[0].outline.map { it.a to it.b })
        assertEquals(Constants.SHAPE_TYPE.VEE, parsed.templates[1].shape)
        assertTrue(parsed.templates[1].outline.isEmpty())
    }

    @Test
    fun readsDescriptorFilesWrittenByEarlierVersions() {
        // the old app appended "\nLABEL:\n" + rows; unlabelled captures were saved as UNSELECTED
        val old = "\nCIRCLE:\n1.0,2.0,3.0,4.0\n5.5,-6.0,0.0,7.25\n\nUNSELECTED:\n1.0,1.0,1.0,1.0\n\nLINE:\n0.0,0.0,0.0,0.0\n"
        val parsed = TemplateFormat.parse(old)
        assertEquals(RecognitionMethod.CLASSIC, parsed.method)
        assertEquals(listOf(Constants.SHAPE_TYPE.CIRCLE, Constants.SHAPE_TYPE.LINE), parsed.templates.map { it.shape })
        assertEquals(2, parsed.templates[0].descriptors.size)
    }

    @Test
    fun badLinesAreReportedWithTheirLineNumber() {
        try {
            TemplateFormat.parse("method: CLASSIC\nCIRCLE:\n1.0,2.0,3.0\n")
            fail("expected an error")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message, e.message!!.startsWith("line 3"))
        }
    }
}
