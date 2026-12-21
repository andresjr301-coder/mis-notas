package com.drew.misnotas

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View

// Dibujos propios de las herramientas
class Icono(context: Context, private val tipo: Int) : View(context) {
    private val d = context.resources.displayMetrics.density
    private val relleno = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val borde = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(170, 170, 185)
        strokeWidth = 1.5f * d
    }
    private val lazoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(90, 90, 105)
        strokeWidth = 2.2f * d
        pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
    }
    private val caja = RectF()

    private fun forma(c: Canvas, izq: Float, arr: Float, der: Float, aba: Float, radio: Float, color: Int) {
        caja.set(izq, arr, der, aba)
        relleno.color = color
        c.drawRoundRect(caja, radio, radio, relleno)
        c.drawRoundRect(caja, radio, radio, borde)
    }

    private fun poligono(c: Canvas, color: Int, vararg v: Float) {
        val p = Path()
        p.moveTo(v[0], v[1])
        var i = 2
        while (i < v.size) {
            p.lineTo(v[i], v[i + 1])
            i += 2
        }
        p.close()
        relleno.color = color
        c.drawPath(p, relleno)
        c.drawPath(p, borde)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2
        val cuerpo = Color.rgb(246, 246, 249)
        when (tipo) {
            0 -> { // pluma
                forma(c, cx - w * 0.22f, h * 0.38f, cx + w * 0.22f, h * 1.2f, w * 0.1f, cuerpo)
                poligono(c, Ajustes.color, cx - w * 0.22f, h * 0.38f, cx + w * 0.22f, h * 0.38f, cx, h * 0.04f)
                forma(c, cx - w * 0.22f, h * 0.46f, cx + w * 0.22f, h * 0.52f, 0f, Color.rgb(60, 60, 70))
            }
            1 -> { // marcador
                forma(c, cx - w * 0.3f, h * 0.42f, cx + w * 0.3f, h * 1.2f, w * 0.1f, cuerpo)
                poligono(c, Ajustes.color,
                    cx - w * 0.3f, h * 0.42f, cx + w * 0.3f, h * 0.42f,
                    cx + w * 0.12f, h * 0.1f, cx - w * 0.12f, h * 0.1f)
            }
            2 -> { // lápiz
                forma(c, cx - w * 0.2f, h * 0.45f, cx + w * 0.2f, h * 1.2f, w * 0.03f, Color.rgb(255, 214, 102))
                poligono(c, Color.rgb(240, 208, 160), cx - w * 0.2f, h * 0.45f, cx + w * 0.2f, h * 0.45f, cx, h * 0.12f)
                poligono(c, Ajustes.color, cx - w * 0.07f, h * 0.24f, cx + w * 0.07f, h * 0.24f, cx, h * 0.12f)
            }
            3 -> { // borrador
                forma(c, cx - w * 0.26f, h * 0.4f, cx + w * 0.26f, h * 1.2f, w * 0.1f, cuerpo)
                forma(c, cx - w * 0.26f, h * 0.4f, cx + w * 0.26f, h * 0.66f, w * 0.1f, Color.rgb(255, 150, 165))
            }
            4 -> { // lazo
                caja.set(cx - w * 0.4f, h * 0.2f, cx + w * 0.4f, h * 0.62f)
                c.drawOval(caja, lazoPaint)
                c.drawLine(cx, h * 0.62f, cx + w * 0.12f, h * 0.85f, lazoPaint)
            }
            else -> { // regla
                forma(c, cx - w * 0.26f, h * 0.12f, cx + w * 0.26f, h * 1.2f, w * 0.06f, Color.rgb(255, 236, 170))
                for (i in 0..9) {
                    val y = h * 0.2f + i * h * 0.08f
                    val largo = if (i % 2 == 0) w * 0.22f else w * 0.12f
                    c.drawLine(cx - w * 0.26f, y, cx - w * 0.26f + largo, y, borde)
                }
            }
        }
    }
}

// Rectángulo de colores: tocas y eliges
class Espectro(context: Context, private val alElegir: (Int) -> Unit) : View(context) {
    private var mapa: Bitmap? = null

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (w <= 0 || h <= 0) return
        val pixeles = IntArray(w * h)
        val hsv = FloatArray(3)
        for (y in 0 until h) {
            val t = y.toFloat() / h
            for (x in 0 until w) {
                hsv[0] = 360f * x / w
                if (t < 0.5f) {
                    hsv[1] = t * 2
                    hsv[2] = 1f
                } else {
                    hsv[1] = 1f
                    hsv[2] = 1f - (t - 0.5f) * 2
                }
                pixeles[y * w + x] = Color.HSVToColor(hsv)
            }
        }
        mapa = Bitmap.createBitmap(pixeles, w, h, Bitmap.Config.ARGB_8888)
    }

    override fun onDraw(canvas: Canvas) {
        mapa?.let { canvas.drawBitmap(it, 0f, 0f, null) }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val m = mapa ?: return true
        parent?.requestDisallowInterceptTouchEvent(true)
        val x = e.x.toInt().coerceIn(0, m.width - 1)
        val y = e.y.toInt().coerceIn(0, m.height - 1)
        alElegir(m.getPixel(x, y))
        return true
    }
}

// Vista previa del trazo en el panel
class Muestra(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun onDraw(canvas: Canvas) {
        val h = Ajustes.herramienta
        if (h > 2) return
        p.color = Ajustes.color
        p.alpha = Ajustes.alfa[h] * 255 / 100
        p.strokeWidth = Ajustes.ancho[h]
        p.strokeCap = if (h == 1) Paint.Cap.SQUARE else Paint.Cap.ROUND
        canvas.drawLine(width * 0.1f, height / 2f, width * 0.9f, height / 2f, p)
    }
}
