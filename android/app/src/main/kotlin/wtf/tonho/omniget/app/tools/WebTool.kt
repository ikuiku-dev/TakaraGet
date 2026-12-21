package wtf.tonho.omniget.app.tools

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import wtf.tonho.omniget.app.R
import wtf.tonho.omniget.app.ui.parts.str
import wtf.tonho.omniget.glass.controls.PlainIconButton
import wtf.tonho.omniget.glass.controls.ProgressBar
import wtf.tonho.omniget.glass.icons.Sym
import wtf.tonho.omniget.glass.nav.BackButton
import wtf.tonho.omniget.glass.nav.GlassScaffold
import wtf.tonho.omniget.glass.nav.TitleMode

/** A desktop Chrome user agent for sites that only offer their web app to computers */
const val DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"

/** What the address bar's text should open: a URL as is, a bare host with https, anything else as a search */
fun addressToUrl(text: String): String? {
  val t = text.trim()
  if (t.isEmpty()) return null
  if (t.startsWith("http://", true) || t.startsWith("https://", true)) return t
  if (!t.contains(' ') && t.contains('.') && !t.startsWith('.') && !t.endsWith('.')) return "https://$t"
  return "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(t, "UTF-8")
}

/** Only web pages load inside; mail and phone links go to the phone's own apps; other schemes are dropped */
fun webAction(url: String): String = when (url.substringBefore(':', "").trim().lowercase()) {
  "http", "https" -> "load"
  "mailto", "tel", "sms", "geo" -> "external"
  else -> "block"
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebToolScreen(tool: Tool, onBack: () -> Unit, onDownload: (String) -> Unit) {
  val context = LocalContext.current
  val start = tool.web.orEmpty()
  var address by rememberSaveable { mutableStateOf(start) }
  var current by rememberSaveable { mutableStateOf(start) }
  var progress by remember { mutableFloatStateOf(0f) }
  var canBack by remember { mutableStateOf(false) }
  var pending by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
  val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
    pending?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data))
    pending = null
  }
  val web = remember {
    WebView(context).apply {
      settings.javaScriptEnabled = true
      settings.domStorageEnabled = true
      settings.mediaPlaybackRequiresUserGesture = true
      settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
      settings.allowFileAccess = false
      settings.allowContentAccess = false
      settings.loadWithOverviewMode = true
      settings.useWideViewPort = true
      settings.builtInZoomControls = true
      settings.displayZoomControls = false
      if (tool.desktopSite) settings.userAgentString = DESKTOP_UA
      CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
      webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
          val url = request.url.toString()
          return when (webAction(url)) {
            "load" -> false
            "external" -> { try { context.startActivity(Intent(Intent.ACTION_VIEW, request.url)) } catch (_: ActivityNotFoundException) {}; true }
            else -> true
          }
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
          url?.let { current = it; address = it }
          canBack = view.canGoBack()
        }
      }
      webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) { progress = newProgress / 100f }
        override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
          pending?.onReceiveValue(null)
          pending = callback
          return try { chooser.launch(params.createIntent()); true } catch (_: ActivityNotFoundException) { pending = null; false }
        }
      }
      setDownloadListener { url, _, _, _, _ -> if (webAction(url) == "load") onDownload(url) }
      if (start.isNotEmpty()) loadUrl(start)
    }
  }
  DisposableEffect(web) {
    onDispose {
      pending?.onReceiveValue(null)
      web.stopLoading()
      web.destroy()
    }
  }
  BackHandler(enabled = canBack) { web.goBack() }
  GlassScaffold(title = str(tool.title), titleMode = TitleMode.Inline, navigation = { BackButton(onBack) }, trailing = {
    PlainIconButton(Sym.arrowClockwise, str(R.string.web_reload), { web.reload() })
    PlainIconButton(Sym.squareAndArrowDown, str(R.string.web_download), { if (webAction(current) == "load") onDownload(current) })
    PlainIconButton(Sym.arrowUpForwardApp, str(R.string.web_open_browser), {
      try { context.startActivity(Intent(Intent.ACTION_VIEW, current.toUri())) } catch (_: Exception) {}
    })
  }) { padding ->
    Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      if (start.isEmpty()) Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        InputBox(address, { address = it }, str(R.string.web_address), Modifier.weight(1f), hint = str(R.string.web_address_hint))
        PlainIconButton(Sym.arrowUp, str(R.string.web_go), { addressToUrl(address)?.let { web.loadUrl(it) } })
      }
      if (progress in 0.01f..0.99f) ProgressBar(progress, Modifier.fillMaxWidth().padding(horizontal = 12.dp))
      AndroidView(factory = { web }, modifier = Modifier.fillMaxWidth().weight(1f).padding(bottom = padding.calculateBottomPadding()))
    }
  }
}

/** Which screen a tool opens */
@Composable
fun ToolRoute(id: String, onBack: () -> Unit, onDownload: (String) -> Unit, onLibrary: () -> Unit) {
  val t = tool(id)
  when {
    t == null -> androidx.compose.runtime.LaunchedEffect(Unit) { onBack() }
    t.web != null -> WebToolScreen(t, onBack, onDownload)
    t.library -> {
      androidx.compose.runtime.LaunchedEffect(Unit) { onLibrary() }
    }
    else -> ToolScreen(t, onBack) { NativePanel(t) }
  }
}
