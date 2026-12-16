package com.daveans.frequency.feature.settings

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.daveans.frequency.core.design.component.PageHeader
import com.daveans.frequency.core.design.theme.FrequencyTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable data object SignInRoute

/** Who is signed in to YouTube Music, for the account menu and Settings. */
data class AccountSummary(
    val name: String?,
    val handle: String?,
    val photoUrl: String?,
    val expired: Boolean = false,
    /** The last play sent to YouTube Music history since the app started, if any. */
    val lastListen: ListenNote? = null,
    /** The YouTube profiles this Google account can use; the menu offers a switch when there are several. */
    val channels: List<ChannelChoice> = emptyList(),
)

/** One YouTube profile in the account menu's channel switch: the account's own, or a channel it manages. */
data class ChannelChoice(val key: String, val name: String, val handle: String?, val photoUrl: String?, val current: Boolean)

/**
 * What the signed-in YouTube Music page says about who is signed in (its ytcfg): which profile or
 * channel is in use, the visitor id, and which Google account in the cookie.
 */
data class SignInPage(
    val dataSyncId: String?,
    val delegatedSessionId: String?,
    val visitorData: String?,
    val sessionIndex: String?,
)

/** What happened to the last play sent to YouTube Music history ([detail] says why it failed). */
data class ListenNote(val title: String, val atMs: Long, val outcome: Outcome, val detail: String? = null) {
    /**
     * Counted: found in the YouTube Music history afterwards. Unconfirmed: YouTube took the
     * report, but the song didn't show up in the history. Saved: offline, kept to send later
     * ([detail] is how many are waiting). SavedSent: saved plays went up ([detail] is how many).
     */
    enum class Outcome { Counted, Unconfirmed, SignedOut, NotOffered, Failed, Saved, SavedSent }
}

/** The YouTube Music sign-in, implemented by the app (it owns the encrypted store and InnerTube). */
interface AccountActions {
    /**
     * Checks [cookie] with YouTube Music and keeps it if it belongs to a signed-in account, along
     * with who the signed-in [page] says it is. False when YouTube Music doesn't accept it.
     */
    suspend fun signIn(cookie: String, page: SignInPage?): Boolean

    suspend fun signOut()

    /** Uses another of the account's YouTube profiles ([ChannelChoice.key]) for history, likes and the library. */
    fun switchChannel(key: String)
}

/**
 * YouTube Music's own sign-in page in a WebView. Once it lands back on music.youtube.com signed
 * in, the cookie is handed over and the WebView's cookies and storage are wiped, so the only
 * copy left is the encrypted one.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun SignInScreen(actions: AccountActions, onDone: () -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val cookies = CookieManager.getInstance()
        cookies.removeAllCookies(null)
        onDispose {
            cookies.removeAllCookies(null)
            cookies.flush()
            WebStorage.getInstance().deleteAllData()
        }
    }

    Column(Modifier.fillMaxSize().background(FrequencyTheme.colors.background).windowInsetsPadding(WindowInsets.statusBars)) {
        PageHeader(
            title = stringResource(R.string.sign_in_title),
            backDescription = stringResource(R.string.back),
            onBack = onBack,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Text(
            stringResource(if (failed) R.string.sign_in_failed else R.string.sign_in_note),
            style = FrequencyTheme.type.caption,
            color = if (failed) FrequencyTheme.colors.text else FrequencyTheme.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp),
        )
        Box(Modifier.fillMaxWidth().weight(1f).windowInsetsPadding(WindowInsets.navigationBars)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView, url: String?) {
                                if (checking || url == null || !url.startsWith(MUSIC)) return
                                val cookie = CookieManager.getInstance().getCookie(MUSIC) ?: return
                                if (!cookie.contains("SAPISID=")) return
                                checking = true
                                // Which profile or channel the page is signed in as, read from its config.
                                view.evaluateJavascript(PAGE_IDENTITY_JS) { raw ->
                                    val page = parseSignInPage(raw)
                                    scope.launch {
                                        if (actions.signIn(cookie, page)) {
                                            onDone()
                                        } else {
                                            failed = true
                                            checking = false
                                            CookieManager.getInstance().removeAllCookies(null)
                                            view.loadUrl(SIGN_IN_URL)
                                        }
                                    }
                                }
                            }
                        }
                        loadUrl(SIGN_IN_URL)
                    }
                },
                onRelease = { it.destroy() },
            )
            if (checking) {
                Box(Modifier.fillMaxSize().background(FrequencyTheme.colors.background), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = FrequencyTheme.colors.accentStrong)
                }
            }
        }
    }
}

private const val MUSIC = "https://music.youtube.com"

/** Reads who the page is signed in as from YouTube's page config, as one JSON object. */
private const val PAGE_IDENTITY_JS =
    "(function(){try{var c=(window.ytcfg&&window.ytcfg.get)?function(k){return window.ytcfg.get(k)}:" +
        "function(k){return window.yt&&window.yt.config_?window.yt.config_[k]:undefined};" +
        "if(window.location.origin!=='https://music.youtube.com')return null;" +
        "return {d:c('DATASYNC_ID')||null,p:c('DELEGATED_SESSION_ID')||null,v:c('VISITOR_DATA')||null," +
        "s:(c('SESSION_INDEX')==null?null:String(c('SESSION_INDEX')))};}catch(e){return null}})()"

/** The page config read by [PAGE_IDENTITY_JS]; null when the page didn't give one. */
internal fun parseSignInPage(raw: String?): SignInPage? = runCatching {
    val o = Json.parseToJsonElement(raw ?: return null) as? JsonObject ?: return null
    fun field(key: String) = (o[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.ifEmpty { null }
    SignInPage(field("d"), field("p"), field("v"), field("s"))
        .takeIf { it.dataSyncId != null || it.delegatedSessionId != null }
}.getOrNull()

/** Google's sign-in, sending you back to YouTube Music afterwards. */
private const val SIGN_IN_URL =
    "https://accounts.google.com/ServiceLogin?ltmpl=music&service=youtube&passive=true" +
        "&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26next%3Dhttps%253A%252F%252Fmusic.youtube.com%252F"
