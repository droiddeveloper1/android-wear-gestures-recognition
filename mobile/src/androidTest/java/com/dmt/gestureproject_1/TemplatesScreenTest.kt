package com.dmt.gestureproject_1

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dmt.gestureproject_1.TestSupport.awaitState
import com.dmt.gestureproject_1.TestSupport.string
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** True if any node shows [text] (substring match optional), without failing when there is none. */
fun ComposeContentTestRule.onAllNodesWithTextExists(text: String, substring: Boolean = false): Boolean =
    onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

/** The Templates screen: shape filter with counts, per-shape delete, single delete and going back. */
@RunWith(AndroidJUnit4::class)
class TemplatesScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var vm: GestureViewModel
    private var backPressed = false

    private val harmonics = List(GestureAnalysis.NUM_DESCRIPTORS) { k -> listOf(1.0 + k, 0.5, -0.5, 1.0) }

    @Before
    fun setUp() {
        val store = TestSupport.isolatedStore()
        runBlocking {
            store.load()
            listOf(Constants.SHAPE_TYPE.CIRCLE, Constants.SHAPE_TYPE.VEE, Constants.SHAPE_TYPE.VEE).forEach {
                store.addRecorded(Template(it, harmonics, listOf(Coord2D(0.0, 0.0), Coord2D(1.0, 1.0), Coord2D(2.0, 0.0))))
            }
        }
        vm = TestSupport.isolatedViewModel(store)
        vm.awaitState { it.library.recorded.size == 3 }
        compose.setContent { MaterialTheme { TemplatesScreen(vm, onBack = { backPressed = true }) } }
    }

    @After
    fun tearDown() = TestSupport.cleanUp()

    private fun chip(labelId: Int, count: Int) = "${string(labelId)} ($count)"

    @Test
    fun countsAreShownForEveryShapeIncludingZero() {
        compose.onNodeWithText(string(R.string.builtin_counts, 37, 0)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.recorded_title, 3)).assertIsDisplayed()
        compose.onNodeWithText("${string(R.string.filter_all)} (3)").assertIsDisplayed()
        compose.onNodeWithText(chip(R.string.action_circle, 1)).assertExists()
        compose.onNodeWithText(chip(R.string.action_vee, 2)).assertExists()
        compose.onNodeWithText(chip(R.string.action_triangle, 0)).assertExists()
        compose.onNodeWithText(chip(R.string.action_sigmoid, 0)).assertExists()
        compose.onNodeWithText("CIRCLE #1").assertIsDisplayed()
        compose.onNodeWithText("VEE #2").assertIsDisplayed()
    }

    @Test
    fun filteringShowsOnlyThatShape() {
        compose.onNodeWithText(chip(R.string.action_vee, 2)).performClick()
        compose.onNodeWithText("VEE #1").assertIsDisplayed()
        compose.onNodeWithText("VEE #2").assertIsDisplayed()
        assertTrue(!compose.onAllNodesWithTextExists("CIRCLE #1"))
        compose.onNodeWithText(string(R.string.builtin_for_shape, string(R.string.action_vee), 10)).assertIsDisplayed()
    }

    @Test
    fun anEmptyShapeExplainsHowToRecordIt() {
        compose.onNodeWithText(chip(R.string.action_triangle, 0)).performClick()
        compose.onNodeWithText(string(R.string.recorded_none_shape, string(R.string.action_triangle))).assertIsDisplayed()
    }

    @Test
    fun deleteAllUnderAFilterOnlyDeletesThatShape() {
        compose.onNodeWithText(chip(R.string.action_vee, 2)).performClick()
        val deleteVee = string(R.string.delete_all_shape, string(R.string.action_vee))
        compose.onNodeWithText(deleteVee).performClick()
        // confirm in the dialog (the dialog's button has the same text as the one that opened it)
        compose.onAllNodesWithText(deleteVee)[1].performClick()
        compose.waitUntil(5_000) { vm.uiState.value.library.recorded.size == 1 }
        assertEquals(Constants.SHAPE_TYPE.CIRCLE, vm.uiState.value.library.recorded.single().shape)
    }

    @Test
    fun deleteRemovesASingleTemplate() {
        compose.onAllNodesWithText(string(R.string.delete))[0].performClick()   // CIRCLE #1
        compose.waitUntil(5_000) { vm.uiState.value.library.recorded.size == 2 }
        assertTrue(vm.uiState.value.library.recorded.all { it.shape == Constants.SHAPE_TYPE.VEE })
    }

    @Test
    fun backButtonGoesBack() {
        compose.onNodeWithText(string(R.string.back)).performClick()
        assertTrue(backPressed)
    }
}
