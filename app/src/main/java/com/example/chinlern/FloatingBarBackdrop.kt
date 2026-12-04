package com.example.chinlern

import android.annotation.SuppressLint
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import com.example.chinlern.WordCardUi.dp

/** Applies an edge treatment to the scrolling layer beneath a floating bar. */
@SuppressLint("ViewConstructor") // Created around the live scrolling layer in code.
internal class FloatingBarBackdrop(content: View, private val atTop: Boolean) : FrameLayout(content.context) {
    private val fallback = Paint()

    var fadeDepth = 0
        set(value) {
            if (field == value) return
            field = value
            updateEffect()
        }

    var blurEnabled = true
        set(value) {
            if (field == value) return
            field = value
            updateEffect()
        }

    init {
        // An opaque surface lets the blurred pixels replace the sharp ones at the edge.
        setBackgroundColor(context.getColor(R.color.chinlern_paper))
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateEffect()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateEffect()
    }

    private fun updateEffect() {
        val depth = minOf(fadeDepth, height).toFloat()
        val blur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            blurEnabled && depth > 0f && isHardwareAccelerated
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRenderEffect(if (blur) edgeBlur(depth) else null)
        }
        fallback.shader = if (depth > 0f && !blur) edgeGradient(depth, DIM_ALPHA) else null
        invalidate()
    }

    override fun onDrawForeground(canvas: Canvas) {
        super.onDrawForeground(canvas)
        if (fallback.shader == null) return
        val depth = minOf(fadeDepth, height).toFloat()
        val top = if (atTop) 0f else height - depth
        canvas.drawRect(0f, top, width.toFloat(), top + depth, fallback)
    }

    private fun edgeGradient(depth: Float, alpha: Int): LinearGradient {
        val edge = if (atTop) 0f else height.toFloat()
        return LinearGradient(
            0f, edge, 0f, edge + if (atTop) depth else -depth,
            intArrayOf(alpha, alpha * 27 / 32, alpha / 2, alpha * 5 / 32, 0)
                .map { ColorUtils.setAlphaComponent(Color.BLACK, it) }.toIntArray(),
            null, Shader.TileMode.CLAMP
        )
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun edgeBlur(depth: Float): RenderEffect {
        val radius = context.dp(5).toFloat()
        val blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
        val mask = RenderEffect.createShaderEffect(edgeGradient(depth, 255))
        val blurredEdge = RenderEffect.createBlendModeEffect(blur, mask, BlendMode.DST_IN)
        val original = RenderEffect.createOffsetEffect(0f, 0f)
        val softened = RenderEffect.createBlendModeEffect(original, blurredEdge, BlendMode.SRC_OVER)
        val dim = RenderEffect.createShaderEffect(edgeGradient(depth, DIM_ALPHA))
        return RenderEffect.createBlendModeEffect(softened, dim, BlendMode.SRC_OVER)
    }

    private companion object {
        const val DIM_ALPHA = 28
    }
}
