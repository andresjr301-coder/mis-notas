package com.drew.misnotas

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin

// Ajustes de las herramientas (se mantienen mientras la app está abierta)
object Ajustes {
    var herramienta = 0 // 0 pluma, 1 marcador, 2 lápiz, 3 borrador, 4 lazo
    var color = Color.BLACK
    val ancho = floatArrayOf(4f, 30f, 5f)
    val alfa = intArrayOf(100, 35, 85) // porcentaje de opacidad
    var radioBorrador = 20f
    var modoPixel = true
    var regla = false
    var vistaColor = 0
}

class Trazo(val tipo: Int, val color: Int, val ancho: Float, val alfa: Int, val puntos: MutableList<PointF>)

class Lienzo(context: Context, private val archivo: File) : View(context) {
    var alEmpezar: (() -> Unit)? = null
    var alCambiarSeleccion: (() -> Unit)? = null
    var papel = 0
        private set
    val haySeleccion: Boolean get() = seleccion.isNotEmpty()

    private val d = context.resources.displayMetrics.density
    private val trazos = mutableListOf<Trazo>()
    private val historial = mutableListOf<List<Trazo>>()
    private val rehacerPila = mutableListOf<List<Trazo>>()
    private val seleccion = mutableListOf<Trazo>()
    private var lazo: Path? = null
    private var moviendo = false
    private var ultimoX = 0f
    private var ultimoY = 0f
    private var yaGuardadoBorrado = false

    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val lineasPapel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(205, 212, 228)
        strokeWidth = 1.2f * d
    }
    private val marco = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(224, 165, 0)
        strokeWidth = 2f * d
        pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
    }
    private val lazoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(110, 110, 125)
        strokeWidth = 2f * d
        pathEffect = DashPathEffect(floatArrayOf(12f, 9f), 0f)
    }

    init {
        setBackgroundColor(Color.WHITE)
        if (archivo.exists()) {
            for (linea in archivo.readLines()) {
                if (linea.isBlank()) continue
                if (linea.startsWith("#P|")) {
                    papel = linea.substring(3).toIntOrNull() ?: 0
                    continue
                }
                val partes = linea.split("|")
                val coordenadas = if (partes.size >= 4) partes.last() else linea
                val puntos = coordenadas.split(";").map {
                    val (x, y) = it.split(",")
                    PointF(x.toFloat(), y.toFloat())
                }.toMutableList()
                val t = when (partes.size) {
                    5 -> Trazo(partes[0].toInt(), partes[1].toInt(), partes[2].toFloat(), partes[3].toInt(), puntos)
                    4 -> Trazo(if (partes[1].toFloat() > 20f) 1 else 0, partes[0].toInt(), partes[1].toFloat(), partes[2].toInt(), puntos)
                    else -> Trazo(0, Color.BLACK, 6f, 255, puntos)
                }
                trazos.add(t)
            }
        }
    }

    // ---------- Dibujo ----------

    override fun onDraw(canvas: Canvas) {
        dibujarPapel(canvas)
        for (t in trazos) dibujar(canvas, t)
        lazo?.let { canvas.drawPath(it, lazoPaint) }
        if (seleccion.isNotEmpty()) canvas.drawRoundRect(cajaSeleccion(), 10f, 10f, marco)
    }

    private fun dibujar(canvas: Canvas, t: Trazo) {
        val camino = Path()
        camino.moveTo(t.puntos[0].x, t.puntos[0].y)
        for (p in t.puntos) camino.lineTo(p.x + 0.1f, p.y)
        pincel.color = t.color
        pincel.alpha = t.alfa
        pincel.strokeWidth = t.ancho
        pincel.strokeCap = if (t.tipo == 1) Paint.Cap.SQUARE else Paint.Cap.ROUND
        pincel.pathEffect = if (t.tipo == 2) DiscretePathEffect(5f, 1.4f) else null
        canvas.drawPath(camino, pincel)
    }

    private fun dibujarPapel(c: Canvas) {
        if (papel == 0) return
        val paso = 28 * d
        val w = width.toFloat()
        val h = height.toFloat()
        if (papel == 3) {
            lineasPapel.style = Paint.Style.FILL
            var y = paso
            while (y < h) {
                var x = paso
                while (x < w) {
                    c.drawCircle(x, y, 1.6f * d, lineasPapel)
                    x += paso
                }
                y += paso
            }
            return
        }
        lineasPapel.style = Paint.Style.STROKE
        var y = if (papel == 2) paso else paso * 1.5f
        while (y < h) {
            c.drawLine(0f, y, w, y, lineasPapel)
            y += paso
        }
        if (papel == 2) {
            var x = paso
            while (x < w) {
                c.drawLine(x, 0f, x, h, lineasPapel)
                x += paso
            }
        }
    }

    fun cambiarPapel(n: Int) {
        papel = n
        guardar()
        invalidate()
    }

    // ---------- Toques ----------

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val h = Ajustes.herramienta
        if (h == 4) return tocarLazo(e)
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                alEmpezar?.invoke()
                if (seleccion.isNotEmpty()) {
                    seleccion.clear()
                    alCambiarSeleccion?.invoke()
                }
                yaGuardadoBorrado = false
                if (h == 3) {
                    borrarEn(e.x, e.y)
                } else {
                    registrar()
                    val alfa = Ajustes.alfa[h] * 255 / 100
                    trazos.add(Trazo(h, Ajustes.color, Ajustes.ancho[h], alfa, mutableListOf(PointF(e.x, e.y))))
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (h == 3) {
                    for (i in 0 until e.historySize) borrarEn(e.getHistoricalX(i), e.getHistoricalY(i))
                    borrarEn(e.x, e.y)
                } else {
                    val actual = trazos.lastOrNull()
                    if (actual != null) {
                        if (Ajustes.regla) {
                            val fin = ajustar(actual.puntos[0], e.x, e.y)
                            while (actual.puntos.size > 1) actual.puntos.removeAt(actual.puntos.size - 1)
                            actual.puntos.add(fin)
                        } else {
                            for (i in 0 until e.historySize) {
                                actual.puntos.add(PointF(e.getHistoricalX(i), e.getHistoricalY(i)))
                            }
                            actual.puntos.add(PointF(e.x, e.y))
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> guardar()
        }
        invalidate()
        return true
    }

    // Con la regla, la línea se pega a ángulos de 15 grados
    private fun ajustar(a: PointF, x: Float, y: Float): PointF {
        val dx = x - a.x
        val dy = y - a.y
        val largo = hypot(dx, dy)
        if (largo < 1f) return PointF(x, y)
        val angulo = Math.toDegrees(atan2(dy, dx).toDouble())
        val cercano = round(angulo / 15.0) * 15.0
        if (abs(angulo - cercano) < 4.0) {
            val r = Math.toRadians(cercano)
            return PointF(a.x + (largo * cos(r)).toFloat(), a.y + (largo * sin(r)).toFloat())
        }
        return PointF(x, y)
    }

    // ---------- Lazo ----------

    private fun tocarLazo(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                if (seleccion.isNotEmpty() && cajaSeleccion().contains(e.x, e.y)) {
                    moviendo = true
                    ultimoX = e.x
                    ultimoY = e.y
                    registrar()
                    copiarSeleccion()
                } else {
                    moviendo = false
                    seleccion.clear()
                    alCambiarSeleccion?.invoke()
                    lazo = Path().apply { moveTo(e.x, e.y) }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (moviendo) {
                    val dx = e.x - ultimoX
                    val dy = e.y - ultimoY
                    for (t in seleccion) for (p in t.puntos) {
                        p.x += dx
                        p.y += dy
                    }
                    ultimoX = e.x
                    ultimoY = e.y
                } else {
                    lazo?.lineTo(e.x, e.y)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (moviendo) {
                    moviendo = false
                    guardar()
                } else {
                    seleccionarDentro()
                    lazo = null
                }
            }
        }
        invalidate()
        return true
    }

    private fun seleccionarDentro() {
        val camino = lazo ?: return
        camino.close()
        val region = Region()
        region.setPath(camino, Region(0, 0, width, height))
        for (t in trazos) {
            val dentro = t.puntos.count { region.contains(it.x.toInt(), it.y.toInt()) }
            if (dentro > 0 && dentro * 2 >= t.puntos.size) seleccion.add(t)
        }
        alCambiarSeleccion?.invoke()
    }

    private fun cajaSeleccion(): RectF {
        val r = RectF()
        var primero = true
        for (t in seleccion) for (p in t.puntos) {
            if (primero) {
                r.set(p.x, p.y, p.x, p.y)
                primero = false
            } else {
                r.union(p.x, p.y)
            }
        }
        val margen = 16 * d
        r.inset(-margen, -margen)
        return r
    }

    // Al mover, se trabaja con copias para no dañar el historial
    private fun copiarSeleccion() {
        val nuevas = seleccion.map { t ->
            Trazo(t.tipo, t.color, t.ancho, t.alfa, t.puntos.map { PointF(it.x, it.y) }.toMutableList())
        }
        for (i in seleccion.indices) {
            val pos = trazos.indexOf(seleccion[i])
            if (pos >= 0) trazos[pos] = nuevas[i]
        }
        seleccion.clear()
        seleccion.addAll(nuevas)
    }

    fun limpiarSeleccion() {
        seleccion.clear()
        lazo = null
        invalidate()
    }

    fun eliminarSeleccion() {
        if (seleccion.isEmpty()) return
        registrar()
        trazos.removeAll(seleccion)
        seleccion.clear()
        alCambiarSeleccion?.invoke()
        guardar()
        invalidate()
    }

    fun duplicarSeleccion() {
        if (seleccion.isEmpty()) return
        registrar()
        val desplazamiento = 24 * d
        val nuevas = seleccion.map { t ->
            Trazo(t.tipo, t.color, t.ancho, t.alfa,
                t.puntos.map { PointF(it.x + desplazamiento, it.y + desplazamiento) }.toMutableList())
        }
        trazos.addAll(nuevas)
        seleccion.clear()
        seleccion.addAll(nuevas)
        alCambiarSeleccion?.invoke()
        guardar()
        invalidate()
    }

    // ---------- Borrador ----------

    private fun radio() = Ajustes.radioBorrador * d

    private fun borrarEn(x: Float, y: Float) {
        val antes = trazos.toList()
        val nuevos = mutableListOf<Trazo>()
        var cambio = false
        for (t in antes) {
            if (!toca(t, x, y)) {
                nuevos.add(t)
                continue
            }
            cambio = true
            if (Ajustes.modoPixel) nuevos.addAll(cortar(t, x, y))
        }
        if (cambio) {
            trazos.clear()
            trazos.addAll(nuevos)
            if (!yaGuardadoBorrado) {
                historial.add(antes)
                rehacerPila.clear()
                yaGuardadoBorrado = true
            }
        }
    }

    private fun cortar(t: Trazo, x: Float, y: Float): List<Trazo> {
        val limite = radio() + t.ancho / 2
        val piezas = mutableListOf<Trazo>()
        var actual = mutableListOf<PointF>()
        for (p in densificar(t.puntos)) {
            if (hypot(p.x - x, p.y - y) < limite) {
                if (actual.isNotEmpty()) {
                    piezas.add(Trazo(t.tipo, t.color, t.ancho, t.alfa, actual))
                    actual = mutableListOf()
                }
            } else {
                actual.add(p)
            }
        }
        if (actual.isNotEmpty()) piezas.add(Trazo(t.tipo, t.color, t.ancho, t.alfa, actual))
        return piezas
    }

    private fun densificar(puntos: List<PointF>): List<PointF> {
        val resultado = mutableListOf<PointF>()
        for (i in puntos.indices) {
            resultado.add(puntos[i])
            if (i < puntos.size - 1) {
                val a = puntos[i]
                val b = puntos[i + 1]
                val pasos = (hypot(b.x - a.x, b.y - a.y) / 4f).toInt() + 1
                for (k in 1 until pasos) {
                    val f = k / pasos.toFloat()
                    resultado.add(PointF(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f))
                }
            }
        }
        return resultado
    }

    private fun toca(t: Trazo, x: Float, y: Float): Boolean {
        val limite = radio() + t.ancho / 2
        val p = t.puntos
        if (p.size == 1) return hypot(x - p[0].x, y - p[0].y) < limite
        for (i in 1 until p.size) {
            if (distancia(x, y, p[i - 1], p[i]) < limite) return true
        }
        return false
    }

    private fun distancia(px: Float, py: Float, a: PointF, b: PointF): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val largo2 = dx * dx + dy * dy
        var t = if (largo2 == 0f) 0f else ((px - a.x) * dx + (py - a.y) * dy) / largo2
        t = t.coerceIn(0f, 1f)
        return hypot(px - (a.x + t * dx), py - (a.y + t * dy))
    }

    // ---------- Historial y guardado ----------

    private fun registrar() {
        historial.add(trazos.toList())
        rehacerPila.clear()
    }

    private fun restaurar(lista: List<Trazo>) {
        trazos.clear()
        trazos.addAll(lista)
        seleccion.clear()
        alCambiarSeleccion?.invoke()
        guardar()
        invalidate()
    }

    fun deshacer() {
        if (historial.isEmpty()) return
        rehacerPila.add(trazos.toList())
        restaurar(historial.removeAt(historial.size - 1))
    }

    fun rehacer() {
        if (rehacerPila.isEmpty()) return
        historial.add(trazos.toList())
        restaurar(rehacerPila.removeAt(rehacerPila.size - 1))
    }

    fun borrar() {
        registrar()
        trazos.clear()
        seleccion.clear()
        alCambiarSeleccion?.invoke()
        guardar()
        invalidate()
    }

    private fun guardar() {
        if (trazos.isEmpty()) {
            archivo.delete()
        } else {
            archivo.writeText("#P|$papel\n" + trazos.joinToString("\n") { t ->
                "${t.tipo}|${t.color}|${t.ancho}|${t.alfa}|" + t.puntos.joinToString(";") { "${it.x},${it.y}" }
            })
        }
    }
}
