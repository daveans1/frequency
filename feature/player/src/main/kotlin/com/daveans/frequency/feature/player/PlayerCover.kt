package com.daveans.frequency.feature.player

import android.annotation.SuppressLint
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import com.daveans.frequency.core.design.component.Cover
import com.daveans.frequency.core.design.component.largeThumbnail
import com.daveans.frequency.core.design.component.resizeThumbnail
import com.daveans.frequency.core.design.theme.FrequencyShapes

/** The size the mini player asks its cover in, so that one is always on the phone already. */
internal const val MINI_COVER_PX = 120

/** A cover narrower than this is the small one standing in, not the full one. */
private const val FULL_COVER_PX = 480

/**
 * The full player's cover. The mini player's small cover fills it from the start, and the full one
 * goes over it as soon as it is there. Without a connection the small one stays, and the full one
 * is asked for again once the connection is back ([reconnects] counts up).
 */
@Composable
internal fun PlayerCover(thumbnailUrl: String?, reconnects: Int, modifier: Modifier = Modifier) {
    Box(modifier.clip(FrequencyShapes.Card)) {
        Cover(resizeThumbnail(thumbnailUrl, MINI_COVER_PX), Modifier.fillMaxSize(), size = null, shape = RectangleShape)
        if (thumbnailUrl != null) key(thumbnailUrl) { FullCover(thumbnailUrl, reconnects) }
    }
}

@Composable
private fun FullCover(thumbnailUrl: String, reconnects: Int) {
    var attempt by remember { mutableIntStateOf(0) }
    var sharp by remember { mutableStateOf(false) }
    // Not every video has a picture in full size; then the original does.
    var missing by remember { mutableStateOf(false) }
    val seen = remember { intArrayOf(reconnects) }
    LaunchedEffect(reconnects) {
        if (reconnects == seen[0]) return@LaunchedEffect
        seen[0] = reconnects
        if (!sharp) {
            missing = false
            attempt++
        }
    }
    key(attempt, missing) {
        AsyncImage(
            model = if (missing) thumbnailUrl else largeThumbnail(thumbnailUrl),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onSuccess = { sharp = it.result.image.width >= FULL_COVER_PX },
            onError = { missing = true },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** Counts how often the phone got back online while this is shown. */
@SuppressLint("MissingPermission") // The app and core:player both declare ACCESS_NETWORK_STATE.
@Composable
internal fun rememberReconnects(): Int {
    val context = LocalContext.current
    var count by remember { mutableIntStateOf(0) }
    val reconnected by rememberUpdatedState { count++ }
    DisposableEffect(context) {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        fun works(capabilities: NetworkCapabilities?) = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        var online = works(connectivity.getNetworkCapabilities(connectivity.activeNetwork))
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val now = works(networkCapabilities)
                if (now && !online) reconnected()
                online = now
            }

            override fun onLost(network: Network) {
                online = false
            }
        }
        // Android refuses past a hundred callbacks an app; the cover then only misses its second try.
        val registered = runCatching { connectivity.registerDefaultNetworkCallback(callback, Handler(Looper.getMainLooper())) }.isSuccess
        onDispose { if (registered) connectivity.unregisterNetworkCallback(callback) }
    }
    return count
}
