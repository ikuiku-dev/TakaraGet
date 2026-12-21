package wtf.tonho.omniget.app.tools

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import wtf.tonho.omniget.app.ui.parts.Str

/**
 Opens all 42 tools in Robolectric (Android on the computer) and checks each screen shows what it should: the title,
 the Run button for tools with actions, each native screen's first button, the in-app browser on the right site for
 web tools, and the jump to the Library tab for the gallery. The Rust core isn't started here (ToolActionsTest covers
 the actions); the phone test ToolsOnDeviceTest does both on a real phone.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [35])
class ToolScreensTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Before fun strings() {
    Str.res = rule.activity.resources
    Str.ctx = rule.activity.applicationContext
  }

  @Test fun everyToolScreenOpens() {
    assertEquals(emptyList<String>(), ToolScreenChecks.openEveryTool(rule, webLoaded = false))
  }
}
