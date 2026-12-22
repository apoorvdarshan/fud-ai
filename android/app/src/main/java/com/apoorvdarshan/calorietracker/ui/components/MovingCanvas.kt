package com.apoorvdarshan.calorietracker.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize

/**
 * A canvas for something that keeps moving, drawn [zoom] times as large as its place.
 *
 * Any change inside a Compose view redraws the whole window with all its glass. With [apart] the
 * canvas is a small view of its own over the window, so that only that view is redrawn. It then
 * covers everything else in the window: leave [apart] off while something should cover it, or while
 * its screen is still coming or going. It looks the same either way.
 */
@Composable
internal fun MovingCanvas(modifier: Modifier, apart: Boolean, zoom: Float = 1f, onDraw: DrawScope.() -> Unit) {
    val composeView = LocalView.current
    val window = remember(composeView) { composeView.rootView.findViewById<ViewGroup>(android.R.id.content) }
    val view = remember(window) { window?.let { MovingView(it.context) } }
    var size by remember { mutableStateOf(IntSize.Zero) }
    // Until its place is known the canvas is drawn in place, so it never blinks.
    val showsView = apart && view != null && size != IntSize.Zero

    if (showsView && view != null) {
        val density = LocalDensity.current
        val direction = LocalLayoutDirection.current
        SideEffect { view.show(size, zoom, density, direction, onDraw) }
        DisposableEffect(view, size) {
            window?.addView(view, view.placeFor(size))
            onDispose { window?.removeView(view) }
        }
    }
    Spacer(
        modifier
            .onGloballyPositioned { place ->
                size = place.size
                view?.moveTo(place.positionInWindow(), place.size)
            }
            .scale(zoom)
            .drawBehind { if (!showsView) onDraw() }
    )
}

/** Twice as large as the canvas it shows, because the drawing may reach past the canvas's edges. */
@SuppressLint("ViewConstructor")
private class MovingView(context: Context) : View(context) {
    private val scope = CanvasDrawScope()
    private var canvasSize = Size.Zero
    private var zoom = 1f
    private var density = Density(1f)
    private var direction = LayoutDirection.Ltr
    private var content: DrawScope.() -> Unit = {}

    // Redraws when a state read while drawing changes, as a Compose canvas does.
    private val redraw: (Unit) -> Unit = { invalidate() }
    private val reads = SnapshotStateObserver { change ->
        if (Looper.myLooper() === Looper.getMainLooper()) change() else post(change)
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun show(size: IntSize, zoom: Float, density: Density, direction: LayoutDirection, content: DrawScope.() -> Unit) {
        canvasSize = size.toSize()
        this.zoom = zoom
        this.density = density
        this.direction = direction
        this.content = content
        invalidate()
    }

    // Positions are counted from the left in right-to-left languages too.
    @SuppressLint("RtlHardcoded")
    fun placeFor(size: IntSize) = FrameLayout.LayoutParams(size.width * 2, size.height * 2, Gravity.TOP or Gravity.LEFT)

    fun moveTo(canvas: Offset, size: IntSize) {
        translationX = canvas.x - size.width / 2f
        translationY = canvas.y - size.height / 2f
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        reads.start()
    }

    override fun onDetachedFromWindow() {
        reads.stop()
        reads.clear()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        canvas.translate(width / 2f, height / 2f)
        canvas.scale(zoom, zoom)
        canvas.translate(-canvasSize.width / 2, -canvasSize.height / 2)
        reads.observeReads(Unit, redraw) {
            scope.draw(density, direction, Canvas(canvas), canvasSize) { content() }
        }
    }
}
