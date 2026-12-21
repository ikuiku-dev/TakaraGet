package wtf.tonho.omniget.app.tools

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HelpersTest {
  @get:Rule val tmp = TemporaryFolder()

  @Test fun jsonRoundTrip() {
    val text = """{"a":[1,2.5,true,null,"x\"y\n\u00e9"],"b":{"c":-3}}"""
    val v = Json.parse(text)
    assertEquals(text.replace("\\u00e9", "é"), Json.write(v))
    assertEquals(v, Json.parse(Json.write(v, pretty = true)))
  }

  @Test(expected = Json.Error::class) fun jsonRejectsTrailing() { Json.parse("{} x") }

  @Test fun toolResult() {
    assertEquals(ToolResult.Ok(mapOf("n" to 1L)), ToolResult.parse("""{"ok":true,"data":{"n":1}}"""))
    val f = ToolResult.parse("""{"ok":false,"error":{"code":"bad_args","message":"no"}}""")
    assertEquals(ToolResult.Failed("bad_args", "no"), f)
    assertTrue(ToolResult.parse("nonsense") is ToolResult.Failed)
  }

  @Test fun resultModelFindsTheParts() {
    val m = resultModel(mapOf("path" to "/x/out.png", "rows" to listOf("101", "010"), "palette" to listOf("#AABBCC", "#aabbcc"), "css" to "a{}", "deep" to mapOf("x" to mapOf("y" to mapOf("text" to "too deep")))))
    assertEquals(listOf("/x/out.png"), m.files)
    assertEquals(listOf("101", "010"), m.qr)
    assertEquals(listOf("#aabbcc"), m.colors)
    assertEquals(listOf("css" to "a{}"), m.blocks)
  }

  @Test fun colours() {
    assertEquals(0xFF3366FF.toInt(), parseColor("#36f")!!.value.shr(32).toInt())
    assertNull(parseColor("blue"))
  }

  @Test fun lyrics() {
    val lines = lyricLines(mapOf("lyrics" to mapOf("lines" to listOf(mapOf("ms" to 1000L, "text" to "a"), mapOf("ms" to 3000L, "text" to "b")))))
    assertEquals(listOf(1000L to "a", 3000L to "b"), lines)
    assertEquals(-1, lyricIndex(lines, 500))
    assertEquals(0, lyricIndex(lines, 1000))
    assertEquals(0, lyricIndex(lines, 2999))
    assertEquals(1, lyricIndex(lines, 9000))
    assertEquals(-1, lyricIndex(emptyList(), 9000))
  }

  @Test fun clocks() {
    assertEquals(5_000L, parseClock("0:05"))
    assertEquals(83_500L, parseClock("1:23.5"))
    assertEquals(3_723_000L, parseClock("1:02:03"))
    assertNull(parseClock("  "))
    assertEquals(-1L, parseClock("a:1"))
    assertEquals(-1L, parseClock("-3"))
    assertEquals("25:00", clock(25 * 60_000L))
    assertEquals("00:01", clock(1))
    assertEquals("00:00", clock(-5))
  }

  @Test fun sizes() {
    assertEquals("512 B", humanSize(512))
    assertEquals("2.0 MB", humanSize(2L * 1_048_576))
    assertEquals(720 to 1280, CaptureState.size(1080, 1920))
    assertEquals(1280 to 576, CaptureState.size(2400, 1080))
    assertEquals(640 to 480, CaptureState.size(640, 480))
  }

  @Test fun boardRoundTrip() {
    val strokes = listOf(PenStroke("#e03131", 3f, listOf(Offset(10f, 20f), Offset(30f, 5f))), PenStroke("#000000", 3f, listOf(Offset(1f, 1f))))
    val els = freedrawElements(strokes, seed = 7)
    assertEquals(1, els.size)
    assertEquals(10.0, els[0]["x"])
    assertEquals(5.0, els[0]["y"])
    val back = strokesOf(Json.parse(Json.write(mapOf("type" to "excalidraw", "elements" to els + mapOf("type" to "rectangle")))))
    assertEquals(1, back.size)
    assertEquals(listOf(Offset(10f, 20f), Offset(30f, 5f)), back[0].points)
    assertEquals("#e03131", back[0].color)
  }

  @Test fun deckFile() {
    val f = tmp.root.resolve("d/flashcards.json")
    assertEquals(emptyList<Any>(), readDeck(f))
    val cards = listOf(mapOf("front" to "a", "back" to "b", "dueDay" to 3L))
    writeDeck(f, cards)
    assertEquals(cards, readDeck(f))
  }

  @Test fun folderSizes() {
    tmp.newFolder("x", "y")
    tmp.root.resolve("x/y/a").writeBytes(ByteArray(10))
    tmp.root.resolve("x/b").writeBytes(ByteArray(5))
    assertEquals(15L, folderSize(tmp.root.resolve("x")))
    assertEquals(0L, folderSize(tmp.root.resolve("none")))
  }

  @Test fun web() {
    assertEquals("https://example.com", addressToUrl(" example.com "))
    assertEquals("http://a.b/c", addressToUrl("http://a.b/c"))
    assertEquals("https://duckduckgo.com/?q=kucing+lucu", addressToUrl("kucing lucu"))
    assertNull(addressToUrl(" "))
    assertEquals("load", webAction("https://x.com"))
    assertEquals("external", webAction("mailto:a@b.c"))
    assertEquals("block", webAction("intent://scan#Intent;end"))
    assertEquals("block", webAction("javascript:alert(1)"))
    assertEquals("block", webAction("file:///sdcard/x"))
  }
}
