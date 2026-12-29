package com.maclean.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

object WatermarkRenderer {

    private val timeFormatter =
        ThreadLocal.withInitial {
            SimpleDateFormat(
                "hh:mm a",
                Locale.ENGLISH
            )
        }

    private val dateFormatter =
        ThreadLocal.withInitial {
            SimpleDateFormat(
                "EEEE • dd-MM-yyyy",
                Locale.ENGLISH
            )
        }


    fun draw(
        canvas: Canvas,
        outputWidth: Float,
        outputHeight: Float,
        logo: Bitmap,
        data: WatermarkData,
        settings: WatermarkSettings,
        backgroundBitmap: Bitmap? = null
    ): RectF {
        if (
            outputWidth <= 0f ||
            outputHeight <= 0f
        ) {
            return RectF()
        }

        val densityScale =
            (
                outputWidth / 1080f
            ).coerceIn(
                0.55f,
                3.2f
            )

        val userScale =
            settings.scale.coerceIn(
                WatermarkSettings.MIN_SCALE,
                WatermarkSettings.MAX_SCALE
            )

        val contentScale =
            densityScale *
                userScale

        val margin =
            18f *
                densityScale

        val horizontalPadding =
            14f *
                contentScale

        val topPadding =
            12f *
                contentScale

        val bottomPadding =
            12f *
                contentScale

        val logoSize =
            40f *
                contentScale

        val headerGap =
            9f *
                contentScale

        val companyPaint =
            textPaint(
                18f * contentScale,
                true
            )

        val namePaint =
            textPaint(
                14f * contentScale,
                true
            )

        val workPaint =
            textPaint(
                12.5f * contentScale,
                false
            )

        val timePaint =
            textPaint(
                33f * contentScale,
                true
            )

        val datePaint =
            textPaint(
                14f * contentScale,
                true
            )

        val locationPaint =
            textPaint(
                14f * contentScale,
                true
            )

        val statePaint =
            textPaint(
                12.5f * contentScale,
                false
            )

        val userName =
            data.userName
                .trim()
                .uppercase(
                    Locale.ENGLISH
                )

        val workArea =
            data.workArea
                .trim()
                .uppercase(
                    Locale.ENGLISH
                )

        val capturedDate =
            Date(
                data.capturedAtMillis
            )

        val timeText =
            timeFormatter
                .get()
                .format(
                    capturedDate
                )

        val dateText =
            dateFormatter
                .get()
                .format(
                    capturedDate
                )

        val firstLocation =
            distinctJoined(
                data.area,
                data.city
            ).ifBlank {
                "Location unavailable"
            }

        val secondLocation =
            distinctJoined(
                data.state,
                data.country
            )

        val headerTextWidth =
            maxOf(
                companyPaint.measureText(
                    "MACLEAN"
                ),
                if (
                    userName.isBlank()
                ) {
                    0f
                } else {
                    namePaint.measureText(
                        userName
                    )
                },
                if (
                    workArea.isBlank()
                ) {
                    0f
                } else {
                    workPaint.measureText(
                        workArea
                    )
                }
            )

        val headerContentWidth =
            logoSize +
                headerGap +
                headerTextWidth

        val locationIconSpace =
            19f *
                contentScale

        val bodyContentWidth =
            maxOf(
                timePaint.measureText(
                    timeText
                ),
                datePaint.measureText(
                    dateText
                ),
                locationIconSpace +
                    locationPaint.measureText(
                        firstLocation
                    ),
                if (
                    secondLocation.isBlank()
                ) {
                    0f
                } else {
                    locationIconSpace +
                        statePaint.measureText(
                            secondLocation
                        )
                }
            )

        /**
         * Dynamic width:
         * only the width required by logo/text/date/location is used.
         * This removes the unused blank area on the right.
         */
        val requiredPanelWidth =
            max(
                headerContentWidth,
                bodyContentWidth
            ) +
                horizontalPadding *
                    2f

        val maximumPanelWidth =
            (
                outputWidth -
                    margin * 2f
            ).coerceAtLeast(
                1f
            )

        val minimumPanelWidth =
            min(
                188f *
                    contentScale,
                maximumPanelWidth
            )

        val panelWidth =
            requiredPanelWidth
                .coerceIn(
                    minimumPanelWidth,
                    maximumPanelWidth
                )

        val headerHeight =
            max(
                logoSize,
                textStackHeight(
                    companyPaint,
                    namePaint,
                    workPaint,
                    userName.isNotBlank(),
                    workArea.isNotBlank(),
                    0.5f * contentScale
                )
            )

        val timeHeight =
            lineHeight(
                timePaint
            )

        val dateHeight =
            lineHeight(
                datePaint
            )

        val firstLocationHeight =
            lineHeight(
                locationPaint
            )

        val secondLocationHeight =
            if (
                secondLocation.isBlank()
            ) {
                0f
            } else {
                lineHeight(
                    statePaint
                ) +
                    0.5f *
                    contentScale
            }

        val panelHeight =
            topPadding +
                headerHeight +
                10f * contentScale +
                timeHeight +
                dateHeight +
                8f * contentScale +
                1f * contentScale +
                7f * contentScale +
                firstLocationHeight +
                secondLocationHeight +
                bottomPadding

        val requestedCenterX =
            settings.centerX
                .coerceIn(
                    0f,
                    1f
                ) *
                outputWidth

        val requestedCenterY =
            settings.centerY
                .coerceIn(
                    0f,
                    1f
                ) *
                outputHeight

        val halfWidth =
            panelWidth /
                2f

        val halfHeight =
            panelHeight /
                2f

        val centerX =
            if (
                panelWidth +
                    margin *
                    2f >=
                outputWidth
            ) {
                outputWidth /
                    2f
            } else {
                requestedCenterX.coerceIn(
                    margin +
                        halfWidth,
                    outputWidth -
                        margin -
                        halfWidth
                )
            }

        val centerY =
            if (
                panelHeight +
                    margin *
                    2f >=
                outputHeight
            ) {
                outputHeight /
                    2f
            } else {
                requestedCenterY.coerceIn(
                    margin +
                        halfHeight,
                    outputHeight -
                        margin -
                        halfHeight
                )
            }

        val panel =
            RectF(
                centerX -
                    halfWidth,
                centerY -
                    halfHeight,
                centerX +
                    halfWidth,
                centerY +
                    halfHeight
            )

        val radius =
            18f *
                contentScale

        if (
            settings.backgroundEnabled
        ) {
            drawGlassPanel(
                canvas = canvas,
                panel = panel,
                radius = radius,
                densityScale =
                    densityScale,
                backgroundBitmap =
                    backgroundBitmap
            )
        }

        val left =
            panel.left +
                horizontalPadding

        val right =
            panel.right -
                horizontalPadding

        val top =
            panel.top +
                topPadding

        canvas.drawBitmap(
            logo,
            null,
            centerInside(
                logo,
                RectF(
                    left,
                    top,
                    left +
                        logoSize,
                    top +
                        logoSize
                )
            ),
            Paint(
                Paint.ANTI_ALIAS_FLAG or
                    Paint.FILTER_BITMAP_FLAG
            )
        )

        val textLeft =
            left +
                logoSize +
                headerGap

        var baseline =
            top -
                companyPaint
                    .fontMetrics
                    .ascent

        canvas.drawText(
            "MACLEAN",
            textLeft,
            baseline,
            companyPaint
        )

        if (
            userName.isNotBlank()
        ) {
            baseline +=
                companyPaint
                    .fontMetrics
                    .descent +
                    0.5f *
                    contentScale -
                    namePaint
                        .fontMetrics
                        .ascent

            canvas.drawText(
                ellipsize(
                    userName,
                    namePaint,
                    right -
                        textLeft
                ),
                textLeft,
                baseline,
                namePaint
            )
        }

        if (
            workArea.isNotBlank()
        ) {
            val previousPaint =
                if (
                    userName.isNotBlank()
                ) {
                    namePaint
                } else {
                    companyPaint
                }

            baseline +=
                previousPaint
                    .fontMetrics
                    .descent +
                    0.5f *
                    contentScale -
                    workPaint
                        .fontMetrics
                        .ascent

            canvas.drawText(
                ellipsize(
                    workArea,
                    workPaint,
                    right -
                        textLeft
                ),
                textLeft,
                baseline,
                workPaint
            )
        }

        var bodyBaseline =
            top +
                headerHeight +
                10f *
                    contentScale -
                timePaint
                    .fontMetrics
                    .ascent

        canvas.drawText(
            timeText,
            left,
            bodyBaseline,
            timePaint
        )

        bodyBaseline +=
            timePaint
                .fontMetrics
                .descent -
                datePaint
                    .fontMetrics
                    .ascent

        canvas.drawText(
            ellipsize(
                dateText,
                datePaint,
                right -
                    left
            ),
            left,
            bodyBaseline,
            datePaint
        )

        val dividerY =
            bodyBaseline +
                datePaint
                    .fontMetrics
                    .descent +
                8f *
                    contentScale

        if (
            settings.backgroundEnabled
        ) {
            canvas.drawLine(
                left,
                dividerY,
                right,
                dividerY,
                Paint(
                    Paint.ANTI_ALIAS_FLAG
                ).apply {
                    strokeWidth =
                        1f *
                            contentScale

                    color =
                        Color.argb(
                            105,
                            255,
                            255,
                            255
                        )
                }
            )
        }

        drawLocationPin(
            canvas = canvas,
            centerX =
                left +
                    5.5f *
                    contentScale,
            top =
                dividerY +
                    8f *
                    contentScale,
            scale =
                contentScale
        )

        val locationLeft =
            left +
                locationIconSpace

        var locationBaseline =
            dividerY +
                7f *
                    contentScale -
                locationPaint
                    .fontMetrics
                    .ascent

        canvas.drawText(
            ellipsize(
                firstLocation,
                locationPaint,
                right -
                    locationLeft
            ),
            locationLeft,
            locationBaseline,
            locationPaint
        )

        if (
            secondLocation.isNotBlank()
        ) {
            locationBaseline +=
                locationPaint
                    .fontMetrics
                    .descent +
                    0.5f *
                    contentScale -
                    statePaint
                        .fontMetrics
                        .ascent

            canvas.drawText(
                ellipsize(
                    secondLocation,
                    statePaint,
                    right -
                        locationLeft
                ),
                locationLeft,
                locationBaseline,
                statePaint
            )
        }

        return panel
    }

    private fun textStackHeight(
        companyPaint: Paint,
        namePaint: Paint,
        workPaint: Paint,
        hasName: Boolean,
        hasWorkArea: Boolean,
        lineGap: Float
    ): Float {
        var height =
            lineHeight(
                companyPaint
            )

        if (hasName) {
            height +=
                lineGap +
                    lineHeight(
                        namePaint
                    )
        }

        if (hasWorkArea) {
            height +=
                lineGap +
                    lineHeight(
                        workPaint
                    )
        }

        return height
    }

    private fun lineHeight(
        paint: Paint
    ): Float {
        return paint
            .fontMetrics
            .run {
                descent -
                    ascent
            }
    }

    private fun drawGlassPanel(
        canvas: Canvas,
        panel: RectF,
        radius: Float,
        densityScale: Float,
        backgroundBitmap: Bitmap?
    ) {
        if (
            backgroundBitmap != null
        ) {
            val left =
                panel.left
                    .toInt()
                    .coerceIn(
                        0,
                        backgroundBitmap
                            .width -
                            1
                    )

            val top =
                panel.top
                    .toInt()
                    .coerceIn(
                        0,
                        backgroundBitmap
                            .height -
                            1
                    )

            val width =
                panel.width()
                    .toInt()
                    .coerceAtMost(
                        backgroundBitmap
                            .width -
                            left
                    )
                    .coerceAtLeast(
                        1
                    )

            val height =
                panel.height()
                    .toInt()
                    .coerceAtMost(
                        backgroundBitmap
                            .height -
                            top
                    )
                    .coerceAtLeast(
                        1
                    )

            val region =
                Bitmap.createBitmap(
                    backgroundBitmap,
                    left,
                    top,
                    width,
                    height
                )

            val tiny =
                Bitmap.createScaledBitmap(
                    region,
                    max(
                        1,
                        width /
                            24
                    ),
                    max(
                        1,
                        height /
                            24
                    ),
                    true
                )

            val blurred =
                Bitmap.createScaledBitmap(
                    tiny,
                    width,
                    height,
                    true
                )

            val path =
                Path().apply {
                    addRoundRect(
                        panel,
                        radius,
                        radius,
                        Path.Direction.CW
                    )
                }

            canvas.save()
            canvas.clipPath(
                path
            )

            canvas.drawBitmap(
                blurred,
                null,
                panel,
                Paint(
                    Paint.ANTI_ALIAS_FLAG or
                        Paint.FILTER_BITMAP_FLAG
                )
            )

            canvas.drawRoundRect(
                panel,
                radius,
                radius,
                Paint(
                    Paint.ANTI_ALIAS_FLAG
                ).apply {
                    color =
                        Color.argb(
                            48,
                            0,
                            42,
                            70
                        )
                }
            )

            canvas.restore()

            blurred.recycle()
            tiny.recycle()
            region.recycle()

        } else {
            canvas.drawRoundRect(
                panel,
                radius,
                radius,
                Paint(
                    Paint.ANTI_ALIAS_FLAG
                ).apply {
                    color =
                        Color.argb(
                            88,
                            0,
                            42,
                            70
                        )
                }
            )
        }

        canvas.drawRoundRect(
            panel,
            radius,
            radius,
            Paint(
                Paint.ANTI_ALIAS_FLAG
            ).apply {
                style =
                    Paint.Style.STROKE

                strokeWidth =
                    1.2f *
                        densityScale

                color =
                    Color.argb(
                        118,
                        255,
                        255,
                        255
                    )
            }
        )
    }

    private fun drawLocationPin(
        canvas: Canvas,
        centerX: Float,
        top: Float,
        scale: Float
    ) {
        val paint =
            Paint(
                Paint.ANTI_ALIAS_FLAG
            ).apply {
                color =
                    Color.WHITE
            }

        val radius =
            4.2f *
                scale

        val centerY =
            top +
                radius

        canvas.drawCircle(
            centerX,
            centerY,
            radius,
            paint
        )

        val path =
            Path().apply {
                moveTo(
                    centerX -
                        3f *
                        scale,
                    centerY +
                        2.5f *
                        scale
                )

                lineTo(
                    centerX +
                        3f *
                        scale,
                    centerY +
                        2.5f *
                        scale
                )

                lineTo(
                    centerX,
                    centerY +
                        8.5f *
                        scale
                )

                close()
            }

        canvas.drawPath(
            path,
            paint
        )
    }

    private fun textPaint(
        size: Float,
        bold: Boolean
    ): Paint {
        return Paint(
            Paint.ANTI_ALIAS_FLAG
        ).apply {
            color =
                Color.WHITE

            textSize =
                size

            typeface =
                Typeface.create(
                    Typeface.SANS_SERIF,
                    if (bold) {
                        Typeface.BOLD
                    } else {
                        Typeface.NORMAL
                    }
                )

            setShadowLayer(
                1.7f,
                0f,
                1f,
                Color.argb(
                    95,
                    0,
                    0,
                    0
                )
            )
        }
    }

    private fun ellipsize(
        text: String,
        paint: Paint,
        maxWidth: Float
    ): String {
        if (
            paint.measureText(
                text
            ) <=
            maxWidth
        ) {
            return text
        }

        val suffix =
            "…"

        var end =
            text.length

        while (
            end > 0 &&
            paint.measureText(
                text.substring(
                    0,
                    end
                ) +
                    suffix
            ) >
            maxWidth
        ) {
            end--
        }

        return if (
            end > 0
        ) {
            text.substring(
                0,
                end
            ) +
                suffix
        } else {
            suffix
        }
    }

    private fun distinctJoined(
        vararg values: String
    ): String {
        return values
            .map {
                it.trim()
            }
            .filter {
                it.isNotBlank()
            }
            .distinct()
            .joinToString(
                ", "
            )
    }

    private fun centerInside(
        bitmap: Bitmap,
        box: RectF
    ): RectF {
        val sourceRatio =
            bitmap.width
                .toFloat() /
                bitmap.height
                    .toFloat()

        val boxRatio =
            box.width() /
                box.height()

        return if (
            sourceRatio >
            boxRatio
        ) {
            val height =
                box.width() /
                    sourceRatio

            val top =
                box.centerY() -
                    height /
                    2f

            RectF(
                box.left,
                top,
                box.right,
                top +
                    height
            )
        } else {
            val width =
                box.height() *
                    sourceRatio

            val left =
                box.centerX() -
                    width /
                    2f

            RectF(
                left,
                box.top,
                left +
                    width,
                box.bottom
            )
        }
    }
}
