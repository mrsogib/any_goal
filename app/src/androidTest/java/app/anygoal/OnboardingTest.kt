package app.anygoal

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.anygoal.ui.AnyGoalTheme
import app.anygoal.ui.OnboardingScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun creatingAGoal_unlocksNext_andShowsTheAppsStep() {
        rule.setContent { AnyGoalTheme { OnboardingScreen(onFinish = { _, _, _ -> }, onRestore = { }) } }

        rule.onNodeWithText("Get started").performClick()
        rule.onNodeWithText("Next").assertIsNotEnabled()

        rule.onNodeWithTag("goal_title").performTextInput("Learn calculus")
        rule.onNodeWithText("Next").performClick()

        rule.onNodeWithText("Apps you can use while working").assertIsDisplayed()
    }
}
