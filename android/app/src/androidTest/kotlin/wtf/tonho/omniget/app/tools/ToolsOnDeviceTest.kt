package wtf.tonho.omniget.app.tools

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import wtf.tonho.omniget.app.core.OmniGetRuntime
import java.io.File

/**
 The tool checks on a real phone, with the Rust core inside the app:
   ./gradlew :app:connectedDebugAndroidTest
 Every action runs through ToolRunner (what the Run button calls), every screen opens, web tools load their sites,
 and the text tool is filled in and run by touch. Network actions hit the real services over the phone's internet;
 turn them off with -Pandroid.testInstrumentationRunnerArguments.network=false. The Research tool's own key can be
 passed with -Pandroid.testInstrumentationRunnerArguments.researchKey=YOUR_KEY (it is cleared again afterwards).
 */
@RunWith(AndroidJUnit4::class)
class ToolsOnDeviceTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
  private val args = InstrumentationRegistry.getArguments()
  private val network = args.getString("network") != "false"
  private val researchKey = args.getString("researchKey").orEmpty()
  private lateinit var context: Context
  private lateinit var files: ToolSamples.SampleFiles

  @Before fun ready() {
    context = InstrumentationRegistry.getInstrumentation().targetContext
    runBlocking { withTimeout(120_000) { OmniGetRuntime.readyFlow.first { it } } }
    files = ToolSamples.files(File(context.cacheDir, "tools/in/samples"))
    ToolSamples.prepare(files, ::run)
  }

  private fun run(tool: String, op: String, a: Map<String, Any?>): ToolResult = runBlocking { ToolRunner.run(context, tool, op, a) }

  private fun check(key: String, r: ToolResult): String? = when (r) {
    is ToolResult.Failed -> "$key failed: ${r.code}: ${r.message}"
    is ToolResult.Ok -> ToolSamples.problem(key, r.data)?.let { "$key: expected $it" }
  }

  private fun runAll(pick: (String) -> Boolean): Pair<Int, List<String>> {
    val failures = mutableListOf<String>()
    var ran = 0
    for (t in TOOLS) for (a in t.actions) {
      val key = "${t.id}/${a.id}"
      if (t.id == "transfer" || !pick(key)) continue
      if (key in ToolSamples.NEEDS_KEY && researchKey.isEmpty()) continue
      val values = ToolSamples.values(t.id, a.id, files)
      if (values == null) { failures += "$key: no sample"; continue }
      if (missing(a, values).isNotEmpty()) { failures += "$key: required fields empty"; continue }
      check(key, run(a.tool, a.op, buildArgs(a, values)))?.let { failures += it }
      ran++
    }
    return ran to failures
  }

  @Test fun everyOfflineActionRunsOnThePhone() {
    val (ran, failures) = runAll { it !in ToolSamples.NETWORK }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
    assertEquals(TOOLS.sumOf { t -> t.actions.count { t.id != "transfer" && "${t.id}/${it.id}" !in ToolSamples.NETWORK } }, ran)
  }

  @Test fun everyNetworkActionReachesTheRealService() {
    assumeTrue("network checks switched off", network)
    if (researchKey.isNotEmpty()) run("research", "key_set", mapOf("key" to researchKey))
    try {
      val (_, failures) = runAll { it in ToolSamples.NETWORK }
      val extra = ToolSamples.networkExtras().mapNotNull { (tid, aid, v) ->
        val a = tool(tid)!!.actions.first { it.id == aid }
        check("$tid/$aid $v", run(a.tool, a.op, buildArgs(a, v)))
      }
      assertTrue((failures + extra).joinToString("\n"), failures.isEmpty() && extra.isEmpty())
    } finally {
      if (researchKey.isNotEmpty()) run("research", "key_clear", emptyMap())
    }
  }

  @Test fun boardAndFlashcardScreensCalls() {
    val made = run("board", "create", mapOf("name" to "Uji di HP"))
    assertTrue("$made", made is ToolResult.Ok)
    val path = ((made as ToolResult.Ok).data as Map<*, *>)["path"]
    assertTrue(run("board", "read", mapOf("path" to path)) is ToolResult.Ok)
    assertTrue(run("board", "delete", mapOf("path" to path)) is ToolResult.Ok)
    val cards = run("study", "import", mapOf("text" to "ibu kota Jepang - Tokyo"))
    assertTrue("$cards", cards is ToolResult.Ok)
  }

  @Test fun everyToolScreenOpensOnThePhone() {
    val problems = ToolScreenChecks.openEveryTool(rule, webLoaded = network)
    assertEquals(emptyList<String>(), problems)
  }

  @Test fun typingIntoTheTextToolAndPressingRunWorks() {
    // Developer tools' first action formats JSON: the pretty result (with ": ") only appears after Run
    assertNotNull(ToolScreenChecks.typeAndRun(rule, "devtools", "{\"nama\":\"TakaraGet\"}", "\"nama\": \"TakaraGet\"", 30_000))
  }
}
