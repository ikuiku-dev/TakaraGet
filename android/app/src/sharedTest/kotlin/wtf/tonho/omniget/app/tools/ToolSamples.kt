package wtf.tonho.omniget.app.tools

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 Sample inputs for every action on the Tools page. The same table drives the JVM test (the real Rust core built for
 the computer, see ToolActionsTest) and the phone test (the core inside the APK, see ToolsOnDeviceTest), so both
 check exactly what a person gets after filling the form and pressing Run.
 */
object ToolSamples {
  class SampleFiles(val png: File, val pngCopy: File, val lottie: File, val upload: File) {
    /** two one-page PDFs made by the pdf tool itself (set by [prepare]) */
    lateinit var pdf: String
    lateinit var pdf2: String
  }

  /** actions that reach a web service (run only when network tests are switched on) */
  val NETWORK = setOf(
    "cite/doi", "research/search", "research/call", "research/usage", "read/books", "read/opds",
    "fonts/list", "fonts/details", "icons/search", "icons/icons", "icons/collections",
    "components/list", "components/item", "api/send", "scrape/fetch", "scrape/select",
    "league/champion", "league/champions",
  )

  /** need the user's own Scrape Creators key (TAKARAGET_RESEARCH_KEY); skipped without one */
  val NEEDS_KEY = setOf("research/search", "research/call", "research/usage")

  /** the web services each network action talks to (what a firewall has to let through) */
  val HOSTS: Map<String, List<String>> = mapOf(
    "cite/doi" to listOf("doi.org", "api.crossref.org"),
    "read/books" to listOf("gutendex.com", "openlibrary.org", "standardebooks.org"),
    "read/opds" to listOf("www.gutenberg.org"),
    "fonts/list" to listOf("api.fontsource.org"), "fonts/details" to listOf("api.fontsource.org"),
    "icons/search" to listOf("api.iconify.design"), "icons/icons" to listOf("api.iconify.design"), "icons/collections" to listOf("api.iconify.design"),
    "components/list" to listOf("ui.shadcn.com"), "components/item" to listOf("ui.shadcn.com"),
    "api/send" to listOf("api.crossref.org"),
    "scrape/fetch" to listOf("www.gutenberg.org"), "scrape/select" to listOf("www.gutenberg.org"),
    "league/champion" to listOf("ddragon.leagueoflegends.com"), "league/champions" to listOf("ddragon.leagueoflegends.com"),
    "research/*" to listOf("api.scrapecreators.com"),
  )

  /** writes the sample pictures and files into [dir] */
  fun files(dir: File): SampleFiles {
    dir.mkdirs()
    // white picture with a red square: cutout removes the white, palette finds two colors
    val png = File(dir, "kotak-merah.png").apply { writeBytes(png(64, 64) { x, y -> if (x in 16..47 && y in 16..47) 0xE53935 else 0xFFFFFF }) }
    val copy = File(dir, "kotak-merah-salinan.png").apply { writeBytes(png.readBytes()) }
    val lottie = File(dir, "animasi.json").apply {
      writeText("""{"v":"5.7.0","nm":"Uji","fr":30,"ip":0,"op":60,"w":100,"h":100,"layers":[],"assets":[]}""")
    }
    val upload = File(dir, "catatan.txt").apply { writeText("Halo dari TakaraGet\n") }
    return SampleFiles(png, copy, lottie, upload)
  }

  /** makes the sample PDFs with the pdf tool (they are inputs of merge, pages, compress and inspect) */
  fun prepare(files: SampleFiles, run: (String, String, Map<String, Any?>) -> ToolResult) {
    fun pdf(): String {
      val r = run("pdf", "images", mapOf("paths" to listOf(files.png.path), "size" to "a4"))
      check(r is ToolResult.Ok) { "pdf/images for the samples failed: $r" }
      return ((r as ToolResult.Ok).data as Map<*, *>)["path"] as String
    }
    files.pdf = pdf()
    files.pdf2 = pdf()
  }

  /** what a person would type for [action] of [tool]; null = no sample (a test failure) */
  fun values(tool: String, action: String, f: SampleFiles): Map<String, String>? =
    // devtools utilities keep their fields under "args." (see util() in Catalog.kt)
    if (tool == "devtools") raw(tool, action, f)?.mapKeys { "args." + it.key } else raw(tool, action, f)

  private fun raw(tool: String, action: String, f: SampleFiles): Map<String, String>? = when ("$tool/$action") {
    "cite/doi" -> mapOf("doi" to "10.1038/nature14539")
    "cite/manual" -> mapOf(
      "kind" to "article", "title" to "Deep learning", "authors" to "LeCun, Yann\nBengio, Yoshua\nHinton, Geoffrey",
      "year" to "2015", "container" to "Nature", "volume" to "521", "issue" to "7553", "pages" to "436-444",
    )
    "table/describe" -> mapOf("text" to SCORES)
    "table/filter" -> mapOf("text" to SCORES, "column" to "nilai", "op" to ">", "value" to "80")
    "table/sort" -> mapOf("text" to SCORES, "column" to "nilai", "desc" to "true")
    "table/group" -> mapOf("text" to "kelas,nilai\nA,90\nA,80\nB,70", "column" to "kelas", "value" to "nilai")
    "table/histogram" -> mapOf("text" to SCORES, "column" to "nilai", "bins" to "3")
    "text/analyze" -> mapOf("text" to "Belajar itu seru #kuliah. Ayo belajar bersama!")
    "text/case" -> mapOf("text" to "halo dunia kampus", "style" to "title")
    "research/search" -> mapOf("platform" to "tiktok", "query" to "kuliah")
    "research/call" -> mapOf("endpoint" to "/v1/tiktok/profile", "params" to "{\"handle\": \"nasa\"}")
    "research/platforms", "research/key_status", "research/usage", "research/key_clear" -> emptyMap()
    "research/key_set" -> mapOf("key" to "kunci-uji-bukan-asli")
    "converter/data" -> mapOf("input" to "{\"b\":1,\"a\":[1,2]}", "from" to "json", "to" to "yaml")
    "pdf/images" -> mapOf("paths" to f.png.path, "size" to "a4")
    "pdf/merge" -> mapOf("sources" to f.pdf + "\n" + f.pdf2)
    "pdf/pages" -> mapOf("path" to f.pdf, "ranges" to "1", "rotate" to "90")
    "pdf/compress" -> mapOf("path" to f.pdf)
    "pdf/inspect" -> mapOf("path" to f.pdf)
    "cutout/cut" -> mapOf("path" to f.png.path)
    "qr/link" -> mapOf("text" to "https://github.com/ikuiku-dev")
    "qr/wifi" -> mapOf("ssid" to "Kos Melati", "password" to "rahasia123")
    "qr/contact" -> mapOf("name" to "Ayu Lestari", "phone" to "+62 812 0000 0000", "email" to "ayu@example.com")
    "music/lyrics" -> mapOf("text" to "[00:01.00]satu\n[00:03.00]dua\n[00:05.00]tiga")
    "video/m3u" -> mapOf("text" to "#EXTM3U\n#EXTINF:-1 group-title=\"Berita\",Satu\nhttp://contoh.test/1.m3u8")
    "video/subtitles" -> mapOf("text" to "1\n00:00:01,000 --> 00:00:02,000\nHalo\n", "offsetMs" to "500")
    "read/books" -> mapOf("source" to "gutendex", "query" to "alice")
    "read/opds" -> mapOf("url" to "https://www.gutenberg.org/ebooks/search.opds/?query=alice")
    "photos/duplicates" -> mapOf("paths" to f.png.path + "\n" + f.pngCopy.path)
    "branding/kit" -> mapOf("name" to "Toko Ayu", "tagline" to "Jajanan rumahan")
    "palette/scale", "palette/contrast", "palette/gradient", "palette/inspect", "palette/from_oklch" -> emptyMap()
    "palette/extract" -> mapOf("path" to f.png.path, "count" to "2")
    "fonts/list" -> mapOf("query" to "Inter", "limit" to "5")
    "fonts/details" -> mapOf("id" to "inter")
    "icons/search" -> mapOf("query" to "home", "limit" to "5")
    "icons/icons" -> mapOf("prefix" to "mdi", "names" to "home, account")
    "icons/collections" -> emptyMap()
    "motion/lottie" -> mapOf("path" to f.lottie.path)
    "motion/timeline" -> mapOf("json" to "{\"version\":1,\"name\":\"Uji\",\"duration\":1000,\"tracks\":{}}")
    "components/list" -> emptyMap()
    "components/item" -> mapOf("name" to "button")
    "devtools/json_format" -> mapOf("text" to "{\"a\":1,\"b\":[1,2]}")
    "devtools/json_minify" -> mapOf("text" to "{ \"a\" : 1 }")
    "devtools/json_query" -> mapOf("text" to "{\"items\":[{\"name\":\"buku\"}]}", "query" to "items[0].name")
    "devtools/jwt_decode" -> mapOf("text" to "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjMifQ.c2ln")
    "devtools/base64_encode" -> mapOf("text" to "halo")
    "devtools/base64_decode" -> mapOf("text" to "aGFsbw==")
    "devtools/url_encode" -> mapOf("text" to "a b&c")
    "devtools/url_decode" -> mapOf("text" to "a%20b%26c")
    "devtools/hash" -> mapOf("text" to "halo", "algorithm" to "sha256")
    "devtools/regex_test" -> mapOf("pattern" to "\\d+", "text" to "kamar 12 dan 34")
    "devtools/text_diff" -> mapOf("text" to "a\nb\nc", "other" to "a\nx\nc")
    "devtools/timestamp" -> mapOf("value" to "1766000000")
    "devtools/uuid" -> emptyMap()
    "api/send" -> mapOf("method" to "GET", "url" to "https://api.crossref.org/works?rows=1", "headers" to "Accept: application/json")
    "scrape/fetch" -> mapOf("url" to "https://www.gutenberg.org/ebooks/11", "format" to "text")
    "scrape/select" -> mapOf("url" to "https://www.gutenberg.org/ebooks/11", "selector" to "h1")
    "washmybelly/scan" -> mapOf("path" to "@files", "oldDays" to "180")
    "league/champion" -> mapOf("id" to "Ahri")
    "league/champions" -> mapOf("locale" to "id_ID")
    else -> null
  }

  /** extra network cases for choices the defaults don't reach */
  fun networkExtras(): List<Triple<String, String, Map<String, String>>> = listOf(
    Triple("read", "books", mapOf("source" to "openlibrary", "query" to "alice")),
    // Standard Ebooks: only its New Releases feed is open to everyone, so search is left empty
    Triple("read", "books", mapOf("source" to "standardebooks", "query" to "")),
  )

  /** the transfer form filled for a test server */
  fun transferValues(action: String, protocol: String, port: Int, file: File): Map<String, String> {
    val conn = mapOf("connection.protocol" to protocol, "connection.host" to "127.0.0.1", "connection.port" to port.toString(), "connection.user" to USER, "connection.password" to PASSWORD)
    return conn + when (action) {
      "list" -> mapOf("path" to "/uji")
      "mkdir" -> mapOf("path" to "/uji")
      "upload" -> mapOf("local" to file.path, "remote" to "/uji")
      "download" -> mapOf("path" to "/uji/" + file.name)
      "rename" -> mapOf("from" to "/uji/" + file.name, "to" to "/uji/baru.txt")
      "remove" -> mapOf("path" to "/uji/baru.txt")
      "remove_dir" -> mapOf("path" to "/uji", "dir" to "true")
      else -> error(action)
    }
  }

  /** the order a person would use them: make a folder, upload, look, download, rename, delete the file, delete the folder */
  val TRANSFER_ORDER = listOf("mkdir", "upload", "list", "download", "rename", "remove", "remove_dir")
  const val USER = "uji"
  const val PASSWORD = "rahasia-uji"

  /** a quick look at the result so a run that "succeeds" with nothing useful still fails */
  fun problem(key: String, data: Any?): String? {
    val text = Json.write(data)
    fun need(cond: Boolean, what: String) = if (cond) null else "$what — got ${text.take(300)}"
    return when (key) {
      "converter/data" -> need("a:" in text, "YAML output")
      "cite/doi" -> need("Deep learning" in text || "deep learning" in text.lowercase(), "the paper's title")
      "cite/manual" -> need("LeCun" in text, "the formatted citation")
      "table/filter" -> need("Ayu" in text && "Bima" !in text, "only rows above 80")
      "text/case" -> need("Halo Dunia Kampus" in text, "Title Case")
      "devtools/base64_encode" -> need("aGFsbw==" in text, "base64 of halo")
      "devtools/base64_decode" -> need("halo" in text, "decoded text")
      "devtools/hash" -> need("e2f5e3a" in text || text.length > 40, "a hash")
      "devtools/json_query" -> need("buku" in text, "the queried value")
      "qr/link", "qr/wifi", "qr/contact" -> need("rows" in text, "QR rows")
      "music/lyrics" -> need("dua" in text, "the lyric lines")
      "palette/extract" -> need("#" in text, "colors")
      "photos/duplicates" -> need("kotak-merah" in text, "the duplicate group")
      "fonts/list", "fonts/details" -> need("nter" in text, "Inter")
      "icons/search", "icons/icons" -> need("home" in text, "the home icon")
      "components/item" -> need("button" in text.lowercase(), "the button component")
      "league/champion" -> need("Ahri" in text, "Ahri")
      "read/books", "read/opds" -> need("lice" in text, "a book about Alice")
      "scrape/fetch", "scrape/select" -> need("Alice" in text, "the page text")
      "api/send" -> need("200" in text, "status 200")
      else -> if (data == null) "no data" else null
    }
  }

  private const val SCORES = "nama,nilai\nAyu,90\nBima,75\nCitra,82"

  /** a small RGB PNG, written by hand so it works the same on the JVM and on the phone */
  fun png(w: Int, h: Int, color: (Int, Int) -> Int): ByteArray {
    val raw = ByteArrayOutputStream()
    for (y in 0 until h) {
      raw.write(0)
      for (x in 0 until w) { val c = color(x, y); raw.write(c shr 16 and 255); raw.write(c shr 8 and 255); raw.write(c and 255) }
    }
    val deflater = Deflater().apply { setInput(raw.toByteArray()); finish() }
    val z = ByteArrayOutputStream()
    val buf = ByteArray(4096)
    while (!deflater.finished()) z.write(buf, 0, deflater.deflate(buf))
    val out = ByteArrayOutputStream()
    out.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10))
    fun chunk(type: String, data: ByteArray) {
      val d = DataOutputStream(out)
      d.writeInt(data.size)
      val t = type.toByteArray()
      d.write(t); d.write(data)
      d.writeInt(CRC32().apply { update(t); update(data) }.value.toInt())
    }
    val ihdr = ByteArrayOutputStream().also { DataOutputStream(it).apply { writeInt(w); writeInt(h); write(byteArrayOf(8, 2, 0, 0, 0)) } }.toByteArray()
    chunk("IHDR", ihdr)
    chunk("IDAT", z.toByteArray())
    chunk("IEND", ByteArray(0))
    return out.toByteArray()
  }
}
