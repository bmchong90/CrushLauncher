package com.crushlauncher.media.viz

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.SystemClock
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.runtime.Composable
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

/** Which video and how far in, as last reported by the playing page (every 2 s), and when: a page built right after picks up there. */
private const val TUBE_ORIGIN = "https://crushlauncher.app"

/** Title and channel of the video on screen, for the channel's details corner; null until one plays. */
internal object TubeCaption { val info = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, String>?>(null) }

private object TubeResume {
    @Volatile var at = 0
    @Volatile var sec = 0
    @Volatile var time = 0L
    fun fresh() = SystemClock.elapsedRealtime() - time < RESUME_MS
}

/** The player page: a 16:9 player cropped to fill the screen, muted, no controls; tells the app when it plays and where it is. */
private fun page(ids: List<String>, at: Int, start: Int) = """
<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>
html,body{margin:0;height:100%;background:#000;overflow:hidden}
#w{position:absolute;top:50%;left:50%;width:max(100vw,177.78vh);height:max(56.25vw,100vh);transform:translate(-50%,-50%) scale(1.12);pointer-events:none}
#p{width:100%;height:100%}
</style></head><body><div id="w"><div id="p"></div></div><script>
var ids=${ids.joinToString(",", "[", "]") { "\"$it\"" }}, at=$at, player=null, fails=0, want=true; // want: the app wants it playing (a stray pause resumes)
function next(){ at=(at+1)%ids.length; player.loadVideoById({videoId:ids[at], startSeconds:120}); }
function onYouTubeIframeAPIReady(){
  player=new YT.Player('p',{videoId:ids[at],playerVars:{autoplay:1,mute:1,controls:0,disablekb:1,fs:0,iv_load_policy:3,modestbranding:1,playsinline:1,rel:0,cc_load_policy:0,start:$start,origin:location.origin,widget_referrer:location.href},
    events:{
      onReady:function(e){e.target.mute();e.target.playVideo();try{e.target.unloadModule("captions");e.target.unloadModule("cc");}catch(x){}},
      onStateChange:function(e){ if(e.data===1){fails=0;Crush.playing();var d=player.getVideoData()||{};Crush.info(d.title||"",d.author||"");} if(e.data===0) next(); if(e.data===2&&want) player.playVideo(); },
      onError:function(e){ Crush.log("error "+e.data+" "+ids[at]); if(++fails<ids.length) next(); }
    }});
  setInterval(function(){ try{ Crush.at(at, Math.floor(player.getCurrentTime())); }catch(x){} }, 2000);
}
</script><script src="https://www.youtube.com/iframe_api"></script></body></html>
"""

private class Bridge(val view: WebView) {
    @JavascriptInterface fun playing() { view.post { view.animate().alpha(1f).setDuration(600).start() } } // only once the picture moves: no player chrome shows
    @JavascriptInterface fun log(s: String) { android.util.Log.i("CrushTube", s) }
    @JavascriptInterface fun info(title: String, channel: String) { TubeCaption.info.value = title.takeIf { it.isNotBlank() }?.let { it to channel } }
    @JavascriptInterface fun at(i: Int, s: Int) { TubeResume.at = i; TubeResume.sec = s; TubeResume.time = SystemClock.elapsedRealtime() }
}

@SuppressLint("SetJavaScriptEnabled")
/** A WebView that never takes focus or keys: once it held focus, OK paused the video (showing YouTube's overlay) and the arrows seeked. */
private class QuietWebView(context: Context) : WebView(context) {
    override fun requestFocus(direction: Int, previouslyFocusedRect: android.graphics.Rect?) = false
    override fun dispatchKeyEvent(event: android.view.KeyEvent) = false
}

private fun tubeView(context: Context): WebView = QuietWebView(context).apply {
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    setBackgroundColor(Color.BLACK)
    alpha = 0f
    isFocusable = false; isFocusableInTouchMode = false // the remote never lands in the page
    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.mediaPlaybackRequiresUserGesture = false
    webChromeClient = object : WebChromeClient() {
        override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean = true // the page's console is noise; the player's errors reach logcat through Crush.log
    }
    addJavascriptInterface(Bridge(this), "Crush")
    val resume = TubeResume.fresh()
    val at = if (resume) TubeResume.at.coerceIn(0, WalkVideos.lastIndex) else WalkVideos.indices.random()
    val start = if (resume) TubeResume.sec else (120..900).random() // fresh: a few minutes in, past any intro
    // The embed refuses pages without a real https origin and referrer (error 152/153); this gives the page one of its own.
    loadDataWithBaseURL(TUBE_ORIGIN, page(WalkVideos, at, start), "text/html", "utf-8", null)
}

/** The "Night walks" wallpaper: long POV walks and drives from YouTube, playing only while the app is in front and the channel is on screen. */
@Composable
fun YouTubeWallViz(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { tubeView(context) }
    val visible = LocalAnimate.current
    val state = remember { booleanArrayOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED), true, false) } // in front, seen, running
    fun apply() {
        val run = state[0] && state[1]
        if (run == state[2]) return
        state[2] = run
        if (run) { view.onResume(); view.evaluateJavascript("want=true;window.player&&player.playVideo()", null) }
        else { view.evaluateJavascript("want=false;window.player&&player.pauseVideo()", null); view.onPause() }
    }
    DisposableEffect(owner, view) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) { state[0] = false; apply() } else if (e == Lifecycle.Event.ON_START) { state[0] = true; apply() }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); view.loadUrl("about:blank"); view.destroy() }
    }
    SideEffect { state[1] = visible; apply() }
    AndroidView({ view }, modifier)
}
