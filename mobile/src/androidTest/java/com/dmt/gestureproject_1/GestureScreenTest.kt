package com.dmt.gestureproject_1

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dmt.gestureproject_1.TestSupport.awaitState
import com.dmt.gestureproject_1.TestSupport.string
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The main phone screen, driven like a user would. */
@RunWith(AndroidJUnit4::class)
class GestureScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var vm: GestureViewModel
    private var templatesOpened = false

    @Before
    fun setUp() {
        GestureRepository.reset()
        vm = TestSupport.isolatedViewModel()
        vm.awaitState { it.library.builtIn.isNotEmpty() }
        compose.setContent { MaterialTheme { GestureScreen(vm, onOpenTemplates = { templatesOpened = true }) } }
    }

    @After
    fun tearDown() = TestSupport.cleanUp()

    private fun receiveCircle() {
        GestureRepository.onCaptureReceived(TestSupport.circleCapture())
        compose.waitUntil(5_000) { vm.uiState.value.points3D.isNotEmpty() }
    }

    @Test
    fun emptyStateAndBuiltInTemplateCountAreShown() {
        compose.onNodeWithText(string(R.string.empty_state)).assertIsDisplayed()
        compose.onNodeWithText("Comparing with 37 templates", substring = true).assertIsDisplayed()
    }

    @Test
    fun analyzingWithoutDataShowsAMessage() {
        compose.onNodeWithText(string(R.string.analyze)).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTextExists(string(R.string.msg_no_data)) }
    }

    @Test
    fun aCaptureIsPlottedAndCanBeClassified() {
        receiveCircle()
        compose.onNodeWithText(string(R.string.plot_title)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.analyze)).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTextExists("Classification:", substring = true) }
        // the 2D view is shown for the analysis
        compose.onNodeWithText(string(R.string.plot_subtitle_2d_classic), substring = true).assertIsDisplayed()
    }

    @Test
    fun theToggleSwitchesTheViewDescription() {
        receiveCircle()
        compose.onNodeWithText(string(R.string.toggle_view)).performClick()
        compose.waitUntil(5_000) { vm.uiState.value.showing2D }
        compose.onNodeWithText(string(R.string.plot_subtitle_2d_classic), substring = true).assertIsDisplayed()
    }

    @Test
    fun recordAsChipsOnlyAppearInTraining() {
        assertTrue(!compose.onAllNodesWithTextExists(string(R.string.record_as)))

        compose.onNode(isToggleable()).performClick()
        compose.onNode(isToggleable()).assertIsOn()
        compose.onNodeWithText(string(R.string.record_as)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.training_no_shape)).assertIsDisplayed()
        assertEquals(RecognitionMethod.SPEED_INDEPENDENT, vm.uiState.value.method)

        compose.onNodeWithText(string(R.string.action_vee)).performClick()
        compose.onNodeWithText(string(R.string.training_as, "VEE")).assertIsDisplayed()
    }

    @Test
    fun trainingRecordsATemplateFromTheScreen() {
        compose.onNode(isToggleable()).performClick()
        compose.onNodeWithText(string(R.string.action_triangle)).performClick()
        receiveCircle()
        compose.onNodeWithText(string(R.string.analyze)).performClick()
        compose.waitUntil(5_000) { vm.uiState.value.library.recorded.size == 1 }
        assertEquals(Constants.SHAPE_TYPE.TRIANGLE, vm.uiState.value.library.recorded.single().shape)
    }

    @Test
    fun templatesButtonOpensTheTemplatesScreen() {
        compose.onNodeWithText(string(R.string.templates)).performClick()
        assertTrue(templatesOpened)
    }
}
