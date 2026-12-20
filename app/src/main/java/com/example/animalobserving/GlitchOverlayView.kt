package com.example.animalobserving 

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import kotlin.math.exp
import kotlin.math.min
import kotlin.random.Random

class GlitchOverlayView(context: Context, private val mode: Int) : View(context) {

    companion object {
        const val MODE_INK = 0
        const val MODE_STRIPES = 1
    }

    private class Drip(val dx: Float, val len: Float, val w: Float)
    private class Blob(
        val x: Float, val y: Float, val maxR: Float,
        val delay: Long, val speed: Float, val drips: List<Drip>
    )

    private val t0 = SystemClock.uptimeMillis()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var blobs: List<Blob> = emptyList()

    private val green = Color.rgb(0, 255, 60)
    private val pink = Color.rgb(255, 0, 170)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val r = Random(System.nanoTime())
        blobs = List(6 + r.nextInt(3)) { i ->
            val drips = List(2 + r.nextInt(3)) {
                Drip(
                    dx = (r.nextFloat() - 0.5f) * w * 0.12f,
                    len = h * (0.15f + r.nextFloat() * 0.6f),
                    w = w * (0.01f + r.nextFloat() * 0.025f)
                )
            }
            Blob(
                x = r.nextFloat() * w,
                y = r.nextFloat() * h * 0.8f,
                maxR = w * (0.12f + r.nextFloat() * 0.25f),
                delay = i * 700L + r.nextInt(400),
                speed = 0.35f + r.nextFloat() * 0.4f,
                drips = drips
            )
        }
    }

    override fun onDraw(c: Canvas) {
        if (mode == MODE_INK) drawInk(c) else drawStripes(c)
        postInvalidateOnAnimation()
    }

    private fun drawInk(c: Canvas) {
        val elapsed = SystemClock.uptimeMillis() - t0
        c.drawColor(Color.argb(min(120L, elapsed / 80).toInt(), 0, 0, 0))

        for (b in blobs) {
            val el = (elapsed - b.delay) / 1000f
            if (el <= 0f) continue
            val k = 1f - exp(-el * b.speed)

            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            for (d in b.drips) {
                val len = d.len * k
                val w = d.w * k + 2f
                val x = b.x + d.dx
                p.strokeWidth = w + 16f
                p.color = Color.argb(70, 138, 43, 226)
                c.drawLine(x, b.y, x, b.y + len, p)
                p.strokeWidth = w + 8f
                p.color = Color.argb(110, 0, 102, 255)
                c.drawLine(x, b.y, x, b.y + len, p)
                p.strokeWidth = w
                p.color = Color.BLACK
                c.drawLine(x, b.y, x, b.y + len, p)
            }

            val r = b.maxR * k
            p.style = Paint.Style.FILL
            p.color = Color.argb(70, 138, 43, 226)
            c.drawCircle(b.x, b.y, r + 16f, p)
            p.color = Color.argb(110, 0, 102, 255)
            c.drawCircle(b.x, b.y, r + 8f, p)
            p.color = Color.BLACK
            c.drawCircle(b.x, b.y, r, p)
        }
    }

    private fun drawStripes(c: Canvas) {
        val elapsed = SystemClock.uptimeMillis() - t0
        val frame = elapsed / 70
        val r = Random(frame)
        if (r.nextInt(12) == 0) return // nhấp nháy

        val w = width.toFloat()
        val h = height.toFloat()
        val count = min(60, 10 + (elapsed / 120).toInt())

        p.style = Paint.Style.FILL
        repeat(count) {
            val x = r.nextFloat() * w
            val sw = 2f + r.nextFloat() * 5f
            val top = if (r.nextInt(3) == 0) r.nextFloat() * h * 0.5f else 0f
            val bottom = if (r.nextInt(3) == 0) h - r.nextFloat() * h * 0.5f else h
            p.color = if (r.nextBoolean()) green else pink
            p.alpha = 140 + r.nextInt(115)
            c.drawRect(x, top, x + sw, bottom, p)
        }
        if (frame % 5 == 0L) {
            p.color = Color.argb(200, 0, 0, 0)
            val bx = r.nextFloat() * w
            c.drawRect(bx, 0f, bx + w * 0.04f, h, p)
        }
    }
}
