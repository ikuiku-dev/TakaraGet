package wtf.tonho.omniget.app.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CatalogTest {
  /** ("tool" → ops) from the Rust dispatcher's TOOLS table, so the catalog can't name an op Rust doesn't have */
  private val rustOps: Map<String, Set<String>> by lazy {
    val src = generateSequence(File("").absoluteFile) { it.parentFile }
      .map { File(it, "crates/omniget-mobile-tools/src/run.rs") }.firstOrNull { it.exists() }
      ?: generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "mobile/crates/omniget-mobile-tools/src/run.rs") }.first { it.exists() }
    val row = Regex("""\("([a-z]+)",\s*"[a-z]+",\s*&\[([^\]]*)]\)""")
    row.findAll(src.readText()).associate { m -> m.groupValues[1] to Regex("\"([a-z0-9_]+)\"").findAll(m.groupValues[2]).map { it.groupValues[1] }.toSet() }
  }

  @Test fun everyActionNamesARealRustOp() {
    assertTrue("read the Rust table", rustOps.size >= 20)
    for (t in TOOLS) for (a in t.actions) {
      val ops = rustOps[a.tool]
      assertNotNull("${t.id}/${a.id}: no Rust tool ${a.tool}", ops)
      assertTrue("${t.id}/${a.id}: Rust ${a.tool} has no op ${a.op}", a.op in ops!!)
    }
  }

  @Test fun catalogShape() {
    assertEquals(42, TOOLS.size)
    assertEquals(TOOLS.size, TOOLS.map { it.id }.toSet().size)
    // "Repo to prompt" (pack) stays desktop-only, as asked
    assertNull(tool("pack"))
    assertFalse(TOOLS.any { t -> t.actions.any { it.tool == "pack" } })
    for (t in TOOLS) {
      val kinds = listOf(t.actions.isNotEmpty(), t.native != null, t.web != null, t.library).count { it }
      assertTrue("${t.id} does nothing", kinds >= 1)
      assertEquals("${t.id}: duplicate action ids", t.actions.size, t.actions.map { it.id }.toSet().size)
      t.web?.takeIf { it.isNotEmpty() }?.let { assertTrue("${t.id}: web apps must be https", it.startsWith("https://")) }
      for (a in t.actions) for (f in a.fields) if (f.type == FieldType.Choice) {
        assertTrue("${t.id}/${a.id}/${f.key}: no options", f.options.isNotEmpty())
        assertTrue("${t.id}/${a.id}/${f.key}: default not an option", f.options.any { it.value == f.default })
      }
    }
    // every group is used
    assertEquals(Group.entries.toSet(), TOOLS.map { it.group }.toSet())
  }

  @Test fun argsAreNestedAndSkipEmpty() {
    val a = tool("transfer")!!.actions.first { it.id == "download" }
    val args = buildArgs(a, mapOf("connection.host" to "h", "connection.port" to "22", "path" to "/x"))
    assertEquals("@cache", args["saveTo"])
    @Suppress("UNCHECKED_CAST")
    val conn = args["connection"] as Map<String, Any?>
    assertEquals("h", conn["host"])
    assertEquals(22L, conn["port"])
    assertEquals("sftp", conn["protocol"])
    assertFalse("empty user left out", "user" in conn)
    assertEquals(listOf(a.fields.first { it.key == "connection.host" }).size, 1)
  }

  @Test fun devtoolsUtilWrapsArgs() {
    val a = tool("devtools")!!.actions.first()
    val v = a.fields.associate { it.key to "x" }
    val args = buildArgs(a, v)
    assertEquals(a.id, args["op"])
    assertTrue(args["args"] is Map<*, *>)
  }

  @Test fun fieldValues() {
    assertEquals(true, fieldValue(Field("k", 0, FieldType.Toggle), "true"))
    assertEquals(false, fieldValue(Field("k", 0, FieldType.Toggle), ""))
    assertEquals(3L, fieldValue(Field("k", 0, FieldType.Number), " 3 "))
    assertEquals(2.5, fieldValue(Field("k", 0, FieldType.Number), "2,5"))
    assertNull(fieldValue(Field("k", 0, FieldType.Number), ""))
    assertEquals(listOf("/a", "/b"), fieldValue(Field("k", 0, FieldType.Files), "/a\n\n /b "))
    assertNull(fieldValue(Field("k", 0), ""))
  }

  @Test fun missingRequired() {
    val a = Action("x", 0, "t", "o", listOf(Field("a", 0, required = true), Field("b", 0)))
    assertEquals(listOf("a"), missing(a, mapOf("a" to " ")).map { it.key })
    assertTrue(missing(a, mapOf("a" to "1")).isEmpty())
  }

  @Test fun headersAndAuthors() {
    assertEquals(mapOf("Accept" to "text/html", "X-A" to "1:2"), headerLines("Accept: text/html\nbad\n:x\nX-A: 1:2"))
    assertEquals(listOf(listOf("Lovelace", "Ada"), listOf("Turing", "Alan M."), listOf("Plato", "")), authorLines("Lovelace, Ada\n Alan M. Turing \n\nPlato"))
  }

  @Test fun placesResolveDeep() {
    val p = mapOf("@cache" to "/c")
    assertEquals(mapOf("a" to "/c", "b" to listOf("/c", "x"), "n" to 1), resolvePlaces(mapOf("a" to "@cache", "b" to listOf("@cache", "x"), "n" to 1), p))
  }
}
