package com.drew.misnotas

import android.content.Context
import android.graphics.*
import android.view.View
import android.widget.ScrollView

// Dibujo en miniatura de un tipo de papel
class MiniPapel(context: Context, private val tipo: Int) : View(context) {
    var elegido = false
    private val d = context.resources.displayMetrics.density
    private val relleno = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(250, 250, 253) }
    private val borde = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val lineas = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(190, 198, 216)
        strokeWidth = 1.2f * d
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val caja = RectF(3 * d, 3 * d, w - 3 * d, h - 3 * d)
        val radio = 10 * d
        c.drawRoundRect(caja, radio, radio, relleno)
        c.save()
        val recorte = Path()
        recorte.addRoundRect(caja, radio, radio, Path.Direction.CW)
        c.clipPath(recorte)
        val paso = 11 * d
        if (tipo == 3) {
            lineas.style = Paint.Style.FILL
            var y = caja.top + paso
            while (y < caja.bottom) {
                var x = caja.left + paso
                while (x < caja.right) {
                    c.drawCircle(x, y, 1.3f * d, lineas)
                    x += paso
                }
                y += paso
            }
        } else if (tipo == 1 || tipo == 2) {
            lineas.style = Paint.Style.STROKE
            var y = caja.top + paso
            while (y < caja.bottom) {
                c.drawLine(caja.left, y, caja.right, y, lineas)
                y += paso
            }
            if (tipo == 2) {
                var x = caja.left + paso
                while (x < caja.right) {
                    c.drawLine(x, caja.top, x, caja.bottom, lineas)
                    x += paso
                }
            }
        }
        c.restore()
        borde.color = if (elegido) Color.rgb(224, 165, 0) else Color.rgb(205, 205, 213)
        borde.strokeWidth = (if (elegido) 3f else 1.3f) * d
        c.drawRoundRect(caja, radio, radio, borde)
    }
}

// Dibujo en miniatura de una figura de la galería
class MiniFigura(context: Context, private val id: Int) : View(context) {
    private val d = context.resources.displayMetrics.density
    private val fondo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(244, 244, 248) }
    private val trazo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * d
        color = Color.rgb(70, 70, 80)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun onDraw(c: Canvas) {
        c.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), 12 * d, 12 * d, fondo)
        val m = minOf(width, height) / 2f * 0.68f
        val cx = width / 2f
        val cy = height / 2f
        for (linea in Figuras.catalogo(id)) {
            val camino = Path()
            linea.forEachIndexed { i, q ->
                if (i == 0) camino.moveTo(cx + q.x * m, cy + q.y * m) else camino.lineTo(cx + q.x * m, cy + q.y * m)
            }
            c.drawPath(camino, trazo)
        }
    }
}

// Panel con altura máxima y scroll
class PanelAcotado(context: Context, private val maximo: Int) : ScrollView(context) {
    override fun onMeasure(anchoSpec: Int, altoSpec: Int) {
        super.onMeasure(anchoSpec, MeasureSpec.makeMeasureSpec(maximo, MeasureSpec.AT_MOST))
    }
}
