package wtf.tonho.omniget.app.tools

import org.apache.ftpserver.FtpServer
import org.apache.ftpserver.FtpServerFactory
import org.apache.ftpserver.listener.ListenerFactory
import org.apache.ftpserver.usermanager.PropertiesUserManagerFactory
import org.apache.ftpserver.usermanager.impl.BaseUser
import org.apache.ftpserver.usermanager.impl.WritePermission
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory
import org.apache.sshd.sftp.server.SftpSubsystemFactory
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import uniffi.omniget_mobile.InitOptions
import uniffi.omniget_mobile.MobileCore
import uniffi.omniget_mobile.Platform
import java.io.File
import java.net.ServerSocket
import java.nio.file.Files

/**
 Runs every action on the Tools page the way the app does: the form's sample values go through [buildArgs] and
 [resolvePlaces] into the real Rust core (libomniget_mobile built for this computer, loaded through JNA like on the
 phone), and each answer must be ok with useful data. Also covers the calls the native screens make (board, flashcards).

 Network actions run only with -Ptakaraget.network=true, against the real web services.
 The file-transfer actions run against SFTP and FTP servers this test starts on 127.0.0.1.
 */
class ToolActionsTest {
  companion object {
    private lateinit var core: MobileCore
    private lateinit var root: File
    private lateinit var places: Map<String, String>
    private lateinit var files: ToolSamples.SampleFiles
    private val network = System.getProperty("takaraget.network") == "true"
    private val researchKey = System.getenv("TAKARAGET_RESEARCH_KEY").orEmpty()

    @BeforeClass @JvmStatic
    fun start() {
      val libDir = System.getProperty("jna.library.path").orEmpty()
      assumeTrue(
        "Rust core for this computer not built: run `cargo build -p omniget-mobile --lib` in mobile/ first",
        File(libDir, System.mapLibraryName("omniget_mobile")).isFile,
      )
      root = Files.createTempDirectory("takaraget-tools").toFile()
      val data = File(root, "data").apply { mkdirs() }
      // the core reads its proxy from its own settings (phones have none); a computer behind a proxy passes it in
      val proxy = System.getenv("HTTPS_PROXY") ?: System.getenv("https_proxy")
      if (network && !proxy.isNullOrBlank()) File(data, "settings.json").writeText("{\"proxyMode\":\"manual\",\"proxyUrl\":\"$proxy\"}")
      core = MobileCore(InitOptions(data.path, File(root, "downloads").path, Platform.ANDROID, "id", null))
      places = mapOf(
        "@files" to File(root, "files").apply { mkdirs() }.path,
        "@cache" to File(root, "cache").apply { mkdirs() }.path,
        "@media" to File(root, "media").apply { mkdirs() }.path,
      )
      files = ToolSamples.files(File(root, "samples"))
      ToolSamples.prepare(files, ::run)
    }

    @AfterClass @JvmStatic
    fun stop() {
      if (::core.isInitialized) core.close()
      if (::root.isInitialized) root.deleteRecursively()
    }

    fun run(tool: String, op: String, args: Map<String, Any?>): ToolResult =
      ToolResult.parse(kotlinx.coroutines.runBlocking { core.toolRun(tool, op, Json.write(resolvePlaces(args, places))) })
  }

  private fun runForm(t: Tool, a: Action, values: Map<String, String>): ToolResult {
    // the Run button is only enabled when the required fields are filled
    assertEquals("${t.id}/${a.id}: sample leaves required fields empty", emptyList<String>(), missing(a, values).map { it.key })
    return run(a.tool, a.op, buildArgs(a, values))
  }

  private fun expectOk(key: String, r: ToolResult): Any? {
    if (r is ToolResult.Failed) throw AssertionError("$key failed: ${r.code}: ${r.message}")
    val data = (r as ToolResult.Ok).data
    ToolSamples.problem(key, data)?.let { throw AssertionError("$key: expected $it") }
    return data
  }

  @Test fun everyOfflineActionWorks() {
    val failures = mutableListOf<String>()
    var ran = 0
    for (t in TOOLS) for (a in t.actions) {
      val key = "${t.id}/${a.id}"
      if (t.id == "transfer" || key in ToolSamples.NETWORK) continue
      val values = ToolSamples.values(t.id, a.id, files) ?: run { failures += "$key: no sample"; null } ?: continue
      runCatching { expectOk(key, runForm(t, a, values)) }.onFailure { failures += it.message.orEmpty() }
      ran++
    }
    println("offline actions run: $ran")
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
    val expected = TOOLS.sumOf { t -> t.actions.count { t.id != "transfer" && "${t.id}/${it.id}" !in ToolSamples.NETWORK } }
    assertEquals("every offline action ran", expected, ran)
  }

  @Test fun everyActionHasASample() {
    val missingSamples = TOOLS.flatMap { t -> t.actions.filter { t.id != "transfer" && ToolSamples.values(t.id, it.id, files) == null }.map { "${t.id}/${it.id}" } }
    assertEquals(emptyList<String>(), missingSamples)
  }

  @Test fun everyNetworkActionWorksAgainstTheRealService() {
    assumeTrue("network tests are off (pass -Ptakaraget.network=true)", network)
    val failures = mutableListOf<String>()
    var ran = 0
    val cases = TOOLS.flatMap { t -> t.actions.filter { "${t.id}/${it.id}" in ToolSamples.NETWORK }.map { Triple(t, it, ToolSamples.values(t.id, it.id, files)!!) } } +
      ToolSamples.networkExtras().map { (tid, aid, v) -> val t = tool(tid)!!; Triple(t, t.actions.first { it.id == aid }, v) }
    if (researchKey.isNotEmpty()) run("research", "key_set", mapOf("key" to researchKey))
    for ((t, a, values) in cases) {
      val key = "${t.id}/${a.id}"
      if (key in ToolSamples.NEEDS_KEY && researchKey.isEmpty()) { println("SKIP $key: needs your own Scrape Creators key"); continue }
      val started = System.currentTimeMillis()
      val r = runCatching { expectOk(key, runForm(t, a, values)) }
      println((if (r.isSuccess) "OK   " else "FAIL ") + "$key ${values.filterKeys { it in setOf("source", "url") }} ${System.currentTimeMillis() - started} ms" + (r.exceptionOrNull()?.let { " — ${it.message}" } ?: ""))
      r.onFailure { failures += it.message.orEmpty() }
      ran++
    }
    if (researchKey.isNotEmpty()) run("research", "key_clear", emptyMap())
    // a Standard Ebooks search needs Patrons Circle membership: the tool must say so plainly
    val books = tool("read")!!.actions.first { it.id == "books" }
    when (val se = runForm(tool("read")!!, books, mapOf("source" to "standardebooks", "query" to "alice"))) {
      is ToolResult.Failed -> if ("Patrons Circle" !in se.message) failures += "read/books standardebooks search: unclear message: ${se.message}"
      else -> println("NOTE read/books standardebooks search worked without membership")
    }
    println("network actions run: $ran")
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  @Test fun boardScreenCalls() {
    val made = expectOk("board/create", run("board", "create", mapOf("name" to "Ide konten"))) as Map<*, *>
    val path = made["path"] as String
    val list = expectOk("board/list", run("board", "list", emptyMap())) as List<*>
    assertTrue(list.any { (it as Map<*, *>)["path"] == path })
    // like the board screen: the scene comes back as JSON text
    val scene = Json.parse((expectOk("board/read", run("board", "read", mapOf("path" to path))) as Map<*, *>)["scene"] as String) as Map<*, *>
    val next = LinkedHashMap<String, Any?>(scene.mapKeys { it.key.toString() }).apply { put("elements", listOf(mapOf("type" to "freedraw", "id" to "a", "x" to 1, "y" to 2, "points" to listOf(listOf(0, 0), listOf(5, 5))))) }
    expectOk("board/save", run("board", "save", mapOf("path" to path, "contents" to Json.write(next))))
    val again = Json.parse((expectOk("board/read", run("board", "read", mapOf("path" to path))) as Map<*, *>)["scene"] as String) as Map<*, *>
    assertEquals(1, (again["elements"] as List<*>).size)
    val renamed = expectOk("board/rename", run("board", "rename", mapOf("path" to path, "name" to "Ide baru"))) as Map<*, *>
    val copy = expectOk("board/duplicate", run("board", "duplicate", mapOf("path" to renamed["path"]))) as Map<*, *>
    expectOk("board/delete", run("board", "delete", mapOf("path" to copy["path"])))
  }

  @Test fun flashcardScreenCalls() {
    val imported = expectOk("study/import", run("study", "import", mapOf("text" to "ibu kota Jepang - Tokyo\n2+2 ; 4\nbaris rusak"))) as Map<*, *>
    val cards = imported["cards"] as List<*>
    assertEquals(2, cards.size)
    assertEquals(1L, imported["skipped"])
    val due = expectOk("study/due", run("study", "due", mapOf("cards" to cards))) as List<*>
    assertEquals(2, due.size)
    val reviewed = expectOk("study/review", run("study", "review", mapOf("card" to cards[0], "grade" to 5L))) as Map<*, *>
    assertTrue("a good answer moves the card into the future: $reviewed", (reviewed["intervalDays"] as? Number ?: reviewed["interval_days"] as Number).toLong() >= 1)
    expectOk("study/quiz", run("study", "quiz", mapOf("cards" to cards, "count" to 2L)))
  }

  @Test fun transferOverSftp() = transferRound("sftp") { home ->
    val server = SshServer.setUpDefaultServer().apply {
      host = "127.0.0.1"
      port = 0
      keyPairProvider = SimpleGeneratorHostKeyProvider(File(root, "hostkey.ser").toPath())
      setPasswordAuthenticator { u, p, _ -> u == ToolSamples.USER && p == ToolSamples.PASSWORD }
      subsystemFactories = listOf(SftpSubsystemFactory())
      fileSystemFactory = VirtualFileSystemFactory(home.toPath())
    }
    server.start()
    server.port to { server.stop(true) }
  }

  @Test fun transferOverFtp() = transferRound("ftp") { home ->
    val port = ServerSocket(0).use { it.localPort }
    val factory = FtpServerFactory()
    factory.addListener("default", ListenerFactory().apply { this.port = port; serverAddress = "127.0.0.1" }.createListener())
    val users = PropertiesUserManagerFactory().apply { file = File(root, "ftp-users.properties").apply { createNewFile() } }.createUserManager()
    users.save(BaseUser().apply { name = ToolSamples.USER; password = ToolSamples.PASSWORD; homeDirectory = home.path; authorities = listOf(WritePermission()) })
    factory.userManager = users
    val server: FtpServer = factory.createServer()
    server.start()
    port to { server.stop() }
  }

  private fun transferRound(protocol: String, start: (File) -> Pair<Int, () -> Unit>) {
    val home = File(root, "server-$protocol").apply { mkdirs() }
    val (port, stop) = start(home)
    try {
      val t = tool("transfer")!!
      for (step in ToolSamples.TRANSFER_ORDER) {
        val a = t.actions.first { it.id == step.removeSuffix("_dir") }
        val data = expectOk("transfer/$step ($protocol)", runForm(t, a, ToolSamples.transferValues(step, protocol, port, files.upload)))
        when (step) {
          "upload" -> assertEquals(files.upload.readText(), File(home, "uji/" + files.upload.name).readText())
          "list" -> assertTrue("list shows the upload: $data", files.upload.name in Json.write(data))
          "download" -> assertEquals(files.upload.readText(), File((data as Map<*, *>)["path"] as String).readText())
          "rename" -> assertTrue(File(home, "uji/baru.txt").isFile)
          "remove" -> assertTrue(!File(home, "uji/baru.txt").exists())
          "remove_dir" -> assertTrue(!File(home, "uji").exists())
        }
      }
    } finally {
      stop()
    }
  }
}
