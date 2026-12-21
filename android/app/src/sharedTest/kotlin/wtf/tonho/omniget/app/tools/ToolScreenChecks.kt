package wtf.tonho.omniget.app.tools

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.rules.ActivityScenarioRule
import wtf.tonho.omniget.app.R
import wtf.tonho.omniget.glass.overlay.OverlayHost
import wtf.tonho.omniget.glass.theme.OmniGetTheme

typealias ToolRule = AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>

/**
 Screen checks shared by the Robolectric test (on the computer) and the phone test: every one of the 42 tools is
 opened the way the Tools page opens it ([ToolRoute]), and what a person first sees there must be on screen.
 */
object ToolScreenChecks {
  /** the first thing each native screen shows (a button or a picker), by tool id */
  private val NATIVE_MARK = mapOf(
    Native.AudioPlayer to R.string.player_pick_audio,
    Native.VideoPlayer to R.string.player_pick_video,
    Native.Capture to R.string.capture_start,
    Native.Studio to R.string.player_pick_video,
    Native.Dictation to R.string.dictation_listen,
    Native.Board to R.string.board_new,
    Native.Flashcards to R.string.cards_study,
    Native.Focus to R.string.focus_start,
    Native.Cleaner to R.string.clean_tools_button,
  )

  /**
   Opens all tools one after another and returns what went wrong (empty = all good).
   [webLoaded] = true on a phone: also wait until each web tool's page has loaded from its own site.
   */
  fun openEveryTool(rule: ToolRule, webLoaded: Boolean): List<String> {
    val res = rule.activity.resources
    var current by mutableStateOf(TOOLS.first().id)
    val libraryOpened = mutableListOf<String>()
    rule.setContent {
      OmniGetTheme { OverlayHost { key(current) { ToolRoute(current, onBack = {}, onDownload = {}, onLibrary = { libraryOpened += current }) } } }
    }
    val problems = mutableListOf<String>()
    for (t in TOOLS) {
      rule.runOnIdle { current = t.id }
      rule.waitForIdle()
      fun shows(text: String) = rule.onAllNodes(hasText(text, substring = false), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
      val title = res.getString(t.title)
      when {
        t.library -> if (t.id !in libraryOpened) problems += "${t.id}: did not open the Library tab"
        t.web != null -> {
          if (!shows(title)) problems += "${t.id}: no title \"$title\""
          if (!shows(res.getString(R.string.web_reload)) && rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().isEmpty()) problems += "${t.id}: no browser buttons"
          val start = t.web
          if (start.isEmpty()) {
            // the address box carries its label as its description
            val box = rule.onAllNodes(hasContentDescription(res.getString(R.string.web_address)) and hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes()
            if (box.isEmpty()) problems += "${t.id}: no address box"
          } else {
            val want = host(start).removePrefix("www.").removePrefix("m.").removePrefix("web.")
            val got = webUrl(rule, if (webLoaded) 45_000 else 2_000) { host(it).endsWith(want) }
            if (got == null || !host(got).endsWith(want)) problems += "${t.id}: browser did not open $start (got $got)"
          }
        }
        else -> {
          if (!shows(title)) problems += "${t.id}: no title \"$title\""
          t.native?.let { n -> NATIVE_MARK[n]?.let { if (!shows(res.getString(it))) problems += "${t.id}: no \"${res.getString(it)}\"" } }
          if (t.actions.isNotEmpty() && !shows(res.getString(R.string.tool_run))) problems += "${t.id}: no Run button"
        }
      }
    }
    return problems
  }

  /**
   Fills the text tool's form like a person (types into the Text box, presses Run) and returns the result text
   shown on screen, so the whole path screen → arguments → Rust core → result view is checked.
   */
  fun typeAndRun(rule: ToolRule, toolId: String, typed: String, expect: String, timeoutMs: Long): String? {
    val res = rule.activity.resources
    rule.setContent { OmniGetTheme { OverlayHost { ToolRoute(toolId, onBack = {}, onDownload = {}, onLibrary = {}) } } }
    rule.waitForIdle()
    rule.onAllNodes(hasSetTextAction())[0].performScrollTo().performTextInput(typed)
    rule.onNode(hasText(res.getString(R.string.tool_run)) and hasClickAction(), useUnmergedTree = false).performScrollTo().performClick()
    return runCatching {
      rule.waitUntil(timeoutMs) { rule.onAllNodes(hasText(expect, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
      expect
    }.getOrNull()
  }

  private fun host(url: String) = android.net.Uri.parse(url).host.orEmpty().lowercase()

  /** the address of the first WebView on screen, waiting up to [timeoutMs] for [ok] */
  private fun webUrl(rule: ToolRule, timeoutMs: Long, ok: (String) -> Boolean): String? {
    var url: String? = null
    val end = System.currentTimeMillis() + timeoutMs
    do {
      rule.runOnUiThread { url = findWebView(rule.activity.window.decorView)?.url }
      if (url != null && ok(url!!)) return url
      rule.mainClock.advanceTimeBy(500)
      Thread.sleep(200)
    } while (System.currentTimeMillis() < end)
    return url
  }

  private fun findWebView(v: View): WebView? = when (v) {
    is WebView -> v
    is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { findWebView(v.getChildAt(it)) }
    else -> null
  }
}
