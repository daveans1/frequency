package com.daveans.frequency.feature.player

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.daveans.frequency.core.player.PlayerConnection
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Whether Frequency may draw its floating window over other apps ("Display over other apps"). */
private fun Context.canFloatVideo(): Boolean = Settings.canDrawOverlays(this)

/**
 * Frequency's own small video window, for phones without picture-in-picture. It floats over
 * other apps, can be dragged anywhere, opens the app on a tap, and its ✕ closes it while the
 * song plays on. It closes by itself when the app comes back or the video stops.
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

    /** Opens the window (if allowed) showing [connection]'s video at [aspect] (width over height). */
    @SuppressLint("ClickableViewAccessibility")
    fun show(activity: ComponentActivity, connection: PlayerConnection, aspect: Float) {
        val app = activity.applicationContext
        if (showing || !app.canFloatVideo()) return
        val wm = app.getSystemService(WindowManager::class.java) ?: return
        val metrics = app.resources.displayMetrics
        fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, metrics)

        val shortSide = minOf(metrics.widthPixels, metrics.heightPixels)
        val ratio = aspect.coerceIn(0.5f, 2.4f)
        // Landscape videos take most of the width; tall ones keep the same area, narrower.
        var width = (shortSide * if (ratio >= 1f) 0.62f else 0.4f).roundToInt()
        var height = (width / ratio).roundToInt()
        if (height > metrics.heightPixels / 2) {
            height = metrics.heightPixels / 2
            width = (height * ratio).roundToInt()
        }

        val video = TextureView(app)
        val close = TextView(app).apply {
            text = "✕"
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(140, 0, 0, 0))
            }
            contentDescription = app.getString(R.string.video_floating_close)
            setOnClickListener { hide() }
        }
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
            val size = dp(28f).roundToInt()
            addView(
                close,
                FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.END).apply {
                    val margin = dp(6f).roundToInt()
                    setMargins(margin, margin, margin, margin)
                },
            )
        }
        val margin = dp(16f).roundToInt()
        val params = WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = metrics.widthPixels - width - margin
            y = metrics.heightPixels - height - margin * 8
        }
        frame.setOnTouchListener(DragToMove(app, wm, params) { openApp(app) })

        val added = runCatching { wm.addView(frame, params) }.isSuccess
        if (!added) return
        root = frame
        texture = video
        this.connection = connection
        connection.attachVideo(video)
        BackInApp.stopped = false
        lifecycle = activity.lifecycle.also { it.addObserver(BackInApp) }
        // The window goes when the video does: Video switched off, or a song with no video.
        watch = scope.launch {
            connection.state.map { it.video.playing }.distinctUntilChanged().collect { playing -> if (!playing) hide() }
        }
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

    /** Drags the window with the finger; a touch that doesn't move is a tap. */
    private class DragToMove(
        context: Context,
        private val wm: WindowManager,
        private val params: WindowManager.LayoutParams,
        private val onTap: () -> Unit,
    ) : View.OnTouchListener {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var startX = 0
        private var startY = 0
        private var downX = 0f
        private var downY = 0f
        private var dragging = false

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downX = event.rawX
                    downY = event.rawY
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) dragging = true
                    if (dragging) {
                        params.x = (startX + dx).roundToInt()
                        params.y = (startY + dy).roundToInt()
                        runCatching { wm.updateViewLayout(view, params) }
                    }
                }
                MotionEvent.ACTION_UP -> if (!dragging) onTap()
            }
            return true
        }
    }
}
