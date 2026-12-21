package wtf.tonho.omniget.app.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import wtf.tonho.omniget.app.R
import wtf.tonho.omniget.app.ui.parts.str
import wtf.tonho.omniget.glass.controls.GroupedDivider
import wtf.tonho.omniget.glass.controls.GroupedRow
import wtf.tonho.omniget.glass.controls.GroupedSection
import wtf.tonho.omniget.glass.controls.PrimaryButton
import wtf.tonho.omniget.glass.controls.Radius
import wtf.tonho.omniget.glass.controls.SecondaryButton
import wtf.tonho.omniget.glass.icons.Icon
import wtf.tonho.omniget.glass.icons.Sym
import wtf.tonho.omniget.glass.nav.BackButton
import wtf.tonho.omniget.glass.nav.GlassScaffold
import wtf.tonho.omniget.glass.nav.TitleMode
import wtf.tonho.omniget.glass.overlay.MenuButton
import wtf.tonho.omniget.glass.overlay.MenuOrder
import wtf.tonho.omniget.glass.overlay.menuPicker
import wtf.tonho.omniget.glass.theme.OmniGetType
import wtf.tonho.omniget.glass.theme.Palette
import wtf.tonho.omniget.glass.theme.Text
import wtf.tonho.omniget.glass.theme.monospaced
import java.io.File

/** one page of the Tools area: title, back, a scrolling column */
@Composable
fun ToolPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  GlassScaffold(title = title, titleMode = TitleMode.Inline, navigation = { BackButton(onBack) }) { padding ->
    Column(
      Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(top = padding.calculateTopPadding() + 12.dp, bottom = padding.calculateBottomPadding() + 32.dp),
      verticalArrangement = Arrangement.spacedBy(20.dp),
      content = content,
    )
  }
}

fun copyText(context: Context, text: String) {
  (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("TakaraGet", text))
  Toast.makeText(context, context.getString(R.string.tool_copied), Toast.LENGTH_SHORT).show()
}

/** The list of tools, grouped, with a search box */
@Composable
fun ToolsHubScreen(onBack: () -> Unit, onOpen: (Tool) -> Unit) {
  var query by rememberSaveable { mutableStateOf("") }
  val context = LocalContext.current
  val res = LocalResources.current
  val q = query.trim().lowercase()
  val shown = TOOLS.filter { t ->
    q.isEmpty() || t.id.contains(q) || res.getString(t.title).lowercase().contains(q) || res.getString(t.desc).lowercase().contains(q)
  }
  ToolPage(str(R.string.tools_title), onBack) {
    InputBox(query, { query = it }, str(R.string.tools_search), modifier = Modifier.padding(horizontal = 16.dp))
    if (shown.isEmpty()) Text(str(R.string.tools_none), style = OmniGetType.subheadline, color = Palette.ink3, modifier = Modifier.padding(horizontal = 20.dp))
    for (g in Group.entries) {
      val items = shown.filter { it.group == g }
      if (items.isEmpty()) continue
      GroupedSection(header = str(g.label)) {
        items.forEachIndexed { i, t ->
          if (i > 0) GroupedDivider(52.dp)
          GroupedRow(str(t.title), sf = t.icon, subtitle = str(t.desc), value = if (t.new) str(R.string.tools_new) else null, chevron = true, onClick = { onOpen(t) })
        }
      }
    }
  }
}

/** A text box in a white card (single line unless [lines] > 1) */
@Composable
fun InputBox(
  value: String,
  onChange: (String) -> Unit,
  label: String,
  modifier: Modifier = Modifier,
  hint: String = label,
  lines: Int = 1,
  keyboard: KeyboardType = KeyboardType.Text,
  secret: Boolean = false,
) {
  Box(
    modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.lg)).background(Palette.card)
      .heightIn(min = if (lines > 1) 96.dp else 48.dp).padding(horizontal = 14.dp, vertical = 12.dp),
  ) {
    BasicTextField(
      value = value,
      onValueChange = onChange,
      singleLine = lines <= 1,
      minLines = if (lines > 1) 3 else 1,
      maxLines = if (lines > 1) 14 else 1,
      textStyle = (if (lines > 1) OmniGetType.callout.monospaced() else OmniGetType.body).copy(color = Palette.ink),
      cursorBrush = SolidColor(Palette.accent),
      keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboard),
      visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
      modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
      decorationBox = { inner ->
        Box {
          if (value.isEmpty()) Text(hint, style = OmniGetType.body, color = Palette.ink4)
          inner()
        }
      },
    )
  }
}

/** A tool with Rust actions (and its native panel above them when it has one) */
@Composable
fun ToolScreen(tool: Tool, onBack: () -> Unit, native: @Composable ColumnScope.() -> Unit = {}) {
  ToolPage(str(tool.title), onBack) {
    Text(str(tool.desc), style = OmniGetType.subheadline, color = Palette.ink3, modifier = Modifier.padding(horizontal = 20.dp))
    native()
    if (tool.actions.isNotEmpty()) ActionPanel(tool)
  }
}

@Composable
private fun ActionPanel(tool: Tool) {
  val context = LocalContext.current
  val res = LocalResources.current
  val scope = rememberCoroutineScope()
  var actionId by rememberSaveable(tool.id) { mutableStateOf(tool.actions.first().id) }
  val action = tool.actions.firstOrNull { it.id == actionId } ?: tool.actions.first()
  // typed values per action ("action/key"), kept while the screen is open
  val values = remember(tool.id) { mutableStateMapOf<String, String>() }
  val names = remember(tool.id) { mutableStateMapOf<String, String>() }
  var running by remember { mutableStateOf(false) }
  var result by remember(tool.id, actionId) { mutableStateOf<ToolResult?>(null) }
  fun value(fld: Field) = values["${action.id}/${fld.key}"] ?: fld.default
  fun set(fld: Field, v: String) { values["${action.id}/${fld.key}"] = v }

  if (tool.actions.size > 1) {
    GroupedSection {
      MenuButton(listOf(menuPicker(tool.actions, action, title = { res.getString(it.label) }) { actionId = it.id }), modifier = Modifier.fillMaxWidth(), contentDescription = str(R.string.tool_action), order = MenuOrder.Fixed) {
        GroupedRow(str(R.string.tool_action), value = str(action.label), trailing = { Icon(Sym.chevronUpChevronDown, size = 15.dp, weight = FontWeight.Medium, tint = Palette.ink4) })
      }
    }
  }
  if (action.fields.isNotEmpty()) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      for (fld in action.fields) FieldEditor(fld, value(fld), names["${action.id}/${fld.key}"], onChange = { set(fld, it) }, onFiles = { paths, shown ->
        set(fld, paths)
        names["${action.id}/${fld.key}"] = shown
      })
    }
  }
  val missingLabel = missing(action, action.fields.associate { it.key to value(it) }).map { str(it.label) }
  Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (missingLabel.isNotEmpty()) Text(str(R.string.tool_missing, missingLabel.joinToString(", ")), style = OmniGetType.footnote, color = Palette.ink3)
    PrimaryButton(
      if (running) str(R.string.tool_running) else str(R.string.tool_run),
      onClick = {
        if (running) return@PrimaryButton
        running = true
        result = null
        val args = buildArgs(action, action.fields.associate { it.key to value(it) })
        scope.launch {
          result = try {
            ToolRunner.run(context, action.tool, action.op, args)
          } catch (e: Exception) {
            ToolResult.Failed("failed", e.message ?: e.toString())
          } finally {
            running = false
          }
        }
      },
      modifier = Modifier.fillMaxWidth(),
      sf = Sym.playFill,
      enabled = !running && missingLabel.isEmpty(),
    )
  }
  result?.let { ResultView(it) }
}

@Composable
private fun FieldEditor(field: Field, value: String, shownFiles: String?, onChange: (String) -> Unit, onFiles: (String, String) -> Unit) {
  val context = LocalContext.current
  val res = LocalResources.current
  val scope = rememberCoroutineScope()
  val label = str(field.label) + if (field.required) " *" else ""
  when (field.type) {
    FieldType.Toggle -> GroupedSection(modifier = Modifier.fillMaxWidth()) {
      GroupedRow(label, onClick = { onChange(if (value == "true") "false" else "true") }, trailing = {
        Icon(if (value == "true") Sym.checkmarkCircle else Sym.xmarkCircle, size = 22.dp, tint = if (value == "true") Palette.accent else Palette.ink4)
      })
    }
    FieldType.Choice -> GroupedSection(modifier = Modifier.fillMaxWidth()) {
      val sel = field.options.firstOrNull { it.value == value } ?: field.options.first()
      val title: (Option) -> String = { o -> o.label?.let { res.getString(it) } ?: o.value }
      MenuButton(listOf(menuPicker(field.options, sel, title = title) { onChange(it.value) }), modifier = Modifier.fillMaxWidth(), contentDescription = label, order = MenuOrder.Fixed) {
        GroupedRow(label, value = title(sel), trailing = { Icon(Sym.chevronUpChevronDown, size = 15.dp, weight = FontWeight.Medium, tint = Palette.ink4) })
      }
    }
    FieldType.File, FieldType.Files -> {
      val many = field.type == FieldType.Files
      val pickOne = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch { runCatching { ToolRunner.importUri(context, uri) }.onSuccess { onFiles(it.path, it.name) } }
      }
      val pickMany = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) scope.launch {
          val got = uris.mapNotNull { runCatching { ToolRunner.importUri(context, it) }.getOrNull() }
          onFiles(got.joinToString("\n") { it.path }, got.joinToString(", ") { it.name })
        }
      }
      GroupedSection(modifier = Modifier.fillMaxWidth()) {
        GroupedRow(
          label,
          sf = Sym.folder,
          subtitle = shownFiles ?: value.takeIf { it.isNotEmpty() }?.let { v -> v.lines().joinToString(", ") { File(it).name } },
          value = if (value.isEmpty()) str(if (many) R.string.tool_choose_files else R.string.tool_choose_file) else null,
          chevron = true,
          onClick = { if (many) pickMany.launch(field.mime.toTypedArray()) else pickOne.launch(field.mime.toTypedArray()) },
        )
      }
    }
    FieldType.Color -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      val c = parseColor(value)
      Box(Modifier.size(44.dp).clip(RoundedCornerShape(Radius.md)).background(c ?: Palette.well).border(1.dp, Palette.line2, RoundedCornerShape(Radius.md)))
      InputBox(value, onChange, label, Modifier.weight(1f), hint = field.hint.ifEmpty { "$label (#3366ff)" })
    }
    else -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(label, style = OmniGetType.footnote, color = Palette.ink3, modifier = Modifier.padding(start = 4.dp))
      InputBox(
        value, onChange, label,
        hint = field.hint.ifEmpty { label },
        lines = if (field.type == FieldType.Multiline) 4 else 1,
        keyboard = if (field.type == FieldType.Number) KeyboardType.Decimal else KeyboardType.Text,
        secret = field.type == FieldType.Secret,
      )
    }
  }
}

/** "#rgb" / "#rrggbb" → a colour, else null */
fun parseColor(s: String): Color? {
  val t = s.trim().removePrefix("#")
  val full = when (t.length) { 3 -> t.map { "$it$it" }.joinToString(""); 6 -> t; else -> return null }
  return full.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
}

/** keys whose text is the main thing a tool returns: shown as copyable blocks above the raw data */
private val TEXT_KEYS = listOf(
  "output", "text", "body", "preview", "markdown", "content", "css", "vtt", "csv", "sheet", "payload", "hash", "uuid", "result",
  "apa", "mla", "ieee", "bibtex", "chicago", "install", "npm", "iso", "decoded", "encoded", "svg", "value",
)

/** Everything worth showing from a result, found once (pure, see ResultModelTest) */
data class ResultModel(
  val blocks: List<Pair<String, String>>,
  val files: List<String>,
  val colors: List<String>,
  val qr: List<String>?,
)

fun resultModel(data: Any?): ResultModel {
  val blocks = ArrayList<Pair<String, String>>()
  val files = LinkedHashSet<String>()
  val colors = LinkedHashSet<String>()
  var qr: List<String>? = null
  val hex = Regex("^#[0-9a-fA-F]{6}$")
  fun walk(v: Any?, key: String?, depth: Int) {
    when (v) {
      is String -> {
        if (hex.matches(v)) colors.add(v.lowercase())
        if ((key == "path" || key == "target") && v.startsWith("/")) files.add(v)
        if (depth <= 2 && key != null && key in TEXT_KEYS && v.isNotBlank() && blocks.none { it.second == v }) blocks.add(key to v)
      }
      is Map<*, *> -> {
        val rows = v["rows"]
        if (qr == null && rows is List<*> && rows.isNotEmpty() && rows.all { it is String && it.all { c -> c == '0' || c == '1' } }) qr = rows.map { it as String }
        for ((k, x) in v) walk(x, k?.toString(), depth + 1)
      }
      is List<*> -> v.take(500).forEach { walk(it, key, depth + 1) }
      else -> {}
    }
  }
  walk(data, null, 0)
  return ResultModel(blocks, files.toList(), colors.take(48), qr)
}

@Composable
fun ResultView(result: ToolResult) {
  val context = LocalContext.current
  val res = LocalResources.current
  val scope = rememberCoroutineScope()
  Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    when (result) {
      is ToolResult.Failed -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        Icon(Sym.exclamationmarkTriangle, size = 18.dp, tint = Palette.err)
        Text(result.message.ifBlank { result.code }, style = OmniGetType.subheadline, color = Palette.err)
      }
      is ToolResult.Ok -> {
        val model = remember(result) { resultModel(result.data) }
        Text(str(R.string.tool_result), style = OmniGetType.headline)
        model.qr?.let { QrView(it) }
        if (model.colors.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          for (c in model.colors) Column(Modifier.widthIn(min = 56.dp).clickable { copyText(context, c) }, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(Radius.md)).background(parseColor(c) ?: Palette.well).border(1.dp, Palette.line2, RoundedCornerShape(Radius.md)))
            Text(c, style = OmniGetType.caption.monospaced(), color = Palette.ink3)
          }
        }
        for (path in model.files) {
          val f = ToolRunner.ownFile(context, path) ?: continue
          GroupedSection {
            GroupedRow(f.name, sf = Sym.docText, subtitle = "%.1f KB".format(f.length() / 1024.0))
            GroupedDivider()
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              SecondaryButton(str(R.string.tool_share), { ToolRunner.share(context, f) }, Modifier.weight(1f), sf = Sym.squareAndArrowUp, compact = true)
              SecondaryButton(str(R.string.tool_save), {
                scope.launch {
                  val msg = runCatching { ToolRunner.saveToDownloads(context, f) }.fold({ res.getString(R.string.tool_saved, it) }, { it.message ?: it.toString() })
                  Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
              }, Modifier.weight(1f), sf = Sym.squareAndArrowDown, compact = true)
            }
          }
        }
        for ((key, text) in model.blocks) TextBlock(key, text)
        var showAll by remember(result) { mutableStateOf(model.blocks.isEmpty() && model.files.isEmpty() && model.qr == null) }
        val pretty = remember(result) { Json.write(result.data, pretty = true) }
        if (showAll) TextBlock(str(R.string.tool_all_data), pretty)
        else SecondaryButton(str(R.string.tool_all_data), { showAll = true }, compact = true)
      }
    }
  }
}

@Composable
private fun TextBlock(title: String, text: String) {
  val context = LocalContext.current
  val shown = if (text.length > 20_000) text.take(20_000) + "\n…" else text
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.lg)).background(Palette.card).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(title, style = OmniGetType.footnote.copy(fontWeight = FontWeight.SemiBold), color = Palette.ink2, modifier = Modifier.weight(1f))
      Icon(Sym.docOnDoc, size = 18.dp, tint = Palette.accent, modifier = Modifier.clickable { copyText(context, text) }.padding(4.dp))
      Icon(Sym.squareAndArrowUp, size = 18.dp, tint = Palette.accent, modifier = Modifier.clickable { ToolRunner.shareText(context, text) }.padding(4.dp))
    }
    Text(shown, style = OmniGetType.footnote.monospaced(), color = Palette.ink, modifier = Modifier.horizontalScroll(rememberScrollState()))
  }
}

/** a QR code from rows of '0'/'1' (dark = '1'), with a quiet zone */
@Composable
fun QrView(rows: List<String>) {
  Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    Canvas(Modifier.size(240.dp).aspectRatio(1f).background(Color.White)) {
      val n = rows.size + 8
      val cell = size.minDimension / n
      rows.forEachIndexed { y, row ->
        row.forEachIndexed { x, c ->
          if (c == '1') drawRect(Color.Black, Offset((x + 4) * cell, (y + 4) * cell), Size(cell + 0.5f, cell + 0.5f))
        }
      }
    }
  }
}
