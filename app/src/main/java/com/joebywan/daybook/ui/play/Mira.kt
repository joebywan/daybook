package com.joebywan.daybook.ui.play

import com.joebywan.daybook.ui.dashes
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.joebywan.daybook.core.ScreenBreak

/**
 * Mira, the screen break's coach: a ring-tailed lemur with big amber eyes in a dark mask, because the break is about
 * resting yours. Wingbeat's (`src/cast/mira.js` and the rig and face in `src/cast/kit.js` there), drawn here in Compose
 * from the same numbers: the same 100 x 120 canvas, shapes, colours, joints and poses, so she looks and moves the same
 * in both apps. Change one, change the other. Her colours are her own, never the theme's.
 *
 * Wingbeat's rig, as it is there: every part is moved by one transform about a fixed joint, a pose is a list of phases,
 * and a step plays standing, the phases, standing, [ScreenBreak.Step.loops] times over the step, each phase the same
 * length with CSS's ease-in-out between them. Here the break's own clock drives it ([MiraRig.at]), so Pause holds her
 * where she is. Only the two moods the break uses are drawn: guiding through the steps, and proud at the finish.
 */
object MiraRig {
    enum class Part { ARM_L, ARM_R, LEG_L, LEG_R, TORSO, HEAD, TAIL, SEAT, BODY, EYES, LIDS }

    /** One part's transform: rotate [r] degrees (clockwise) and scale [sy] tall about its joint, then move by [dx], [dy]. */
    data class Xf(val r: Float = 0f, val dx: Float = 0f, val dy: Float = 0f, val sy: Float = 1f)

    enum class Mood { GUIDE, DONE }

    private fun x(r: Number = 0, dx: Number = 0, dy: Number = 0, sy: Number = 1) = Xf(r.toFloat(), dx.toFloat(), dy.toFloat(), sy.toFloat())
    /** `body` moves the whole upper body: only [dx], [dy]. */
    private fun body(dx: Number, dy: Number) = Xf(0f, dx.toFloat(), dy.toFloat())

    /** The joints in the 100 x 120 canvas; the eyes and lids turn about their own middle, which is (50, 40). */
    val JOINT = mapOf(
        Part.ARM_L to Offset(34f, 60f), Part.ARM_R to Offset(66f, 60f), Part.LEG_L to Offset(41f, 90f), Part.LEG_R to Offset(59f, 90f),
        Part.TORSO to Offset(50f, 96f), Part.HEAD to Offset(50f, 62f), Part.TAIL to Offset(66f, 94f), Part.SEAT to Offset(50f, 112f),
        Part.BODY to Offset(50f, 60f), Part.EYES to Offset(50f, 40f), Part.LIDS to Offset(50f, 40f),
    )

    /** The lids and the log she sits on are drawn at no height until a pose opens them out. */
    fun rest(part: Part) = if (part == Part.LIDS || part == Part.SEAT) Xf(sy = 0f) else Xf()

    val STAND: Map<Part, Xf> = mapOf(Part.ARM_L to x(16), Part.ARM_R to x(-16))

    /** A mood's arms when no pose is playing: a hand out, presenting; at the finish, one hand raised. */
    val ARMS = mapOf(
        Mood.GUIDE to mapOf(Part.ARM_L to x(16), Part.ARM_R to x(-64)),
        Mood.DONE to mapOf(Part.ARM_L to x(16), Part.ARM_R to x(-152)),
    )

    // The paw goes up and out, never across the face, and rests above the brow while she looks into the distance.
    private val SHADE = mapOf(Part.HEAD to x(-8, -3, -2), Part.EYES to x(0, -2, -1), Part.ARM_R to x(-198, 4, -16), Part.TAIL to x(6))
    private val CLOSED = mapOf(Part.HEAD to x(0, 0, 1), Part.EYES to x(0, 0, 0, 0.05), Part.LIDS to x(0, 0, 0, 1), Part.TAIL to x(-5))
    // Sitting: a log comes up, the body drops onto it and the legs dangle short in front.
    private val SIT = mapOf(Part.SEAT to x(0, 0, 0, 1), Part.BODY to body(0, 6), Part.LEG_L to x(0, 0, 8, 0.6), Part.LEG_R to x(0, 0, 8, 0.6))
    private val TALL = SIT + mapOf(Part.TORSO to x(0, 0, -2, 1.04), Part.HEAD to x(0, 0, -2), Part.ARM_L to x(6), Part.ARM_R to x(-6))

    val POSES: Map<String, List<Map<Part, Xf>>> = mapOf(
        "look-far" to List(3) { SHADE } + List(4) { SHADE + (Part.EYES to x(0, -4, -2)) },
        "blink" to listOf(CLOSED, CLOSED, CLOSED, emptyMap(), emptyMap()),
        "shoulder-roll" to listOf(
            mapOf(Part.ARM_L to x(20, 0, -7), Part.ARM_R to x(-20, 0, -7), Part.HEAD to x(0, 0, 2)),
            mapOf(Part.ARM_L to x(8, 2, -2), Part.ARM_R to x(-8, -2, -2)),
        ),
        "neck-tilt" to listOf(mapOf(Part.HEAD to x(-14), Part.TAIL to x(6)), mapOf(Part.HEAD to x(14), Part.TAIL to x(-6))),
        "reach-up" to listOf(
            mapOf(Part.BODY to body(0, -3), Part.ARM_L to x(162, 0, -8), Part.ARM_R to x(-162, 0, -8), Part.HEAD to x(0, 0, -1), Part.TAIL to x(-8)),
        ),
        // Sits tall, sags into a slouch, then straightens up through the crown and holds. Tall first, so the still
        // drawing (reduced motion) is the goal, not the slouch.
        "sit-tall" to listOf(
            TALL,
            SIT + mapOf(Part.TORSO to x(0, 0, 0, 0.86), Part.HEAD to x(0, 0, 6), Part.ARM_L to x(-6, 3, 3), Part.ARM_R to x(6, -3, 3), Part.TAIL to x(5)),
            TALL, TALL,
        ),
    )

    fun xf(phase: Map<Part, Xf>, part: Part): Xf = phase[part] ?: rest(part)

    /** A still drawing: the pose's first phase over standing, or the mood's own arms when there is no pose. */
    fun still(mood: Mood, pose: String? = null): Map<Part, Xf> = STAND + (POSES[pose]?.first() ?: ARMS.getValue(mood))

    /** The keyframes of one loop: standing, each phase over standing, standing again. */
    fun frames(pose: String): List<Map<Part, Xf>> = listOf(STAND) + POSES.getValue(pose).map { STAND + it } + listOf(STAND)

    private val EASE = CubicBezierEasing(0.42f, 0f, 0.58f, 1f) // CSS ease-in-out, between each pair of keyframes

    /** Where every part is [t] (0 to 1) of the way through one loop of [pose]. */
    fun at(pose: String, t: Float): Map<Part, Xf> {
        val f = frames(pose)
        val span = (t.coerceIn(0f, 1f) * (f.size - 1)).coerceAtMost(f.size - 1 - 1e-4f)
        val i = span.toInt()
        val e = EASE.transform(span - i)
        val a = f[i]
        val b = f[i + 1]
        return Part.entries.associateWith { p ->
            val u = xf(a, p)
            val v = xf(b, p)
            Xf(u.r + (v.r - u.r) * e, u.dx + (v.dx - u.dx) * e, u.dy + (v.dy - u.dy) * e, u.sy + (v.sy - u.sy) * e)
        }
    }

    /** Where every part is [ms] into [step]: its loops share the step's time equally. */
    fun at(step: ScreenBreak.Step, ms: Long): Map<Part, Xf> {
        val loop = step.seconds * 1000L / step.loops
        return at(step.pose, (ms.coerceAtLeast(0) % loop).toFloat() / loop)
    }
}

private val INK = Color(0xFF1E1B2E)
private val FUR = Color(0xFFA8A4A6)
private val LIMB = Color(0xFF7C777B)
private val PALE = Color(0xFFF3F0EA)
private val MASK = Color(0xFF36303A)
private val HAND = Color(0xFF2B262E)
private val AMBER = Color(0xFFF2A31B)
private val WOOD = Color(0xFF9A6A43)
private val WOOD_TOP = Color(0xFFC99A6B)
private val SHADOW = Color(0xFF3C4A55)
private val MOUTH_FILL = Color(0xFF5A1F2B)
private val TONGUE = Color(0xFFF27D8C)
private val BLUSH = Color(0xFFF28C8C)

/** Her eyes are 1.35 times the kit's, so the brows sit higher to clear them. */
private const val EYE = 1.35f

private class MiraPaths {
    val tail = Path().apply { moveTo(66f, 94f); cubicTo(88f, 96f, 96f, 78f, 90f, 60f); cubicTo(85f, 44f, 90f, 26f, 82f, 12f) }
    val body = Path().apply {
        moveTo(50f, 24f); cubicTo(70f, 24f, 76f, 46f, 76f, 70f); cubicTo(76f, 92f, 67f, 101f, 50f, 101f)
        cubicTo(33f, 101f, 24f, 92f, 24f, 70f); cubicTo(24f, 46f, 30f, 24f, 50f, 24f); close()
    }
    val face = Path().apply {
        moveTo(50f, 24f); cubicTo(66f, 24f, 72f, 34f, 72f, 44f); cubicTo(72f, 56f, 60f, 66f, 50f, 66f)
        cubicTo(40f, 66f, 28f, 56f, 28f, 44f); cubicTo(28f, 34f, 34f, 24f, 50f, 24f); close()
    }
    val stripe = Path().apply { moveTo(47f, 44f); lineTo(53f, 44f); lineTo(54f, 56f); quadraticTo(50f, 58.5f, 46f, 56f); close() }
    val ears = listOf(-1, 1).map { s ->
        Path().apply { moveTo(50f + s * 12, 30f); lineTo(50f + s * 25, 12f); lineTo(50f + s * 26, 34f); close() } to
            Path().apply { moveTo(50f + s * 15, 29f); lineTo(50f + s * 23, 18f); lineTo(50f + s * 23.5f, 31f); close() }
    }
    /** The closed lids' lash line, a soft curve with three lashes under it. */
    val lashes = listOf(39f, 61f).map { x ->
        Path().apply { moveTo(x - 7, 41f); quadraticTo(x, 42.5f, x + 7, 41f) } to
            Path().apply { for (d in listOf(-4f, 0f, 4f)) { moveTo(x + d, 42f); lineTo(x + d * 1.3f, 45f) } }
    }
    // The mouths sit at (52, 60): the kit's, a little off centre and lopsided on purpose.
    val smile = Path().apply { moveTo(46f, 60f); quadraticTo(53f, 66f, 60f, 59f) }
    val big = Path().apply { moveTo(43f, 58f); lineTo(61f, 57f); quadraticTo(59f, 71f, 51f, 70f); quadraticTo(44f, 68f, 43f, 58f); close() }
    val teeth = Path().apply { moveTo(44f, 58.6f); lineTo(60f, 57.6f); lineTo(59.6f, 60.6f); lineTo(44.4f, 61.6f); close() }
    val proud = listOf(39f, 61f).map { x -> Path().apply { moveTo(x - 5 * EYE, 39f); quadraticTo(x, 40f + 5 * EYE, x + 5 * EYE, 39f) } }
}

/**
 * Mira in [mood], posed by [phase] (read while drawing, so a moving pose redraws without recomposing), her eyes
 * squeezed to [blink] of their height (1 open). Fills the box at 100 x 120; give her that shape.
 */
@Composable
fun Mira(mood: MiraRig.Mood, phase: () -> Map<MiraRig.Part, MiraRig.Xf>, blink: () -> Float, modifier: Modifier = Modifier) {
    val paths = remember { MiraPaths() }
    Canvas(modifier) {
        val k = minOf(size.width / 100f, size.height / 120f)
        withTransform({
            translate((size.width - 100f * k) / 2f, (size.height - 120f * k) / 2f)
            scale(k, k, Offset.Zero)
        }) { drawMira(paths, mood, phase(), blink()) }
    }
}

private fun DrawScope.part(phase: Map<MiraRig.Part, MiraRig.Xf>, p: MiraRig.Part, squeeze: Float = 1f, block: DrawScope.() -> Unit) {
    val x = MiraRig.xf(phase, p)
    val sy = x.sy * squeeze
    if (sy < 0.001f) return
    val pivot = MiraRig.JOINT.getValue(p)
    withTransform({
        translate(x.dx, x.dy)
        rotate(x.r, pivot)
        scale(1f, sy, pivot)
    }, block)
}

private fun DrawScope.limb(from: Offset, length: Float, colour: Color, hand: Color, width: Float) {
    val to = Offset(from.x, from.y + length)
    drawLine(colour, from, to, strokeWidth = width, cap = StrokeCap.Round)
    drawCircle(hand, width * 0.62f, to)
}

private fun DrawScope.oval(cx: Float, cy: Float, rx: Float, ry: Float, colour: Color, alpha: Float = 1f) =
    drawOval(colour, Offset(cx - rx, cy - ry), Size(2 * rx, 2 * ry), alpha = alpha)

private fun DrawScope.drawMira(paths: MiraPaths, mood: MiraRig.Mood, ph: Map<MiraRig.Part, MiraRig.Xf>, blink: Float) {
    val round = { w: Float -> Stroke(w, cap = StrokeCap.Round) }
    oval(50f, 111f, 30f, 6f, SHADOW)
    part(ph, MiraRig.Part.SEAT) {
        drawRoundRect(WOOD, Offset(10f, 96f), Size(80f, 16f), CornerRadius(8f))
        oval(18f, 104f, 6f, 7.5f, WOOD_TOP)
        oval(18f, 104f, 2.5f, 3f, WOOD)
    }
    for ((p, side) in listOf(MiraRig.Part.LEG_L to -1, MiraRig.Part.LEG_R to 1)) part(ph, p) {
        val j = MiraRig.JOINT.getValue(p)
        limb(j, 16f, LIMB, LIMB, 11f)
        oval(j.x + side * 3, j.y + 18f, 8f, 4.5f, HAND)
    }
    part(ph, MiraRig.Part.BODY) {
        part(ph, MiraRig.Part.TORSO) {
            part(ph, MiraRig.Part.TAIL) {
                drawPath(paths.tail, PALE, style = round(10f))
                drawPath(paths.tail, HAND, style = Stroke(10f, pathEffect = dashes(7f, 7f, 10f)))
                drawCircle(HAND, 5f, Offset(82f, 12f))
            }
            drawPath(paths.body, FUR)
            oval(50f, 84f, 16f, 14f, PALE)
            part(ph, MiraRig.Part.HEAD) {
                for ((outer, inner) in paths.ears) { drawPath(outer, FUR); drawPath(inner, PALE) }
                drawPath(paths.face, PALE)
                // A dark teardrop round each eye, leaning in towards the muzzle.
                for (s in listOf(-1, 1)) {
                    val c = Offset(50f + s * 11.5f, 42f)
                    withTransform({ rotate(s * 28f, c) }) { oval(c.x, c.y, 10.5f, 13f, MASK) }
                }
                drawPath(paths.stripe, MASK)
                oval(50f, 55.5f, 3.6f, 2.4f, INK)
                face(paths, mood, ph, blink)
                part(ph, MiraRig.Part.LIDS) {
                    for ((i, x) in listOf(39f, 61f).withIndex()) {
                        oval(x, 40f, 9f, 10f, MASK)
                        drawPath(paths.lashes[i].first, PALE, style = round(2.4f))
                        drawPath(paths.lashes[i].second, PALE, style = round(1.6f))
                    }
                }
            }
            for (p in listOf(MiraRig.Part.ARM_L, MiraRig.Part.ARM_R)) part(ph, p) { limb(MiraRig.JOINT.getValue(p), 27f, LIMB, HAND, 9f) }
        }
    }
}

/** The kit's face at (50, 40) with Mira's eyes: amber, 1.35 times the size, their curves drawn in amber on the mask. */
private fun DrawScope.face(paths: MiraPaths, mood: MiraRig.Mood, ph: Map<MiraRig.Part, MiraRig.Xf>, blink: Float) {
    val done = mood == MiraRig.Mood.DONE
    if (done) for (x in listOf(34f, 66f)) oval(x, 47f, 4f, 2.4f, BLUSH, alpha = 0.7f)
    part(ph, MiraRig.Part.EYES, squeeze = blink) {
        if (done) paths.proud.forEach { drawPath(it, AMBER, style = Stroke(3f, cap = StrokeCap.Round)) }
        else for (x in listOf(39f, 61f)) {
            oval(x, 40f, 6f * EYE, 7f * EYE, AMBER)
            drawCircle(INK, 3.3f * EYE, Offset(x, 41f))
            drawCircle(Color.White, EYE, Offset(x + 1.2f * EYE, 40f - 0.4f * EYE))
        }
    }
    // Brows lifted 1 in both moods, clear of the big eyes.
    val y = 40f - 4f - 7f * EYE - 1f
    for (x in listOf(39f, 61f)) drawRoundRect(INK, Offset(x - 5.5f, y - 1.8f), Size(11f, 3.6f), CornerRadius(1.8f))
    if (done) {
        drawPath(paths.big, MOUTH_FILL)
        drawPath(paths.teeth, Color.White)
        oval(52f, 67f, 4f, 2f, TONGUE)
    } else drawPath(paths.smile, INK, style = Stroke(2.8f, cap = StrokeCap.Round))
}
