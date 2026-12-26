package ca.voiditswarranty.roadtripradar.ui

import android.content.Intent
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.activity.ComponentActivity
import ca.voiditswarranty.roadtripradar.R
import ca.voiditswarranty.roadtripradar.data.PreferencesRepository
import ca.voiditswarranty.roadtripradar.model.MapStyle
import ca.voiditswarranty.roadtripradar.ui.theme.RoadTripRadarTheme
import ca.voiditswarranty.roadtripradar.viewmodel.MapViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Tests for the "Support The Project" button at the bottom of the main menu page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DrawerSupportButtonTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val label get() = composeTestRule.activity.getString(R.string.action_support_project)

    private fun showMenuScrolledToButton() {
        val vm = MapViewModel(
            appContext = composeTestRule.activity.applicationContext,
            prefsRepo = PreferencesRepository(composeTestRule.activity),
            externalScope = CoroutineScope(Dispatchers.Unconfined),
        )
        vm.openActionsDrawer()
        composeTestRule.setContent {
            RoadTripRadarTheme {
                ActionsDrawer(vm = vm, mapStyle = MapStyle.LIBERTY, onStyleChange = {})
            }
        }
        composeTestRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(label))
    }

    @Test
    fun menu_supportButton_opensKofiInBrowser() {
        showMenuScrolledToButton()

        composeTestRule.onNodeWithText(label).performClick()

        val intent = shadowOf(composeTestRule.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://ko-fi.com/voiditswarranty", intent.dataString)
    }

    @Test
    fun menu_supportButton_isHalfHeightAndSpansBothColumns() {
        showMenuScrolledToButton()

        val support = composeTestRule.onNodeWithText(label)
        val helpLabel = composeTestRule.activity.getString(R.string.menu_help)
        val help = composeTestRule.onNodeWithText(helpLabel).getUnclippedBoundsInRoot()

        support.assertHeightIsEqualTo(48.dp)
        assertTrue(support.getUnclippedBoundsInRoot().width > help.width * 2)
    }
}
