package com.automotive.swiftlauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure Canvas Virtual Cockpit view matching DashFlow's dual-pod sport cluster design.
 * Reuses pre-allocated Paint/Path objects for minimal RAM & GC overhead on 1-2GB head units.
 */
class VirtualCockpitView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var accentColor: Int = Color.parseColor(PreferenceHelper.DEFAULT_ACCENT_COLOR)
        set(value) {
            field = value
            cachedW = 0 // Force gradient refresh
            invalidate()
        }

    var speedUnitMph: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var headingDegrees: Float = 0f
        set(value) {
            field = value
            invalidate()
        }

    var showTripInCenter: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    var zeroPlugMode: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    var gpsSpeedKmh: Int? = null
        set(value) {
            field = value
            invalidate()
        }

    var gLoad: Float = 0f
        set(value) {
            field = value
            invalidate()
        }

    var peakGLoad: Float = 0f
        set(value) {
            field = value
            invalidate()
        }

    var zeroPlugTripKm: Double = 0.0
        set(value) {
            field = value
            invalidate()
        }

    var zeroPlugElapsedSec: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    var zeroPlugPeakSpeedKmh: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    var huBatteryVoltage: Double? = null
        set(value) {
            field = value
            invalidate()
        }

    var huBatteryPct: Int? = null
        set(value) {
            field = value
            invalidate()
        }

    var gpsHasFix: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var onCenterTapped: (() -> Unit)? = null

    private var snapshot = ObdSnapshot()
    private var connectionState = ObdConnectionState.IDLE
    private var displayLeftVal = 0f
    private var displaySpeed = 0f

    private var cachedW = 0
    private var cachedH = 0
    private var horizonShader: Shader? = null
    private var dialCoreShaderL: Shader? = null
    private var dialCoreShaderR: Shader? = null

    // Pre-allocated drawing primitives
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
        strokeJoin = Paint.Join.MITER
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
    private val rectF = RectF()
    private val workPath = Path()
    private val centerHitRect = RectF()

    // Squared-off geometric automotive vector glyphs (0..32 x 0..44)
    private val glyphs = mapOf(
        '0' to floatArrayOf(6f,2f, 26f,2f, 30f,6f, 30f,38f, 26f,42f, 6f,42f, 2f,38f, 2f,6f, 6f,2f),
        '1' to floatArrayOf(11f,8f, 18f,2f, 18f,42f),
        '2' to floatArrayOf(3f,8f, 7f,2f, 25f,2f, 29f,7f, 29f,17f, 25f,22f, 7f,22f, 3f,27f, 3f,42f, 30f,42f),
        '3' to floatArrayOf(3f,7f, 7f,2f, 25f,2f, 29f,7f, 29f,17f, 24f,21f, 12f,21f, 24f,21f, 29f,26f, 29f,37f, 25f,42f, 7f,42f, 3f,37f),
        '4' to floatArrayOf(23f,42f, 23f,2f, 3f,28f, 30f,28f),
        '5' to floatArrayOf(29f,2f, 4f,2f, 3f,20f, 25f,20f, 29f,25f, 29f,37f, 25f,42f, 6f,42f, 2f,37f),
        '6' to floatArrayOf(28f,6f, 24f,2f, 7f,2f, 3f,7f, 3f,37f, 7f,42f, 25f,42f, 29f,37f, 29f,25f, 25f,20f, 3f,20f),
        '7' to floatArrayOf(2f,2f, 30f,2f, 13f,42f),
        '8' to floatArrayOf(7f,21f, 3f,17f, 3f,6f, 7f,2f, 25f,2f, 29f,6f, 29f,17f, 25f,21f, 7f,21f, 3f,25f, 3f,38f, 7f,42f, 25f,42f, 29f,38f, 29f,25f, 25f,21f),
        '9' to floatArrayOf(4f,38f, 8f,42f, 25f,42f, 29f,37f, 29f,7f, 25f,2f, 7f,2f, 3f,7f, 3f,19f, 7f,24f, 29f,24f),
        'P' to floatArrayOf(4f,42f, 4f,2f, 25f,2f, 29f,7f, 29f,19f, 25f,24f, 4f,24f),
        'N' to floatArrayOf(4f,42f, 4f,2f, 28f,42f, 28f,2f),
        '.' to floatArrayOf(13f,38f, 19f,38f, 19f,42f, 13f,42f, 13f,38f),
        '-' to floatArrayOf(5f,22f, 27f,22f)
    )

    fun resolvedLeftDialDisplay(nowMs: Long = System.currentTimeMillis()): Pair<String, String> {
        val isObdLive = connectionState == ObdConnectionState.CONNECTED ||
            connectionState == ObdConnectionState.SIMULATOR
        val isZeroPlugActive = zeroPlugMode && !isObdLive
        if (isZeroPlugActive) {
            return String.format(java.util.Locale.US, "%.2f", gLoad.coerceIn(0f, 9.99f)) to "G-LOAD"
        }
        val freshRpm = if (isObdLive && ObdProtocol.isFresh(snapshot.rpmTsMs, nowMs)) snapshot.rpm else null
        val freshGear = if (isObdLive && ObdProtocol.isFresh(snapshot.gearTsMs, nowMs)) {
            snapshot.reportedGear?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val center = freshRpm?.toString() ?: "--"
        val sub = if (freshGear != null) "RPM · $freshGear" else "RPM"
        return center to sub
    }

    fun updateTelemetry(state: ObdConnectionState, newSnapshot: ObdSnapshot) {
        connectionState = state
        snapshot = newSnapshot
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP && centerHitRect.contains(event.x, event.y)) {
            onCenterTapped?.invoke()
            return true
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val nowMs = System.currentTimeMillis()
        val isObdLive = connectionState == ObdConnectionState.CONNECTED ||
            connectionState == ObdConnectionState.SIMULATOR
        val isZeroPlugActive = zeroPlugMode && !isObdLive

        val freshRpm = if (isObdLive && ObdProtocol.isFresh(snapshot.rpmTsMs, nowMs)) snapshot.rpm else null
        val freshSpeedKmh = when {
            isObdLive && ObdProtocol.isFresh(snapshot.speedTsMs, nowMs) -> snapshot.ecuSpeedKmh
            isZeroPlugActive -> gpsSpeedKmh
            else -> null
        }
        val targetLeftVal = if (isZeroPlugActive) (gLoad * 100f).coerceIn(0f, 120f) else (freshRpm ?: 0).toFloat()
        val targetSpeed = (if (speedUnitMph && freshSpeedKmh != null) (freshSpeedKmh * 0.621371f) else (freshSpeedKmh ?: 0).toFloat())

        // Smooth needle interpolation
        displayLeftVal += (targetLeftVal - displayLeftVal) * 0.35f
        displaySpeed += (targetSpeed - displaySpeed) * 0.35f
        val leftSnapEps = if (isZeroPlugActive) 0.5f else 8f
        if (abs(targetLeftVal - displayLeftVal) < leftSnapEps) displayLeftVal = targetLeftVal
        if (abs(targetSpeed - displaySpeed) < 0.4f) displaySpeed = targetSpeed

        val dialRadius = min(h * 0.37f, w * 0.16f)
        val leftCx = w * 0.27f
        val rightCx = w * 0.73f
        val dialCy = h * 0.50f
        val centerX = w * 0.50f

        if (cachedW != width || cachedH != height) {
            cachedW = width
            cachedH = height
            horizonShader = RadialGradient(
                centerX, dialCy * 1.05f, w * 0.36f,
                intArrayOf(
                    Color.argb(135, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                    Color.argb(38, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            dialCoreShaderL = RadialGradient(
                leftCx, dialCy, dialRadius,
                intArrayOf(Color.parseColor("#0B1019"), Color.parseColor("#06080E"), Color.parseColor("#040508")),
                floatArrayOf(0f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
            dialCoreShaderR = RadialGradient(
                rightCx, dialCy, dialRadius,
                intArrayOf(Color.parseColor("#0B1019"), Color.parseColor("#06080E"), Color.parseColor("#040508")),
                floatArrayOf(0f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        // 1. Deep OLED Matte Black Background + Horizon Glow
        bgPaint.color = Color.parseColor("#040508")
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        glowPaint.shader = horizonShader
        canvas.drawOval(centerX - w * 0.36f, dialCy - h * 0.38f, centerX + w * 0.36f, dialCy + h * 0.42f, glowPaint)

        // 2. Perspective Horizon Grid & Flowing Energy Ribbons
        drawPerspectiveGrid(canvas, w, h, centerX, dialCy)

        // 3. Flanking Angled Telemetry Wings (Zero-Plug: GPS 3D & BAT %, OBD-II: Coolant & Voltage)
        if (isZeroPlugActive) {
            drawGpsWing(canvas, w, h, gpsHasFix, gpsSpeedKmh)
            drawHuBatteryWing(canvas, w, h, huBatteryPct, huBatteryVoltage)
        } else {
            val freshCoolant = if (isObdLive && ObdProtocol.isFresh(snapshot.coolantTsMs, nowMs)) snapshot.coolantTempC else null
            drawCoolantWing(canvas, w, h, freshCoolant)
            val freshObdVoltage = if (isObdLive && ObdProtocol.isFresh(snapshot.voltageTsMs, nowMs)) snapshot.obdVoltage else null
            drawVoltageWing(canvas, w, h, freshObdVoltage, huBatteryVoltage)
        }

        // 4. Center Interactive Bridge (Trip Stats by default, or Compass)
        centerHitRect.set(leftCx + dialRadius * 0.65f, dialCy - h * 0.28f, rightCx - dialRadius * 0.65f, dialCy + h * 0.28f)
        if (showTripInCenter) {
            drawCenterTelemetry(canvas, centerX, dialCy, dialRadius, nowMs, isObdLive, isZeroPlugActive)
        } else {
            drawCenterCompass(canvas, centerX, dialCy, dialRadius)
        }

        // 5. Left Dial: G-Load x100 (0-120, redline 100-120) OR RPM (0-80 x100, redline 6500-8000)
        if (isZeroPlugActive) {
            val gCenter = String.format(java.util.Locale.US, "%.2f", gLoad.coerceIn(0f, 9.99f))
            drawVirtualCockpitDial(
                canvas = canvas,
                cx = leftCx,
                cy = dialCy,
                radius = dialRadius,
                coreShader = dialCoreShaderL,
                value = displayLeftVal,
                max = 120f,
                majorSteps = 6,
                minorPerMajor = 2,
                labelStep = 20f,
                redlineFrom = 100f,
                centerText = gCenter,
                centerSub = "G-LOAD"
            )
        } else {
            val (rpmCenterText, rpmSub) = resolvedLeftDialDisplay(nowMs)
            drawVirtualCockpitDial(
                canvas = canvas,
                cx = leftCx,
                cy = dialCy,
                radius = dialRadius,
                coreShader = dialCoreShaderL,
                value = displayLeftVal,
                max = 8000f,
                majorSteps = 8,
                minorPerMajor = 5,
                labelStep = 10f,
                redlineFrom = 6500f,
                centerText = rpmCenterText,
                centerSub = rpmSub
            )
        }

        // 6. Right Dial: ECU or GPS Speed (0-260 km/h or 0-160 mph)
        val maxSpeed = if (speedUnitMph) 160f else 260f
        val speedSteps = if (speedUnitMph) 8 else 13
        val speedLabelStep = 20f
        val speedCenterText = if (freshSpeedKmh != null) {
            (if (speedUnitMph) (freshSpeedKmh * 0.621371f).roundToInt() else freshSpeedKmh).toString()
        } else {
            "--"
        }
        val speedSub = when {
            isZeroPlugActive -> if (speedUnitMph) "mph · GPS" else "km/h · GPS"
            speedUnitMph -> "mph"
            else -> "km/h"
        }
        drawVirtualCockpitDial(
            canvas = canvas,
            cx = rightCx,
            cy = dialCy,
            radius = dialRadius,
            coreShader = dialCoreShaderR,
            value = displaySpeed,
            max = maxSpeed,
            majorSteps = speedSteps,
            minorPerMajor = 2,
            labelStep = speedLabelStep,
            redlineFrom = null,
            centerText = speedCenterText,
            centerSub = speedSub
        )

        // Continue smooth animation if needle is still settling
        if (abs(targetLeftVal - displayLeftVal) > leftSnapEps || abs(targetSpeed - displaySpeed) > 0.4f) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawPerspectiveGrid(canvas: Canvas, w: Float, h: Float, cx: Float, cy: Float) {
        val gridTop = cy + h * 0.06f
        val gridBot = h * 0.88f
        linePaint.strokeWidth = 1.2f

        for (i in -6..6) {
            linePaint.color = Color.argb(85, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            val x1 = cx + i * (w * 0.017f)
            val x2 = cx + i * (w * 0.055f)
            canvas.drawLine(x1, gridTop, x2, gridBot, linePaint)
        }
        for (r in 0..5) {
            val frac = r / 5f
            val y = gridTop + Math.pow(frac.toDouble(), 1.45).toFloat() * (gridBot - gridTop)
            val alpha = (40 + r * 18).coerceAtMost(150)
            linePaint.color = Color.argb(alpha, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            canvas.drawLine(w * 0.26f, y, w * 0.74f, y, linePaint)
        }

        // Flowing energy ribbons
        linePaint.strokeWidth = 2.6f
        linePaint.color = Color.argb(95, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        workPath.reset()
        workPath.moveTo(w * 0.25f, h * 0.71f)
        workPath.quadTo(cx, h * 0.54f, w * 0.75f, h * 0.69f)
        canvas.drawPath(workPath, linePaint)

        linePaint.strokeWidth = 1.8f
        linePaint.color = Color.argb(60, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        workPath.reset()
        workPath.moveTo(w * 0.25f, h * 0.75f)
        workPath.quadTo(cx, h * 0.58f, w * 0.75f, h * 0.74f)
        canvas.drawPath(workPath, linePaint)
    }

    private fun drawVirtualCockpitDial(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        coreShader: Shader?,
        value: Float,
        max: Float,
        majorSteps: Int,
        minorPerMajor: Int,
        labelStep: Float,
        redlineFrom: Float?,
        centerText: String,
        centerSub: String
    ) {
        val rBezelOut = radius
        val rBezelIn = radius * 0.96f
        val rTickOut = radius * 0.70f
        val rNum = radius * 0.835f
        val startDeg = -135f
        val endDeg = 135f
        val span = endDeg - startDeg
        val pct = (value / max).coerceIn(0f, 1f)
        val valDeg = startDeg + pct * span

        // Dial background core
        fillPaint.shader = coreShader
        canvas.drawCircle(cx, cy, rBezelOut, fillPaint)
        fillPaint.shader = null

        // Machined outer bezel + accent inner hairline
        linePaint.strokeWidth = 2.2f
        linePaint.color = Color.argb(195, 203, 213, 225)
        canvas.drawCircle(cx, cy, rBezelOut, linePaint)

        linePaint.strokeWidth = 1.1f
        linePaint.color = Color.argb(125, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        canvas.drawCircle(cx, cy, rBezelIn, linePaint)

        linePaint.color = Color.parseColor("#334155")
        canvas.drawCircle(cx, cy, rTickOut + 2f, linePaint)

        // Track rect
        val trackR = rTickOut - 3f
        rectF.set(cx - trackR, cy - trackR, cx + trackR, cy + trackR)

        // Redline arc
        if (redlineFrom != null) {
            val rDeg = startDeg + (redlineFrom / max) * span
            arcPaint.strokeWidth = 4.5f
            arcPaint.color = Color.parseColor("#EF4444")
            canvas.drawArc(rectF, rDeg - 90f, endDeg - rDeg, false, arcPaint)
        }

        // Illuminated active sweep arc
        if (pct > 0.008f) {
            arcPaint.strokeWidth = 3.6f
            arcPaint.color = Color.argb(135, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            canvas.drawArc(rectF, startDeg - 90f, valDeg - startDeg, false, arcPaint)
        }

        // Graduation ticks + tangentially rotated sporty numerals
        val total = majorSteps * minorPerMajor
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = radius * 0.105f
        textPaint.textSkewX = -0.15f

        for (i in 0..total) {
            val frac = i / total.toFloat()
            val d = startDeg + frac * span
            val isMajor = i % minorPerMajor == 0
            val isMid = !isMajor && minorPerMajor % 2 == 0 && i % (minorPerMajor / 2) == 0
            val isRed = redlineFrom != null && (frac * max) >= redlineFrom

            val len = when {
                isMajor -> radius * 0.095f
                isMid -> radius * 0.06f
                else -> radius * 0.035f
            }
            linePaint.strokeWidth = if (isMajor) 2.6f else if (isMid) 1.6f else 1.0f
            linePaint.color = when {
                isRed -> Color.parseColor("#EF4444")
                isMajor -> Color.parseColor("#F8FAFC")
                else -> Color.parseColor("#64748B")
            }

            val rad = Math.toRadians((d - 90f).toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            canvas.drawLine(
                cx + rTickOut * cosA,
                cy + rTickOut * sinA,
                cx + (rTickOut - len) * cosA,
                cy + (rTickOut - len) * sinA,
                linePaint
            )

            if (isMajor) {
                val nx = cx + rNum * cosA
                val ny = cy + rNum * sinA
                var rot = d
                if (rot > 95f) rot -= 180f
                if (rot < -95f) rot += 180f
                textPaint.color = if (isRed) Color.parseColor("#EF4444") else Color.parseColor("#F1F5F9")
                canvas.save()
                canvas.translate(nx, ny)
                canvas.rotate(rot)
                val majorIdx = i / minorPerMajor
                val labelStr = if (labelStep < 1f) {
                    String.format(java.util.Locale.US, "%.1f", majorIdx * labelStep)
                } else {
                    (majorIdx * labelStep.toInt()).toString()
                }
                canvas.drawText(labelStr, 0f, textPaint.textSize * 0.35f, textPaint)
                canvas.restore()
            }
        }
        textPaint.textSkewX = 0f

        // Perimeter-riding sharp needle
        val nRad = Math.toRadians((valDeg - 90f).toDouble())
        val nBaseL = Math.toRadians((valDeg - 92.4f).toDouble())
        val nBaseR = Math.toRadians((valDeg - 87.6f).toDouble())
        val tipR = rNum - radius * 0.05f
        val baseR = rTickOut - radius * 0.17f

        workPath.reset()
        workPath.moveTo(cx + tipR * cos(nRad).toFloat(), cy + tipR * sin(nRad).toFloat())
        workPath.lineTo(cx + baseR * cos(nBaseL).toFloat(), cy + baseR * sin(nBaseL).toFloat())
        workPath.lineTo(cx + baseR * cos(nBaseR).toFloat(), cy + baseR * sin(nBaseR).toFloat())
        workPath.close()

        fillPaint.color = if (redlineFrom != null && value >= redlineFrom) {
            Color.parseColor("#EF4444")
        } else {
            Color.parseColor("#FF2E2E")
        }
        canvas.drawPath(workPath, fillPaint)

        // Geometric squared-off center readout
        val baseScale = radius * 0.0072f
        val adjScale = if (centerText.length >= 4) baseScale * 0.80f else baseScale
        drawSportGlyphString(canvas, centerText, cx, cy + radius * 0.02f, adjScale, Color.WHITE)
        if (centerSub.isNotEmpty()) {
            textPaint.textSize = radius * 0.088f
            textPaint.textSkewX = -0.14f
            textPaint.color = Color.parseColor("#94A3B8")
            canvas.drawText(centerSub, cx, cy + radius * 0.32f, textPaint)
            textPaint.textSkewX = 0f
        }
    }

    private fun drawSportGlyphString(
        canvas: Canvas,
        text: String,
        cx: Float,
        cy: Float,
        scale: Float,
        color: Int
    ) {
        val charW = 34f
        val gap = 8f
        val totalW = text.length * charW + (text.length - 1).coerceAtLeast(0) * gap
        var cursorX = -totalW / 2f

        glyphPaint.color = color
        glyphPaint.strokeWidth = 5.2f

        canvas.save()
        canvas.translate(cx, cy)
        canvas.skew(-0.11f, 0f)
        canvas.scale(scale * 1.08f, scale)

        for (ch in text) {
            if (ch == '.') {
                glyphPaint.style = Paint.Style.FILL
                canvas.drawRect(cursorX + 12f, 14f, cursorX + 20f, 22f, glyphPaint)
                glyphPaint.style = Paint.Style.STROKE
                cursorX += 26f + gap
                continue
            }
            if (ch == ':') {
                glyphPaint.style = Paint.Style.FILL
                canvas.drawRect(cursorX + 12f, -12f, cursorX + 20f, -4f, glyphPaint)
                canvas.drawRect(cursorX + 12f, 8f, cursorX + 20f, 16f, glyphPaint)
                glyphPaint.style = Paint.Style.STROKE
                cursorX += 26f + gap
                continue
            }
            val pts = glyphs[ch]
            if (pts != null && pts.size >= 4) {
                workPath.reset()
                workPath.moveTo(cursorX + pts[0], pts[1] - 22f)
                var i = 2
                while (i + 1 < pts.size) {
                    workPath.lineTo(cursorX + pts[i], pts[i + 1] - 22f)
                    i += 2
                }
                canvas.drawPath(workPath, glyphPaint)
            }
            cursorX += charW + gap
        }
        canvas.restore()
    }

    private fun drawGlyphWithUnit(
        canvas: Canvas,
        numberText: String,
        unitText: String,
        cx: Float,
        cy: Float,
        scale: Float,
        numColor: Int,
        unitColor: Int,
        prefixText: String? = null
    ) {
        val charAdvance = 42f * scale * 1.08f
        val narrowAdvance = 34f * scale * 1.08f
        var numW = 0f
        for (ch in numberText) {
            numW += if (ch == '.' || ch == ':') narrowAdvance else charAdvance
        }
        textPaint.textSize = 36f * scale
        textPaint.textSkewX = -0.15f
        val prefixW = if (prefixText != null) textPaint.measureText("$prefixText ") else 0f
        val unitW = textPaint.measureText(" $unitText")
        val totalW = prefixW + numW + unitW
        val startX = cx - totalW / 2f

        if (prefixText != null) {
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.color = unitColor
            canvas.drawText(prefixText, startX, cy + 12f * scale, textPaint)
        }

        val numCx = startX + prefixW + numW / 2f
        drawSportGlyphString(canvas, numberText, numCx, cy, scale, numColor)

        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = unitColor
        canvas.drawText(unitText, startX + prefixW + numW + 4f * scale, cy + 14f * scale, textPaint)
        textPaint.textSkewX = 0f
    }

    private fun drawCenterCompass(canvas: Canvas, cx: Float, cy: Float, dialRadius: Float) {
        val rx = dialRadius * 0.58f
        val ry = dialRadius * 0.25f

        fillPaint.color = Color.argb(225, 7, 10, 17)
        rectF.set(cx - rx, cy - ry, cx + rx, cy + ry)
        canvas.drawOval(rectF, fillPaint)

        linePaint.strokeWidth = 1.5f
        linePaint.color = Color.argb(165, 203, 213, 225)
        canvas.drawOval(rectF, linePaint)

        val innerRx = rx * 0.90f
        val innerRy = ry * 0.87f
        rectF.set(cx - innerRx, cy - innerRy, cx + innerRx, cy + innerRy)
        linePaint.strokeWidth = 1.0f
        linePaint.color = Color.argb(105, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        canvas.drawOval(rectF, linePaint)

        // Rotating North indicator
        val nRad = (-headingDegrees) * (PI / 180.0)
        val nx = cx + sin(nRad).toFloat() * (rx * 0.86f)
        val ny = cy - cos(nRad).toFloat() * (ry * 0.84f)
        textPaint.textSize = dialRadius * 0.08f
        textPaint.color = Color.parseColor("#84CC16")
        canvas.drawText("N", nx, ny + textPaint.textSize * 0.32f, textPaint)

        // Faceted dual-chevron metallic navigation arrow (pointing forward)
        val s = dialRadius * 0.0078f
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(-90f)
        canvas.scale(s * 1.05f, s * 0.86f)

        // Rear chevron upper/lower facets
        fillPaint.color = Color.parseColor("#64748B")
        workPath.reset()
        workPath.moveTo(-22f, -18f); workPath.lineTo(2f, 0f); workPath.lineTo(-11f, 0f); workPath.close()
        canvas.drawPath(workPath, fillPaint)

        fillPaint.color = Color.parseColor("#334155")
        workPath.reset()
        workPath.moveTo(-22f, 18f); workPath.lineTo(2f, 0f); workPath.lineTo(-11f, 0f); workPath.close()
        canvas.drawPath(workPath, fillPaint)

        // Crisp white gap highlight
        linePaint.color = Color.parseColor("#F8FAFC")
        linePaint.strokeWidth = 1.7f
        workPath.reset()
        workPath.moveTo(-18f, -15f); workPath.lineTo(3f, 0f); workPath.lineTo(-18f, 15f)
        canvas.drawPath(workPath, linePaint)

        // Front arrowhead upper/lower facets
        fillPaint.color = Color.parseColor("#E2E8F0")
        workPath.reset()
        workPath.moveTo(-4f, -21f); workPath.lineTo(26f, 0f); workPath.lineTo(5f, 0f); workPath.close()
        canvas.drawPath(workPath, fillPaint)

        fillPaint.color = Color.parseColor("#475569")
        workPath.reset()
        workPath.moveTo(-4f, 21f); workPath.lineTo(26f, 0f); workPath.lineTo(5f, 0f); workPath.close()
        canvas.drawPath(workPath, fillPaint)

        linePaint.color = accentColor
        linePaint.strokeWidth = 1.2f
        canvas.drawLine(5f, 0f, 26f, 0f, linePaint)
        canvas.restore()
    }

    private fun drawCenterTelemetry(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        dialRadius: Float,
        nowMs: Long,
        isObdLive: Boolean,
        isZeroPlugActive: Boolean
    ) {
        if (isZeroPlugActive) {
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.textSkewX = -0.14f
            textPaint.textSize = dialRadius * 0.088f
            textPaint.color = Color.parseColor("#CBD5E1")
            canvas.drawText("Current drive", cx, cy - dialRadius * 0.44f, textPaint)
            textPaint.textSkewX = 0f

            val distNum = String.format(
                java.util.Locale.US,
                "%.1f",
                if (speedUnitMph) zeroPlugTripKm * 0.621371 else zeroPlugTripKm
            )
            val distUnit = if (speedUnitMph) "mi" else "km"
            val statScale = dialRadius * 0.0029f
            drawGlyphWithUnit(
                canvas, distNum, distUnit,
                cx, cy - dialRadius * 0.22f,
                statScale, Color.WHITE, Color.parseColor("#94A3B8")
            )

            val mins = zeroPlugElapsedSec / 60
            val secs = zeroPlugElapsedSec % 60
            val timeNum = String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
            drawGlyphWithUnit(
                canvas, timeNum, "h",
                cx, cy + dialRadius * 0.02f,
                statScale, Color.WHITE, Color.parseColor("#94A3B8")
            )

            val avgKmh = if (zeroPlugElapsedSec > 10) {
                ((zeroPlugTripKm / (zeroPlugElapsedSec / 3600.0)).toFloat()).roundToInt()
            } else 0
            val avgNum = (if (speedUnitMph) (avgKmh * 0.621371f).roundToInt() else avgKmh).toString()
            val avgUnit = if (speedUnitMph) "mph" else "km/h"
            drawGlyphWithUnit(
                canvas, avgNum, avgUnit,
                cx, cy + dialRadius * 0.26f,
                dialRadius * 0.0024f, accentColor, Color.parseColor("#94A3B8"),
                prefixText = "Avg"
            )
            return
        }

        val freshLoad = if (isObdLive && ObdProtocol.isFresh(snapshot.loadTsMs, nowMs)) snapshot.engineLoadPct else null
        val freshThrottle = if (isObdLive && ObdProtocol.isFresh(snapshot.throttleTsMs, nowMs)) snapshot.throttlePct else null
        val freshIat = if (isObdLive && ObdProtocol.isFresh(snapshot.iatTsMs, nowMs)) snapshot.intakeAirTempC else null
        val freshRuntime = if (isObdLive && ObdProtocol.isFresh(snapshot.runtimeTsMs, nowMs)) snapshot.runtimeSec else null
        val freshSpeed = if (isObdLive && ObdProtocol.isFresh(snapshot.speedTsMs, nowMs)) snapshot.ecuSpeedKmh else null

        val unitLbl = if (speedUnitMph) "MPG" else "km/L"
        val liveFuel = if (freshSpeed != null && snapshot.liveKmPerL != null) {
            val v = if (speedUnitMph) snapshot.liveKmPerL!! * 2.35215 else snapshot.liveKmPerL!!
            String.format("%.1f", v)
        } else {
            "--"
        }
        val avgFuel = if (snapshot.tripAvgKmPerL != null) {
            val v = if (speedUnitMph) snapshot.tripAvgKmPerL!! * 2.35215 else snapshot.tripAvgKmPerL!!
            String.format("%.1f", v)
        } else {
            "--"
        }
        val estLabel = if (snapshot.fuelEstimateMethod.isNotEmpty()) snapshot.fuelEstimateMethod else "EST"

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSkewX = -0.14f
        textPaint.textSize = dialRadius * 0.08f
        textPaint.color = accentColor
        canvas.drawText("$estLabel ($unitLbl)", cx, cy - dialRadius * 0.42f, textPaint)
        textPaint.textSkewX = 0f

        drawGlyphWithUnit(
            canvas,
            liveFuel,
            "avg $avgFuel",
            cx,
            cy - dialRadius * 0.22f,
            dialRadius * 0.0026f,
            Color.WHITE,
            Color.parseColor("#94A3B8")
        )

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSkewX = -0.14f
        textPaint.textSize = dialRadius * 0.095f
        textPaint.color = Color.parseColor("#CBD5E1")
        val thrStr = freshThrottle?.let { "$it%" } ?: "--"
        val loadStr = freshLoad?.let { "$it%" } ?: "--"
        canvas.drawText("THR $thrStr   ·   LOAD $loadStr", cx, cy + dialRadius * 0.04f, textPaint)

        val iatStr = freshIat?.let { "$it°C" } ?: "--"
        val runStr = freshRuntime?.let { ObdProtocol.formatRuntime(it) } ?: "--:--:--"
        canvas.drawText("IAT $iatStr   ·   $runStr", cx, cy + dialRadius * 0.24f, textPaint)
        textPaint.textSkewX = 0f
    }

    private fun drawGpsWing(canvas: Canvas, w: Float, h: Float, hasFix: Boolean, speedKmh: Int?) {
        val xOut = w * 0.022f
        val xIn = w * 0.088f
        val topOut = h * 0.24f
        val topIn = h * 0.195f
        val botIn = h * 0.805f
        val botOut = h * 0.76f

        workPath.reset()
        workPath.moveTo(xOut, topOut); workPath.lineTo(xIn, topIn)
        workPath.lineTo(xIn, botIn); workPath.lineTo(xOut, botOut); workPath.close()

        fillPaint.color = Color.argb(210, 9, 13, 21)
        canvas.drawPath(workPath, fillPaint)
        linePaint.strokeWidth = 1.2f
        linePaint.color = Color.argb(115, 148, 163, 184)
        canvas.drawPath(workPath, linePaint)

        val pct = when {
            hasFix && speedKmh != null -> 0.85f
            hasFix -> 0.55f
            else -> 0.12f
        }
        drawWingSegments(canvas, xOut + w * 0.014f, h * 0.30f, h * 0.70f, w * 0.008f, pct, isLeft = true)

        val lblX = xOut + w * 0.044f
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = h * 0.026f
        textPaint.color = Color.parseColor("#EF4444")
        canvas.drawText("3D", lblX, h * 0.32f, textPaint)

        textPaint.color = if (hasFix) Color.parseColor("#E2E8F0") else Color.parseColor("#94A3B8")
        canvas.drawText("GPS", lblX, h * 0.51f, textPaint)

        textPaint.color = Color.parseColor("#94A3B8")
        canvas.drawText("0", lblX, h * 0.70f, textPaint)
    }

    private fun drawHuBatteryWing(canvas: Canvas, w: Float, h: Float, pctVal: Int?, huVolt: Double?) {
        val xOut = w * 0.978f
        val xIn = w * 0.912f
        val topOut = h * 0.24f
        val topIn = h * 0.195f
        val botIn = h * 0.805f
        val botOut = h * 0.76f

        workPath.reset()
        workPath.moveTo(xOut, topOut); workPath.lineTo(xIn, topIn)
        workPath.lineTo(xIn, botIn); workPath.lineTo(xOut, botOut); workPath.close()

        fillPaint.color = Color.argb(210, 9, 13, 21)
        canvas.drawPath(workPath, fillPaint)
        linePaint.strokeWidth = 1.2f
        linePaint.color = Color.argb(115, 148, 163, 184)
        canvas.drawPath(workPath, linePaint)

        val pct = (pctVal ?: 65).coerceIn(0, 100) / 100f
        drawWingSegments(canvas, xOut - w * 0.022f, h * 0.30f, h * 0.70f, w * 0.008f, pct, isLeft = false)

        val lblX = xOut - w * 0.044f
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = h * 0.025f
        textPaint.color = Color.parseColor("#94A3B8")
        canvas.drawText("100%", lblX, h * 0.32f, textPaint)

        textPaint.color = Color.parseColor("#E2E8F0")
        val midLabel = if (pctVal != null) "BAT" else (huVolt?.let { String.format(java.util.Locale.US, "%.1fV", it) } ?: "BAT")
        canvas.drawText(midLabel, lblX, h * 0.51f, textPaint)

        textPaint.color = Color.parseColor("#EF4444")
        canvas.drawText("0%", lblX, h * 0.70f, textPaint)
    }

    private fun drawCoolantWing(canvas: Canvas, w: Float, h: Float, coolantC: Int?) {
        val xOut = w * 0.022f
        val xIn = w * 0.088f
        val topOut = h * 0.24f
        val topIn = h * 0.195f
        val botIn = h * 0.805f
        val botOut = h * 0.76f

        workPath.reset()
        workPath.moveTo(xOut, topOut); workPath.lineTo(xIn, topIn)
        workPath.lineTo(xIn, botIn); workPath.lineTo(xOut, botOut); workPath.close()

        fillPaint.color = Color.argb(210, 9, 13, 21)
        canvas.drawPath(workPath, fillPaint)
        linePaint.strokeWidth = 1.2f
        linePaint.color = Color.argb(115, 148, 163, 184)
        canvas.drawPath(workPath, linePaint)

        val pct = if (coolantC != null) ((coolantC - 50f) / 80f).coerceIn(0f, 1f) else 0f
        drawWingSegments(canvas, xOut + w * 0.014f, h * 0.30f, h * 0.70f, w * 0.008f, pct, isLeft = true)

        val lblX = xOut + w * 0.044f
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = h * 0.028f
        textPaint.color = Color.parseColor("#EF4444")
        canvas.drawText("130", lblX, h * 0.32f, textPaint)

        textPaint.color = if (coolantC != null && coolantC >= 105) Color.parseColor("#EF4444") else Color.parseColor("#E2E8F0")
        canvas.drawText(coolantC?.let { "${it}°C" } ?: "--°C", lblX, h * 0.51f, textPaint)

        textPaint.color = Color.parseColor("#94A3B8")
        canvas.drawText("50", lblX, h * 0.70f, textPaint)
    }

    private fun drawVoltageWing(canvas: Canvas, w: Float, h: Float, obdVolt: Double?, huVolt: Double?) {
        val xOut = w * 0.978f
        val xIn = w * 0.912f
        val topOut = h * 0.24f
        val topIn = h * 0.195f
        val botIn = h * 0.805f
        val botOut = h * 0.76f

        workPath.reset()
        workPath.moveTo(xOut, topOut); workPath.lineTo(xIn, topIn)
        workPath.lineTo(xIn, botIn); workPath.lineTo(xOut, botOut); workPath.close()

        fillPaint.color = Color.argb(210, 9, 13, 21)
        canvas.drawPath(workPath, fillPaint)
        linePaint.strokeWidth = 1.2f
        linePaint.color = Color.argb(115, 148, 163, 184)
        canvas.drawPath(workPath, linePaint)

        val activeV = obdVolt ?: huVolt
        val srcLabel = when {
            obdVolt != null -> "OBD-II"
            huVolt != null -> "HU BAT"
            else -> "--"
        }
        val pct = if (activeV != null) {
            if (obdVolt != null) ((activeV - 11.0) / 4.0).toFloat().coerceIn(0f, 1f)
            else ((activeV - 3.2) / 1.1).toFloat().coerceIn(0f, 1f)
        } else 0f

        drawWingSegments(canvas, xOut - w * 0.022f, h * 0.30f, h * 0.70f, w * 0.008f, pct, isLeft = false)

        val lblX = xOut - w * 0.044f
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = h * 0.025f
        textPaint.color = Color.parseColor("#94A3B8")
        canvas.drawText(srcLabel, lblX, h * 0.32f, textPaint)

        textPaint.textSize = h * 0.029f
        textPaint.color = when {
            obdVolt != null && obdVolt < 11.9 -> Color.parseColor("#EF4444")
            activeV != null -> Color.parseColor("#E2E8F0")
            else -> Color.parseColor("#64748B")
        }
        canvas.drawText(activeV?.let { String.format("%.1fV", it) } ?: "--V", lblX, h * 0.51f, textPaint)

        textPaint.textSize = h * 0.025f
        textPaint.color = Color.parseColor("#EF4444")
        canvas.drawText(if (obdVolt != null) "11V" else "LOW", lblX, h * 0.70f, textPaint)
    }

    private fun drawWingSegments(
        canvas: Canvas,
        barX: Float,
        barTop: Float,
        barBot: Float,
        barW: Float,
        pct: Float,
        isLeft: Boolean
    ) {
        val segs = 8
        val litSegs = (pct * segs).roundToInt()
        val barH = barBot - barTop
        for (i in 0 until segs) {
            val y = barBot - ((i + 1f) / segs) * barH + 3f
            val segH = (barH / segs) - 4f
            val isLit = i < litSegs
            fillPaint.color = when {
                !isLit -> Color.parseColor("#1E293B")
                isLeft && i == segs - 1 -> Color.parseColor("#EF4444")
                !isLeft && i == 0 -> Color.parseColor("#EF4444")
                else -> Color.parseColor("#E2E8F0")
            }
            rectF.set(barX, y, barX + barW, y + segH)
            canvas.drawRoundRect(rectF, 2f, 2f, fillPaint)
        }
    }
}
