package com.daveans.frequency.feature.player

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.animation.ValueAnimator
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.daveans.frequency.core.player.PlayerConnection
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Whether Frequency may draw its floating window over other apps ("Display over other apps"). */
private fun Context.canFloatVideo(): Boolean = Settings.canDrawOverlays(this)

/**
 * Frequency's own small video window, for phones without picture-in-picture, made to work like
 * it: it floats over other apps and plays on. A tap shows the controls (play/pause, previous,
 * next, back to the app, close); drag it anywhere and it settles against the nearest side;
 * pinch to make it bigger or smaller. The line being sung shows at the bottom, as in the app.
 * ✕ closes it while the song plays on. It closes by itself when the app comes back or the video
 * stops.
 *
 * One window for the whole app, so it outlives the screen that opened it.
 */
// It holds its window's views only while the window is open, built on the application context.
@SuppressLint("StaticFieldLeak")
internal object FloatingVideo {
    private var root: View? = null
    private var texture: TextureView? = null
    private var connection: PlayerConnection? = null
    private var watch: Job? = null
    private var lifecycle: Lifecycle? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Coming back to the app closes the window; the app's own screen shows the video again. */
    private object BackInApp : LifecycleEventObserver {
        /** A new observer first hears the events it missed; only a start after a stop counts. */
        var stopped = false

        override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
            when (event) {
                Lifecycle.Event.ON_STOP -> stopped = true
                Lifecycle.Event.ON_START -> if (stopped) hide()
                // The screen went away in the background: let it go, and keep the window.
                Lifecycle.Event.ON_DESTROY -> {
                    source.lifecycle.removeObserver(this)
                    lifecycle = null
                }
                else -> Unit
            }
        }
    }

    val showing: Boolean get() = root != null

    /**
     * Opens the window (if allowed) showing [connection]'s video at [aspect] (width over height),
     * with captions from [lyrics], or none when it is null.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun show(activity: ComponentActivity, connection: PlayerConnection, aspect: Float, lyrics: LyricsViewModel?) {
        val app = activity.applicationContext
        if (showing || !app.canFloatVideo()) return
        val wm = app.getSystemService(WindowManager::class.java) ?: return
        val metrics = app.resources.displayMetrics
        fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, metrics)

        val ratio = aspect.coerceIn(0.5f, 2.4f)
        val bounds = SizeBounds(metrics.widthPixels, metrics.heightPixels, ratio)
        val (width, height) = bounds.fit(bounds.startWidth)

        val video = TextureView(app)
        val caption = captionView(app, smallWindowCaptionLines(ratio), ::dp)
        val controls = Controls(app, ::dp)
        val frame = FrameLayout(app).apply {
            setBackgroundColor(Color.BLACK)
            val radius = dp(12f)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
            clipToOutline = true
            elevation = dp(8f)
            keepScreenOn = true
            addView(video, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            val side = dp(8f).roundToInt()
            val edge = dp(3f).roundToInt()
            addView(
                caption,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                    .apply { setMargins(side, edge, side, edge) },
            )
            // The text follows the window's size when it is pinched.
            addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
                if (right - left != oldRight - oldLeft) caption.post { caption.textSize = smallWindowCaptionSp((right - left) / metrics.density) }
            }
            addView(controls.root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        val margin = dp(12f).roundToInt()
        val params = WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = metrics.widthPixels - width - margin
            y = metrics.heightPixels - height - dp(120f).roundToInt()
        }
        controls.onPlayPause = { connection.togglePlay() }
        controls.onPrevious = { connection.previous() }
        controls.onNext = { connection.next() }
        controls.onOpenApp = { openApp(app) }
        controls.onClose = { hide() }
        frame.setOnTouchListener(WindowGestures(app, wm, params, bounds, margin) { controls.toggle() })

        val added = runCatching { wm.addView(frame, params) }.isSuccess
        if (!added) return
        root = frame
        texture = video
        this.connection = connection
        connection.attachVideo(video)
        BackInApp.stopped = false
        lifecycle = activity.lifecycle.also { it.addObserver(BackInApp) }
        watch = scope.launch {
            // The play/pause button follows the player.
            launch { connection.state.map { it.isPlaying }.distinctUntilChanged().collect { playing -> controls.showPlaying(playing) } }
            if (lyrics != null) launch { showCaptions(caption, connection, lyrics) }
            // The window goes when the video does: Video switched off, or a song with no video.
            connection.state.map { it.video.playing }.distinctUntilChanged().collect { playing -> if (!playing) hide() }
        }
    }

    /**
     * Keeps [caption] on the line being sung. The app's screens stand still while it is in the
     * background, so the lyrics of each next video are asked for here.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun showCaptions(caption: TextView, connection: PlayerConnection, lyrics: LyricsViewModel) = coroutineScope {
        launch {
            connection.state
                .mapNotNull { state -> state.current?.takeIf { state.video.playing }?.let { lyricsSongFor(it, state) } }
                .distinctUntilChanged { old, new -> old.id == new.id }
                .collect { lyrics.load(it) }
        }
        lyrics.state
            .flatMapLatest { state -> connection.positionEvery(state.captionTickMs).map(state::captionAt) }
            .distinctUntilChanged()
            .collect { line ->
                caption.text = line?.let {
                    SpannableString(it.text).apply {
                        setSpan(ForegroundColorSpan(UnsungWhite), it.sung, it.text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
                caption.visibility = if (line == null) View.GONE else View.VISIBLE
            }
    }

    private fun captionView(context: Context, lines: Int, dp: (Float) -> Float) = TextView(context).apply {
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        maxLines = lines
        ellipsize = TextUtils.TruncateAt.END
        // A shadow instead of a box keeps the text readable and the video in view.
        setShadowLayer(dp(2f), 0f, 0f, Color.BLACK)
        visibility = View.GONE
    }

    /** Closes the window; the music carries on. */
    fun hide() {
        val view = root ?: return
        watch?.cancel()
        watch = null
        lifecycle?.removeObserver(BackInApp)
        lifecycle = null
        texture?.let { connection?.detachVideo(it) }
        runCatching { view.context.getSystemService(WindowManager::class.java)?.removeView(view) }
        root = null
        texture = null
        connection = null
    }

    private fun openApp(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        runCatching { context.startActivity(launch) }
        hide()
    }

    /** How big the window may be: from a small thumbnail to nearly the screen's width. */
    private class SizeBounds(val screenWidth: Int, val screenHeight: Int, val ratio: Float) {
        private val shortSide = minOf(screenWidth, screenHeight)
        val minWidth = (shortSide * if (ratio >= 1f) 0.4f else 0.25f).roundToInt()
        val maxWidth = (shortSide * if (ratio >= 1f) 0.95f else 0.6f).roundToInt()
        val startWidth = (shortSide * if (ratio >= 1f) 0.6f else 0.38f).roundToInt()

        /** Width and height for [width], kept to the video's shape and within half the screen's height. */
        fun fit(width: Int): Pair<Int, Int> {
            var w = width.coerceIn(minWidth, maxWidth)
            var h = (w / ratio).roundToInt()
            if (h > screenHeight / 2) {
                h = screenHeight / 2
                w = (h * ratio).roundToInt()
            }
            return w to h
        }
    }

    /** The controls over the video, shown by a tap and hidden again after a few seconds. */
    private class Controls(context: Context, private val dp: (Float) -> Float) {
        var onPlayPause: () -> Unit = {}
        var onPrevious: () -> Unit = {}
        var onNext: () -> Unit = {}
        var onOpenApp: () -> Unit = {}
        var onClose: () -> Unit = {}

        private val autoHide = Runnable { setShown(false) }

        private fun button(context: Context, icon: Int, label: Int, size: Float, onClick: () -> Unit) = ImageView(context).apply {
            setImageResource(icon)
            setColorFilter(Color.WHITE)
            contentDescription = context.getString(label)
            scaleType = ImageView.ScaleType.FIT_CENTER
            val pad = dp(size / 5f).roundToInt()
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(90, 0, 0, 0))
            }
            setOnClickListener {
                onClick()
                restartTimer()
            }
        }

        private val playPause = button(context, R.drawable.ic_floating_pause, R.string.player_pause, 44f) { onPlayPause() }

        val root: FrameLayout = FrameLayout(context).apply {
            setBackgroundColor(Color.argb(110, 0, 0, 0))
            visibility = View.GONE
            val small = dp(30f).roundToInt()
            val big = dp(44f).roundToInt()
            val edge = dp(6f).roundToInt()
            addView(
                button(context, R.drawable.ic_floating_open, R.string.video_floating_open, 30f) { onOpenApp() },
                FrameLayout.LayoutParams(small, small, Gravity.TOP or Gravity.START).apply { setMargins(edge, edge, edge, edge) },
            )
            addView(
                button(context, R.drawable.ic_floating_close, R.string.video_floating_close, 30f) { onClose() },
                FrameLayout.LayoutParams(small, small, Gravity.TOP or Gravity.END).apply { setMargins(edge, edge, edge, edge) },
            )
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val gap = dp(10f).roundToInt()
                addView(button(context, R.drawable.ic_floating_previous, R.string.player_previous, 34f) { onPrevious() }, LinearLayout.LayoutParams(dp(34f).roundToInt(), dp(34f).roundToInt()))
                addView(playPause, LinearLayout.LayoutParams(big, big).apply { setMargins(gap, 0, gap, 0) })
                addView(button(context, R.drawable.ic_floating_next, R.string.player_next, 34f) { onNext() }, LinearLayout.LayoutParams(dp(34f).roundToInt(), dp(34f).roundToInt()))
            }
            addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }

        fun showPlaying(playing: Boolean) {
            playPause.setImageResource(if (playing) R.drawable.ic_floating_pause else R.drawable.ic_floating_play)
            playPause.contentDescription = root.context.getString(if (playing) R.string.player_pause else R.string.player_play)
        }

        fun toggle() = setShown(root.visibility != View.VISIBLE)

        private fun setShown(shown: Boolean) {
            root.removeCallbacks(autoHide)
            root.animate().cancel()
            if (shown) {
                root.alpha = 0f
                root.visibility = View.VISIBLE
                root.animate().alpha(1f).setDuration(150).start()
                restartTimer()
            } else {
                root.animate().alpha(0f).setDuration(150).withEndAction { root.visibility = View.GONE }.start()
            }
        }

        private fun restartTimer() {
            root.removeCallbacks(autoHide)
            root.postDelayed(autoHide, CONTROLS_SHOWN_MS)
        }
    }

    /**
     * Drag to move (it settles against the nearest side on release), pinch to resize, and a
     * touch that doesn't move is a tap.
     */
    private class WindowGestures(
        context: Context,
        private val wm: WindowManager,
        private val params: WindowManager.LayoutParams,
        private val bounds: SizeBounds,
        private val margin: Int,
        private val onTap: () -> Unit,
    ) : View.OnTouchListener {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var startX = 0
        private var startY = 0
        private var downX = 0f
        private var downY = 0f
        private var dragging = false
        private var pinched = false
        private var settling: ValueAnimator? = null
        private var view: View? = null

        private val pinch = ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val target = view ?: return false
                    pinched = true
                    val centerX = params.x + params.width / 2
                    val centerY = params.y + params.height / 2
                    val (w, h) = bounds.fit((params.width * detector.scaleFactor).roundToInt())
                    params.width = w
                    params.height = h
                    params.x = centerX - w / 2
                    params.y = centerY - h / 2
                    update(target)
                    return true
                }
            },
        )

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(view: View, event: MotionEvent): Boolean {
            this.view = view
            pinch.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    settling?.cancel()
                    startX = params.x
                    startY = params.y
                    downX = event.rawX
                    downY = event.rawY
                    dragging = false
                    pinched = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (pinched || event.pointerCount > 1) return true
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) dragging = true
                    if (dragging) {
                        params.x = (startX + dx).roundToInt()
                        params.y = (startY + dy).roundToInt()
                        update(view)
                    }
                }
                MotionEvent.ACTION_UP -> if (dragging || pinched) settle(view) else onTap()
                MotionEvent.ACTION_CANCEL -> settle(view)
            }
            return true
        }

        /** Slides to the nearest side and back on screen, the way picture-in-picture rests. */
        private fun settle(view: View) {
            val left = margin
            val right = bounds.screenWidth - params.width - margin
            val toX = if (params.x + params.width / 2 < bounds.screenWidth / 2) left else right
            val toY = params.y.coerceIn(margin * 3, (bounds.screenHeight - params.height - margin * 3).coerceAtLeast(margin * 3))
            val fromX = params.x
            val fromY = params.y
            settling = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 220
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    val f = anim.animatedValue as Float
                    params.x = (fromX + (toX - fromX) * f).roundToInt()
                    params.y = (fromY + (toY - fromY) * f).roundToInt()
                    update(view)
                }
                start()
            }
        }

        private fun update(view: View) {
            if (view.isAttachedToWindow) runCatching { wm.updateViewLayout(view, params) }
        }
    }

    private const val CONTROLS_SHOWN_MS = 3_000L
}

/** Words of a caption that are still to come. */
private val UnsungWhite = Color.argb((UNSUNG_ALPHA * 255).roundToInt(), 255, 255, 255)
