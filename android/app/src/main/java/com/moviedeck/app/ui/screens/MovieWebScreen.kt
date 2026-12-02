package com.moviedeck.app.ui.screens

import android.content.Context
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import com.moviedeck.app.ui.theme.LocalDeckPalette
import com.moviedeck.app.ui.theme.tvFocused

const val WEB_ORIGIN = "https://appassets.androidplatform.net"

/** Tab landing pages inside the bundled MovieDeck web app. */
val WEB_TAB_PATHS = mapOf(
    "discover" to "/",
    "movies" to "/genre/action-movies/",
    "series" to "/genre/action-adventure-tv-shows/"
)

/** Prerendered genre pages bundled in the APK, for the category chip row. */
val MOVIE_GENRES = listOf(
    "💥 Action" to "action-movies",
    "🧭 Adventure" to "adventure-movies",
    "🎨 Animation" to "animation-movies",
    "😂 Comedy" to "comedy-movies",
    "🚔 Crime" to "crime-movies",
    "🎭 Drama" to "drama-movies",
    "👨‍👩‍👧 Family" to "family-movies",
    "🐉 Fantasy" to "fantasy-movies",
    "🏛️ History" to "history-movies",
    "👻 Horror" to "horror-movies",
    "🎵 Music" to "music-movies",
    "🕵️ Mystery" to "mystery-movies",
    "💕 Romance" to "romance-movies",
    "🚀 Sci-Fi" to "science-fiction-movies",
    "😱 Thriller" to "thriller-movies",
    "⚔️ War" to "war-movies"
)

val TV_GENRES = listOf(
    "💥 Action & Adventure" to "action-adventure-tv-shows",
    "🎨 Animation" to "animation-tv-shows",
    "😂 Comedy" to "comedy-tv-shows",
    "🚔 Crime" to "crime-tv-shows",
    "🎓 Documentary" to "documentary-tv-shows",
    "🎭 Drama" to "drama-tv-shows",
    "👨‍👩‍👧 Family" to "family-tv-shows",
    "🧸 Kids" to "kids-tv-shows",
    "🕵️ Mystery" to "mystery-tv-shows",
    "📰 News" to "news-tv-shows",
    "📸 Reality" to "reality-tv-shows",
    "🚀 Sci-Fi & Fantasy" to "sci-fi-fantasy-tv-shows",
    "🧼 Soap" to "soap-tv-shows",
    "🎤 Talk" to "talk-tv-shows"
)

/**
 * Creates (once) and returns the shared WebView so the shell can preload the
 * web app in the background right after sign-in.
 */
fun ensureWebViewCreated(context: android.content.Context, holder: WebViewHolder): WebView {
    holder.view?.let { return it }
    val client = object : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest
        ): WebResourceResponse? = siteAssetLoader(context).shouldInterceptRequest(request.url)

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest
        ): Boolean {
            val url = request.url
            // Allow everything inside iframes (the stream embeds). For the main
            // frame, only our own bundled origin is allowed: every external
            // top-frame hop is an ad redirect from an embed provider, so it is
            // blocked instead of being handed to the browser.
            if (!request.isForMainFrame) return false
            if (url.host == "appassets.androidplatform.net") return false
            android.util.Log.w("MovieDeckWeb", "blocked main-frame redirect to $url")
            return true
        }

        override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
            holder.loading = true
        }

        override fun onPageFinished(view: WebView, url: String) {
            holder.loading = false
            if (isPrerenderedPage(url)) {
                view.evaluateJavascript(PRERENDER_HELPERS, null)
            }
            // Re-apply the phone fullscreen player CSS after any page load
            if (holder.playerOpen) {
                view.evaluateJavascript(
                    "(function(){var e=document.getElementById('md-phone-fs');" +
                        "if(!e){e=document.createElement('style');e.id='md-phone-fs';" +
                        "document.head.appendChild(e);}" +
                        "e.textContent='$PHONE_PLAYER_CSS';})()",
                    null
                )
            }
            if (!holder.preferChips) {
                view.requestFocus()
            }
        }
    }
    val web = createMovieWebView(context, client, holder)
    holder.view = web
    return web
}

// Lazily-built asset loader shared by every WebView this process creates.
@Volatile
private var cachedLoader: WebViewAssetLoader? = null

private val loaderLock = Any()

private fun siteAssetLoader(context: android.content.Context): WebViewAssetLoader {
    cachedLoader?.let { return it }
    synchronized(loaderLock) {
        cachedLoader?.let { return it }
        return WebViewAssetLoader.Builder()
            .setDomain("appassets.androidplatform.net")
            .addPathHandler("/", SiteAssetsPathHandler(context.applicationContext))
            .build()
            .also { cachedLoader = it }
    }
}

/** Holds the single, persistent MovieDeck WebView shared by Discover/Movies/Series tabs. */
class WebViewHolder {
    var view by mutableStateOf<WebView?>(null)
    var loading by mutableStateOf(true)
    var lastTarget by mutableStateOf<String?>(null)

    /** Player overlay state, reported by the page through the AndroidTV bridge. */
    var playerOpen by mutableStateOf(false)

    /** When true, page loads must not steal focus from the native genre chips. */
    var preferChips by mutableStateOf(false)
}

/**
 * The prerendered genre/collection pages are static SEO pages that do not load
 * script.js, so they get a small standalone helper: focus styling, Enter
 * activation of click-only cards, and neutralising of links to pages that are
 * not bundled (the SPA root handles all dynamic content).
 */
private val PRERENDER_HELPERS = """
(function(){
  var css=document.createElement('style');
  css.textContent=':focus-visible{outline:2px solid #ff007f !important;outline-offset:2px;border-radius:8px}' +
    '.navbar{height:54px !important;padding:0 16px !important}' +
    // TV layout: use the whole screen, smaller header, denser grid
    '.wrap{max-width:1760px !important}' +
    '.hub{padding-top:14px !important}' +
    '.hub h1{font-size:1.9rem !important}' +
    '.hub .intro{font-size:0.95rem !important;margin:4px 0 0 !important}' +
    '.hub .intro + .grid{margin-top:12px !important}' +
    '.grid{grid-template-columns:repeat(auto-fill,minmax(124px,1fr)) !important;gap:10px 12px !important}' +
    '.card .ct{font-size:0.88rem !important}' +
    '.card .cy{font-size:0.78rem !important}';
  document.head.appendChild(css);
  document.addEventListener('keydown',function(e){
    if(e.key!=='Enter')return;
    var t=e.target;
    if(!t||t===document.body||t===document.documentElement)return;
    var tag=(t.tagName||'').toLowerCase();
    if(['a','button','input','textarea','select','label'].indexOf(tag)>=0)return;
    var target=t.closest&&t.closest('[onclick]');
    if(target){e.preventDefault();target.click();}
  },true);
  function mf(root){
    try{
      var els=root.querySelectorAll('div[onclick]:not([tabindex])');
      for(var i=0;i<els.length;i++)els[i].setAttribute('tabindex','0');
    }catch(err){}
  }
  mf(document);
  setInterval(function(){mf(document);},2000);
  // Fun pictograms on the static pages' top navigation
  try{
    var links=document.querySelectorAll('.nav-link, .top-nav a');
    for(var i=0;i<links.length;i++){
      if(links[i].getAttribute('data-md-emoji'))continue;
      var t=(links[i].textContent||'').trim().toLowerCase();
      var e='';
      if(t.indexOf('tv')===0)e='\uD83D\uDCFD\uFE0F';
      else if(t.indexOf('movie')===0)e='\uD83C\uDFAC';
      else if(t.indexOf('collection')===0)e='\uD83D\uDCDA';
      else if(t.indexOf('home')===0)e='\uD83C\uDFE0';
      if(e){
        links[i].setAttribute('data-md-emoji','1');
        var s=document.createElement('span');
        s.textContent=e+' ';
        links[i].insertBefore(s,links[i].firstChild);
      }
    }
  }catch(err){}
  document.addEventListener('click',function(e){
    var a=e.target.closest&&e.target.closest('a[href]');
    if(!a)return;
    var h=a.getAttribute('href')||'';
    if(/^\/(movie|tv|person|collection)\/?${'$'}/.test(h)){e.preventDefault();}
  },true);
  // Remember scroll so BACK from a title returns to the same spot
  try{
    var sk='md-scroll:'+location.pathname;
    window.addEventListener('scroll',function(){
      try{sessionStorage.setItem(sk,String(window.scrollY));}catch(err){}
    },{passive:true});
    var sy=parseInt(sessionStorage.getItem(sk)||'0',10);
    if(sy>10){window.scrollTo(0,sy);}
  }catch(err){}
})();
""".trimIndent()

private fun isPrerenderedPage(url: String): Boolean =
    url.contains("/genre/") || url.contains("/collection/")

/**
 * The bundled MovieDeck web app (movies, series, trailers, watchlist) served from
 * local APK assets over a clean https origin. One WebView instance is shared by
 * the Discover / Movies / Series tabs so browsing state is never lost.
 *
 * [genreMode] adds a native D-pad category chip row ("movies" / "series", null =
 * Discover, which has no chips). [onPickGenre] navigates the WebView to a genre page.
 */
/** Phone-only: while the web player overlay is open, video only, no page chrome. */
private const val PHONE_PLAYER_CSS =
    "#video-overlay.is-open{position:fixed !important;top:0 !important;left:0 !important;width:100vw !important;height:100vh !important;z-index:2147483000 !important;background:#000 !important;overflow:hidden !important;display:block !important}" +
    "#video-overlay.is-open .watch-main{width:100% !important;height:100vh !important;display:block !important;padding:0 !important;margin:0 !important}" +
    "#video-overlay.is-open .watch-top,#video-overlay.is-open .now-bar,#video-overlay.is-open #watch-servers,#video-overlay.is-open .watch-episodes,#video-overlay.is-open .watch-recs,#video-overlay.is-open .watch-disclaimer,#video-overlay.is-open .watch-toggle{display:none !important}" +
    "#video-overlay.is-open .player-stage{width:100% !important;height:100vh !important;position:static !important;margin:0 !important;padding:0 !important}" +
    "#video-overlay.is-open .player-stage iframe{width:100% !important;height:100vh !important;position:absolute !important;top:0 !important;left:0 !important;border:0 !important}" +
    "@media (orientation:portrait){#video-overlay.is-open .player-stage iframe{width:100vw !important;height:56.25vw !important;position:absolute !important;top:50% !important;left:0 !important;transform:translateY(-50%) !important}}"

@Composable
fun MovieWebScreen(
    holder: WebViewHolder,
    genreMode: String? = null,
    chipFocus: FocusRequester? = null,
    onPickGenre: (String) -> Unit = {},
    onSearch: (String) -> Unit = {}
) {
    val palette = LocalDeckPalette.current
    val context = LocalContext.current
    var searchOpen by remember { mutableStateOf(false) }

    // On phones the player overlay's page chrome (title header, Now Playing
    // bar, server list, recommendations) crowds the video. While the overlay
    // is open, force it to a true fullscreen video-only layout. TV keeps its
    // verified layout untouched.
    val isPhone = remember {
        !(context.packageManager.hasSystemFeature("android.software.leanback") ||
            ((context.resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_TYPE_MASK) ==
                android.content.res.Configuration.UI_MODE_TYPE_TELEVISION))
    }
    LaunchedEffect(holder.playerOpen) {
        val js = if (isPhone && holder.playerOpen) {
            "(function(){var e=document.getElementById('md-phone-fs');" +
                "if(!e){e=document.createElement('style');e.id='md-phone-fs';" +
                "document.head.appendChild(e);}" +
                "e.textContent='$PHONE_PLAYER_CSS';})()"
        } else {
            "(function(){var e=document.getElementById('md-phone-fs');" +
                "if(e){e.parentNode.removeChild(e);}})()"
        }
        holder.view?.evaluateJavascript(js, null)
    }

    if (searchOpen) {
        SearchOverlay(
            onDismiss = { searchOpen = false },
            onSearch = { query ->
                searchOpen = false
                if (query.isNotBlank()) onSearch(query.trim())
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        if (genreMode != null && !holder.playerOpen) {
            GenreChipsRow(
                genres = if (genreMode == "series") TV_GENRES else MOVIE_GENRES,
                chipFocus = chipFocus,
                onPick = { slug ->
                    when (slug) {
                        "__search__" -> searchOpen = true
                        else -> onPickGenre(slug)
                    }
                }
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    // Reuses the preloaded WebView when one already exists
                    ensureWebViewCreated(ctx, holder)
                }
                // Focus is handled on tab switch and onPageFinished so native
                // controls (category chips) can keep it when they need to
            )
            if (holder.loading) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = palette.accent
                )
            }
        }
    }
}

@Composable
private fun GenreChipsRow(
    genres: List<Pair<String, String>>,
    chipFocus: FocusRequester?,
    onPick: (String) -> Unit
) {
    val allChips = remember(genres) {
        listOf("\uD83D\uDD0D Search" to "__search__", "▶️ Continue Watching" to "__continue__") + genres
    }
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(allChips) { index, (label, slug) ->
            Text(
                text = label,
                color = Color.White,
                fontSize = 12.sp,
                modifier = (if (index == 0 && chipFocus != null) {
                    Modifier.focusRequester(chipFocus)
                } else Modifier)
                    .tvFocused(RoundedCornerShape(16.dp))
                    .clickable { onPick(slug) }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

/**
 * Serves the bundled web app from APK assets, mapping directory URLs such as
 * /genre/action-movies/ to their index.html (the default AssetsPathHandler only
 * maps the site root).
 */
private class SiteAssetsPathHandler(context: android.content.Context) : WebViewAssetLoader.PathHandler {
    private val assets = context.assets

    override fun handle(path: String): WebResourceResponse? {
        val clean = path.removePrefix("/")
        val candidates = ArrayList<String>(3)
        if (clean.isEmpty()) {
            candidates.add("index.html")
        } else {
            candidates.add(clean)
            if (clean.endsWith("/")) {
                candidates.add(clean + "index.html")
            } else {
                candidates.add("$clean/index.html")
            }
        }
        for (candidate in candidates) {
            val stream = runCatching { assets.open(candidate) }.getOrNull() ?: continue
            val mime = guessMime(candidate)
            val encoding = when {
                mime.startsWith("text/") -> "utf-8"
                mime == "application/javascript" || mime == "application/json" -> "utf-8"
                else -> null
            }
            return WebResourceResponse(mime, encoding, stream)
        }
        return null
    }

    private fun guessMime(path: String): String {
        val ext = path.substringAfterLast('.', "").lowercase(java.util.Locale.US)
        return when (ext) {
            "html", "htm" -> "text/html"
            "js", "mjs" -> "application/javascript"
            "css" -> "text/css"
            "json" -> "application/json"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "ico" -> "image/x-icon"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            "ttf" -> "font/ttf"
            "txt", "md" -> "text/plain"
            "webmanifest" -> "application/manifest+json"
            "xml" -> "application/xml"
            else -> "application/octet-stream"
        }
    }
}

private fun createMovieWebView(
    ctx: android.content.Context,
    client: WebViewClient,
    holder: WebViewHolder
): WebView = WebView(ctx).apply {
    layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    )
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.databaseEnabled = true
    settings.mediaPlaybackRequiresUserGesture = false
    settings.loadWithOverviewMode = true
    settings.useWideViewPort = true
    settings.builtInZoomControls = false
    // Present as a normal Android Chrome client. Stream embed providers
    // (vidlink/vidfast etc.) sit behind bot protection that challenges
    // WebViews ("; wv" marker) with QR-code verification walls.
    settings.userAgentString =
        "Mozilla/5.0 (Linux; Android 11; SM-G991B) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    webViewClient = client
    // Popup blocker: support multiple windows so target="_blank"/window.open
    // never navigates this view, then refuse to create any popup window.
    settings.setSupportMultipleWindows(true)
    webChromeClient = object : WebChromeClient() {
        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: android.os.Message?
        ): Boolean {
            android.util.Log.w("MovieDeckWeb", "blocked popup window")
            return true
        }
    }
    isFocusable = true
    isFocusableInTouchMode = true
    addJavascriptInterface(
        object {
            @JavascriptInterface
            fun setPlayerOpen(open: Boolean) {
                post { holder.playerOpen = open }
            }
        },
        "AndroidTV"
    )
    loadUrl("$WEB_ORIGIN/")
}

/**
 * Native TV-friendly search: system IME (the Fire TV on-screen keyboard) plus a
 * big Search button. Results render inside the web app via its ?q= route.
 */
@Composable
private fun SearchOverlay(
    onDismiss: () -> Unit,
    onSearch: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val view = LocalView.current
    val palette = LocalDeckPalette.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(120)
        runCatching { focusRequester.requestFocus() }
    }

    fun dismissKeyboard() {
        val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        runCatching { imm?.hideSoftInputFromWindow(view.windowToken, 0) }
    }

    Dialog(
        onDismissRequest = {
            dismissKeyboard()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xFF12121C),
            contentColor = Color.White,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 40.dp, vertical = 24.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Search XKing TV NI Premium VOD", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(14.dp))
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Title, person, keyword…", color = Color(0xFF8B8B98)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    colors = TextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        cursorColor = palette.accent,
                        focusedContainerColor = Color(0xFF1B1B28),
                        unfocusedContainerColor = Color(0xFF1B1B28),
                        focusedIndicatorColor = palette.accent,
                        unfocusedIndicatorColor = Color(0xFF2A2A38)
                    )
                )
                Spacer(Modifier.height(16.dp))
                Row {
                    Button(
                        onClick = {
                            dismissKeyboard()
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A2A38)),
                        modifier = Modifier.weight(1f)
                    ) { Text("Cancel", color = Color.White) }
                    Spacer(Modifier.height(0.dp))
                    Button(
                        onClick = {
                            dismissKeyboard()
                            onSearch(query)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp)
                    ) { Text("Search", color = Color.White) }
                }
            }
        }
    }
}
