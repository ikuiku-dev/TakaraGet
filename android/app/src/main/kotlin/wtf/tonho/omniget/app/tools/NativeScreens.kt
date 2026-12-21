package wtf.tonho.omniget.app.tools

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.text.SpannableString
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextOverlay
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import wtf.tonho.omniget.app.R
import wtf.tonho.omniget.app.ui.parts.str
import wtf.tonho.omniget.glass.controls.GroupedDivider
import wtf.tonho.omniget.glass.controls.GroupedRow
import wtf.tonho.omniget.glass.controls.GroupedSection
import wtf.tonho.omniget.glass.controls.PrimaryButton
import wtf.tonho.omniget.glass.controls.ProgressBar
import wtf.tonho.omniget.glass.controls.Radius
import wtf.tonho.omniget.glass.controls.SecondaryButton
import wtf.tonho.omniget.glass.controls.Segmented
import wtf.tonho.omniget.glass.icons.Icon
import wtf.tonho.omniget.glass.icons.Sym
import wtf.tonho.omniget.glass.theme.OmniGetType
import wtf.tonho.omniget.glass.theme.Palette
import wtf.tonho.omniget.glass.theme.Text
import wtf.tonho.omniget.glass.theme.monospacedDigit
import java.io.File

/** The part of a tool's screen that is not a Rust call */
@Composable
fun ColumnScope.NativePanel(tool: Tool) {
  when (tool.native) {
    Native.AudioPlayer -> PlayerPanel(audio = true)
    Native.VideoPlayer -> PlayerPanel(audio = false)
    Native.Capture -> CapturePanel()
    Native.Studio -> StudioPanel()
    Native.Dictation -> DictationPanel()
    Native.Board -> BoardPanel()
    Native.Flashcards -> FlashcardsPanel()
    Native.Focus -> FocusPanel()
    Native.Cleaner -> CleanerPanel()
    null -> {}
  }
}

@Composable
private fun Pad(content: @Composable ColumnScope.() -> Unit) =
  Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)

@Composable
private fun Note(text: String, color: Color = Palette.ink3) = Text(text, style = OmniGetType.footnote, color = color)

/** A file this screen made, with Share and Save */
@Composable
private fun FileCard(file: File) {
  val context = LocalContext.current
  val res = LocalResources.current
  val scope = rememberCoroutineScope()
  GroupedSection {
    GroupedRow(file.name, sf = Sym.docText, subtitle = "%.1f MB".format(file.length() / 1_048_576.0))
    GroupedDivider()
    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      SecondaryButton(str(R.string.tool_share), { ToolRunner.share(context, file) }, Modifier.weight(1f), sf = Sym.squareAndArrowUp, compact = true)
      SecondaryButton(str(R.string.tool_save), {
        scope.launch {
          val msg = runCatching { ToolRunner.saveToDownloads(context, file) }.fold({ res.getString(R.string.tool_saved, it) }, { it.message ?: it.toString() })
          Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
      }, Modifier.weight(1f), sf = Sym.squareAndArrowDown, compact = true)
    }
  }
}

// ---------------------------------------------------------------- player

/** "[mm:ss.xx]" lyrics from the Rust parser: (ms, text) pairs */
fun lyricLines(data: Any?): List<Pair<Long, String>> {
  val lines = ((data as? Map<*, *>)?.get("lyrics") as? Map<*, *>)?.get("lines") as? List<*> ?: return emptyList()
  return lines.mapNotNull { l -> (l as? Map<*, *>)?.let { ((it["ms"] as? Number)?.toLong() ?: 0L) to (it["text"] as? String ?: "") } }
}

/** Index of the line playing at [ms], or -1 before the first */
fun lyricIndex(lines: List<Pair<Long, String>>, ms: Long): Int {
  var lo = 0
  var hi = lines.size - 1
  var found = -1
  while (lo <= hi) {
    val mid = (lo + hi) ushr 1
    if (lines[mid].first <= ms) { found = mid; lo = mid + 1 } else hi = mid - 1
  }
  return found
}

@Composable
private fun PlayerPanel(audio: Boolean) {
  val context = LocalContext.current
  val res = LocalResources.current
  val scope = rememberCoroutineScope()
  var uri by rememberSaveable { mutableStateOf<String?>(null) }
  var name by rememberSaveable { mutableStateOf<String?>(null) }
  var speed by rememberSaveable { mutableFloatStateOf(1f) }
  var lyrics by remember { mutableStateOf<List<Pair<Long, String>>>(emptyList()) }
  var current by remember { mutableIntStateOf(-1) }
  val player = remember { ExoPlayer.Builder(context).build() }
  DisposableEffect(player) { onDispose { player.release() } }
  LaunchedEffect(uri) {
    val u = uri ?: return@LaunchedEffect
    player.setMediaItem(MediaItem.fromUri(u.toUri()))
    player.prepare()
    player.play()
  }
  LaunchedEffect(speed) { player.playbackParameters = PlaybackParameters(speed) }
  LaunchedEffect(lyrics) {
    while (lyrics.isNotEmpty()) {
      current = lyricIndex(lyrics, player.currentPosition)
      delay(250)
    }
  }
  val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
    if (u != null) {
      uri = u.toString()
      name = ToolRunner.displayName(context, u)
    }
  }
  val pickLyrics = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
    if (u != null) scope.launch {
      val text = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(u)?.use { it.readBytes().decodeToString() } }.getOrNull() }
      if (text != null) {
        val r = ToolRunner.run(context, "music", "lyrics", mapOf("text" to text))
        lyrics = if (r is ToolResult.Ok) lyricLines(r.data) else emptyList()
        if (lyrics.isEmpty()) Toast.makeText(context, res.getString(R.string.player_no_lyrics), Toast.LENGTH_SHORT).show()
      }
    }
  }
  Pad {
    PrimaryButton(str(if (audio) R.string.player_pick_audio else R.string.player_pick_video), { pick.launch(arrayOf(if (audio) "audio/*" else "video/*")) }, Modifier.fillMaxWidth(), sf = Sym.folder)
    if (uri != null) {
      name?.let { Text(it, style = OmniGetType.subheadline, color = Palette.ink2) }
      AndroidView(
        factory = { PlayerView(it).apply { this.player = player; useController = true } },
        modifier = Modifier.fillMaxWidth().then(if (audio) Modifier.height(140.dp) else Modifier.aspectRatio(16f / 9f)).clip(RoundedCornerShape(Radius.lg)),
      )
      Segmented(listOf(0.75f, 1f, 1.25f, 1.5f, 2f), speed, label = { "${it}×".replace(".0×", "×") }, onSelect = { speed = it })
      if (audio) {
        SecondaryButton(str(R.string.player_pick_lyrics), { pickLyrics.launch(arrayOf("*/*")) }, sf = Sym.musicNote, compact = true)
        if (lyrics.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.lg)).background(Palette.card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          for (i in (current - 2).coerceAtLeast(0)..(current + 3).coerceAtMost(lyrics.lastIndex)) {
            val now = i == current
            Text(lyrics[i].second.ifBlank { "♪" }, style = if (now) OmniGetType.headline else OmniGetType.subheadline, color = if (now) Palette.ink else Palette.ink3)
          }
        }
      }
    }
  }
}

// ---------------------------------------------------------------- screen recording

@Composable
private fun CapturePanel() {
  val context = LocalContext.current
  val res = LocalResources.current
  val recording by CaptureState.isRecording.collectAsState()
  val last by CaptureState.lastFile.collectAsState()
  val error by CaptureState.lastError.collectAsState()
  var mic by rememberSaveable { mutableStateOf(false) }
  val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
    val data = r.data
    if (r.resultCode == Activity.RESULT_OK && data != null) CaptureService.start(context, r.resultCode, data, mic)
    else Toast.makeText(context, res.getString(R.string.capture_denied), Toast.LENGTH_SHORT).show()
  }
  val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> mic = ok }
  val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }
  Pad {
    GroupedSection(modifier = Modifier.fillMaxWidth()) {
      GroupedRow(str(R.string.capture_mic), sf = Sym.waveform, onClick = {
        if (mic) mic = false
        else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) mic = true
        else askMic.launch(Manifest.permission.RECORD_AUDIO)
      }, trailing = { Icon(if (mic) Sym.checkmarkCircle else Sym.xmarkCircle, size = 22.dp, tint = if (mic) Palette.accent else Palette.ink4) })
    }
    if (recording) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(Palette.err))
        Text(str(R.string.capture_recording), style = OmniGetType.subheadline, color = Palette.err)
      }
      PrimaryButton(str(R.string.capture_stop), { CaptureService.stop(context) }, Modifier.fillMaxWidth(), sf = Sym.stop)
    } else {
      PrimaryButton(str(R.string.capture_start), {
        if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
          askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val pm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        consent.launch(pm.createScreenCaptureIntent())
      }, Modifier.fillMaxWidth(), sf = Sym.video)
    }
    Note(str(R.string.capture_note))
    error?.let { Note(it, Palette.err) }
  }
  last?.takeIf { it.exists() }?.let { FileCard(it) }
}

// ---------------------------------------------------------------- studio (media3 Transformer)

enum class Frame(val ratio: Float?, @androidx.annotation.StringRes val label: Int) {
  Original(null, R.string.studio_frame_original), Tall(9f / 16f, R.string.studio_frame_tall), Square(1f, R.string.studio_frame_square), Wide(16f / 9f, R.string.studio_frame_wide),
}

/** "1:23", "83", "1:02:03" → milliseconds; blank → null; anything else → -1 */
fun parseClock(text: String): Long? {
  val t = text.trim()
  if (t.isEmpty()) return null
  val parts = t.split(':')
  if (parts.size > 3) return -1
  var total = 0.0
  for (p in parts) {
    val v = p.toDoubleOrNull() ?: return -1
    if (v < 0) return -1
    total = total * 60 + v
  }
  return (total * 1000).toLong()
}

@OptIn(UnstableApi::class)
@Composable
private fun StudioPanel() {
  val context = LocalContext.current
  val res = LocalResources.current
  var uri by rememberSaveable { mutableStateOf<String?>(null) }
  var name by rememberSaveable { mutableStateOf<String?>(null) }
  var start by rememberSaveable { mutableStateOf("") }
  var end by rememberSaveable { mutableStateOf("") }
  var title by rememberSaveable { mutableStateOf("") }
  var mute by rememberSaveable { mutableStateOf(false) }
  var frame by rememberSaveable { mutableStateOf(Frame.Original) }
  var progress by remember { mutableStateOf<Float?>(null) }
  var error by remember { mutableStateOf<String?>(null) }
  var out by remember { mutableStateOf<File?>(null) }
  var transformer by remember { mutableStateOf<Transformer?>(null) }
  DisposableEffect(Unit) { onDispose { transformer?.cancel() } }
  LaunchedEffect(transformer) {
    val t = transformer ?: return@LaunchedEffect
    val holder = ProgressHolder()
    while (transformer === t) {
      if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress = holder.progress / 100f
      delay(300)
    }
  }
  val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
    if (u != null) { uri = u.toString(); name = ToolRunner.displayName(context, u); out = null; error = null }
  }
  val s = parseClock(start)
  val e = parseClock(end)
  val badTimes = s == -1L || e == -1L || (s != null && e != null && e <= s)
  Pad {
    PrimaryButton(str(R.string.player_pick_video), { pick.launch(arrayOf("video/*")) }, Modifier.fillMaxWidth(), sf = Sym.folder)
    name?.let { Text(it, style = OmniGetType.subheadline, color = Palette.ink2) }
    if (uri != null) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) { Note(str(R.string.studio_start)); InputBox(start, { start = it }, str(R.string.studio_start), hint = "0:05") }
        Column(Modifier.weight(1f)) { Note(str(R.string.studio_end)); InputBox(end, { end = it }, str(R.string.studio_end), hint = "0:30") }
      }
      if (badTimes) Note(str(R.string.studio_bad_times), Palette.err)
      Note(str(R.string.studio_frame))
      Segmented(Frame.entries.toList(), frame, label = { res.getString(it.label) }, onSelect = { frame = it })
      Note(str(R.string.studio_title))
      InputBox(title, { title = it }, str(R.string.studio_title))
      GroupedSection(modifier = Modifier.fillMaxWidth()) {
        GroupedRow(str(R.string.studio_mute), sf = Sym.musicNote, onClick = { mute = !mute }, trailing = {
          Icon(if (mute) Sym.checkmarkCircle else Sym.xmarkCircle, size = 22.dp, tint = if (mute) Palette.accent else Palette.ink4)
        })
      }
      val busy = transformer != null
      PrimaryButton(str(if (busy) R.string.tool_running else R.string.studio_export), {
        val src = uri ?: return@PrimaryButton
        error = null
        out = null
        val file = File(ToolRunner.outDir(context), "TakaraGet-studio-${System.currentTimeMillis()}.mp4")
        val clip = MediaItem.ClippingConfiguration.Builder().apply {
          if (s != null && s > 0) setStartPositionMs(s)
          if (e != null) setEndPositionMs(e)
        }.build()
        val item = MediaItem.Builder().setUri(src.toUri()).setClippingConfiguration(clip).build()
        val effects = buildList {
          frame.ratio?.let { add(Presentation.createForAspectRatio(it, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)) }
          if (title.isNotBlank()) add(OverlayEffect(listOf(TextOverlay.createStaticTextOverlay(SpannableString(title.trim())))))
        }
        val edited = EditedMediaItem.Builder(item).setRemoveAudio(mute).setEffects(Effects(emptyList(), effects)).build()
        val t = Transformer.Builder(context)
          .setVideoMimeType(MimeTypes.VIDEO_H264)
          .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
              transformer = null
              progress = null
              out = file
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
              transformer = null
              progress = null
              file.delete()
              error = exportException.message ?: exportException.errorCodeName
            }
          })
          .build()
        transformer = t
        progress = 0f
        try {
          t.start(edited, file.path)
        } catch (x: Exception) {
          transformer = null
          progress = null
          error = x.message ?: x.toString()
        }
      }, Modifier.fillMaxWidth(), sf = Sym.film, enabled = !busy && !badTimes)
      progress?.let { ProgressBar(it, Modifier.fillMaxWidth(), label = "${(it * 100).toInt()}%") }
      error?.let { Note(it, Palette.err) }
      Note(str(R.string.studio_note))
    }
  }
  out?.takeIf { it.exists() }?.let { FileCard(it) }
}

// ---------------------------------------------------------------- dictation

@Composable
private fun DictationPanel() {
  val context = LocalContext.current
  val res = LocalResources.current
  var text by rememberSaveable { mutableStateOf("") }
  var lang by rememberSaveable { mutableStateOf("") }
  val listen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
    val got = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
    if (r.resultCode == Activity.RESULT_OK && !got.isNullOrBlank()) text = if (text.isBlank()) got else text.trimEnd() + " " + got
  }
  Pad {
    Segmented(listOf("", "id-ID", "en-US"), lang, label = { if (it.isEmpty()) res.getString(R.string.dictation_device) else if (it == "id-ID") "Indonesia" else "English" }, onSelect = { lang = it })
    PrimaryButton(str(R.string.dictation_listen), {
      val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
      if (lang.isNotEmpty()) i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
      try { listen.launch(i) } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, res.getString(R.string.dictation_none), Toast.LENGTH_LONG).show()
      }
    }, Modifier.fillMaxWidth(), sf = Sym.waveform)
    InputBox(text, { text = it }, str(R.string.dictation_text), lines = 6)
    if (text.isNotBlank()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      SecondaryButton(str(R.string.tool_copy), { copyText(context, text) }, Modifier.weight(1f), sf = Sym.docOnDoc, compact = true)
      SecondaryButton(str(R.string.tool_share), { ToolRunner.shareText(context, text) }, Modifier.weight(1f), sf = Sym.squareAndArrowUp, compact = true)
      SecondaryButton(str(R.string.dictation_clear), { text = "" }, Modifier.weight(1f), sf = Sym.trash, danger = true, compact = true)
    }
    Note(str(R.string.dictation_note))
  }
}

// ---------------------------------------------------------------- board (Excalidraw files)

/** One pen stroke, in canvas pixels */
data class PenStroke(val color: String, val width: Float, val points: List<Offset>)

/** Freehand strokes → Excalidraw "freedraw" elements (points relative to the element's x/y) */
fun freedrawElements(strokes: List<PenStroke>, seed: Long = System.currentTimeMillis()): List<Map<String, Any?>> = strokes.filter { it.points.size > 1 }.mapIndexed { i, s ->
  val minX = s.points.minOf { it.x }
  val minY = s.points.minOf { it.y }
  mapOf(
    "id" to "og-${seed}-$i", "type" to "freedraw",
    "x" to minX.toDouble(), "y" to minY.toDouble(),
    "width" to (s.points.maxOf { it.x } - minX).toDouble(), "height" to (s.points.maxOf { it.y } - minY).toDouble(),
    "angle" to 0, "strokeColor" to s.color, "backgroundColor" to "transparent", "fillStyle" to "solid",
    "strokeWidth" to s.width.toDouble(), "strokeStyle" to "solid", "roughness" to 0, "opacity" to 100,
    "groupIds" to emptyList<Any>(), "frameId" to null, "roundness" to null, "seed" to (seed + i), "version" to 1, "versionNonce" to (seed + i * 7),
    "isDeleted" to false, "boundElements" to null, "updated" to seed, "link" to null, "locked" to false,
    "points" to s.points.map { listOf((it.x - minX).toDouble(), (it.y - minY).toDouble()) },
    "pressures" to emptyList<Any>(), "simulatePressure" to true, "lastCommittedPoint" to null,
  )
}

/** Freedraw elements in a scene back to strokes (other element types are kept but not drawn) */
fun strokesOf(scene: Any?): List<PenStroke> {
  val els = (scene as? Map<*, *>)?.get("elements") as? List<*> ?: return emptyList()
  return els.mapNotNull { e ->
    val m = e as? Map<*, *> ?: return@mapNotNull null
    if (m["type"] != "freedraw" || m["isDeleted"] == true) return@mapNotNull null
    val x = (m["x"] as? Number)?.toFloat() ?: 0f
    val y = (m["y"] as? Number)?.toFloat() ?: 0f
    val pts = (m["points"] as? List<*>)?.mapNotNull { p -> (p as? List<*>)?.let { Offset(x + ((it.getOrNull(0) as? Number)?.toFloat() ?: 0f), y + ((it.getOrNull(1) as? Number)?.toFloat() ?: 0f)) } } ?: return@mapNotNull null
    PenStroke(m["strokeColor"] as? String ?: "#1e1e1e", (m["strokeWidth"] as? Number)?.toFloat() ?: 2f, pts)
  }
}

private val PENS = listOf("#1e1e1e", "#e03131", "#1971c2", "#2f9e44", "#f08c00")

@Composable
private fun BoardPanel() {
  val context = LocalContext.current
  val res = LocalResources.current
  val scope = rememberCoroutineScope()
  var boards by remember { mutableStateOf<List<Map<*, *>>>(emptyList()) }
  var open by remember { mutableStateOf<Map<*, *>?>(null) }
  var scene by remember { mutableStateOf<Map<String, Any?>?>(null) }
  val strokes = remember { mutableStateListOf<PenStroke>() }
  var drawing by remember { mutableStateOf<List<Offset>>(emptyList()) }
  var pen by rememberSaveable { mutableStateOf(PENS[0]) }
  var message by remember { mutableStateOf<String?>(null) }
  suspend fun reload() {
    val r = ToolRunner.run(context, "board", "list", emptyMap())
    boards = ((r as? ToolResult.Ok)?.data as? List<*>)?.filterIsInstance<Map<*, *>>() ?: emptyList()
    if (r is ToolResult.Failed) message = r.message
  }
  LaunchedEffect(Unit) { reload() }
  Pad {
    val b = open
    if (b == null) {
      PrimaryButton(str(R.string.board_new), {
        scope.launch {
          val r = ToolRunner.run(context, "board", "create", mapOf("name" to res.getString(R.string.board_default_name)))
          if (r is ToolResult.Failed) message = r.message
          reload()
        }
      }, Modifier.fillMaxWidth(), sf = Sym.plus)
      message?.let { Note(it, Palette.err) }
      if (boards.isNotEmpty()) GroupedSection(header = str(R.string.board_list)) {
        boards.forEachIndexed { i, entry ->
          if (i > 0) GroupedDivider()
          GroupedRow(entry["name"] as? String ?: "?", sf = Sym.docText, chevron = true, onClick = {
            scope.launch {
              val r = ToolRunner.run(context, "board", "read", mapOf("path" to entry["path"]))
              val text = ((r as? ToolResult.Ok)?.data as? Map<*, *>)?.get("scene") as? String
              val parsed = text?.let { runCatching { Json.parse(it) }.getOrNull() } as? Map<*, *>
              if (parsed == null) { message = (r as? ToolResult.Failed)?.message ?: res.getString(R.string.board_bad); return@launch }
              @Suppress("UNCHECKED_CAST")
              scene = parsed as Map<String, Any?>
              strokes.clear(); strokes.addAll(strokesOf(parsed))
              open = entry
            }
          })
        }
      }
    } else {
      Text(b["name"] as? String ?: "", style = OmniGetType.headline)
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        for (c in PENS) Box(Modifier.size(30.dp).clip(CircleShape).background(parseColor(c) ?: Color.Black).border(if (c == pen) 3.dp else 0.dp, Palette.accent, CircleShape).clickable { pen = c })
      }
      Box(Modifier.fillMaxWidth().aspectRatio(0.8f).clip(RoundedCornerShape(Radius.lg)).background(Color.White).border(1.dp, Palette.line2, RoundedCornerShape(Radius.lg))) {
        Canvas(Modifier.matchParentSize().pointerInput(pen) {
          detectDragGestures(
            onDragStart = { drawing = listOf(it) },
            onDrag = { change, _ -> drawing = drawing + change.position },
            onDragEnd = { if (drawing.size > 1) strokes.add(PenStroke(pen, 3f, drawing)); drawing = emptyList() },
            onDragCancel = { drawing = emptyList() },
          )
        }) {
          fun draw(s: PenStroke) {
            if (s.points.size < 2) return
            val p = Path().apply { moveTo(s.points[0].x, s.points[0].y); s.points.drop(1).forEach { lineTo(it.x, it.y) } }
            drawPath(p, parseColor(s.color) ?: Color.Black, style = Stroke(width = s.width * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
          }
          strokes.forEach { draw(it) }
          draw(PenStroke(pen, 3f, drawing))
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton(str(R.string.board_undo), { strokes.removeLastOrNull() }, Modifier.weight(1f), sf = Sym.arrowClockwise, compact = true)
        SecondaryButton(str(R.string.board_close), { open = null; scene = null; strokes.clear() }, Modifier.weight(1f), sf = Sym.xmark, compact = true)
      }
      PrimaryButton(str(R.string.board_save), {
        val base = scene ?: emptyMap()
        val kept = (base["elements"] as? List<*>)?.filter { (it as? Map<*, *>)?.get("type") != "freedraw" } ?: emptyList()
        val next = LinkedHashMap(base).apply {
          putIfAbsent("type", "excalidraw"); putIfAbsent("version", 2); putIfAbsent("source", "omniget")
          put("elements", kept + freedrawElements(strokes))
        }
        scope.launch {
          val r = ToolRunner.run(context, "board", "save", mapOf("path" to b["path"], "contents" to Json.write(next)))
          message = if (r is ToolResult.Ok) { scene = next; res.getString(R.string.board_saved) } else (r as ToolResult.Failed).message
          Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
      }, Modifier.fillMaxWidth(), sf = Sym.squareAndArrowDown)
      (b["path"] as? String)?.let { p -> ToolRunner.ownFile(context, p) }?.let { f ->
        SecondaryButton(str(R.string.board_share), { ToolRunner.share(context, f) }, sf = Sym.squareAndArrowUp, compact = true)
      }
      Note(str(R.string.board_note))
    }
  }
}

// ---------------------------------------------------------------- flashcards

private fun deckFile(context: Context) = File(context.filesDir, "tools/flashcards.json")

fun readDeck(file: File): List<Map<String, Any?>> = runCatching {
  @Suppress("UNCHECKED_CAST")
  (Json.parse(file.readText()) as? List<*>)?.filterIsInstance<Map<String, Any?>>() ?: emptyList()
}.getOrDefault(emptyList())

fun writeDeck(file: File, cards: List<Map<String, Any?>>) {
  file.parentFile?.mkdirs()
  val tmp = File(file.path + ".tmp")
  tmp.writeText(Json.write(cards))
  if (!tmp.renameTo(file)) { file.writeText(Json.write(cards)); tmp.delete() }
}

@Composable
private fun FlashcardsPanel() {
  val context = LocalContext.current
  val res = LocalResources.current
  val scope = rememberCoroutineScope()
  var cards by remember { mutableStateOf<List<Map<String, Any?>>>(emptyList()) }
  var due by remember { mutableStateOf<List<Int>>(emptyList()) }
  var showing by remember { mutableStateOf<Int?>(null) }
  var flipped by remember { mutableStateOf(false) }
  var input by rememberSaveable { mutableStateOf("") }
  var note by remember { mutableStateOf<String?>(null) }
  suspend fun refresh(list: List<Map<String, Any?>>) {
    cards = list
    val r = ToolRunner.run(context, "study", "due", mapOf("cards" to list))
    due = ((r as? ToolResult.Ok)?.data as? List<*>)?.mapNotNull { (it as? Number)?.toInt() } ?: emptyList()
  }
  LaunchedEffect(Unit) { refresh(withContext(Dispatchers.IO) { readDeck(deckFile(context)) }) }
  Pad {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
      Text(str(R.string.cards_total, cards.size), style = OmniGetType.subheadline, color = Palette.ink2)
      Text(str(R.string.cards_due, due.size), style = OmniGetType.subheadline, color = if (due.isEmpty()) Palette.ok else Palette.accent)
    }
    val i = showing
    if (i == null || i !in cards.indices) {
      PrimaryButton(str(R.string.cards_study), { showing = due.firstOrNull(); flipped = false; if (due.isEmpty()) note = res.getString(R.string.cards_none_due) }, Modifier.fillMaxWidth(), sf = Sym.playFill, enabled = cards.isNotEmpty())
      note?.let { Note(it) }
      Note(str(R.string.cards_import_hint))
      InputBox(input, { input = it }, str(R.string.cards_import), hint = "Ibu kota Jepang - Tokyo\nH2O :: air", lines = 4)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton(str(R.string.cards_add), {
          scope.launch {
            val r = ToolRunner.run(context, "study", "import", mapOf("text" to input))
            if (r is ToolResult.Ok) {
              @Suppress("UNCHECKED_CAST")
              val added = ((r.data as? Map<*, *>)?.get("cards") as? List<*>)?.filterIsInstance<Map<String, Any?>>() ?: emptyList()
              val skipped = ((r.data as? Map<*, *>)?.get("skipped") as? Number)?.toInt() ?: 0
              val next = cards + added
              withContext(Dispatchers.IO) { writeDeck(deckFile(context), next) }
              refresh(next)
              input = ""
              note = res.getString(R.string.cards_added, added.size, skipped)
            } else note = (r as ToolResult.Failed).message
          }
        }, Modifier.weight(1f), sf = Sym.plus, compact = true)
        SecondaryButton(str(R.string.cards_clear), {
          scope.launch { withContext(Dispatchers.IO) { deckFile(context).delete() }; refresh(emptyList()); note = null }
        }, Modifier.weight(1f), sf = Sym.trash, danger = true, compact = true)
      }
    } else {
      val card = cards[i]
      Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.xl)).background(Palette.card).clickable { flipped = !flipped }.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(card["front"] as? String ?: "", style = OmniGetType.headline.copy(fontSize = 22.sp), textAlign = TextAlign.Center)
        if (flipped) Text(card["back"] as? String ?: "", style = OmniGetType.body, color = Palette.accentInk, textAlign = TextAlign.Center)
        else Note(str(R.string.cards_tap))
      }
      if (flipped) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((grade, label) in listOf(1 to R.string.cards_again, 3 to R.string.cards_hard, 4 to R.string.cards_good, 5 to R.string.cards_easy)) {
          SecondaryButton(str(label), {
            scope.launch {
              val r = ToolRunner.run(context, "study", "review", mapOf("card" to card, "grade" to grade.toLong()))
              @Suppress("UNCHECKED_CAST")
              val updated = (r as? ToolResult.Ok)?.data as? Map<String, Any?> ?: return@launch
              val next = cards.toMutableList().also { it[i] = updated }
              withContext(Dispatchers.IO) { writeDeck(deckFile(context), next) }
              refresh(next)
              showing = due.firstOrNull { it != i } ?: due.firstOrNull()?.takeIf { grade < 3 }
              flipped = false
              if (showing == null) note = res.getString(R.string.cards_done)
            }
          }, Modifier.weight(1f), compact = true)
        }
      }
      SecondaryButton(str(R.string.cards_stop), { showing = null }, sf = Sym.xmark, compact = true)
    }
  }
}

// ---------------------------------------------------------------- focus timer

/** mm:ss */
fun clock(ms: Long): String {
  val s = (ms.coerceAtLeast(0) + 999) / 1000
  return "%02d:%02d".format(s / 60, s % 60)
}

@Composable
private fun FocusPanel() {
  val context = LocalContext.current
  val view = LocalView.current
  var work by rememberSaveable { mutableIntStateOf(25) }
  var rest by rememberSaveable { mutableIntStateOf(5) }
  var onBreak by rememberSaveable { mutableStateOf(false) }
  var left by rememberSaveable { mutableLongStateOf(25 * 60_000L) }
  var running by rememberSaveable { mutableStateOf(false) }
  var done by rememberSaveable { mutableIntStateOf(0) }
  DisposableEffect(running) {
    view.keepScreenOn = running
    onDispose { view.keepScreenOn = false }
  }
  LaunchedEffect(running) {
    if (!running) return@LaunchedEffect
    var last = SystemClock.elapsedRealtime()
    while (running) {
      delay(200)
      val now = SystemClock.elapsedRealtime()
      left -= now - last
      last = now
      if (left <= 0) {
        runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80).apply { startTone(ToneGenerator.TONE_PROP_BEEP2, 400) } }
        if (!onBreak) done++
        onBreak = !onBreak
        left = (if (onBreak) rest else work) * 60_000L
      }
    }
  }
  Pad {
    Text(str(if (onBreak) R.string.focus_break else R.string.focus_work), style = OmniGetType.subheadline, color = if (onBreak) Palette.ok else Palette.accent, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    Text(clock(left), style = OmniGetType.headline.copy(fontSize = 64.sp, fontWeight = FontWeight.Light).monospacedDigit(), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    Text(str(R.string.focus_done, done), style = OmniGetType.footnote, color = Palette.ink3, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      PrimaryButton(str(if (running) R.string.focus_pause else R.string.focus_start), { running = !running }, Modifier.weight(1f), sf = if (running) Sym.pauseFill else Sym.playFill)
      SecondaryButton(str(R.string.focus_reset), { running = false; onBreak = false; left = work * 60_000L }, Modifier.weight(1f), sf = Sym.arrowClockwise)
    }
    Note(str(R.string.focus_length))
    Segmented(listOf(15, 25, 45, 50), work, label = { "$it m" }, onSelect = { work = it; if (!running && !onBreak) left = it * 60_000L }, enabled = !running)
    Note(str(R.string.focus_rest))
    Segmented(listOf(5, 10, 15), rest, label = { "$it m" }, onSelect = { rest = it }, enabled = !running)
    Note(str(R.string.focus_note))
  }
}

// ---------------------------------------------------------------- cleaner

fun folderSize(f: File): Long = if (!f.exists()) 0 else f.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

fun humanSize(bytes: Long): String = when {
  bytes >= 1L shl 30 -> "%.1f GB".format(bytes / 1_073_741_824.0)
  bytes >= 1L shl 20 -> "%.1f MB".format(bytes / 1_048_576.0)
  bytes >= 1L shl 10 -> "%.0f KB".format(bytes / 1024.0)
  else -> "$bytes B"
}

@Composable
private fun CleanerPanel() {
  val context = LocalContext.current
  val res = LocalResources.current
  val scope = rememberCoroutineScope()
  var sizes by remember { mutableStateOf<List<Pair<Int, Long>>>(emptyList()) }
  var note by remember { mutableStateOf<String?>(null) }
  suspend fun measure() {
    sizes = withContext(Dispatchers.IO) {
      listOf(
        R.string.clean_tools to folderSize(File(context.cacheDir, "tools")),
        R.string.clean_cache to folderSize(context.cacheDir),
        R.string.clean_captures to folderSize(CaptureState.folder(context)),
        R.string.clean_files to folderSize(context.filesDir),
      )
    }
  }
  LaunchedEffect(Unit) { measure() }
  Pad {
    if (sizes.isNotEmpty()) GroupedSection {
      sizes.forEachIndexed { i, (label, size) ->
        if (i > 0) GroupedDivider()
        GroupedRow(str(label), value = humanSize(size))
      }
    }
    PrimaryButton(str(R.string.clean_tools_button), {
      scope.launch {
        val freed = withContext(Dispatchers.IO) { ToolRunner.clearScratch(context) }
        note = res.getString(R.string.clean_freed, humanSize(freed))
        measure()
      }
    }, Modifier.fillMaxWidth(), sf = Sym.trash)
    note?.let { Note(it, Palette.ok) }
    Note(str(R.string.clean_note))
  }
}
