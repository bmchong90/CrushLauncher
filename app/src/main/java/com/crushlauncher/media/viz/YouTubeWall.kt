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
    "-xlpV9JwPUU", // Night walk, Omotesando to Shinjuku (Rambalac)
    "8TTFCH_z_6I", // Night walk, Roppongi to Omotesando (Rambalac)
    "qBG88N1E5Ls", // Night walk, Shinagawa to Meguro (Rambalac)
    "6zJ0kb1AnZo", // Sunset Tokyo station to night Hamamatsucho (Rambalac)
    "Wj_KTVk5okU", // Evening Akihabara walk (Rambalac)
    "-2n3s4AuGnE", // Rainy Ikebukuro (Rambalac)
    "2-WW5aGRc7c", // Rainy Komagome to Nippori (Rambalac)
    "THCieaVk5wk", // Rainy Shibamata and Koiwa, evening to night (Rambalac)
    "NNhzYkXE1i4", // Rainy backstreets at night 5 (Rambalac)
    "Hndf5JRwUL0", // Backstreets at night 3, heavy rain (Rambalac)
    "GJZLXiNOqqA", // Evening Dotonbori to Osaka station (Rambalac)
    "Se15xH-IuMQ", // Rainy Kyoto (Rambalac)
    "-IOAZxejOns", // Snowy Asakusa at night (Rambalac)
    "B_qOTsePQ5o", // Snowy Tendo night walk (Rambalac)
)

/** Ryan Celsius's own long night-drive mixes (the owner's picks). */
internal val CelsiusVideos = listOf(
    "u9j8t7d-Gv4",
    "8j1bKSoVg1E",
    "9DCnb_5TtOE",
    "HaOUXMe5mJI",
    "2nUPM7Q77h4",
    "79Suucn6Y0o",
)

/** Retro Footage: 80s/90s city stock footage and VHS mixes, then 2000s-era Japanese dealer and store-demo discs and plasma/LCD demo loops. */
internal val CinematicVideos = listOf( // embeddable when added (oEmbed 200); no narration or logos as far as titles tell
    "U8xcAqP1FZA", // New York 1980s b-roll (Streamline Films)
    "LzXcVxRt_ZY", // Fly-through New York 1990s, WTC
    "V3V5X2mKUCo", // New York City 1997
    "4apX4NP0V5M", // New York 1988
    "ADAxxx-Ry-4", // New York at night 1995
    "3iwa6W6xnlY", // Los Angeles 1990s (Streamline Films)
    "SUh0PsW7XyI", // 405 freeway drive, 1988
    "NqzMJlufrJ0", // Las Vegas Strip drive, 1988
    "xsP8kZSf2xE", // Hong Kong 1990
    "iC1z6RUO9I8", // Tokyo 1989-1990
    "N-PNnLwYRO0", // Tokyo 1990
    "R0t9ogfCI3E", // San Francisco drive, 1995
    "S7WrRNYvucE", // Over Philadelphia, aerials 1995
    "-XCXdpDSIEk", // Night ride, Toronto 1986
    "aomdXRvm3H8", // Back to Miami 1986, VHS mix
    "yi7xviABZD8", // Back to New York 1989, VHS mix
    "95P9wgQiUFo", // Forgotten Chicago, 1980s VHS
)

/** Store and dealer TV demo reels: what played on the showroom TVs to sell the picture. */
internal val PromoVideos = listOf(
    "ctH0-IOI0Tg", // Samsung plasma/LCD old demo loop, 2 h (Dirtgarry)
    "DWSEqHY7jqE", // Panasonic plasma/LCD old demo loop, 1 h (Dirtgarry)
    "2Bi5TztnaqA", // Japanesque Harmony, 2003 Blu-ray cartridge dealer demo (Reely Interesting)
    "mRsWUZNFJO4", // Sony Qualia dealer demo, 2003 (Reely Interesting)
    "gUD9B-giPDA", // Sony BDZ-S77 Blu-ray cartridge dealer demo, 2003 (Reely Interesting)
    "y7E6iEEs2T8", // JVC-Victor Super VHS demo, 1988 (Reely Interesting)
    "8Y9_pmaGLKc", // Pioneer's Materials / Animals, 1990 MUSE Hi-Vision (Reely Interesting)
    "qDflyxnacnU", // Pioneer's Ordinary Europe, 1993 MUSE Hi-Vision (Reely Interesting)
    "L9EfSR1LvGY", // Sony's Okinawa Underwater, 1992 MUSE Hi-Vision (Reely Interesting)
    "IaB_7H2MM2E", // Toshiba's Visual Information, 1989 S-VHS BGV (Reely Interesting)
    "epwzc_eO-l8", // Japanese analog HDTV launch b-roll, 1994 (Reely Interesting)
    "4ZTRxLjknVk", // NHK's This Is Hi-Vision, 1987 (Reely Interesting)
    "Jdv-TYDHavI", // Shinzo Maeda, Yoshino's Magical Splendor, 1990 HDVS (Reely Interesting)
    "g5i4kgK2Z5w", // Hitachi's Dreamy Colors, 1998 HDVS (Reely Interesting)
    "gbBuBRY3iJ8", // This is Sony, 1989 HDVS (Reely Interesting)
    "f_uPJwsOs_A", // Sony HDL-2000 demonstration disc, 1988 (Reely Interesting)
    "JuotKIWllIo", // Sony's Coral Story, 1989 HDVS (Reely Interesting)
    "YW26YMe8iUQ", // Sony's Metamorphosis, 1990 HDVS (Reely Interesting)
    "-O9G-4GOpkk", // Panasonic's A Beautiful Dream, 1991 UNIHI (Reely Interesting)
    "aLcUkgHD2O8", // Panasonic in Norway, 1991 UNIHI (Reely Interesting)
    "2vybIQ5o1yQ", // Toshiba's 1985 Summer Festival in Japan (Reely Interesting)
    "lP4HKXicf-w", // Panasonic's Chateau de Versailles, 1991 UNIHI (Reely Interesting)
    "S0kq_Krzl6o", // JVC Victor's Great America, 1993 W-VHS (Reely Interesting)
    "dqCkd5Fr3sY", // Sony ED-Beta demo, Shiki no Oka: Summer
    "NOvOXBYRPbQ", // 1990s Beijing street b-roll, China, Betacam (Reely Interesting)
    "1rrI5lra0xY", // Paris, MUSE Hi-Vision / HDVS laserdisc (ispeedonthe405)
    "uqdN2-gvOOI", // Japanese HDTV standard test images, 1-inch HDVS mix (IXQ Lab)
    "yJJ3KZMvogc", // It's Real: Suzuka Grand Prix, 1993 Hi-Vision laserdisc (LaserVids)
    "RxOR2GRedmo", // Sony's Great American Scene: Weiku, 1986 Betamax Hi-Fi demo (Reely Interesting)
    "gDMtKrPYVjs", // Sony's Wing in the Wind, 1986 Super Hi-Band Betamax demo (Reely Interesting)
    "Zj-NcZsCRkk", // Masa Takagi's Pastel Color, 1982 laserdisc (Reely Interesting)
    "J6qBKxc-gfY", // JVC Victor's Green Horizon, 1987 QX VHD demo (Reely Interesting)
    "umXNxgflbWI", // Sony's Fireworks, 1987 laserdisc visual demo (Reely Interesting)
    "J-seBrJs4xk", // dip in the pool: A Scandinavian Essay, 1986 Victor AHD (Reely Interesting)
)

/** 2000s tuner scene and Japanese drift: meets, shows, street runs, D1GP, touge; mostly continuous footage, little talking. */
internal val TunerVideos = listOf(
    "Fy0SCwfH-XQ", // 1999 Import Showoff, San Diego Del Mar (Sak Vong)
    "8h1xJnefZdM", // APC early 2000s JDM Hot Import coverage (insultaned)
    "p2WPwm07ZZQ", // 1 hour of real Y2K tuner culture: HIN, NOPI, Showoff (Terra-SharkTV)
    "6HT218b0ONQ", // Early 2000s private run street racing (insultaned)
    "8jDRCl20Tp8", // Immortal Imports early 2000s street racing, Fontana/Ontario/West Covina (Carl Limbs)
    "_2wKHm22etg", // Hot Import Nights scene, import scene 2003 (Melrx7)
    "icK60g8goPg", // JDM Option Vol.9, D1 Ebisu 2004 (Understeerking)
    "GHgExWMG76o", // JDM Option Vol.10, D1GP 2004 final at Tsukuba (Understeerking)
    "OLoES9gn0wk", // Option Vol.74: Tsukuba TA, drift and Daikoku car meet (90s Japan Cars)
    "vJtcGUKtH2I", // Option Vol.60: drift, drag and tuned cars at Tsukuba (90s Japan Cars)
    "FmhfNmLkBB0", // Hashiriya hardcore underground racing, Osaka street drifting 2002 (BURSTspeed)
    "lSLBERz5PpI", // NOPI 2001 car show (Fox Fader World)
    "nFFRj6tkhdM", // 2000 NOPI Nationals at Atlanta Motor Speedway (CWooProductions)
    "oNHsrZXz-X8", // Car culture in 2000: Super Street Tour and NOPI Nationals (Mischief TV)
    "tFktabyB-1c", // Early 2000s import car scene in a small town (mhassett2000)
    "LxqegUHChL0", // JDM Option: night touge, all-Japan secret courses (Understeerking)
    "TLIXkj6MLqA", // JDM Option Vol.5, street tribe haven: touge tour (Understeerking)
    "AiPh8N97kEg", // Touge Maou championship, Hot-Version 2008 remaster (Best MOTORing)
    "xBG581hVcd8", // Hot-Version Vol.81, Touge Strongest Legend 2006 (Tyra Gney)
    "HKX2QSl86Nc", // V-OPT 115, 2003 D1GP Rd.5 Ebisu solo runs (Video Option)
    "7sHJbiLkuDM", // Signal Auto Silvias drift show, 2004 NOPI Nationals (Anthony Pagano)
    "4N-ljm766g4", // 2002 NOPI Nationals, East Coast Honda (disneyheadz)
    "po8FaahkFQM", // 2003 NOPI Nationals (Cruisin Nights)
    "RpvfQJmsN0Q", // NOPI Nationals 2004 Atlanta highlights (viper8739)
)

// Measured on 2026-11-27 from each stream's width/height (ytInitialPlayerResponse): YouTube pillarboxes these inside its 16:9 player.
private val Narrow43 = setOf(
    "U8xcAqP1FZA", "LzXcVxRt_ZY", "V3V5X2mKUCo", "4apX4NP0V5M", "ADAxxx-Ry-4", "3iwa6W6xnlY", "SUh0PsW7XyI", "NqzMJlufrJ0",
    "xsP8kZSf2xE", "iC1z6RUO9I8", "R0t9ogfCI3E", "S7WrRNYvucE", "-XCXdpDSIEk", "y7E6iEEs2T8",
    "IaB_7H2MM2E", "4ZTRxLjknVk", "Jdv-TYDHavI", "gbBuBRY3iJ8", "f_uPJwsOs_A", "2vybIQ5o1yQ", "lP4HKXicf-w", // promo reels, 960x720 embeds
    "4N-ljm766g4", "7sHJbiLkuDM", "FmhfNmLkBB0", "oNHsrZXz-X8", "po8FaahkFQM", "RpvfQJmsN0Q", "lSLBERz5PpI", // tuner scene, native 4:3 files
    "icK60g8goPg", "GHgExWMG76o", "LxqegUHChL0", "TLIXkj6MLqA", "OLoES9gn0wk", "vJtcGUKtH2I",
    "Fy0SCwfH-XQ", "8h1xJnefZdM", "6HT218b0ONQ", "_2wKHm22etg", "nFFRj6tkhdM", "AiPh8N97kEg", "HKX2QSl86Nc", // 16:9 files with 4:3 bars baked in (thumbnail check)
    "N-PNnLwYRO0", // a 16:9 file with the 4:3 picture pillarboxed inside it (bars baked in)
    "NOvOXBYRPbQ", "RxOR2GRedmo", "gDMtKrPYVjs", "Zj-NcZsCRkk", "J6qBKxc-gfY", "umXNxgflbWI", "rIzRs7510is", "J-seBrJs4xk", // 1.35 native files, Sony/JVC/Victor demo reels and Beijing b-roll
)

/** Which video and how far in, as last reported by the playing page (every 2 s), and when: a page built right after picks up there. */
private const val TUBE_ORIGIN = "https://crushlauncher.app"

/** Title and channel of the video on screen, for the channel's details corner; null until one plays. */
internal object TubeCaption { val info = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, String>?>(null) }

/** The "Next video" button: bumping it skips the playing YouTube wallpaper to its next video. */
internal object TubeControl { val skip = kotlinx.coroutines.flow.MutableStateFlow(0) }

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
// A 4:3 video is pillarboxed inside the 16:9 player: 4/3 more zoom pushes the bars off screen (top and bottom crop instead).
var narrow=${Narrow43.joinToString(",", "{", "}") { "\"$it\":1" }};
function fit(){ var k=Math.max(innerWidth/640, innerHeight/360)*1.12*(narrow[ids[at]]?4/3:1); document.getElementById('w').style.transform='translate(-50%,-50%) scale('+k+')'; }
addEventListener('resize', fit);
var ids=${ids.joinToString(",", "[", "]") { "\"$it\"" }}, at=$at, player=null, fails=0, want=true; // want: the app wants it playing (a stray pause resumes)
fit();
var shown=false, fresh=true, showT=null, bufT=null; // fresh: a new or resumed video, whose title and logo overlays show for its first seconds
function show(ms){ clearTimeout(showT); showT=setTimeout(function(){ if(!shown){ shown=true; Crush.show(true); } }, ms); }
function hide(){ clearTimeout(showT); clearTimeout(bufT); if(shown){ shown=false; Crush.show(false); } }
function nocc(){ try{ player.unloadModule("captions"); player.unloadModule("cc"); player.setOption("captions","track",{}); }catch(x){} } // as a desktop page it shows auto-captions ("[Music]")
function hd(){ try{ player.setPlaybackQualityRange("hd720","hd720"); player.setPlaybackQuality("hd720"); }catch(x){} } // asks for 720p (YouTube may still adapt down)
function next(){ hide(); fresh=true; at=(at+1)%ids.length; fit(); player.loadVideoById({videoId:ids[at], startSeconds:120, suggestedQuality:"hd720"}); hd(); }
function onYouTubeIframeAPIReady(){
  player=new YT.Player('p',{videoId:ids[at],playerVars:{autoplay:1,mute:1,controls:0,disablekb:1,fs:0,iv_load_policy:3,modestbranding:1,playsinline:1,rel:0,cc_load_policy:0,vq:"hd720",start:$start,origin:location.origin,widget_referrer:location.href},
    events:{
      onReady:function(e){fit();e.target.mute();hd();nocc();e.target.playVideo();},
      onStateChange:function(e){
        if(e.data===1){ fit(); if(fresh) hd(); nocc(); fails=0; clearTimeout(bufT); show(fresh?3500:400); fresh=false; var d=player.getVideoData()||{}; Crush.info(d.title||"",d.author||""); }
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
    @Volatile var info: Pair<String, String>? = null // the page's last caption, for a channel that takes it over
    @JavascriptInterface fun info(title: String, channel: String) { info = title.takeIf { it.isNotBlank() }?.let { it to channel }; TubeCaption.info.value = info }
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

/** A YouTube wallpaper (Rambalac, Ryan Celsius, ...): [videos] in turn, playing only while the app is in front and the channel is on screen. */
@Composable
fun YouTubeWallViz(videos: List<String>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val page = remember { TubeKeep.take(context, videos) ?: run { var b: Bridge? = null; tubeView(context, videos) { b = it } to b!! }.also { TubeCaption.info.value = it.second.info } } // a new page has none yet: the last wallpaper's caption goes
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
    LaunchedEffect(view) {
        var seen = TubeControl.skip.value
        TubeControl.skip.collect { if (it != seen) { seen = it; view.evaluateJavascript("window.player&&next()", null) } }
    }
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
