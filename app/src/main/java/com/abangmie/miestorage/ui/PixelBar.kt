package com.abangmie.miestorage.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import com.abangmie.miestorage.data.Cat
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private class Particle(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, val color: Color)

private fun hash(i: Int, j: Int): Float {
    var h = i * 374761393 + j * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    return ((h xor (h ushr 16)).toLong() and 0xFFFFFFFFL).toFloat() / 4294967296f
}

/**
 * Bar storan berpiksel. Saiz setiap jenis beranimasi; bila saiz turun, blok hancur jadi zarah.
 */
@Composable
fun PixelBar(
    total: Long,
    sizes: Map<Cat, Long>,
    highlight: Cat?,
    scanning: Boolean,
    modifier: Modifier = Modifier,
    onTap: (Cat) -> Unit = {},
) {
    val cats = Cat.entries
    val anims = remember { cats.associateWith { Animatable(0f) } }
    for (c in cats) {
        val target = sizes[c] ?: 0L
        key(c) {
            LaunchedEffect(target) {
                val a = anims.getValue(c)
                val down = target < a.value
                a.animateTo(target.toFloat(), tween(if (down) 1400 else 900))
            }
        }
    }
    var time by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) withFrameMillis { time = it }
    }
    val particles = remember { mutableListOf<Particle>() }
    val prev = remember { HashMap<Cat, Float>() }
    val segs = remember { mutableListOf<Triple<Float, Float, Cat>>() }
    val dens = LocalDensity.current.density
    val cell = 6f * dens
    val gap = 2f * dens

    Canvas(
        modifier.pointerInput(Unit) {
            detectTapGestures { pos ->
                segs.firstOrNull { pos.x >= it.first && pos.x < it.second }?.let { onTap(it.third) }
            }
        },
    ) {
        val t = time / 1000f
        val w = size.width
        val h = size.height
        val pad = gap * 2
        val step = cell + gap
        val rows = ((h - pad * 2 + gap) / step).toInt().coerceAtLeast(1)
        val cols = ((w + gap) / step).toInt()
        val top = (h - (rows * step - gap)) / 2f

        for (i in 0 until cols) for (j in 0 until rows) {
            drawRect(
                if (hash(i, j) < .5f) Color(0xFF1C1D22) else Color(0xFF202127),
                Offset(i * step, top + j * step), Size(cell, cell),
            )
        }
        if (total <= 0) return@Canvas
        val scale = w / total.toFloat()
        var sx = 0f
        segs.clear()
        for (c in cats) {
            val v = anims.getValue(c).value
            val col = Color(c.color)
            val sw = v * scale
            val before = prev[c] ?: v
            if (v < before - total * 0.0004f) {
                repeat(5) {
                    particles += Particle(
                        sx + sw - Random.nextFloat() * cell * 1.5f,
                        top + Random.nextFloat() * (rows * step),
                        Random.nextFloat() * 4f - 1f, -Random.nextFloat() * 4f - .5f, 1f, col,
                    )
                }
            }
            prev[c] = v
            if (sw >= 1f) {
                segs += Triple(sx, sx + sw, c)
                val dim = highlight != null && highlight != c
                val on = highlight == c
                val i0 = kotlin.math.ceil(sx / step).toInt()
                val i1 = ((sx + sw - cell) / step).toInt()
                for (i in i0..i1) for (j in 0 until rows) {
                    val hv = hash(i, j)
                    val tw = .5f + .5f * sin(t * (1.5f + hv * 3f) + hv * 40f)
                    val a = when {
                        dim -> .13f
                        on -> .75f + .25f * tw
                        else -> .38f + .35f * hv + (if (hv > .92f) .27f * tw else 0f)
                    }
                    val o = Offset(i * step, top + j * step)
                    drawRect(col.copy(alpha = a), o, Size(cell, cell))
                    if (!dim && hv > .985f && tw > .8f) {
                        drawRect(Color.White.copy(alpha = tw * .9f), o + Offset(gap / 2, gap / 2), Size(cell - gap, cell - gap))
                    }
                }
                if (sw > cell) {
                    drawRoundRect(
                        col.copy(alpha = if (dim) .25f else if (on) 1f else .75f),
                        Offset(sx + 1f, top - gap), Size(sw - 2f, rows * step + gap),
                        CornerRadius(cell, cell), style = Stroke(if (on) 2.5f * dens else 1.2f * dens),
                    )
                }
            }
            sx += sw
        }
        if (scanning) {
            val glow = .35f + .2f * sin(t * 6f * PI.toFloat() / 3f)
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = glow)), sx - 120f, sx + 10f),
                Offset((sx - 120f).coerceAtLeast(0f), 0f), Size(130f, h),
            )
        }
        val iter = particles.iterator()
        while (iter.hasNext()) {
            val p = iter.next()
            p.x += p.vx; p.y += p.vy; p.vy += .12f; p.life -= .018f
            if (p.life <= 0f) iter.remove()
            else drawRect(p.color.copy(alpha = p.life.coerceIn(0f, 1f)), Offset(p.x, p.y), Size(gap * 1.4f, gap * 1.4f))
        }
    }
}
