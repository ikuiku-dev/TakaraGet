package wtf.tonho.omniget.app.tools

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import wtf.tonho.omniget.app.R
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** What the screen recorder is doing, for the Capture screen */
object CaptureState {
  internal val recording = MutableStateFlow(false)
  internal val last = MutableStateFlow<File?>(null)
  internal val error = MutableStateFlow<String?>(null)
  val isRecording: StateFlow<Boolean> get() = recording
  val lastFile: StateFlow<File?> get() = last
  val lastError: StateFlow<String?> get() = error

  fun folder(context: Context): File =
    File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: File(context.filesDir, "movies"), "capture").apply { mkdirs() }

  /** The video size: the screen scaled so the long side is at most [maxSide], both sides even */
  fun size(width: Int, height: Int, maxSide: Int = 1280): Pair<Int, Int> {
    val scale = minOf(1.0, maxSide.toDouble() / max(width, height))
    fun even(v: Double) = max(2, (v.roundToInt() / 2) * 2)
    return even(width * scale) to even(height * scale)
  }
}

/**
 Screen recording (MediaProjection → MediaRecorder, hardware H.264). Runs as a foreground service of type
 mediaProjection, as Android 10+ requires; the notification has a Stop button.
 */
class CaptureService : Service() {
  private var projection: MediaProjection? = null
  private var recorder: MediaRecorder? = null
  private var display: VirtualDisplay? = null
  private var file: File? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopRecording()
      return START_NOT_STICKY
    }
    if (recorder != null) return START_NOT_STICKY
    val code = intent?.getIntExtra(EXTRA_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
    @Suppress("DEPRECATION")
    val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java) else intent?.getParcelableExtra(EXTRA_DATA)
    val mic = intent?.getBooleanExtra(EXTRA_MIC, false) == true
    // startForeground must come before getMediaProjection (Android 14)
    val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0
    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), type)
    if (code != Activity.RESULT_OK || data == null) {
      fail(getString(R.string.capture_denied))
      return START_NOT_STICKY
    }
    try {
      start(code, data, mic)
    } catch (e: Exception) {
      fail(e.message ?: e.toString())
    }
    return START_NOT_STICKY
  }

  private fun start(code: Int, data: Intent, mic: Boolean) {
    val pm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    val proj = pm.getMediaProjection(code, data) ?: throw IllegalStateException(getString(R.string.capture_denied))
    projection = proj
    proj.registerCallback(object : MediaProjection.Callback() {
      override fun onStop() = stopRecording()
    }, Handler(Looper.getMainLooper()))
    val metrics = resources.displayMetrics
    val (w, h) = CaptureState.size(metrics.widthPixels, metrics.heightPixels)
    val out = File(CaptureState.folder(this), "TakaraGet-capture-${System.currentTimeMillis()}.mp4")
    file = out
    @Suppress("DEPRECATION")
    val rec = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
    if (mic) rec.setAudioSource(MediaRecorder.AudioSource.MIC)
    rec.setVideoSource(MediaRecorder.VideoSource.SURFACE)
    rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
    rec.setOutputFile(out.path)
    rec.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
    if (mic) {
      rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
      rec.setAudioEncodingBitRate(128_000)
      rec.setAudioSamplingRate(44_100)
    }
    rec.setVideoSize(w, h)
    rec.setVideoFrameRate(30)
    rec.setVideoEncodingBitRate(6_000_000)
    rec.prepare()
    recorder = rec
    display = proj.createVirtualDisplay("TakaraGet capture", w, h, metrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, rec.surface, null, null)
    rec.start()
    CaptureState.error.value = null
    CaptureState.recording.value = true
  }

  private fun stopRecording() {
    val rec = recorder
    recorder = null
    var kept: File? = null
    if (rec != null) {
      kept = try {
        rec.stop()
        file
      } catch (_: RuntimeException) {
        // stop() throws when nothing was recorded; the file is unusable
        file?.delete()
        null
      }
      rec.release()
    }
    display?.release()
    display = null
    projection?.stop()
    projection = null
    if (kept != null) CaptureState.last.value = kept
    CaptureState.recording.value = false
    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  private fun fail(message: String) {
    CaptureState.error.value = message
    stopRecording()
  }

  override fun onDestroy() {
    if (recorder != null) stopRecording()
    super.onDestroy()
  }

  private fun notification(): Notification {
    val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
    nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.capture_channel), NotificationManager.IMPORTANCE_LOW))
    val stop = PendingIntent.getService(this, 1, Intent(this, CaptureService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    return NotificationCompat.Builder(this, CHANNEL)
      .setSmallIcon(android.R.drawable.presence_video_online)
      .setContentTitle(getString(R.string.capture_recording))
      .setOngoing(true)
      .addAction(0, getString(R.string.capture_stop), stop)
      .build()
  }

  companion object {
    private const val CHANNEL = "capture"
    private const val NOTIFICATION_ID = 7301
    const val ACTION_STOP = "wtf.tonho.omniget.capture.STOP"
    const val EXTRA_CODE = "code"
    const val EXTRA_DATA = "data"
    const val EXTRA_MIC = "mic"

    fun start(context: Context, code: Int, data: Intent, mic: Boolean) {
      val i = Intent(context, CaptureService::class.java).putExtra(EXTRA_CODE, code).putExtra(EXTRA_DATA, data).putExtra(EXTRA_MIC, mic)
      context.startForegroundService(i)
    }

    fun stop(context: Context) {
      context.startService(Intent(context, CaptureService::class.java).setAction(ACTION_STOP))
    }
  }
}
