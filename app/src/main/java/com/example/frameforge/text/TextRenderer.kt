// FrameForge (AGPL-3.0-only).
// Phase 5C-1: WYSIWYG Text & Lower-Thirds bitmap renderer shared by Preview and Media3 Export.

package com.example.frameforge.text

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import com.example.frameforge.model.NleTextPreset
import com.example.frameforge.model.NleTextStyle
import kotlin.math.ceil
import kotlin.math.max

object TextRenderer {

    private data class CacheKey(
        val style: NleTextStyle,
        val maxWidthPx: Int,
        val fontEpoch: Int
    )

    private val bitmapCache = object : LruCache<CacheKey, Bitmap>(24) {
        override fun entryRemoved(evicted: Boolean, key: CacheKey?, oldValue: Bitmap?, newValue: Bitmap?) {
            // Leave GC to reclaim bitmaps cleanly so Compose ImageBitmap readers never hit recycled bitmaps
        }
    }

    fun renderTextBitmapCached(
        context: Context,
        style: NleTextStyle,
        maxWidthPx: Int = 1080
    ): Bitmap {
        val key = CacheKey(style, maxWidthPx.coerceIn(160, 1920), FontLibrary.fontEpoch)
        bitmapCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        val rendered = renderTextBitmap(context, style, key.maxWidthPx)
        bitmapCache.put(key, rendered)
        return rendered
    }

    fun renderTextBitmap(
        context: Context,
        textStyle: NleTextStyle,
        maxWidthPx: Int = 1080
    ): Bitmap {
        val style = textStyle
        val typeface = FontLibrary.resolveTypeface(context, style.fontId)
        val primaryText = style.text.ifBlank { " " }
        val subtitleText = style.subtitle.trim()
        val fontSizePx = style.fontSizeSp.coerceIn(14f, 140f) * 2.0f
        val subSizePx = (fontSizePx * 0.56f).coerceIn(18f, 76f)

        val alignment = when (style.align) {
            0 -> Layout.Alignment.ALIGN_NORMAL
            2 -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_CENTER
        }

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = fontSizePx
            color = style.textColorHex.toInt()
            if (style.shadowEnabled) {
                setShadowLayer(fontSizePx * 0.08f, 0f, fontSizePx * 0.05f, Color.argb(180, 0, 0, 0))
            }
        }
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = subSizePx
            color = adjustAlpha(style.textColorHex.toInt(), 0.84f)
            if (style.shadowEnabled) {
                setShadowLayer(subSizePx * 0.06f, 0f, subSizePx * 0.04f, Color.argb(160, 0, 0, 0))
            }
        }

        val padX = when (style.preset) {
            NleTextPreset.LOWER_THIRD_BAR -> 36f
            NleTextPreset.LOWER_THIRD_PILL -> 44f
            NleTextPreset.CAPTION_BOX -> 32f
            else -> 24f
        }
        val padY = when (style.preset) {
            NleTextPreset.LOWER_THIRD_BAR -> 22f
            NleTextPreset.LOWER_THIRD_PILL -> 20f
            NleTextPreset.CAPTION_BOX -> 18f
            else -> 16f
        }
        val accentBarW = if (style.preset == NleTextPreset.LOWER_THIRD_BAR) 12f else 0f
        val accentGap = if (accentBarW > 0f) 20f else 0f

        val availTextW = (maxWidthPx - (padX * 2f + accentBarW + accentGap)).toInt().coerceAtLeast(120)
        val titleLayout = StaticLayout.Builder
            .obtain(primaryText, 0, primaryText.length, titlePaint, availTextW)
            .setAlignment(alignment)
            .setIncludePad(true)
            .build()

        val subLayout = if (subtitleText.isNotEmpty()) {
            StaticLayout.Builder
                .obtain(subtitleText, 0, subtitleText.length, subPaint, availTextW)
                .setAlignment(alignment)
                .setIncludePad(true)
                .build()
        } else null

        val measuredTitleW = (0 until titleLayout.lineCount).maxOfOrNull { titleLayout.getLineWidth(it) } ?: 80f
        val measuredSubW = subLayout?.let { sl ->
            (0 until sl.lineCount).maxOfOrNull { sl.getLineWidth(it) } ?: 0f
        } ?: 0f
        val contentW = max(measuredTitleW, measuredSubW).coerceAtLeast(64f)
        val subGap = if (subLayout != null) 8f else 0f
        val contentH = titleLayout.height.toFloat() + subGap + (subLayout?.height?.toFloat() ?: 0f)

        val strokeExtra = if (style.preset == NleTextPreset.MINIMAL_OUTLINE || style.strokeWidthPx > 0.5f) {
            style.strokeWidthPx.coerceAtLeast(4f) * 2f
        } else 0f

        val bmpW = ceil(contentW + padX * 2f + accentBarW + accentGap + strokeExtra).toInt().coerceIn(64, maxWidthPx)
        val bmpH = ceil(contentH + padY * 2f + strokeExtra).toInt().coerceIn(48, 1200)

        val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Draw background box / pill / accent bar per preset
        val hasBg = style.preset == NleTextPreset.LOWER_THIRD_BAR ||
            style.preset == NleTextPreset.LOWER_THIRD_PILL ||
            style.preset == NleTextPreset.CAPTION_BOX
        if (hasBg) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = style.bgColorHex.toInt()
                setStyle(Paint.Style.FILL)
            }
            val radius = when (style.preset) {
                NleTextPreset.LOWER_THIRD_PILL -> bmpH * 0.5f
                else -> (style.cornerRadiusDp * 2f).coerceIn(0f, bmpH * 0.45f)
            }
            canvas.drawRoundRect(RectF(0f, 0f, bmpW.toFloat(), bmpH.toFloat()), radius, radius, bgPaint)
        }

        if (accentBarW > 0f) {
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = style.accentColorHex.toInt()
                setStyle(Paint.Style.FILL)
            }
            canvas.drawRoundRect(
                RectF(padX * 0.5f, padY * 0.7f, padX * 0.5f + accentBarW, bmpH - padY * 0.7f),
                6f,
                6f,
                barPaint
            )
        }

        val textOriginX = padX + accentBarW + accentGap + strokeExtra * 0.5f
        val textOriginY = padY + strokeExtra * 0.5f

        // Re-layout to exact contentW so CENTER / RIGHT alignment stays tight inside the box
        val exactW = ceil(contentW).toInt().coerceAtLeast(64)
        val drawTitleLayout = StaticLayout.Builder
            .obtain(primaryText, 0, primaryText.length, titlePaint, exactW)
            .setAlignment(alignment)
            .setIncludePad(true)
            .build()

        canvas.save()
        canvas.translate(textOriginX, textOriginY)

        if (style.preset == NleTextPreset.MINIMAL_OUTLINE || style.strokeWidthPx > 0.5f) {
            val strokePaint = TextPaint(titlePaint).apply {
                clearShadowLayer()
                this.style = Paint.Style.STROKE
                strokeJoin = Paint.Join.ROUND
                strokeWidth = if (style.strokeWidthPx > 0.5f) style.strokeWidthPx * 2f else 6f
                color = style.strokeColorHex.toInt()
            }
            StaticLayout.Builder
                .obtain(primaryText, 0, primaryText.length, strokePaint, exactW)
                .setAlignment(alignment)
                .setIncludePad(true)
                .build()
                .draw(canvas)
        }
        drawTitleLayout.draw(canvas)

        if (subLayout != null && subtitleText.isNotEmpty()) {
            canvas.translate(0f, drawTitleLayout.height.toFloat() + subGap)
            StaticLayout.Builder
                .obtain(subtitleText, 0, subtitleText.length, subPaint, exactW)
                .setAlignment(alignment)
                .setIncludePad(true)
                .build()
                .draw(canvas)
        }
        canvas.restore()

        return bitmap
    }

    private fun adjustAlpha(argb: Int, factor: Float): Int {
        val a = (Color.alpha(argb) * factor).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(argb), Color.green(argb), Color.blue(argb))
    }
}
