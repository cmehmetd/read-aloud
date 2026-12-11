package com.example.video

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint

object SlideCanvasRenderer {

    private data class SlidePalette(
        val bgTop: Int,
        val bgBottom: Int,
        val cardColor: Int,
        val cardStroke: Int,
        val titleColor: Int,
        val bodyColor: Int,
        val accentColor: Int,
        val mutedColor: Int
    )

    private data class MeasuredBlock(
        val layout: StaticLayout,
        val lineType: MarkdownVisualLine,
        val topPaddingPx: Int,
        val leftIndentPx: Int
    )

    fun renderSlideToBitmap(
        script: MarkdownVideoScript,
        slide: VideoSlide,
        bitmap: Bitmap
    ) {
        val width = bitmap.width
        val height = bitmap.height
        val canvas = Canvas(bitmap)

        val palette = resolvePalette(
            themeName = script.themeName,
            overrideHex = slide.backgroundColorHex ?: script.backgroundColorHex
        )

        // Studio gradient background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                width.toFloat(),
                height.toFloat(),
                palette.bgTop,
                palette.bgBottom,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Subtle decorative geometric glow circles
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.accentColor
            alpha = 18
        }
        canvas.drawCircle(width * 0.90f, height * 0.14f, minOf(width, height) * 0.32f, glowPaint)
        glowPaint.alpha = 12
        canvas.drawCircle(width * 0.10f, height * 0.88f, minOf(width, height) * 0.28f, glowPaint)

        // Inner stage card
        val outerPad = width * 0.06f
        val topPad = height * 0.07f
        val bottomPad = height * 0.09f
        val cardRect = RectF(outerPad, topPad, width - outerPad, height - bottomPad)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.cardColor
            alpha = 215
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(2f, minOf(width, height) * 0.003f)
            color = palette.cardStroke
        }
        val cornerRadius = minOf(width, height) * 0.025f
        canvas.drawRoundRect(cardRect, cornerRadius, cornerRadius, cardPaint)
        canvas.drawRoundRect(cardRect, cornerRadius, cornerRadius, strokePaint)

        // Top-left accent bar inside card
        val accentBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.accentColor
        }
        val barWidth = minOf(width, height) * 0.08f
        val barHeight = maxOf(4f, minOf(width, height) * 0.008f)
        val innerPadX = cardRect.left + width * 0.055f
        val innerPadTop = cardRect.top + height * 0.06f
        canvas.drawRoundRect(
            RectF(innerPadX, innerPadTop, innerPadX + barWidth, innerPadTop + barHeight),
            barHeight / 2f,
            barHeight / 2f,
            accentBarPaint
        )

        // Slide counter badge top-right (optional)
        val totalSlides = script.slides.size.coerceAtLeast(1)
        if (script.showCounter) {
            val badgeText = "${slide.index + 1} / $totalSlides"
            val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.mutedColor
                textSize = minOf(width, height) * 0.026f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.RIGHT
            }
            canvas.drawText(
                badgeText,
                cardRect.right - width * 0.05f,
                innerPadTop + badgePaint.textSize * 0.85f,
                badgePaint
            )
        }

        // Content measurement & auto-scaling so long slides always fit cleanly
        val contentLeft = innerPadX
        val contentRight = cardRect.right - width * 0.055f
        val contentTopLimit = innerPadTop + barHeight + height * 0.04f
        val contentBottomLimit = cardRect.bottom - height * 0.05f
        val availableWidth = (contentRight - contentLeft).toInt().coerceAtLeast(100)
        val availableHeight = (contentBottomLimit - contentTopLimit).toInt().coerceAtLeast(100)

        val baseFontSp = slide.fontSizeSp ?: script.defaultFontSizeSp
        val scaleFactor = minOf(width, height) / 720f
        var fontPx = baseFontSp * scaleFactor * 1.38f

        val linesToDraw = slide.visualLines
        val isCenteredOnly = linesToDraw.isNotEmpty() && linesToDraw.all {
            it is MarkdownVisualLine.Heading || it is MarkdownVisualLine.Paragraph
        }

        var measured = measureBlocks(linesToDraw, fontPx, availableWidth, palette, isCenteredOnly)
        var totalHeight = measured.sumOf { it.layout.height + it.topPaddingPx }

        var attempts = 0
        while (totalHeight > availableHeight && attempts < 10 && fontPx > 18f) {
            fontPx *= 0.86f
            measured = measureBlocks(linesToDraw, fontPx, availableWidth, palette, isCenteredOnly)
            totalHeight = measured.sumOf { it.layout.height + it.topPaddingPx }
            attempts++
        }

        // Vertically center the measured blocks inside the stage
        var drawY = contentTopLimit + ((availableHeight - totalHeight).coerceAtLeast(0) / 2f)
        val bulletPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.accentColor
        }
        val quoteBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.accentColor
        }

        for (block in measured) {
            drawY += block.topPaddingPx
            when (val line = block.lineType) {
                is MarkdownVisualLine.Bullet -> {
                    val bulletRadius = (fontPx * 0.14f).coerceIn(4f, 12f)
                    val firstLineCenter = drawY + block.layout.getLineBaseline(0) - fontPx * 0.30f
                    canvas.drawCircle(
                        contentLeft + bulletRadius * 1.4f,
                        firstLineCenter,
                        bulletRadius,
                        bulletPaint
                    )
                }

                is MarkdownVisualLine.Numbered -> {
                    val numPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = palette.accentColor
                        textSize = fontPx * 0.92f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    }
                    val baseline = drawY + block.layout.getLineBaseline(0)
                    canvas.drawText(line.indexText, contentLeft, baseline, numPaint)
                }

                is MarkdownVisualLine.Quote -> {
                    val barW = maxOf(4f, fontPx * 0.14f)
                    canvas.drawRoundRect(
                        RectF(contentLeft, drawY + 4f, contentLeft + barW, drawY + block.layout.height - 4f),
                        barW / 2f,
                        barW / 2f,
                        quoteBarPaint
                    )
                }

                else -> Unit
            }

            canvas.save()
            canvas.translate(contentLeft + block.leftIndentPx, drawY)
            block.layout.draw(canvas)
            canvas.restore()
            drawY += block.layout.height
        }

        // Bottom slide progress bar (optional)
        if (script.showProgressBar) {
            val progressTrackTop = height - bottomPad * 0.55f
            val progressTrackHeight = maxOf(4f, height * 0.008f)
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.cardStroke
            }
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.accentColor
            }
            val trackRect = RectF(
                outerPad,
                progressTrackTop,
                width - outerPad,
                progressTrackTop + progressTrackHeight
            )
            canvas.drawRoundRect(trackRect, progressTrackHeight / 2f, progressTrackHeight / 2f, trackPaint)
            val progressFraction = ((slide.index + 1).toFloat() / totalSlides.toFloat()).coerceIn(0f, 1f)
            val fillRect = RectF(
                outerPad,
                progressTrackTop,
                outerPad + (trackRect.width() * progressFraction),
                progressTrackTop + progressTrackHeight
            )
            canvas.drawRoundRect(fillRect, progressTrackHeight / 2f, progressTrackHeight / 2f, fillPaint)
        }
    }

    fun renderTransitionFrame(
        prevBitmap: Bitmap,
        currBitmap: Bitmap,
        transitionType: VideoTransitionType,
        progress: Float,
        outBitmap: Bitmap,
        paint: Paint
    ) {
        val t = progress.coerceIn(0f, 1f)
        val eased = t * t * (3f - 2f * t)
        val canvas = Canvas(outBitmap)
        val w = outBitmap.width
        val h = outBitmap.height
        val fullRect = Rect(0, 0, w, h)

        when (transitionType) {
            VideoTransitionType.NONE -> {
                paint.alpha = 255
                canvas.drawBitmap(currBitmap, null, fullRect, paint)
            }

            VideoTransitionType.CROSSFADE -> {
                paint.alpha = 255
                canvas.drawBitmap(prevBitmap, null, fullRect, paint)
                paint.alpha = (eased * 255f).toInt().coerceIn(0, 255)
                canvas.drawBitmap(currBitmap, null, fullRect, paint)
                paint.alpha = 255
            }

            VideoTransitionType.FADE -> {
                canvas.drawColor(Color.BLACK)
                if (t < 0.5f) {
                    val alphaOut = ((1f - t * 2f) * 255f).toInt().coerceIn(0, 255)
                    paint.alpha = alphaOut
                    canvas.drawBitmap(prevBitmap, null, fullRect, paint)
                } else {
                    val alphaIn = (((t - 0.5f) * 2f) * 255f).toInt().coerceIn(0, 255)
                    paint.alpha = alphaIn
                    canvas.drawBitmap(currBitmap, null, fullRect, paint)
                }
                paint.alpha = 255
            }

            VideoTransitionType.SLIDE -> {
                paint.alpha = 255
                val offset = (w * eased).toInt()
                canvas.drawBitmap(
                    prevBitmap,
                    fullRect,
                    Rect(-offset, 0, w - offset, h),
                    paint
                )
                canvas.drawBitmap(
                    currBitmap,
                    fullRect,
                    Rect(w - offset, 0, w * 2 - offset, h),
                    paint
                )
            }
        }
    }

    private fun measureBlocks(
        lines: List<MarkdownVisualLine>,
        baseFontPx: Float,
        maxWidthPx: Int,
        palette: SlidePalette,
        centerSimpleText: Boolean
    ): List<MeasuredBlock> {
        val blocks = mutableListOf<MeasuredBlock>()
        for ((idx, line) in lines.withIndex()) {
            val topPad = if (idx == 0) 0 else when (line) {
                is MarkdownVisualLine.Heading -> (baseFontPx * 0.45f).toInt()
                else -> (baseFontPx * 0.34f).toInt()
            }

            val indentPx: Int
            val paint: TextPaint
            val text: String
            val alignment: Layout.Alignment

            when (line) {
                is MarkdownVisualLine.Heading -> {
                    val multiplier = when (line.level) {
                        1 -> 1.48f
                        2 -> 1.24f
                        else -> 1.10f
                    }
                    paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = palette.titleColor
                        textSize = baseFontPx * multiplier
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    }
                    indentPx = 0
                    text = line.text
                    alignment = if (centerSimpleText) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
                }

                is MarkdownVisualLine.Bullet -> {
                    paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = palette.bodyColor
                        textSize = baseFontPx * 0.94f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                    }
                    indentPx = (baseFontPx * 1.0f).toInt()
                    text = line.text
                    alignment = Layout.Alignment.ALIGN_NORMAL
                }

                is MarkdownVisualLine.Numbered -> {
                    paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = palette.bodyColor
                        textSize = baseFontPx * 0.94f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                    }
                    indentPx = (baseFontPx * 1.4f).toInt()
                    text = line.text
                    alignment = Layout.Alignment.ALIGN_NORMAL
                }

                is MarkdownVisualLine.Quote -> {
                    paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = palette.mutedColor
                        textSize = baseFontPx * 0.92f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
                    }
                    indentPx = (baseFontPx * 0.7f).toInt()
                    text = line.text
                    alignment = Layout.Alignment.ALIGN_NORMAL
                }

                is MarkdownVisualLine.Paragraph -> {
                    paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = palette.bodyColor
                        textSize = baseFontPx
                        typeface = Typeface.create(
                            Typeface.SANS_SERIF,
                            if (centerSimpleText && lines.size <= 2) Typeface.BOLD else Typeface.NORMAL
                        )
                    }
                    indentPx = 0
                    text = line.text
                    alignment = if (centerSimpleText) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
                }
            }

            val availForText = (maxWidthPx - indentPx).coerceAtLeast(60)
            val layout = StaticLayout.Builder
                .obtain(text, 0, text.length, paint, availForText)
                .setAlignment(alignment)
                .setLineSpacing(0f, 1.18f)
                .setIncludePad(false)
                .build()

            blocks.add(
                MeasuredBlock(
                    layout = layout,
                    lineType = line,
                    topPaddingPx = topPad,
                    leftIndentPx = indentPx
                )
            )
        }
        return blocks
    }

    private fun resolvePalette(themeName: String, overrideHex: String?): SlidePalette {
        val customBg = overrideHex?.let {
            try {
                Color.parseColor(it)
            } catch (_: Exception) {
                null
            }
        }
        if (customBg != null) {
            val luminance = (0.299 * Color.red(customBg) + 0.587 * Color.green(customBg) + 0.114 * Color.blue(customBg)) / 255.0
            return if (luminance > 0.6) {
                SlidePalette(
                    bgTop = customBg,
                    bgBottom = customBg,
                    cardColor = Color.argb(230, 255, 255, 255),
                    cardStroke = Color.argb(35, 0, 0, 0),
                    titleColor = Color.parseColor("#111827"),
                    bodyColor = Color.parseColor("#1F2937"),
                    accentColor = Color.parseColor("#2563EB"),
                    mutedColor = Color.parseColor("#4B5563")
                )
            } else {
                SlidePalette(
                    bgTop = customBg,
                    bgBottom = customBg,
                    cardColor = Color.argb(200, 15, 23, 42),
                    cardStroke = Color.argb(45, 255, 255, 255),
                    titleColor = Color.WHITE,
                    bodyColor = Color.parseColor("#E5E7EB"),
                    accentColor = Color.parseColor("#38BDF8"),
                    mutedColor = Color.parseColor("#94A3B8")
                )
            }
        }

        return when (VideoTheme.fromKey(themeName)) {
            VideoTheme.LIGHT -> SlidePalette(
                bgTop = Color.parseColor("#F8FAFC"),
                bgBottom = Color.parseColor("#E2E8F0"),
                cardColor = Color.parseColor("#FFFFFF"),
                cardStroke = Color.parseColor("#CBD5E1"),
                titleColor = Color.parseColor("#0F172A"),
                bodyColor = Color.parseColor("#334155"),
                accentColor = Color.parseColor("#0284C7"),
                mutedColor = Color.parseColor("#64748B")
            )

            VideoTheme.GOLD -> SlidePalette(
                bgTop = Color.parseColor("#0B0906"),
                bgBottom = Color.parseColor("#1D160B"),
                cardColor = Color.parseColor("#1A140C"),
                cardStroke = Color.parseColor("#47351B"),
                titleColor = Color.parseColor("#FEF3C7"),
                bodyColor = Color.parseColor("#FDE68A"),
                accentColor = Color.parseColor("#F59E0B"),
                mutedColor = Color.parseColor("#D97706")
            )

            VideoTheme.EMERALD -> SlidePalette(
                bgTop = Color.parseColor("#03150F"),
                bgBottom = Color.parseColor("#08291F"),
                cardColor = Color.parseColor("#0C241C"),
                cardStroke = Color.parseColor("#1B4D3E"),
                titleColor = Color.parseColor("#ECFDF5"),
                bodyColor = Color.parseColor("#D1FAE5"),
                accentColor = Color.parseColor("#10B981"),
                mutedColor = Color.parseColor("#6EE7B7")
            )

            VideoTheme.CRIMSON -> SlidePalette(
                bgTop = Color.parseColor("#15070B"),
                bgBottom = Color.parseColor("#2A0C15"),
                cardColor = Color.parseColor("#230D14"),
                cardStroke = Color.parseColor("#571B2C"),
                titleColor = Color.parseColor("#FFF1F2"),
                bodyColor = Color.parseColor("#FFE4E6"),
                accentColor = Color.parseColor("#FB7185"),
                mutedColor = Color.parseColor("#FDA4AF")
            )

            VideoTheme.PURPLE -> SlidePalette(
                bgTop = Color.parseColor("#0E061D"),
                bgBottom = Color.parseColor("#1E0E3B"),
                cardColor = Color.parseColor("#1A1032"),
                cardStroke = Color.parseColor("#3E2573"),
                titleColor = Color.parseColor("#FAF5FF"),
                bodyColor = Color.parseColor("#E9D5FF"),
                accentColor = Color.parseColor("#A855F7"),
                mutedColor = Color.parseColor("#C084FC")
            )

            VideoTheme.SEPIA -> SlidePalette(
                bgTop = Color.parseColor("#FAF3E8"),
                bgBottom = Color.parseColor("#EFE2CE"),
                cardColor = Color.parseColor("#FFFBF5"),
                cardStroke = Color.parseColor("#D9C5A7"),
                titleColor = Color.parseColor("#2E1F0F"),
                bodyColor = Color.parseColor("#4A3520"),
                accentColor = Color.parseColor("#B45309"),
                mutedColor = Color.parseColor("#856648")
            )

            VideoTheme.MIDNIGHT -> SlidePalette(
                bgTop = Color.parseColor("#070B14"),
                bgBottom = Color.parseColor("#111827"),
                cardColor = Color.parseColor("#161F30"),
                cardStroke = Color.parseColor("#26334D"),
                titleColor = Color.parseColor("#F8FAFC"),
                bodyColor = Color.parseColor("#E2E8F0"),
                accentColor = Color.parseColor("#38BDF8"),
                mutedColor = Color.parseColor("#94A3B8")
            )
        }
    }
}
