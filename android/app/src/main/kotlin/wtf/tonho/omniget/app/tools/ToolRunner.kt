package wtf.tonho.omniget.app.tools

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import wtf.tonho.omniget.app.core.MediaSaver
import wtf.tonho.omniget.app.core.OmniGetRuntime
import java.io.File
import java.util.UUID

/** Runs tools in the Rust core and moves files between the app and the rest of the phone. */
object ToolRunner {
  /** this app's folders that arguments may name as "@files", "@cache", "@media" */
  fun places(context: Context): Map<String, String> = mapOf(
    "@files" to context.filesDir.path,
    "@cache" to outDir(context).path,
    "@media" to (context.getExternalFilesDir(null) ?: context.filesDir).path,
  )

  /** where tool results are written before the user saves or shares them */
  fun outDir(context: Context): File = File(context.cacheDir, "tools/out").apply { mkdirs() }

  suspend fun run(context: Context, tool: String, op: String, args: Map<String, Any?>): ToolResult {
    val core = OmniGetRuntime.coreOrNull ?: return ToolResult.Failed("not_ready", OmniGetRuntime.initError ?: "core not started")
    val json = Json.write(resolvePlaces(args, places(context)))
    return ToolResult.parse(core.toolRun(tool, op, json))
  }

  /** copies a picked document into the app's cache so Rust can read it by path; keeps the file's own name */
  suspend fun importUri(context: Context, uri: Uri): File = withContext(Dispatchers.IO) {
    val name = displayName(context, uri) ?: "file"
    val dir = File(context.cacheDir, "tools/in/" + UUID.randomUUID()).apply { mkdirs() }
    val out = File(dir, name.replace('/', '_'))
    context.contentResolver.openInputStream(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } }
      ?: error("cannot open $uri")
    out
  }

  fun displayName(context: Context, uri: Uri): String? =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
      if (c.moveToFirst()) c.getString(0) else null
    } ?: uri.lastPathSegment

  fun mimeOf(file: File): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"

  /** a file this app wrote (cache or files) that results may point at */
  fun ownFile(context: Context, path: String): File? {
    val f = File(path)
    if (!f.isFile) return null
    val canon = f.canonicalPath
    val roots = listOfNotNull(context.cacheDir, context.filesDir, context.getExternalFilesDir(null)).map { it.canonicalPath + File.separator }
    return f.takeIf { roots.any { canon.startsWith(it) } }
  }

  fun share(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).setType(mimeOf(file)).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }

  fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }

  /** saves a copy in the phone's Downloads/TakaraGet (MediaStore on Android 10+, the app's own folder before) */
  suspend fun saveToDownloads(context: Context, file: File): String = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, file.name)
        put(MediaStore.Downloads.MIME_TYPE, mimeOf(file))
        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + MediaSaver.FOLDER)
        put(MediaStore.Downloads.IS_PENDING, 1)
      }
      val resolver = context.contentResolver
      val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("cannot create the file")
      try {
        resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: error("cannot write the file")
        resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
      } catch (e: Exception) {
        resolver.delete(uri, null, null)
        throw e
      }
      Environment.DIRECTORY_DOWNLOADS + "/" + MediaSaver.FOLDER + "/" + file.name
    } else {
      val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), MediaSaver.FOLDER).apply { mkdirs() }
      val out = File(dir, file.name)
      file.copyTo(out, overwrite = true)
      out.path
    }
  }

  /** deletes the copies of picked files and old results (the cache folder this screen uses) */
  fun clearScratch(context: Context): Long {
    val dir = File(context.cacheDir, "tools")
    val size = dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
    dir.deleteRecursively()
    return size
  }
}
