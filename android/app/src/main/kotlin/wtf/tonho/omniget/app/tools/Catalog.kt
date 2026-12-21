package wtf.tonho.omniget.app.tools

import androidx.annotation.StringRes
import wtf.tonho.omniget.app.R
import wtf.tonho.omniget.glass.icons.Sym

// The Tools page: every desktop tool except "repo to prompt" (pack), plus the phone-only ones for students, creators
// and analysts. A tool is one or more of: Rust actions (run through MobileCore.toolRun), a native screen, a web app
// in an in-app browser, or a jump to the Library tab. Pure data, unit-tested in ToolCatalogTest.

enum class Group(@StringRes val label: Int) {
  Study(R.string.tg_study),
  Create(R.string.tg_create),
  Media(R.string.tg_media),
  Design(R.string.tg_design),
  Social(R.string.tg_social),
  Dev(R.string.tg_dev),
  System(R.string.tg_system),
  Games(R.string.tg_games),
}

enum class FieldType { Text, Multiline, Number, Toggle, Choice, File, Files, Color, Secret }

/** One choice of a [FieldType.Choice] field: the value sent to Rust and its label (null = show the value as is) */
data class Option(val value: String, @StringRes val label: Int? = null)

data class Field(
  /** JSON key; dots make nested objects ("connection.host") */
  val key: String,
  @StringRes val label: Int,
  val type: FieldType = FieldType.Text,
  val default: String = "",
  val options: List<Option> = emptyList(),
  /** MIME types for file fields */
  val mime: List<String> = listOf("*/*"),
  val required: Boolean = false,
  /** placeholder text shown when empty (not translated: examples like 10.1038/…) */
  val hint: String = "",
)

data class Action(
  val id: String,
  @StringRes val label: Int,
  val tool: String,
  val op: String,
  val fields: List<Field> = emptyList(),
  /** fixed arguments sent with every run */
  val fixed: Map<String, Any?> = emptyMap(),
  /** turns the typed values into arguments when plain fields are not enough (headers, authors) */
  val build: ((Map<String, String>) -> Map<String, Any?>)? = null,
)

enum class Native { AudioPlayer, VideoPlayer, Capture, Studio, Dictation, Board, Flashcards, Focus, Cleaner }

data class Tool(
  val id: String,
  @StringRes val title: Int,
  @StringRes val desc: Int,
  val group: Group,
  val icon: String,
  val actions: List<Action> = emptyList(),
  val native: Native? = null,
  /** a web app opened in the in-app browser; "" = a browser with an address bar */
  val web: String? = null,
  /** some sites only offer their web app to desktop browsers */
  val desktopSite: Boolean = false,
  val library: Boolean = false,
  /** true for the tools that are new on the phone (not in the desktop app) */
  val new: Boolean = false,
)

private fun f(key: String, label: Int, type: FieldType = FieldType.Text, default: String = "", required: Boolean = false, hint: String = "", vararg options: Option) =
  Field(key, label, type, default, options.toList(), required = required, hint = hint)

private fun file(key: String, label: Int, vararg mime: String) = Field(key, label, FieldType.File, mime = mime.toList().ifEmpty { listOf("*/*") }, required = true)
private fun files(key: String, label: Int, vararg mime: String) = Field(key, label, FieldType.Files, mime = mime.toList().ifEmpty { listOf("*/*") }, required = true)
private fun choice(key: String, label: Int, default: String, vararg options: Option) = Field(key, label, FieldType.Choice, default, options.toList())
private fun text(key: String = "text", label: Int = R.string.tf_text, required: Boolean = true, hint: String = "") = Field(key, label, FieldType.Multiline, required = required, hint = hint)
private fun o(v: String, label: Int? = null) = Option(v, label)

/** devtools utilities: every one is the "util" op with the inner op and its arguments under "args" */
private fun util(id: String, label: Int, vararg fields: Field) =
  Action(id, label, "devtools", "util", fields.map { it.copy(key = "args." + it.key) }, fixed = mapOf("op" to id))

private val DATA_FORMATS = listOf("json", "yaml", "toml", "xml", "csv", "tsv", "plist", "ini", "env", "query").map { o(it) }.toTypedArray()

private val CONNECTION = listOf(
  choice("connection.protocol", R.string.tf_protocol, "sftp", o("sftp"), o("ftp"), o("ftps")),
  f("connection.host", R.string.tf_host, required = true, hint = "192.168.1.10"),
  f("connection.port", R.string.tf_port, FieldType.Number),
  f("connection.user", R.string.tf_user),
  f("connection.password", R.string.tf_password, FieldType.Secret),
)

/** "Name: value" lines → a header map (blank and malformed lines are skipped) */
fun headerLines(text: String): Map<String, String> = text.lines().mapNotNull { line ->
  val i = line.indexOf(':')
  if (i <= 0) null else line.substring(0, i).trim().takeIf { it.isNotEmpty() }?.let { it to line.substring(i + 1).trim() }
}.toMap(LinkedHashMap())

/** one author per line, "Family, Given" or "Given Family" → [family, given] pairs as cite expects */
fun authorLines(text: String): List<List<String>> = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
  if (',' in line) line.split(',', limit = 2).map { it.trim() }
  else line.substringAfterLast(' ', line).let { family -> listOf(family, line.removeSuffix(family).trim()) }
}

val TOOLS: List<Tool> = listOf(
  // Study
  Tool("study", R.string.t_study, R.string.t_study_d, Group.Study, Sym.squareStack, native = Native.Flashcards, new = true),
  Tool(
    "cite", R.string.t_cite, R.string.t_cite_d, Group.Study, Sym.docText, new = true,
    actions = listOf(
      Action("doi", R.string.a_cite_doi, "cite", "doi", listOf(f("doi", R.string.tf_doi, required = true, hint = "10.1038/nature14539"))),
      Action(
        "manual", R.string.a_cite_manual, "cite", "format",
        listOf(
          choice("kind", R.string.tf_kind, "article", o("article", R.string.o_article), o("book", R.string.o_book), o("web", R.string.o_web)),
          f("title", R.string.tf_title, required = true),
          text("authors", R.string.tf_authors, required = false, hint = "Ando, Zenryu"),
          f("year", R.string.tf_year, FieldType.Number),
          f("container", R.string.tf_container),
          f("publisher", R.string.tf_publisher),
          f("volume", R.string.tf_volume), f("issue", R.string.tf_issue), f("pages", R.string.tf_pages),
          f("url", R.string.tf_url), f("accessed", R.string.tf_accessed, hint = "2026-12-17"),
        ),
        build = { v ->
          val work = LinkedHashMap<String, Any?>()
          for (k in listOf("kind", "title", "container", "publisher", "volume", "issue", "pages", "url", "accessed")) work[k] = v[k].orEmpty().trim()
          work["year"] = v["year"]?.trim()?.toIntOrNull()
          work["authors"] = authorLines(v["authors"].orEmpty())
          mapOf("work" to work)
        },
      ),
    ),
  ),
  Tool(
    "table", R.string.t_table, R.string.t_table_d, Group.Study, Sym.squareStack, new = true,
    actions = listOf(
      Action("describe", R.string.a_table_describe, "table", "describe", listOf(text(hint = "name,score\nAyu,90"), f("header", R.string.tf_header, FieldType.Toggle, "true"))),
      Action("filter", R.string.a_table_filter, "table", "filter", listOf(
        text(), f("column", R.string.tf_column, required = true),
        choice("op", R.string.tf_condition, "=", o("="), o("!="), o(">"), o(">="), o("<"), o("<="), o("contains", R.string.o_contains), o("starts", R.string.o_starts), o("empty", R.string.o_empty), o("notempty", R.string.o_notempty)),
        f("value", R.string.tf_value), f("header", R.string.tf_header, FieldType.Toggle, "true"),
      )),
      Action("sort", R.string.a_table_sort, "table", "sort", listOf(text(), f("column", R.string.tf_column, required = true), f("desc", R.string.tf_desc, FieldType.Toggle), f("header", R.string.tf_header, FieldType.Toggle, "true"))),
      Action("group", R.string.a_table_group, "table", "group", listOf(text(), f("column", R.string.tf_column, required = true), f("value", R.string.tf_sum_column), f("header", R.string.tf_header, FieldType.Toggle, "true"))),
      Action("histogram", R.string.a_table_histogram, "table", "histogram", listOf(text(), f("column", R.string.tf_column, required = true), f("bins", R.string.tf_bins, FieldType.Number, "10"), f("header", R.string.tf_header, FieldType.Toggle, "true"))),
    ),
  ),
  Tool(
    "text", R.string.t_text, R.string.t_text_d, Group.Study, Sym.keyboard, new = true,
    actions = listOf(
      Action("analyze", R.string.a_text_analyze, "text", "analyze", listOf(text(), f("wpm", R.string.tf_wpm, FieldType.Number, "200"))),
      Action("case", R.string.a_text_case, "text", "case", listOf(
        text(),
        choice("style", R.string.tf_style, "title", o("upper", R.string.o_upper), o("lower", R.string.o_lower), o("title", R.string.o_titlecase), o("sentence", R.string.o_sentence), o("slug"), o("snake"), o("camel"), o("hashtag")),
      )),
    ),
  ),
  Tool("focus", R.string.t_focus, R.string.t_focus_d, Group.Study, Sym.clock, native = Native.Focus, new = true),
  Tool(
    "research", R.string.t_research, R.string.t_research_d, Group.Study, Sym.magnifyingglass,
    actions = listOf(
      Action("search", R.string.a_research_search, "research", "search", listOf(f("platform", R.string.tf_platform, hint = "tiktok"), f("query", R.string.tf_query))),
      Action("call", R.string.a_research_call, "research", "call", listOf(f("endpoint", R.string.tf_endpoint, required = true, hint = "/v1/tiktok/profile"), text("params", R.string.tf_params_json, required = false, hint = "{\"handle\": \"nasa\"}")),
        build = { v -> mapOf("endpoint" to v["endpoint"].orEmpty().trim(), "params" to (v["params"].orEmpty().trim().ifEmpty { "{}" }.let { runCatching { Json.parse(it) }.getOrElse { _ -> emptyMap<String, Any?>() } })) }),
      Action("platforms", R.string.a_research_platforms, "research", "platforms"),
      Action("key_set", R.string.a_research_key, "research", "key_set", listOf(f("key", R.string.tf_api_key, FieldType.Secret, required = true))),
      Action("key_status", R.string.a_research_status, "research", "key_status"),
      Action("usage", R.string.a_research_usage, "research", "usage"),
      Action("key_clear", R.string.a_research_clear, "research", "key_clear"),
    ),
  ),
  // Create
  Tool(
    "converter", R.string.t_converter, R.string.t_converter_d, Group.Create, Sym.arrowClockwise,
    actions = listOf(
      Action("data", R.string.a_convert_data, "converter", "data", listOf(
        text("input", R.string.tf_input), Field("from", R.string.tf_from, FieldType.Choice, "json", DATA_FORMATS.toList()),
        Field("to", R.string.tf_to, FieldType.Choice, "yaml", DATA_FORMATS.toList()), f("pretty", R.string.tf_pretty, FieldType.Toggle, "true"), f("sortKeys", R.string.tf_sort_keys, FieldType.Toggle),
      )),
    ),
  ),
  Tool(
    "pdf", R.string.t_pdf, R.string.t_pdf_d, Group.Create, Sym.docText,
    actions = listOf(
      Action("images", R.string.a_pdf_images, "pdf", "images", listOf(files("paths", R.string.tf_images, "image/*"), choice("size", R.string.tf_page_size, "fit", o("fit", R.string.o_fit), o("a4"), o("letter")), f("margin", R.string.tf_margin, FieldType.Toggle))),
      Action("merge", R.string.a_pdf_merge, "pdf", "merge", listOf(files("sources", R.string.tf_pdfs, "application/pdf"))),
      Action("pages", R.string.a_pdf_pages, "pdf", "pages", listOf(file("path", R.string.tf_pdf, "application/pdf"), f("ranges", R.string.tf_ranges, required = true, hint = "1-3, 5"), choice("rotate", R.string.tf_rotate, "0", o("0"), o("90"), o("180"), o("270")))),
      Action("compress", R.string.a_pdf_compress, "pdf", "compress", listOf(file("path", R.string.tf_pdf, "application/pdf"), choice("preset", R.string.tf_preset, "balanced", o("light", R.string.o_light), o("balanced", R.string.o_balanced), o("strong", R.string.o_strong)))),
      Action("inspect", R.string.a_pdf_inspect, "pdf", "inspect", listOf(file("path", R.string.tf_pdf, "application/pdf"))),
    ),
  ),
  Tool(
    "cutout", R.string.t_cutout, R.string.t_cutout_d, Group.Create, Sym.photo,
    actions = listOf(
      Action("cut", R.string.a_cutout, "cutout", "cut", listOf(
        file("path", R.string.tf_image, "image/*"), f("tolerance", R.string.tf_tolerance, FieldType.Number, "12"), f("background", R.string.tf_background, FieldType.Color),
        f("everywhere", R.string.tf_everywhere, FieldType.Toggle), f("trim", R.string.tf_trim, FieldType.Toggle, "true"),
      )),
    ),
  ),
  Tool("capture", R.string.t_capture, R.string.t_capture_d, Group.Create, Sym.video, native = Native.Capture),
  Tool("studio", R.string.t_studio, R.string.t_studio_d, Group.Create, Sym.film, native = Native.Studio),
  Tool("dictation", R.string.t_dictation, R.string.t_dictation_d, Group.Create, Sym.waveform, native = Native.Dictation),
  Tool(
    "qr", R.string.t_qr, R.string.t_qr_d, Group.Create, Sym.qrcodeViewfinder, new = true,
    actions = listOf(
      Action("link", R.string.a_qr_text, "qr", "make", listOf(text(hint = "https://…")), fixed = mapOf("kind" to "text")),
      Action("wifi", R.string.a_qr_wifi, "qr", "make", listOf(f("ssid", R.string.tf_ssid, required = true), f("password", R.string.tf_password, FieldType.Secret), choice("security", R.string.tf_security, "WPA", o("WPA"), o("WEP"), o("nopass", R.string.o_open)), f("hidden", R.string.tf_hidden, FieldType.Toggle)), fixed = mapOf("kind" to "wifi")),
      Action("contact", R.string.a_qr_contact, "qr", "make", listOf(f("name", R.string.tf_name, required = true), f("phone", R.string.tf_phone), f("email", R.string.tf_email), f("org", R.string.tf_org)), fixed = mapOf("kind" to "contact")),
    ),
  ),
  // Media
  Tool(
    "music", R.string.t_music, R.string.t_music_d, Group.Media, Sym.musicNote, native = Native.AudioPlayer,
    actions = listOf(Action("lyrics", R.string.a_music_lyrics, "music", "lyrics", listOf(text(hint = "[00:12.00] …")))),
  ),
  Tool(
    "video", R.string.t_video, R.string.t_video_d, Group.Media, Sym.film, native = Native.VideoPlayer,
    actions = listOf(
      Action("m3u", R.string.a_video_m3u, "video", "m3u", listOf(f("url", R.string.tf_url, hint = "https://…/list.m3u"), text(required = false))),
      Action("subtitles", R.string.a_video_subs, "video", "subtitles", listOf(text(hint = "1\n00:00:01,000 --> 00:00:02,000\n…"), f("offsetMs", R.string.tf_offset_ms, FieldType.Number, "0"))),
    ),
  ),
  Tool("tube", R.string.t_tube, R.string.t_tube_d, Group.Media, Sym.playFill, web = "https://m.youtube.com/"),
  Tool(
    "read", R.string.t_read, R.string.t_read_d, Group.Media, Sym.docText,
    actions = listOf(
      Action("books", R.string.a_read_books, "read", "books", listOf(choice("source", R.string.tf_source, "gutendex", o("gutendex", R.string.o_gutenberg), o("openlibrary", R.string.o_openlibrary), o("standardebooks", R.string.o_standardebooks)), f("query", R.string.tf_query), f("language", R.string.tf_language, hint = "en"))),
      Action("opds", R.string.a_read_opds, "read", "opds", listOf(f("url", R.string.tf_url, required = true, hint = "https://…/opds"))),
    ),
  ),
  Tool("gallery", R.string.t_gallery, R.string.t_gallery_d, Group.Media, Sym.photoOnRectangleAngled, library = true),
  Tool(
    "photos", R.string.t_photos, R.string.t_photos_d, Group.Media, Sym.photo,
    actions = listOf(Action("duplicates", R.string.a_photos_dups, "photos", "duplicates", listOf(files("paths", R.string.tf_images, "image/*"), f("distance", R.string.tf_distance, FieldType.Number, "10")))),
  ),
  // Design
  Tool(
    "branding", R.string.t_branding, R.string.t_branding_d, Group.Design, Sym.tag,
    actions = listOf(Action("kit", R.string.a_branding_kit, "branding", "kit", listOf(
      f("name", R.string.tf_name, required = true), f("color", R.string.tf_main_color, FieldType.Color, "#3366ff"), f("accent", R.string.tf_accent, FieldType.Color),
      f("heading", R.string.tf_heading_font, hint = "Geist"), f("body", R.string.tf_body_font, hint = "Inter"), f("voice", R.string.tf_voice, hint = "warm, honest"), f("tagline", R.string.tf_tagline),
    ))),
  ),
  Tool(
    "palette", R.string.t_palette, R.string.t_palette_d, Group.Design, Sym.squareStack,
    actions = listOf(
      Action("scale", R.string.a_palette_scale, "palette", "scale", listOf(f("color", R.string.tf_color, FieldType.Color, "#3366ff"), f("name", R.string.tf_name, hint = "brand"))),
      Action("contrast", R.string.a_palette_contrast, "palette", "contrast", listOf(f("fg", R.string.tf_text_color, FieldType.Color, "#111111"), f("bg", R.string.tf_bg_color, FieldType.Color, "#ffffff"))),
      Action("gradient", R.string.a_palette_gradient, "palette", "gradient", listOf(f("from", R.string.tf_from, FieldType.Color, "#ff5f6d"), f("to", R.string.tf_to, FieldType.Color, "#3366ff"), f("stops", R.string.tf_stops, FieldType.Number, "5"), f("angle", R.string.tf_angle, FieldType.Number, "90"))),
      Action("inspect", R.string.a_palette_inspect, "palette", "inspect", listOf(f("color", R.string.tf_color, FieldType.Color, "#3366ff"))),
      Action("from_oklch", R.string.a_palette_oklch, "palette", "from_oklch", listOf(f("l", R.string.tf_lightness, FieldType.Number, "0.6"), f("c", R.string.tf_chroma, FieldType.Number, "0.15"), f("h", R.string.tf_hue, FieldType.Number, "250"))),
      Action("extract", R.string.a_palette_extract, "palette", "extract", listOf(file("path", R.string.tf_image, "image/*"), f("count", R.string.tf_count, FieldType.Number, "6"))),
    ),
  ),
  Tool(
    "fonts", R.string.t_fonts, R.string.t_fonts_d, Group.Design, Sym.keyboard,
    actions = listOf(
      Action("list", R.string.a_fonts_list, "fonts", "list", listOf(f("query", R.string.tf_query, hint = "Inter"), f("limit", R.string.tf_limit, FieldType.Number, "50"))),
      Action("details", R.string.a_fonts_details, "fonts", "details", listOf(f("id", R.string.tf_font_id, required = true, hint = "inter"))),
    ),
  ),
  Tool(
    "icons", R.string.t_icons, R.string.t_icons_d, Group.Design, Sym.photo,
    actions = listOf(
      Action("search", R.string.a_icons_search, "icons", "search", listOf(f("query", R.string.tf_query, required = true, hint = "home"), f("limit", R.string.tf_limit, FieldType.Number, "48"))),
      Action("icons", R.string.a_icons_svg, "icons", "icons", listOf(f("prefix", R.string.tf_icon_set, required = true, hint = "mdi"), f("names", R.string.tf_icon_names, required = true, hint = "home, account")),
        build = { v -> mapOf("prefix" to v["prefix"].orEmpty().trim(), "names" to v["names"].orEmpty().split(',', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }) }),
      Action("collections", R.string.a_icons_sets, "icons", "collections"),
    ),
  ),
  Tool(
    "motion", R.string.t_motion, R.string.t_motion_d, Group.Design, Sym.playFill,
    actions = listOf(
      Action("lottie", R.string.a_motion_lottie, "motion", "lottie", listOf(file("path", R.string.tf_lottie, "application/json", "application/zip", "*/*"))),
      Action("timeline", R.string.a_motion_timeline, "motion", "timeline", listOf(text("json", R.string.tf_timeline_json))),
    ),
  ),
  Tool("board", R.string.t_board, R.string.t_board_d, Group.Design, Sym.squareAndArrowUp, native = Native.Board),
  Tool(
    "components", R.string.t_components, R.string.t_components_d, Group.Design, Sym.chevronLeftForwardslashChevronRight,
    actions = listOf(
      Action("list", R.string.a_components_list, "components", "list", listOf(choice("type", R.string.tf_type, "registry:ui", o("registry:ui"), o("registry:block"), o("registry:hook"), o("registry:lib")))),
      Action("item", R.string.a_components_item, "components", "item", listOf(f("name", R.string.tf_name, required = true, hint = "button"), f("style", R.string.tf_style, hint = "new-york-v4"))),
    ),
  ),
  // Social: the sites' own web apps in the in-app browser, with "Download this" handing the page to OmniGet
  Tool("phonechat", R.string.t_phonechat, R.string.t_phonechat_d, Group.Social, Sym.paperplane, web = "https://web.whatsapp.com/", desktopSite = true),
  Tool("guildchat", R.string.t_guildchat, R.string.t_guildchat_d, Group.Social, Sym.paperplane, web = "https://discord.com/app", desktopSite = true),
  Tool("shortpost", R.string.t_shortpost, R.string.t_shortpost_d, Group.Social, Sym.globe, web = "https://x.com/"),
  Tool("photofeed", R.string.t_photofeed, R.string.t_photofeed_d, Group.Social, Sym.photo, web = "https://www.instagram.com/"),
  Tool("clipfeed", R.string.t_clipfeed, R.string.t_clipfeed_d, Group.Social, Sym.video, web = "https://www.tiktok.com/"),
  Tool("forums", R.string.t_forums, R.string.t_forums_d, Group.Social, Sym.globe, web = "https://www.reddit.com/"),
  Tool("pinboard", R.string.t_pinboard, R.string.t_pinboard_d, Group.Social, Sym.photoOnRectangleAngled, web = "https://www.pinterest.com/"),
  Tool("codehub", R.string.t_codehub, R.string.t_codehub_d, Group.Social, Sym.chevronLeftForwardslashChevronRight, web = "https://github.com/"),
  Tool("telegram", R.string.t_telegram, R.string.t_telegram_d, Group.Social, Sym.paperplane, web = "https://web.telegram.org/a/"),
  Tool("global", R.string.t_global, R.string.t_global_d, Group.Social, Sym.globe, web = ""),
  // Dev
  Tool(
    "devtools", R.string.t_devtools, R.string.t_devtools_d, Group.Dev, Sym.chevronLeftForwardslashChevronRight,
    actions = listOf(
      util("json_format", R.string.a_dev_json_format, text()),
      util("json_minify", R.string.a_dev_json_minify, text()),
      util("json_query", R.string.a_dev_json_query, text(), f("query", R.string.tf_query, required = true, hint = "items[0].name")),
      util("jwt_decode", R.string.a_dev_jwt, text()),
      util("base64_encode", R.string.a_dev_b64_enc, text()),
      util("base64_decode", R.string.a_dev_b64_dec, text()),
      util("url_encode", R.string.a_dev_url_enc, text()),
      util("url_decode", R.string.a_dev_url_dec, text()),
      util("hash", R.string.a_dev_hash, text(), choice("algorithm", R.string.tf_algorithm, "sha256", o("md5"), o("sha1"), o("sha256"), o("sha512"))),
      util("regex_test", R.string.a_dev_regex, f("pattern", R.string.tf_pattern, required = true, hint = "\\d+"), text()),
      util("text_diff", R.string.a_dev_diff, text(), text("other", R.string.tf_other_text)),
      util("timestamp", R.string.a_dev_time, f("value", R.string.tf_time_value, hint = "1766000000")),
      util("uuid", R.string.a_dev_uuid),
    ),
  ),
  Tool(
    "api", R.string.t_api, R.string.t_api_d, Group.Dev, Sym.paperplane,
    actions = listOf(Action("send", R.string.a_api_send, "api", "send", listOf(
      choice("method", R.string.tf_method, "GET", o("GET"), o("POST"), o("PUT"), o("PATCH"), o("DELETE"), o("HEAD")),
      f("url", R.string.tf_url, required = true, hint = "https://httpbin.org/get"),
      text("headers", R.string.tf_headers, required = false, hint = "Accept: application/json"), text("body", R.string.tf_body, required = false),
    ), build = { v ->
      mapOf("method" to v["method"].orEmpty().ifEmpty { "GET" }, "url" to v["url"].orEmpty().trim(), "headers" to headerLines(v["headers"].orEmpty()), "body" to v["body"]?.takeIf { it.isNotEmpty() })
    })),
  ),
  Tool(
    "scrape", R.string.t_scrape, R.string.t_scrape_d, Group.Dev, Sym.docText,
    actions = listOf(
      Action("fetch", R.string.a_scrape_fetch, "scrape", "fetch", listOf(f("url", R.string.tf_url, required = true, hint = "https://…"), choice("format", R.string.tf_format, "markdown", o("markdown"), o("text"), o("html")))),
      Action("select", R.string.a_scrape_select, "scrape", "select", listOf(f("url", R.string.tf_url, required = true), f("selector", R.string.tf_selector, required = true, hint = "h2 a"), f("attr", R.string.tf_attr, hint = "href"))),
    ),
  ),
  Tool(
    "transfer", R.string.t_transfer, R.string.t_transfer_d, Group.Dev, Sym.folder,
    actions = listOf(
      Action("list", R.string.a_transfer_list, "transfer", "list", CONNECTION + f("path", R.string.tf_remote_path, hint = "/")),
      Action("download", R.string.a_transfer_download, "transfer", "download", CONNECTION + f("path", R.string.tf_remote_file, required = true), fixed = mapOf("saveTo" to "@cache")),
      Action("upload", R.string.a_transfer_upload, "transfer", "upload", CONNECTION + listOf(file("local", R.string.tf_file), f("remote", R.string.tf_remote_folder, required = true, hint = "/upload"))),
      Action("mkdir", R.string.a_transfer_mkdir, "transfer", "mkdir", CONNECTION + f("path", R.string.tf_remote_path, required = true)),
      Action("rename", R.string.a_transfer_rename, "transfer", "rename", CONNECTION + listOf(f("from", R.string.tf_from, required = true), f("to", R.string.tf_to, required = true))),
      Action("remove", R.string.a_transfer_remove, "transfer", "remove", CONNECTION + listOf(f("path", R.string.tf_remote_path, required = true), f("dir", R.string.tf_is_folder, FieldType.Toggle))),
    ),
  ),
  // System
  Tool(
    "washmybelly", R.string.t_wash, R.string.t_wash_d, Group.System, Sym.trash, native = Native.Cleaner,
    actions = listOf(Action("scan", R.string.a_wash_scan, "washmybelly", "scan", listOf(
      choice("path", R.string.tf_where, "@files", o("@files", R.string.o_app_files), o("@cache", R.string.o_app_cache), o("@media", R.string.o_app_media)),
      f("oldDays", R.string.tf_old_days, FieldType.Number, "180"),
    ))),
  ),
  // Games
  Tool(
    "league", R.string.t_league, R.string.t_league_d, Group.Games, Sym.clock,
    actions = listOf(
      Action("champion", R.string.a_league_champion, "league", "champion", listOf(f("id", R.string.tf_champion, required = true, hint = "Ahri"), f("haste", R.string.tf_haste, FieldType.Number, "0"), f("locale", R.string.tf_locale, hint = "en_US"))),
      Action("champions", R.string.a_league_list, "league", "champions", listOf(f("locale", R.string.tf_locale, hint = "id_ID"))),
    ),
  ),
)

fun tool(id: String): Tool? = TOOLS.firstOrNull { it.id == id }

/** a field's typed value → the JSON value Rust expects (null = leave the key out) */
fun fieldValue(field: Field, raw: String): Any? = when (field.type) {
  FieldType.Toggle -> raw == "true"
  FieldType.Number -> raw.trim().takeIf { it.isNotEmpty() }?.let { t -> t.toLongOrNull() ?: t.replace(',', '.').toDoubleOrNull() }
  FieldType.Files -> raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
  else -> raw.takeIf { it.isNotEmpty() }
}

/** the fields still empty that must be filled before running */
fun missing(action: Action, values: Map<String, String>): List<Field> =
  action.fields.filter { it.required && values[it.key].isNullOrBlank() }

/**
 Typed values → the JSON arguments for MobileCore.toolRun. Fixed arguments first, then each field (dotted keys become
 nested objects; empty optional fields are left out so Rust uses its defaults), or the action's own [Action.build].
 */
fun buildArgs(action: Action, values: Map<String, String>): Map<String, Any?> {
  val out = LinkedHashMap<String, Any?>(action.fixed)
  val custom = action.build
  if (custom != null) {
    out.putAll(custom(values))
    return out
  }
  for (field in action.fields) {
    val v = fieldValue(field, values[field.key] ?: field.default) ?: continue
    val path = field.key.split('.')
    var node: MutableMap<String, Any?> = out
    for (part in path.dropLast(1)) {
      @Suppress("UNCHECKED_CAST")
      node = node.getOrPut(part) { LinkedHashMap<String, Any?>() } as MutableMap<String, Any?>
    }
    node[path.last()] = v
  }
  return out
}

/** "@files", "@cache", "@media" in an argument → this app's folders (resolved on the device, see ToolScreen) */
fun resolvePlaces(v: Any?, places: Map<String, String>): Any? = when (v) {
  is String -> places[v] ?: v
  is Map<*, *> -> v.entries.associateTo(LinkedHashMap()) { (k, x) -> k.toString() to resolvePlaces(x, places) }
  is List<*> -> v.map { resolvePlaces(it, places) }
  else -> v
}
