package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.olcayaksoy01.olcstream.app
import com.olcayaksoy01.olcstream.core.FilmFeed
import com.olcayaksoy01.olcstream.core.WebVideo
import com.olcayaksoy01.olcstream.core.WebVideoList
import kotlinx.coroutines.delay

private fun android.content.Context.openOutside(address: String) {
    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) {}
}

/** Televizyonun eski WebView'ü (66) sesi çalar ama görüntüyü siyah bırakır, orada YouTube'un kendi uygulaması açılır. */
private fun android.content.Context.openYouTube(video: WebVideo): Boolean {
    val chrome = runCatching { Regex("Chrome/(\\d+)").find(android.webkit.WebSettings.getDefaultUserAgent(this))?.groupValues?.get(1)?.toInt() }.getOrNull() ?: return false
    if (chrome >= 71) return false
    return listOf("com.google.android.youtube.tv", "com.google.android.youtube").any { name ->
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(video.page)).setPackage(name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); android.widget.Toast.makeText(this, tr("YouTube'da açılıyor. Olc Stream'i yeniden açınca bu sayfaya dönersin."), android.widget.Toast.LENGTH_LONG).show(); true } catch (_: ActivityNotFoundException) { false }
    }
}

/** Üstte video, altta aynı listenin öteki yayınları. Televizyonda ve yan tutulan telefonda video bütün ekranı kaplar. */
@Composable
fun WebPlayerScreen(navigator: Navigator, video: WebVideo, list: WebVideoList) {
    val context = LocalContext.current
    var hasFailed by remember(video.id) { mutableStateOf(false) }
    val isTv = LocalIsTv.current
    var isOutside by remember { mutableStateOf(isTv) }
    LaunchedEffect(Unit) {
        context.app.radio.stop(); context.app.playback.stop()
        if (isTv && FilmFeed.videoId.matches(video.id) && context.openYouTube(video)) { context.app.leftPlace = navigator.savedPlace(); navigator.video = null } else isOutside = false
    }
    if (isOutside) { Box(Modifier.fillMaxSize().background(Color.Black)); return }
    val isFull = LocalIsTv.current || LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    val player: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier.background(Color.Black), Alignment.Center) {
            if (!hasFailed) YouTubePlayer(video, showsControls = !list.isLive) { hasFailed = true }
            if (hasFailed) Column(Modifier.fillMaxSize().background(Color.Black), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Text(tr("Bu video burada açılmıyor."), color = Color.White)
                Button({ context.openOutside(video.page) }, Modifier.tvFocus(CardShape, first = true)) { Text(tr("YouTube'da aç")) }
            }
        }
    }
    if (isFull) { player(Modifier.fillMaxSize()); return }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopBar(video.name, { navigator.video = null }) { BarButton(Icons.AutoMirrored.Rounded.OpenInNew, tr("YouTube'da aç")) { context.openOutside(video.page) } }
        player(Modifier.fillMaxWidth().aspectRatio(16 / 9f))
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list.videos, key = { it.id }) { other ->
                FramedCard(isSelected = other.id == video.id, onClick = { navigator.video = other to list }) {
                    Artwork(other.picture, " ", Modifier.width(112.dp).aspectRatio(16 / 9f), shape = ChipShape)
                    Text(other.name, Modifier.weight(1f), maxLines = 2)
                }
            }
        }
    }
}

/** YouTube'un kendi gömülü oynatıcısı. Reklamlara ve denetimlere dokunulmaz. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubePlayer(video: WebVideo, showsControls: Boolean, onFailure: () -> Unit) {
    if (!FilmFeed.videoId.matches(video.id)) { onFailure(); return }
    val context = LocalContext.current
    val view = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            setBackgroundColor(android.graphics.Color.BLACK)
            webChromeClient = WebChromeClient()
        }
    }
    val state = remember { object { var wanted = video; var isLoaded = false; var fail = onFailure; var hasStarted = false; var triesChannel = false } }
    // YouTube'un oynatıcısı Chrome 71 ve sonrasını ister. Eski televizyonlarda eksik işlev, ancak sayfa çerçevesiz açılırsa eklenebilir.
    val isOld = remember { (Regex("Chrome/(\\d+)").find(view.settings.userAgentString)?.groupValues?.get(1)?.toIntOrNull() ?: 999) < 71 }
    state.fail = onFailure
    fun open(address: String) = view.loadUrl("${address}autoplay=1&playsinline=1&rel=0&controls=${if (showsControls) 1 else 0}", mapOf("Referer" to ORIGIN))
    fun play() { if (isOld) { state.triesChannel = false; open("https://www.youtube.com/embed/${state.wanted.id}?") } else if (state.isLoaded) view.evaluateJavascript("play('${state.wanted.id}', '${state.wanted.channel?.takeIf { Regex("UC[\\w-]+").matches(it) }.orEmpty()}')", null) }
    DisposableEffect(Unit) {
        view.addJavascriptInterface(object {
            @JavascriptInterface fun failed(id: String) { view.post { if (id == state.wanted.id) state.fail() } }
            @JavascriptInterface fun started(id: String) { view.post { if (id == state.wanted.id) state.hasStarted = true } }
        }, "olcstream")
        view.webViewClient = object : WebViewClient() {
            override fun onPageStarted(page: WebView, url: String?, icon: android.graphics.Bitmap?) { if (isOld) page.evaluateJavascript(MICROTASK, null) }
            override fun onPageFinished(page: WebView, url: String?) { if (!isOld) { state.isLoaded = true; play() } }
            override fun shouldOverrideUrlLoading(page: WebView, request: WebResourceRequest): Boolean {
                // Oynatıcıdaki YouTube bağlantıları oynatıcının yerine geçmez, dışarıda açılır.
                if (!request.isForMainFrame) return false
                if (request.url.scheme == "https") context.openOutside(request.url.toString())
                return true
            }
        }
        // YouTube gömülü oynatıcıdan, onu gösteren uygulamanın kimliğini ister.
        if (!isOld) view.loadDataWithBaseURL(ORIGIN, page.replace("CONTROLS", if (showsControls) "1" else "0"), "text/html", "utf-8", null)
        onDispose { view.stopLoading(); view.destroy() }
    }
    LaunchedEffect(video.id) {
        state.wanted = video
        state.hasStarted = false
        play()
        // Oynatıcı hata bildirmeden siyah kalabilir, ekran yazısız bekletilmez.
        for (second in 1..30) {
            delay(1_000)
            if (isOld) view.evaluateJavascript(LOOK) { found ->
                if (found == "1") state.hasStarted = true
                else if (found == "-1") {
                    val channel = video.channel?.takeIf { Regex("UC[\\w-]+").matches(it) }
                    if (channel != null && !state.triesChannel) { state.triesChannel = true; open("https://www.youtube.com/embed/live_stream?channel=$channel&") } else state.fail()
                }
            }
            if (state.hasStarted) break
        }
        if (!state.hasStarted) state.fail()
    }
    AndroidView({ (view.parent as? ViewGroup)?.removeView(view); view }, Modifier.fillMaxSize())
}

private const val ORIGIN = "https://com.olcayaksoy01.olcstream"
private const val MICROTASK = "if(!window.queueMicrotask)window.queueMicrotask=function(f){Promise.resolve().then(f)}"
/** 1: oynuyor, -1: oynatıcı hata yazdı, 0: bekliyor. */
private const val LOOK = "(function(){var v=document.querySelector('video');if(v&&v.currentTime>0)return 1;return document.querySelector('.ytp-error')?-1:0})()"

private val page = """
<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,#box,iframe{margin:0;width:100%;height:100%;border:0;background:#000;overflow:hidden}</style></head><body><div id="box"></div><script>
var player=null,ready=false,wanted="",channel="";
function play(id,channelID){wanted=id;channel=channelID;if(player&&ready)player.loadVideoById(id);else if(window.YT&&YT.Player)build("https://www.youtube.com/embed/"+id+"?")}
function build(address){ready=false;var started=wanted;
document.getElementById("box").innerHTML='<iframe id="p" allow="autoplay; encrypted-media; fullscreen" allowfullscreen></iframe>';
document.getElementById("p").src=address+"enablejsapi=1&playsinline=1&autoplay=1&controls=CONTROLS&rel=0&origin="+encodeURIComponent(location.origin);
player=new YT.Player("p",{events:{
onReady:function(e){ready=true;if(started!==wanted)e.target.loadVideoById(wanted);else e.target.playVideo()},
onStateChange:function(e){if(e.data===YT.PlayerState.PLAYING)olcstream.started(wanted);if(e.data===YT.PlayerState.ENDED&&channel)useChannel()},
onError:function(){if(channel)useChannel();else olcstream.failed(wanted)}}})}
// Canlı yayının adresi değişmiş: kanalın o anki yayını denenir.
function useChannel(){var address="https://www.youtube.com/embed/live_stream?channel="+channel+"&";channel="";build(address)}
function onYouTubeIframeAPIReady(){if(wanted&&!player)play(wanted,channel)}
</script><script src="https://www.youtube.com/iframe_api"></script></body></html>
""".trimIndent()

/** Yayıncının veya platformun resmî sayfası, olduğu gibi. Oraya yazılanları uygulama okumaz. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SiteScreen(navigator: Navigator, title: String, address: String) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var full by remember { mutableStateOf<View?>(null) }
    val chrome = remember {
        object : WebChromeClient() {
            var callback: CustomViewCallback? = null
            // Sitenin oynatıcısındaki tam ekran düğmesi.
            override fun onShowCustomView(view: View, callback: CustomViewCallback) { this.callback = callback; full = view; (activity?.window?.decorView as? FrameLayout)?.addView(view, FrameLayout.LayoutParams(-1, -1)) }
            override fun onHideCustomView() { (full?.parent as? ViewGroup)?.removeView(full); full = null; callback?.onCustomViewHidden(); callback = null }
        }
    }
    val view = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webChromeClient = chrome
            webViewClient = object : WebViewClient() {
                // "intent:" gibi bağlantılar başka uygulama açmasın.
                override fun shouldOverrideUrlLoading(page: WebView, request: WebResourceRequest) = request.url.scheme != "https" && request.url.scheme != "http"
            }
            loadUrl(address)
        }
    }
    LaunchedEffect(Unit) { context.app.radio.stop() }
    DisposableEffect(Unit) { onDispose { chrome.onHideCustomView(); view.stopLoading(); view.destroy() } }
    BackHandler { if (full != null) chrome.onHideCustomView() else if (view.canGoBack()) view.goBack() else navigator.back() }
    Column(Modifier.fillMaxSize()) {
        TopBar(title, navigator::back) { BarButton(Icons.AutoMirrored.Rounded.OpenInNew, tr("Tarayıcıda aç")) { context.openOutside(address) } }
        AndroidView({ view }, Modifier.weight(1f).fillMaxWidth())
    }
}
