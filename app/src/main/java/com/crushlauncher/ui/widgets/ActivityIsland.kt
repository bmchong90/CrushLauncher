package com.crushlauncher.ui.widgets

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Drawable
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.compose.ui.graphics.toArgb
import com.crushlauncher.R
import kotlin.math.roundToInt

internal const val ISLAND_EXIT_MS = 840L
private const val ISLAND_ENTER_MS = 1040L
// The resting preview is still 250 dp. Leave transparent room to spring past its left edge.
internal const val ISLAND_WINDOW_WIDTH_DP = 268
internal const val ISLAND_HOLD_MS = 4400L
internal const val ISLAND_SCROLL_MS = 780L
internal const val ISLAND_COMPACT_MS = 550L
internal const val ISLAND_SWAP_MS = 350L
internal const val ISLAND_DETAIL_OPEN_MS = 1120L
internal const val ISLAND_DETAIL_CLOSE_MS = 640L
internal const val ISLAND_HEADER_PHASE = 0.4f
private const val WORDMARK_SCALE = 0.84f
private const val STACK_STEP_DP = 16f
internal const val CHECK_DRAW_MS = 420L
internal const val DONE_PULSE_MS = 520L

private fun smooth(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

// A quintic ease plus one symmetric impulse. Both have zero velocity and
// acceleration at rest, with no splice at the turning point. Positions only.
internal fun islandSettle(progress: Float, spring: Float = 24f): Float {
    val t = progress.coerceIn(0f, 1f)
    val x = minOf(t, 1f - t)
    val eased = x * x * x * (10f + x * (6f * x - 15f))
    val impulse = t * (1f - t)
    return (if (t <= 0.5f) eased else 1f - eased) + spring * impulse * impulse * impulse
}

// Read backwards on exit: close the capsule, hold the logo, then shrink about its center.
internal fun islandExpansion(reveal: Float) = islandSettle((reveal - 0.43f) / 0.57f)
internal fun islandScale(reveal: Float) = smooth(reveal / 0.31f)

// Settle the header first. A short pause separates the horizontal and vertical motions.
internal fun islandDetailWidth(detail: Float) = islandSettle(detail / ISLAND_HEADER_PHASE)
internal fun islandDetailHeight(detail: Float) = islandSettle((detail - 0.44f) / 0.56f, spring = 22f)

// Fade the letters first, then close the space they occupied. Reversing this
// sequence makes room before a new label becomes visible.
internal fun islandLabelAlpha(compact: Float) = 1f - smooth(compact / 0.34f)
internal fun islandTuck(compact: Float) = islandSettle((compact - 0.21f) / 0.79f, spring = 18f)

// Keep the shell still until the incoming icon has settled, including its rebound.
internal fun islandSwapSlide(ms: Float) = islandSettle(ms / ISLAND_SWAP_MS, spring = 20f)
internal fun islandReopenProgress(ms: Float) = ((ms - ISLAND_SWAP_MS) / ISLAND_COMPACT_MS).coerceIn(0f, 1f)

// Only background work can settle into a single static row. Questions still take turns.
internal fun compactWorkSources(items: List<ActivityAlert>): List<ActivitySource> {
    if (items.size < 2 || items.any { it.state != ClaudeState.Working }) return emptyList()
    return items.map { it.source }.distinct().sorted().takeIf { it.size > 1 }.orEmpty()
}

internal fun checkProgress(ms: Float) = smooth(ms / CHECK_DRAW_MS)
internal fun doneScale(ms: Float): Float {
    val phase = (ms - CHECK_DRAW_MS) / DONE_PULSE_MS
    return 1f + 0.09f * smooth(phase / 0.38f) - 0.105f * smooth((phase - 0.38f) / 0.4f) +
        0.015f * smooth((phase - 0.78f) / 0.22f)
}

/** The preview and overlay use the same drawing code. The window stays fixed while its contents move. */
internal class ActivityIsland(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF5090C12.toInt() }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFB354.toInt() }
    private val alertMark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.55f * density
    }
    private val check = Path()
    private var doneTime = 0f
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AlertGold.toArgb()
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        alpha = 0
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = resources.getFont(R.font.geist)
        textSize = 11f * density
    }
    private val icons = mutableMapOf<ActivitySource, Drawable>()
    private val wordmarks = ActivitySource.entries.mapNotNull { source ->
        sourceWordmark(source)?.let { source to requireNotNull(context.getDrawable(it)).mutate() }
    }.toMap()
    private val questionPaint = TextPaint(text).apply { color = 0xFFF0F2F6.toInt() }
    private val optionPaint = TextPaint(text).apply {
        textSize = 10f * this@ActivityIsland.density
        color = 0xFFCAD1DE.toInt()
    }
    private var question: StaticLayout? = null
    private var options = emptyList<String>()
    private var detail = 0f
    private var extraHeight = 0f
    private var detailMotion: ValueAnimator? = null
    private val seen = mutableSetOf<Pair<ActivitySource, String>>()
    private val shownLabels = mutableSetOf<ActivityAlert>()
    private var compact = 0f
    private var stack = emptyList<ActivitySource>()
    private var messages = emptyList<ActivityAlert>()
    private var index = 0
    private var current: ActivityAlert? = null
    private var previous: ActivityAlert? = null
    private var reveal = 0f
    private var slide = 1f
    private var pillWidth = 0f
    private var animator: ValueAnimator? = null
    private var pulse: ValueAnimator? = null
    private val rotate = Runnable {
        val item = current ?: return@Runnable
        if (compact < 1f && messages.all { it == item || it in shownLabels }) {
            stack = compactWorkSources(messages)
            animate(ISLAND_COMPACT_MS, compact, 1f, { compact = it }) {
                if (stack.isEmpty()) scheduleRotation(1200L) else describeStack()
            }
        } else if (messages.size > 1) {
            shownLabels.add(item)
            advance((index + 1) % messages.size)
        }
    }
    private val closeDetail = Runnable { resizeDetail(0f) { scheduleRotation() } }

    private fun describeStack() {
        contentDescription = messages.joinToString { "${it.source.label}, ${it.label}" }
    }

    fun display(items: List<ActivityAlert>, newRequest: ActivitySource? = null, onHidden: () -> Unit = {}) {
        if (items == messages && newRequest == null) return
        // More sessions in the same sources should not reopen a quiet island.
        if (stack.isNotEmpty() && compactWorkSources(messages) == stack && compactWorkSources(items) == stack) {
            messages = items
            current = items[index]
            describeStack()
            return
        }
        seen.retainAll(items.mapNotNull { alert -> alert.preview?.let { alert.source to it.id } }.toSet())
        val reopen = stack.isNotEmpty() || newRequest != null || items.any { it !in messages }
        if (reopen) shownLabels.clear() else shownLabels.retainAll(items.toSet())
        removeCallbacks(closeDetail)
        detailMotion?.cancel()
        val exitDelay = ((detail - ISLAND_HEADER_PHASE).coerceAtLeast(0f) * ISLAND_DETAIL_CLOSE_MS).toLong()
        if (detail > 0f) resizeDetail(if (items.isEmpty()) minOf(detail, ISLAND_HEADER_PHASE) else 0f) {}
        val incoming = items.indexOfFirst { it.state == ClaudeState.NeedsInput && it.source == newRequest }
        val needs = items.any { it.state == ClaudeState.NeedsInput }
        if (!needs) {
            pulse?.cancel()
            outline.alpha = 0
        } else if (incoming >= 0 || messages.none { it.state == ClaudeState.NeedsInput }) {
            startPulse()
        }
        removeCallbacks(rotate)
        messages = items
        if (items.isEmpty()) {
            val start = reveal
            val fromSlide = slide
            val settle = if (previous != null && fromSlide < 0.5f) 0f else 1f
            animate((ISLAND_EXIT_MS * start).toLong(), start, 0f, {
                reveal = it
                slide = fromSlide + (settle - fromSlide) * smooth((start - it) / 0.17f)
            }, delayMs = exitDelay) {
                current = null
                previous = null
                contentDescription = null
                onHidden()
            }
            return
        }
        // Reserve the widest row once. A normal rotation moves only the contents.
        val needed = items.maxOf(::messageWidth)
        if (reveal < 1f) {
            doneTime = 0f
            compact = 0f
            stack = emptyList()
            pillWidth = needed
            index = incoming.coerceAtLeast(0)
            current = items[index]
            // A new island can open straight to the final header width in one sweep.
            detailMotion?.cancel()
            val preview = items[index].preview
            detail = if (preview?.question != null && (items[index].source to preview.id) !in seen)
                ISLAND_HEADER_PHASE else 0f
            previous = null
            slide = 1f
            animate(ISLAND_ENTER_MS, reveal, 1f, { reveal = it }) { schedule() }
        } else {
            val keep = items.indexOfFirst { it == current }
            val target = if (pillWidth - needed in 0f..(8f * density)) pillWidth else needed
            advance(if (incoming >= 0) incoming else keep.coerceAtLeast(0), target, reopen)
        }
    }

    // The shell pulses independently of the message scroll. Rotating sources never restarts it.
    private fun startPulse() {
        pulse?.cancel()
        outline.alpha = 0
        if (!ValueAnimator.areAnimatorsEnabled()) {
            outline.alpha = (255 * 0.42f).roundToInt()
            return
        }
        pulse = ValueAnimator.ofInt(0, (2 * REQUEST_PULSE_MS).toInt()).apply {
            duration = 2 * REQUEST_PULSE_MS
            startDelay = if (reveal < 1f) ISLAND_ENTER_MS else ISLAND_SCROLL_MS
            interpolator = LinearInterpolator()
            addUpdateListener {
                outline.alpha = (255 * requestOutlineAlpha((it.animatedValue as Int).toLong())).roundToInt()
                invalidate()
            }
            start()
        }
    }

    private fun scheduleRotation(delayMs: Long = ISLAND_HOLD_MS) {
        if (compact < 1f || messages.size > 1) postDelayed(rotate, delayMs)
    }

    private fun schedule() {
        val item = current ?: return
        contentDescription = "${item.source.label}, ${item.label}"
        if (item.state == ClaudeState.Done && doneTime == 0f) {
            val duration = CHECK_DRAW_MS + DONE_PULSE_MS
            animate(duration, 0f, duration.toFloat(), { doneTime = it }) {}
        }
        val preview = item.preview
        if (item.state != ClaudeState.NeedsInput || preview?.question == null || !seen.add(item.source to preview.id)) {
            scheduleRotation()
            return
        }
        // Measure once at the final width so the question never reflows during the transition.
        val available = (minOf(width.toFloat().takeIf { it > 0f } ?: 250f * density, 250f * density) - 26f * density).roundToInt().coerceAtLeast(1)
        val layout = StaticLayout.Builder.obtain(preview.question, 0, preview.question.length, questionPaint, available)
            .setMaxLines(2).setIncludePad(false).setEllipsize(TextUtils.TruncateAt.END).build()
        question = layout
        options = preview.options.take(2).map {
            TextUtils.ellipsize(it, optionPaint, (available - 12f * density).coerceAtLeast(1f), TextUtils.TruncateAt.END).toString()
        }
        extraHeight = layout.height + (13f + 16f * options.size) * density
        val last = layout.lineCount - 1
        val visible = if (layout.getEllipsisCount(last) == 0) preview.question
            else preview.question.take(layout.getLineStart(last) + layout.getEllipsisStart(last))
        val holdMs = previewHoldMs(visible, options)
        resizeDetail(1f) { postDelayed(closeDetail, holdMs) }
    }

    private fun resizeDetail(target: Float, end: () -> Unit) {
        detailMotion?.cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) {
            detail = target
            invalidate()
            end()
            return
        }
        detailMotion = ValueAnimator.ofFloat(detail, target).apply {
            val fullDuration = if (target > detail) ISLAND_DETAIL_OPEN_MS else ISLAND_DETAIL_CLOSE_MS
            duration = (fullDuration * kotlin.math.abs(target - detail)).toLong()
            interpolator = LinearInterpolator()
            addUpdateListener { detail = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: Animator) { animation.removeListener(this) }
                override fun onAnimationEnd(animation: Animator) { end() }
            })
            start()
        }
    }

    private fun advance(next: Int, target: Float = pillWidth, reopen: Boolean = false) {
        index = next
        previous = current?.takeIf { it != messages[index] }
        current = messages[index]
        val start = pillWidth
        val initialCompact = compact
        val opening = reopen && initialCompact > 0f
        val finalCompact = if (reopen || initialCompact == 0f) 0f else 1f
        doneTime = if (finalCompact == 1f || current in shownLabels) (CHECK_DRAW_MS + DONE_PULSE_MS).toFloat() else 0f
        if (opening && previous != null) {
            val duration = ISLAND_SWAP_MS + ISLAND_COMPACT_MS
            animate(duration, 0f, duration.toFloat(), { ms ->
                slide = islandSwapSlide(ms)
                val progress = islandReopenProgress(ms)
                compact = initialCompact * (1f - progress)
                pillWidth = start + (target - start) * islandSettle(progress)
            }) {
                previous = null
                stack = emptyList()
                schedule()
            }
            return
        }
        // Start widening before the scroll. Let outgoing text clear before narrowing.
        val scrollDelay = if (target > start || opening) 140f else 0f
        val resizeDelay = if (!opening && target < start && previous != null) ISLAND_SCROLL_MS * 0.6f else 0f
        val resizeMs = 540f
        val duration = maxOf(scrollDelay + ISLAND_SCROLL_MS, resizeDelay + resizeMs)
        animate(duration.toLong(), 0f, duration, { ms ->
            compact = initialCompact + (finalCompact - initialCompact) * (ms / duration)
            pillWidth = start + (target - start) * islandSettle((ms - resizeDelay) / resizeMs)
            slide = if (previous == null) 1f else islandSettle((ms - scrollDelay) / ISLAND_SCROLL_MS, spring = 20f)
        }) {
            previous = null
            if (finalCompact == 0f) stack = emptyList()
            schedule()
        }
    }

    private fun animate(ms: Long, from: Float, to: Float, frame: (Float) -> Unit, delayMs: Long = 0L, end: () -> Unit) {
        cancelMotion()
        if (!ValueAnimator.areAnimatorsEnabled()) {
            frame(to)
            invalidate()
            end()
            return
        }
        animator = ValueAnimator.ofFloat(from, to).apply {
            duration = ms
            startDelay = delayMs
            interpolator = LinearInterpolator()
            addUpdateListener { frame(it.animatedValue as Float); invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) { end() }
            })
            start()
        }
    }

    private fun cancelMotion() {
        animator?.removeAllListeners()
        animator?.cancel()
        animator = null
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(rotate)
        removeCallbacks(closeDetail)
        detailMotion?.cancel()
        pulse?.cancel()
        cancelMotion()
        super.onDetachedFromWindow()
    }

    // Reserve space for the widest source + status pair across rotations.
    private fun messageWidth(item: ActivityAlert): Float {
        val padding = when (item.state) {
            ClaudeState.NeedsInput -> 61f
            ClaudeState.Done -> 60f
            else -> 40f
        }
        val brand = wordmarks[item.source]?.let { it.intrinsicWidth * WORDMARK_SCALE + 5f * density } ?: 0f
        return padding * density + brand + text.measureText(item.label)
    }

    private fun drawCheck(canvas: Canvas, cx: Float, cy: Float, progress: Float, alpha: Int) {
        if (progress <= 0f) return
        // The short downstroke takes roughly one third of the total path length.
        val down = minOf(1f, progress * 3f)
        val up = maxOf(0f, (progress * 3f - 1f) / 2f)
        check.rewind()
        check.moveTo(cx - 5f * density, cy)
        check.lineTo(cx + (3.5f * down - 5f) * density, cy + 3.4f * down * density)
        if (up > 0f) check.lineTo(cx + (6.5f * up - 1.5f) * density, cy + (3.4f - 6.8f * up) * density)
        alertMark.style = Paint.Style.STROKE
        alertMark.strokeWidth = 1.65f * density
        alertMark.color = 0xFFE2E7EF.toInt()
        alertMark.alpha = alpha
        canvas.drawPath(check, alertMark)
    }

    private fun drawSource(canvas: Canvas, source: ActivitySource, x: Float, alpha: Int, growth: Float, overlap: Float) {
        if (alpha == 0) return
        val tint = sourceTint(source).toArgb()
        val icon = icons.getOrPut(source) {
            requireNotNull(context.getDrawable(sourceIcon(source) ?: R.drawable.ic_activity_monitor))
                .mutate().also { it.setTint(tint) }
        }
        val y = 15f * density
        if (overlap > 0f) {
            // A dark rim separates the overlapping circles without covering the glyphs.
            disc.color = bg.color
            disc.alpha = (alpha * overlap).roundToInt()
            canvas.drawCircle(x, y, 11f * density, disc)
            disc.color = tint
            disc.alpha = (alpha * overlap * 0.16f).roundToInt()
            canvas.drawCircle(x, y, 9.7f * density, disc)
        }
        val t3 = source == ActivitySource.T3
        val halfWidth = (if (t3) 7f + (9.5f * WORDMARK_SCALE - 7f) * growth else 7.5f - overlap) * density
        val halfHeight = if (t3) halfWidth * icon.intrinsicHeight / icon.intrinsicWidth else halfWidth
        icon.setBounds((x - halfWidth).roundToInt(), (y - halfHeight).roundToInt(),
            (x + halfWidth).roundToInt(), (y + halfHeight).roundToInt())
        icon.alpha = alpha
        icon.draw(canvas)
    }

    override fun onDraw(canvas: Canvas) {
        val item = current ?: return
        val scale = islandScale(reveal)
        if (scale == 0f) return
        val expand = islandExpansion(reveal)
        val h = 30f * density
        val expandedWidth = minOf(width.toFloat(), 250f * density).coerceAtLeast(pillWidth)
        val tuck = islandTuck(compact)
        val compactWidth = (54f + (stack.size - 1).coerceAtLeast(0) * STACK_STEP_DP) * density
        val restingWidth = pillWidth + (compactWidth - pillWidth) * tuck
        val rowWidth = restingWidth + (expandedWidth - restingWidth) * islandDetailWidth(detail)
        val w = h + (rowWidth - h) * expand
        val body = islandDetailHeight(detail)
        val shellHeight = h + extraHeight * body * expand
        val left = width - w
        val top = 5f * density
        canvas.save()
        canvas.translate(left, top)
        canvas.scale(scale, scale, w - h / 2f, h / 2f)
        bg.alpha = (245 * smooth(scale * 3f)).roundToInt()
        canvas.drawRoundRect(0f, 0f, w, shellHeight, h / 2, h / 2, bg)
        canvas.save()
        canvas.clipRect(0f, 0f, w, h)
        fun line(alert: ActivityAlert, offset: Float, opacity: Float) {
            canvas.save()
            // A short, eased crossfade keeps the island itself stationary.
            canvas.translate(0f, h * 0.78f * offset)
            val iconAlpha = 255 * opacity * smooth(scale * 3f)
            val spread = smooth((compact - 0.28f) / 0.64f) * expand.coerceIn(0f, 1f)
            if (stack.isNotEmpty() && spread > 0f && alert == (previous ?: current) && alert.state == ClaudeState.Working) {
                stack.forEachIndexed { i, source ->
                    val x = h / 2 + i * STACK_STEP_DP * density * spread
                    val fade = if (source == alert.source) 1f else spread
                    drawSource(canvas, source, x, (iconAlpha * fade).roundToInt(), 0f, spread)
                }
            } else {
                drawSource(canvas, alert.source, h / 2, iconAlpha.roundToInt(), expand * (1f - tuck), 0f)
            }
            val labelFade = islandLabelAlpha(compact)
            val brandAlpha = (255 * opacity * labelFade * smooth((reveal - 0.65f) / 0.2f)).roundToInt()
            if (brandAlpha > 0) wordmarks[alert.source]?.let { mark ->
                val x = (27f * density).roundToInt()
                val markHeight = (mark.intrinsicHeight * WORDMARK_SCALE).roundToInt()
                val y = ((h - markHeight) / 2).roundToInt()
                mark.setBounds(x, y, x + (mark.intrinsicWidth * WORDMARK_SCALE).roundToInt(), y + markHeight)
                mark.alpha = brandAlpha
                mark.draw(canvas)
            }
            val alpha = (255 * opacity * smooth((reveal - 0.76f) / 0.19f)).roundToInt()
            if (alpha == 0) {
                canvas.restore()
                return
            }
            val baseline = h / 2 - (text.ascent() + text.descent()) / 2
            val needs = alert.state == ClaudeState.NeedsInput
            val done = alert.state == ClaudeState.Done
            val labelWidth = text.measureText(alert.label)
            val labelAlpha = (alpha * labelFade).roundToInt()
            // The leading edge can rebound without tugging the badge away from the right edge.
            val fullX = maxOf(pillWidth, w, messageWidth(alert)) - (if (needs) 12f else 11f) * density - labelWidth
            val statusX = if (needs || done) fullX + (49f * density - fullX) * tuck else fullX
            if (needs) {
                val radius = 10f * density
                badge.alpha = (alpha * 0.19f).roundToInt()
                canvas.drawRoundRect(statusX - 20f * density, h / 2 - radius, w - 5f * density,
                    h / 2 + radius, radius, radius, badge)
                val cx = statusX - 10f * density
                val cy = h / 2
                alertMark.color = NeedsInputColor.toArgb()
                alertMark.alpha = alpha
                alertMark.style = Paint.Style.STROKE
                alertMark.strokeWidth = 1.2f * density
                canvas.drawCircle(cx, cy, 5.7f * density, alertMark)
                alertMark.style = Paint.Style.FILL
                alertMark.strokeWidth = 1.55f * density
                canvas.drawLine(cx, cy - 3.2f * density, cx, cy + 0.5f * density, alertMark)
                canvas.drawCircle(cx, cy + 3f * density, 0.88f * density, alertMark)
            } else if (done) {
                val elapsed = if (alert == current) doneTime else (CHECK_DRAW_MS + DONE_PULSE_MS).toFloat()
                drawCheck(canvas, statusX - 10f * density, h / 2, checkProgress(elapsed), alpha)
                val size = doneScale(elapsed)
                canvas.scale(size, size, statusX + labelWidth / 2, h / 2)
            } else if (tuck > 0f) {
                val cx = rowWidth - 15f * density
                val cy = h / 2
                alertMark.style = Paint.Style.FILL
                alertMark.color = 0xFF79B7FF.toInt()
                alertMark.alpha = (alpha * minOf(1f, tuck)).roundToInt()
                for (i in -1..1) canvas.drawCircle(cx + i * 4.5f * density, cy, 1.45f * density, alertMark)
            }
            text.color = if (needs) NeedsInputColor.toArgb() else 0xFFE2E7EF.toInt()
            text.alpha = labelAlpha
            canvas.drawText(alert.label, statusX, baseline, text)
            canvas.restore()
        }
        val opacity = slide.coerceIn(0f, 1f)
        if (opacity < 1f) previous?.let { line(it, -slide, 1 - opacity) }
        line(item, 1f - slide, opacity)
        canvas.restore()
        val bodyAlpha = smooth(body / 0.8f) * minOf(1f, expand)
        if (bodyAlpha > 0f) question?.let { layout ->
            canvas.save()
            canvas.clipRect(0f, h, w, shellHeight - 4f * density)
            canvas.translate(13f * density, h + (2f - 16f * (1f - body)) * density)
            questionPaint.alpha = (255 * bodyAlpha).roundToInt()
            layout.draw(canvas)
            optionPaint.alpha = questionPaint.alpha
            options.forEachIndexed { i, label ->
                val y = layout.height + (15f + i * 16f) * density
                canvas.drawCircle(3f * density, y - 3.5f * density, 1.6f * density, optionPaint)
                canvas.drawText(label, 11f * density, y, optionPaint)
            }
            canvas.restore()
        }
        if (outline.alpha > 0 && reveal == 1f && item.state == ClaudeState.NeedsInput) {
            val inset = outline.strokeWidth / 2
            val radius = h / 2 - inset
            canvas.drawRoundRect(inset, inset, w - inset, shellHeight - inset, radius, radius, outline)
        }
        canvas.restore()
    }
}
