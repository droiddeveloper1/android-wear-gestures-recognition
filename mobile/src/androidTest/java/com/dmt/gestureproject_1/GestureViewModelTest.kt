package com.dmt.gestureproject_1

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dmt.gestureproject_1.TestSupport.awaitState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The phone's ViewModel end to end: captures in, classification, Training and settings, on isolated storage. */
@RunWith(AndroidJUnit4::class)
class GestureViewModelTest {

    private lateinit var vm: GestureViewModel

    @Before
    fun setUp() {
        GestureRepository.reset()
        vm = TestSupport.isolatedViewModel()
        vm.awaitState { it.library.builtIn.isNotEmpty() }   // built-in templates loaded
    }

    @After
    fun tearDown() = TestSupport.cleanUp()

    private fun receiveCircle() {
        GestureRepository.onCaptureReceived(TestSupport.circleCapture())
        vm.awaitState { it.points3D.isNotEmpty() }
    }

    @Test
    fun analyzingWithoutACaptureAsksForData() {
        vm.analyze()
        vm.awaitState { it.message == TestSupport.string(R.string.msg_no_data) }
    }

    @Test
    fun aReceivedCaptureIsShownIn3D() {
        receiveCircle()
        val state = vm.uiState.value
        assertFalse(state.showing2D)
        assertTrue(state.points2D.isEmpty())
    }

    @Test
    fun toggleSwitchesTo2DAndBack() {
        receiveCircle()
        vm.toggleView()
        val shown = vm.awaitState { it.showing2D }
        assertTrue(shown.points2D.size >= GestureAnalysis.MIN_POINTS)
        vm.toggleView()
        vm.awaitState { !it.showing2D }
    }

    @Test
    fun classicAnalysisClassifiesAgainstTheBuiltInTemplates() {
        receiveCircle()
        vm.analyze()
        val state = vm.awaitState { it.classification != null }
        assertTrue(state.showing2D)
        assertNotNull(state.classification)
        assertTrue(state.library.recorded.isEmpty())   // not in Training: nothing saved
    }

    @Test
    fun speedIndependentWithoutTemplatesSaysSo() {
        vm.setMethod(RecognitionMethod.SPEED_INDEPENDENT)
        receiveCircle()
        vm.analyze()
        vm.awaitState { it.message == TestSupport.string(R.string.msg_no_templates) }
        assertEquals(GestureAnalysis.RESAMPLED_POINTS, vm.uiState.value.points2D.size)
    }

    @Test
    fun trainingSwitchesToSpeedIndependentAndNeedsAShape() {
        vm.setTraining(true)
        val state = vm.awaitState { it.training }
        assertEquals(RecognitionMethod.SPEED_INDEPENDENT, state.method)
        vm.awaitState { it.message == TestSupport.string(R.string.msg_choose_shape) }

        // choosing Classic turns Training off again
        vm.setMethod(RecognitionMethod.CLASSIC)
        vm.awaitState { !it.training && it.method == RecognitionMethod.CLASSIC }
    }

    @Test
    fun trainingSavesEachCaptureOnceAsTheChosenShape() {
        vm.setTraining(true)
        vm.recordAs(Constants.SHAPE_TYPE.SIGMOID)
        receiveCircle()

        vm.analyze()
        val saved = vm.awaitState { it.library.recorded.size == 1 }
        assertEquals(Constants.SHAPE_TYPE.SIGMOID, saved.library.recorded.single().shape)
        assertEquals(GestureAnalysis.RESAMPLED_POINTS, saved.library.recorded.single().outline.size)

        // tapping again on the same capture doesn't add a duplicate
        vm.messageShown()
        vm.analyze()
        vm.awaitState { it.message == TestSupport.string(R.string.msg_already_saved) }
        assertEquals(1, vm.uiState.value.library.recorded.size)

        // a new capture can be saved
        GestureRepository.onCaptureReceived(TestSupport.circleCapture(radius = 6.0))
        vm.awaitState { it.points2D.isEmpty() }
        vm.analyze()
        vm.awaitState { it.library.recorded.size == 2 }
    }

    @Test
    fun recordedTemplatesAreUsedForSpeedIndependentClassification() {
        vm.setTraining(true)
        vm.recordAs(Constants.SHAPE_TYPE.CIRCLE)
        receiveCircle()
        vm.analyze()
        vm.awaitState { it.library.recorded.size == 1 }

        vm.setTraining(false)
        GestureRepository.onCaptureReceived(TestSupport.circleCapture(radius = 5.0))
        vm.awaitState { it.points2D.isEmpty() && it.classification == null }
        vm.analyze()
        assertEquals(Constants.SHAPE_TYPE.CIRCLE, vm.awaitState { it.classification != null }.classification)
    }

    @Test
    fun theChosenMethodIsRemembered() {
        val prefs = TestSupport.isolatedPrefs()
        val first = TestSupport.isolatedViewModel(prefs = prefs)
        first.setMethod(RecognitionMethod.SPEED_INDEPENDENT)

        val second = TestSupport.isolatedViewModel(prefs = prefs)
        assertEquals(RecognitionMethod.SPEED_INDEPENDENT, second.uiState.value.method)
    }

    @Test
    fun exportReportsWhereTheFileWent() {
        vm.exportRecorded()
        val state = vm.awaitState { it.message != null }
        assertTrue(state.message, state.message!!.contains(TemplateStore.EXPORT_FILE))
    }
}
