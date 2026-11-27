package com.crushlauncher.media.viz

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.crushlauncher.ui.theme.CrushColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.crushlauncher.media.LocalAnimate
import com.crushlauncher.media.sampleScreenColors

// shortcut: YouTube's embedded player as a muted, uncontrolled background with UI over it, which YouTube's API terms do not
// allow; a personal test of long POV footage (owner's call). Videos that refuse embedding are skipped.
/** Long POV night walks and drives on YouTube (Rambalac's Tokyo walks, Shuto Expressway drives), played in turn. */
internal val WalkVideos = listOf(
    "vIHqeSreaUY", // Night Tokyo walk, Meidaimae to Takaido (Rambalac)
    "H_7AJOdSOPM", // Tokyo night drive, 3 h unedited, Shuto Expressway
    "kEr_lGSdLjI", // Night Tsukishima walk (Rambalac)
    "AVzdfRpE9Q0", // Tokyo night drive (Shuto Expressway)
    "nhTdIQBpB5k", // Night Tokyo (Rambalac)
    "NHE82sHOXv0", // Tokyo Bay Aqua-Line to Yokohama at night
    "s3br5XR_-oU", // Evening Ueno sakura walk (Rambalac)
    "A8keUEecTcI", // Old Tokyo night drive, Ueno to Asakusa
    "aC9ygYgoNlY", // Snow walk in Ueno Park (Rambalac)
    "27xXkS35BTc", // Tokyo night drive
    "fg0e3PjP0Mc", // Shuto Expressway to Gate Bridge at night
    "0HYq9kTOT70", // Tokyo night drive 2016
)

/** Ryan Celsius's own long night-drive mixes (the owner's picks). */
internal val CelsiusVideos = listOf(
    "u9j8t7d-Gv4",
    "8j1bKSoVg1E",
    "9DCnb_5TtOE",
)

/** Which video and how far in, as last reported by the playing page (every 2 s), and when: a page built right after picks up there. */
private const val TUBE_ORIGIN = "https://crushlauncher.app"

/** Title and channel of the video on screen, for the channel's details corner; null until one plays. */
internal object TubeCaption { val info = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, String>?>(null) }

private object TubeResume {
    @Volatile var ids: List<String> = emptyList() // the wallpaper's list: another YouTube wallpaper starts on its own
    @Volatile var at = 0
    @Volatile var sec = 0
    @Volatile var time = 0L
    fun fresh(list: List<String>) = list == ids && SystemClock.elapsedRealtime() - time < RESUME_MS
}

/** The player page: a 16:9 player cropped to fill the screen, muted, no controls; tells the app when it plays and where it is. */
private fun page(ids: List<String>, at: Int, start: Int) = """
<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>
html,body{margin:0;height:100%;background:#000;overflow:hidden}
#w{position:absolute;top:50%;left:50%;width:640px;height:360px;transform:translate(-50%,-50%);pointer-events:none}
#p{width:100%;height:100%}
</style></head><body><div id="w"><div id="p"></div></div><script>
// YouTube picks the stream from the player's size in device pixels (page pixels x 2 here, with the desktop user agent below):
// a 640x360 player gets 720p. 720p,
// not 1080p: on the Shield a 1080p stream nearly triples the GPU time of every frame (4 -> 11 ms) and Home starts dropping frames.
// It is scaled to cover the screen, a little over to crop the edges.
function fit(){ var k=Math.max(innerWidth/640, innerHeight/360)*1.12; document.getElementById('w').style.transform='translate(-50%,-50%) scale('+k+')'; }
fit(); addEventListener('resize', fit);
var ids=${ids.joinToString(",", "[", "]") { "\"$it\"" }}, at=$at, player=null, fails=0, want=true; // want: the app wants it playing (a stray pause resumes)
var shown=false, fresh=true, showT=null, bufT=null; // fresh: a new or resumed video, whose title and logo overlays show for its first seconds
function show(ms){ clearTimeout(showT); showT=setTimeout(function(){ if(!shown){ shown=true; Crush.show(true); } }, ms); }
function hide(){ clearTimeout(showT); clearTimeout(bufT); if(shown){ shown=false; Crush.show(false); } }
function nocc(){ try{ player.unloadModule("captions"); player.unloadModule("cc"); player.setOption("captions","track",{}); }catch(x){} } // as a desktop page it shows auto-captions ("[Music]")
function hd(){ try{ player.setPlaybackQualityRange("hd720","hd720"); player.setPlaybackQuality("hd720"); }catch(x){} } // asks for 720p (YouTube may still adapt down)
function next(){ hide(); fresh=true; at=(at+1)%ids.length; player.loadVideoById({videoId:ids[at], startSeconds:120, suggestedQuality:"hd720"}); hd(); }
function onYouTubeIframeAPIReady(){
  player=new YT.Player('p',{videoId:ids[at],playerVars:{autoplay:1,mute:1,controls:0,disablekb:1,fs:0,iv_load_policy:3,modestbranding:1,playsinline:1,rel:0,cc_load_policy:0,vq:"hd720",start:$start,origin:location.origin,widget_referrer:location.href},
    events:{
      onReady:function(e){e.target.mute();hd();nocc();e.target.playVideo();},
      onStateChange:function(e){
        if(e.data===1){ if(fresh) hd(); nocc(); fails=0; clearTimeout(bufT); show(fresh?3500:400); fresh=false; var d=player.getVideoData()||{}; Crush.info(d.title||"",d.author||""); }
        if(e.data===0) next();
        if(e.data===2){ hide(); fresh=true; if(want) player.playVideo(); } // paused: YouTube draws its title, logo and pause mark (again on resuming)
        if(e.data===3){ clearTimeout(bufT); bufT=setTimeout(hide, 1200); } // a long stall shows its spinner
      },
      onError:function(e){ Crush.log("error "+e.data+" "+ids[at]); if(++fails<ids.length) next(); }
    }});
  setInterval(function(){ try{ Crush.at(at, Math.floor(player.getCurrentTime())); }catch(x){} nocc(); }, 2000);
}
</script><script src="https://www.youtube.com/iframe_api"></script></body></html>
"""

private class Bridge(val view: WebView, val ids: List<String>) {
    @Volatile var onShown: (Boolean) -> Unit = {}
    @Volatile var shown = false // the page's last word, for a channel that takes the page over while it plays
    /** The picture shows only while it plays clean: none of YouTube's overlays (title, logo, pause mark, spinner) are ever seen. */
    @JavascriptInterface fun show(on: Boolean) { shown = on; view.post { onShown(on) } }
    @JavascriptInterface fun log(s: String) { android.util.Log.i("CrushTube", s) }
    @JavascriptInterface fun info(title: String, channel: String) { TubeCaption.info.value = title.takeIf { it.isNotBlank() }?.let { it to channel } }
    @JavascriptInterface fun at(i: Int, s: Int) { TubeResume.ids = ids; TubeResume.at = i; TubeResume.sec = s; TubeResume.time = SystemClock.elapsedRealtime() }
}

@SuppressLint("SetJavaScriptEnabled")
/** A WebView that never takes focus or keys: once it held focus, OK paused the video (showing YouTube's overlay) and the arrows seeked. */
private class QuietWebView(context: Context) : WebView(context) {
    override fun requestFocus(direction: Int, previouslyFocusedRect: android.graphics.Rect?) = false
    override fun dispatchKeyEvent(event: android.view.KeyEvent) = false
}

private fun tubeView(context: Context, ids: List<String>, bridge: (Bridge) -> Unit): WebView = QuietWebView(context).apply {
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    setBackgroundColor(Color.BLACK)
    isFocusable = false; isFocusableInTouchMode = false // the remote never lands in the page
    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.mediaPlaybackRequiresUserGesture = false
    // A phone WebView gets 480p at most; as a desktop browser the embed offers its HD streams.
    settings.userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    webChromeClient = object : WebChromeClient() {
        override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean = true // the page's console is noise; the player's errors reach logcat through Crush.log
    }
    addJavascriptInterface(Bridge(this, ids).also(bridge), "Crush")
    val resume = TubeResume.fresh(ids)
    val at = if (resume) TubeResume.at.coerceIn(0, ids.lastIndex) else ids.indices.random()
    val start = if (resume) TubeResume.sec else (120..900).random() // fresh: a few minutes in, past any intro
    // The embed refuses pages without a real https origin and referrer (error 152/153); this gives the page one of its own.
    loadDataWithBaseURL(TUBE_ORIGIN, page(ids, at, start), "text/html", "utf-8", null)
}

/**
 * The page outlives its channel for a while (music paused, the channel gone): back within [KEEP_PLAYING_MS] it is still playing,
 * so it shows at once; within [KEEP_MS] it is at least loaded. Later it is destroyed and the next channel loads afresh.
 */
private object TubeKeep {
    private val main = Handler(Looper.getMainLooper())
    private var parked: Pair<WebView, Bridge>? = null
    private val pause = Runnable {
        parked?.let { (v, b) ->
            b.shown = false
            v.evaluateJavascript("want=false;shown=false;fresh=true;clearTimeout(showT);window.player&&player.pauseVideo()", null)
            v.onPause(); (v.parent as? ViewGroup)?.removeView(v)
        }
    }
    private val drop = Runnable { parked?.first?.let { (it.parent as? ViewGroup)?.removeView(it); it.loadUrl("about:blank"); it.destroy() }; parked = null }

    fun take(context: Context, ids: List<String>): Pair<WebView, Bridge>? {
        main.removeCallbacks(pause); main.removeCallbacks(drop)
        val p = parked ?: return null
        parked = null
        if (p.first.context === context && p.second.ids == ids) return p
        (p.first.parent as? ViewGroup)?.removeView(p.first); p.first.loadUrl("about:blank"); p.first.destroy() // another list, or a new activity
        return null
    }

    fun park(page: Pair<WebView, Bridge>) {
        take(page.first.context, emptyList()) // one parked page at most
        page.second.onShown = {}
        parked = page
        // Behind Home, still in the window: off screen a WebView pauses its video, and YouTube's pause screen would show on return.
        val v = page.first
        (v.parent as? ViewGroup)?.removeView(v)
        ((v.context as? Activity)?.window?.decorView as? ViewGroup)?.addView(v, 0)
        main.postDelayed(pause, KEEP_PLAYING_MS); main.postDelayed(drop, KEEP_MS)
    }
}

private const val KEEP_PLAYING_MS = 60_000L
private const val KEEP_MS = 10 * 60_000L

/** A YouTube wallpaper ("Night walks", "Ryan Celsius"): [videos] in turn, playing only while the app is in front and the channel is on screen. */
@Composable
fun YouTubeWallViz(videos: List<String>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val page = remember { TubeKeep.take(context, videos) ?: run { var b: Bridge? = null; tubeView(context, videos) { b = it } to b!! } }
    val view = page.first
    var shown by remember { mutableStateOf(page.second.shown) }
    page.second.onShown = { shown = it }
    val visible = LocalAnimate.current
    val state = remember { booleanArrayOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED), true, false) } // in front, seen, running
    fun apply() {
        val run = state[0] && state[1]
        if (run == state[2]) return
        state[2] = run
        if (run) { view.onResume(); view.evaluateJavascript("want=true;window.player&&player.playVideo()", null) }
        else {
            shown = false // veiled; only leaving the app pauses the page itself (onPause)
            view.evaluateJavascript("want=false;shown=false;fresh=true;clearTimeout(showT);window.player&&player.pauseVideo()", null)
            if (!state[0]) view.onPause()
        }
    }
    DisposableEffect(owner, view) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) { state[0] = false; apply() } else if (e == Lifecycle.Event.ON_START) { state[0] = true; apply() }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); TubeKeep.park(page) }
    }
    SideEffect { state[1] = visible; apply() }
    // The picture shows only while it plays clean, under a black veil otherwise (a Compose layer: cheap to fade).
    val veil by animateFloatAsState(if (shown) 0f else 1f, tween(if (shown) 800 else 250), label = "tube-veil")
    Box(modifier.sampleScreenColors(visible && shown)) {
        AndroidView({ (view.parent as? ViewGroup)?.removeView(view); view }, Modifier.fillMaxSize()) // a taken-over page still sits in its old holder
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = veil }.background(androidx.compose.ui.graphics.Color.Black))
        if (!shown && visible) TubeLoading(Modifier.align(Alignment.Center))
    }
}

/** While the video loads or stalls: three dim dots breathing in turn, after a short wait so a quick start shows nothing. */
@Composable
private fun TubeLoading(modifier: Modifier) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(500); appear.animateTo(1f, tween(600)) }
    val t by rememberInfiniteTransition(label = "tube-loading").animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "breath")
    Row(modifier.graphicsLayer { alpha = appear.value }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(3) { i ->
            Box(Modifier.size(5.dp).graphicsLayer { alpha = 0.15f + 0.45f * (0.5f + 0.5f * sin((t - i / 6f) * 2f * PI.toFloat())) }
                .background(CrushColors.Text, CircleShape))
        }
    }
}
