package com.drew.misnotas

import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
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
    var papelSeAmplia = true        // true: las rayas y cuadrículas se amplían con el zoom
    var grosorFijo = true           // true: el grosor del trazo no cambia con el zoom
    var gestosSobreSeleccion = true // true: dos dedos sobre la selección la cambian de tamaño o la giran
}

// tipo 0 pluma, 1 marcador, 2 lápiz, 9 texto digital
class Trazo(
    val tipo: Int,
    var color: Int,
    var ancho: Float,       // grosor del trazo, o tamaño de la letra si es texto
    val alfa: Int,
    val puntos: MutableList<PointF>,
    var texto: String? = null,
    var estilo: Int = 0,    // 1 negrita, 2 cursiva, 4 subrayado
    var angulo: Float = 0f, // giro acumulado, en grados (-180 a 180)
    var interlineado: Float = 1.3f,
    var interletrado: Float = 0f,
    var escalaAcum: Float = 1f // tamaño acumulado (1 = original)
) {
    fun copia(p: MutableList<PointF> = puntos.map { PointF(it.x, it.y) }.toMutableList()) =
        Trazo(tipo, color, ancho, alfa, p, texto, estilo, angulo, interlineado, interletrado, escalaAcum)
}

private class Base(val puntos: List<PointF>, val ancho: Float, val angulo: Float, val esc: Float)

class Lienzo(context: Context, private val archivo: File) : View(context) {
    var alEmpezar: (() -> Unit)? = null
    var alCambiarSeleccion: (() -> Unit)? = null
    var alPedirEdicion: (() -> Unit)? = null
    var papel = 0
        private set
    val haySeleccion: Boolean get() = seleccion.isNotEmpty()
    val haySeleccionTexto: Boolean get() = seleccion.any { it.tipo == 9 }
    val haySeleccionTrazos: Boolean get() = seleccion.any { it.tipo in 0..2 }

    private val d = context.resources.displayMetrics.density
    private val trazos = mutableListOf<Trazo>()
    private val historial = mutableListOf<List<Trazo>>()
    private val rehacerPila = mutableListOf<List<Trazo>>()
    private val seleccion = mutableListOf<Trazo>()
    private var lazo: Path? = null
    private var moviendo = false
    private var ultimoX = 0f
    private var ultimoY = 0f
    private var lazoX0 = 0f
    private var lazoY0 = 0f
    private var lazoMov = 0f
    private var yaGuardadoBorrado = false
    private var dibujando = false
    private var ignorarGesto = false

    // Vista: pantalla = tablero * escala + desplazamiento
    private var escala = 1f
    private var despX = 0f
    private var despY = 0f
    private var tieneVista = false
    private var vistaHoriz = false

    // Hoja (en unidades del tablero)
    private var pagW = 0f
    private var pagH = 0f
    private var tienePagina = false
    private var paginaModificada = false
    private var bordeCand = 0
    private var bordeX = 0f
    private var bordeY = 0f
    private var modoBorde = 0 // 1 derecho, 2 inferior, 3 esquina

    // Dos dedos
    private var multiple = false
    private var medioX = 0f
    private var medioY = 0f
    private var transformando = false
    private var factorSel = 1f
    private var giroBruto = 0f
    private var giroSel = 0f
    private var anguloPrev = 0f
    private var reiniciarAngulo = false
    private var inicioMultiple = 0L
    private var maxDedos = 0
    private var escala0 = 1f
    private var despX0 = 0f
    private var despY0 = 0f
    private var ultimoToqueDos = 0L

    // Figuras perfectas
    private val manejador = Handler(Looper.getMainLooper())
    private val alMantener = Runnable { intentarFigura() }
    private val guardarLuego = Runnable { guardar() }
    private val alBorde = Runnable {
        if (bordeCand != 0 && !multiple) {
            modoBorde = bordeCand
            cancelarEnCurso()
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            invalidate()
        }
    }
    private var anclaX = 0f
    private var anclaY = 0f
    private var congelado = false
    private var crudo: List<PointF>? = null

    // Selección: tamaño, giro y color
    private var bases: List<Base> = emptyList()
    private var centroX = 0f
    private var centroY = 0f
    private var ultimoColor = 0L

    private val detector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(g: ScaleGestureDetector): Boolean {
            if (transformando) {
                factorSel = (factorSel * g.scaleFactor).coerceIn(0.25f, 5f)
                return true
            }
            val nueva = (escala * g.scaleFactor).coerceIn(0.01f, 8f) // alejar casi sin límite
            val f = nueva / escala
            despX = g.focusX - (g.focusX - despX) * f
            despY = g.focusY - (g.focusY - despY) * f
            escala = nueva
            invalidate()
            return true
        }
    })

    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val textoPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paginaPaint = Paint().apply { color = Color.WHITE }
    private val bordePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(200, 200, 210)
        strokeWidth = 1.5f * d
    }
    private val muescaPaint = Paint(Paint.ANTI_ALIAS_FLAG)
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
        if (archivo.exists()) {
            for (linea0 in archivo.readLines()) {
                if (linea0.isBlank()) continue
                if (linea0.startsWith("#P|")) {
                    papel = linea0.substring(3).toIntOrNull() ?: 0
                    continue
                }
                if (linea0.startsWith("#V|")) {
                    val v = linea0.split("|")
                    escala = v[1].toFloat()
                    despX = v[2].toFloat()
                    despY = v[3].toFloat()
                    vistaHoriz = v.getOrNull(4) == "1"
                    tieneVista = true
                    continue
                }
                if (linea0.startsWith("#S|")) {
                    val v = linea0.split("|")
                    pagW = v[1].toFloat()
                    pagH = v[2].toFloat()
                    tienePagina = pagW > 0f && pagH > 0f
                    continue
                }
                var linea = linea0
                var esc = 1f
                var ang: Float? = null
                val k = linea.indexOf("|#A|")
                if (k >= 0) {
                    val s = linea.substring(k + 4).split("|")
                    esc = s[0].toFloatOrNull() ?: 1f
                    ang = s.getOrNull(1)?.toFloatOrNull()
                    linea = linea.substring(0, k)
                }
                val partes = linea.split("|")
                val t = when {
                    partes.size >= 6 -> {
                        val tt = Trazo(partes[0].toInt(), partes[1].toInt(), partes[2].toFloat(), partes[3].toInt(),
                            puntosDe(partes[4]), desescapar(partes[5]))
                        tt.estilo = partes.getOrNull(6)?.toIntOrNull() ?: 0
                        if (partes.size == 8) tt.angulo = partes[7].toFloatOrNull() ?: 0f
                        if (partes.size >= 9) {
                            tt.interlineado = partes[7].toFloatOrNull() ?: 1.3f
                            tt.interletrado = partes[8].toFloatOrNull() ?: 0f
                        }
                        tt
                    }
                    partes.size == 5 -> Trazo(partes[0].toInt(), partes[1].toInt(), partes[2].toFloat(), partes[3].toInt(), puntosDe(partes[4]))
                    partes.size == 4 -> Trazo(if (partes[1].toFloat() > 20f) 1 else 0, partes[0].toInt(), partes[1].toFloat(), partes[2].toInt(), puntosDe(partes[3]))
                    else -> Trazo(0, Color.BLACK, 6f, 255, puntosDe(linea))
                }
                t.escalaAcum = esc
                if (ang != null) t.angulo = ang
                if (t.tipo == 9) reajustarTexto(t)
                trazos.add(t)
            }
        }
    }

    private fun puntosDe(s: String): MutableList<PointF> = s.split(";").map {
        val (x, y) = it.split(",")
        PointF(x.toFloat(), y.toFloat())
    }.toMutableList()

    private fun escapar(s: String) = s.replace("\\", "\\\\").replace("\n", "\\n").replace("|", "\\p")

    private fun desescapar(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            if (ch == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    'n' -> sb.append('\n')
                    'p' -> sb.append('|')
                    else -> sb.append(s[i + 1])
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    // ---------- Coordenadas, hoja y vista ----------

    private fun px(x: Float) = (x - despX) / escala
    private fun py(y: Float) = (y - despY) / escala
    private fun matriz() = Matrix().apply {
        postScale(escala, escala)
        postTranslate(despX, despY)
    }

    private fun rectPagina() = RectF(despX, despY, despX + pagW * escala, despY + pagH * escala)
    private fun enPagina(x: Float, y: Float) = x >= 0f && x <= pagW && y >= 0f && y <= pagH

    // Grosor en unidades del tablero (el texto usa su propio tamaño)
    private fun anchoTab(t: Trazo) = if (t.tipo == 9 || !Ajustes.grosorFijo) t.ancho else t.ancho / escala

    private fun ajustarVista(factor: Float) {
        if (width <= 0 || pagW <= 0f) return
        escala = (width / pagW * factor).coerceIn(0.01f, 8f)
        despX = (width - pagW * escala) / 2f
        despY = 16 * d
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (w <= 0 || h <= 0) return
        if (!tienePagina) {
            pagW = minOf(w, h).toFloat()
            pagH = pagW * 1.6f
            for (t in trazos) for (p in t.puntos) {
                pagW = maxOf(pagW, p.x + 32 * d)
                pagH = maxOf(pagH, p.y + 32 * d)
            }
            tienePagina = true
        }
        val horiz = w > h
        if (!tieneVista || vistaHoriz != horiz) {
            ajustarVista(if (horiz) 0.55f else 0.92f)
            tieneVista = true
        }
        vistaHoriz = horiz
    }

    fun restablecerVista() {
        ajustarVista(if (width > height) 0.55f else 0.92f)
        guardar()
        invalidate()
    }

    // ---------- Dibujo ----------

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.rgb(226, 226, 232))
        val r = rectPagina()
        canvas.drawRect(r, paginaPaint)
        dibujarPapel(canvas, r)
        canvas.save()
        canvas.clipRect(r)
        canvas.translate(despX, despY)
        canvas.scale(escala, escala)
        for (t in trazos) dibujar(canvas, t)
        canvas.restore()
        canvas.drawRect(r, bordePaint)
        dibujarMuescas(canvas, r)
        lazo?.let {
            val p = Path(it)
            p.transform(matriz())
            canvas.drawPath(p, lazoPaint)
        }
        if (seleccion.isNotEmpty()) canvas.drawRoundRect(cajaPantalla(), 10f, 10f, marco)
    }

    private fun dibujarMuescas(c: Canvas, r: RectF) {
        val gris = Color.rgb(176, 176, 188)
        val amarillo = Color.rgb(224, 165, 0)
        val cy = ((r.top + r.bottom) / 2f).coerceIn(48 * d, height - 48 * d)
        val cx = ((r.left + r.right) / 2f).coerceIn(48 * d, width - 48 * d)
        val activoDer = ((if (modoBorde != 0) modoBorde else bordeCand) and 1) != 0
        val activoAba = ((if (modoBorde != 0) modoBorde else bordeCand) and 2) != 0
        muescaPaint.color = if (activoDer) amarillo else gris
        c.drawRoundRect(RectF(r.right + 5 * d, cy - 18 * d, r.right + 11 * d, cy + 18 * d), 3 * d, 3 * d, muescaPaint)
        muescaPaint.color = if (activoAba) amarillo else gris
        c.drawRoundRect(RectF(cx - 18 * d, r.bottom + 5 * d, cx + 18 * d, r.bottom + 11 * d), 3 * d, 3 * d, muescaPaint)
    }

    private fun dibujar(canvas: Canvas, t: Trazo) {
        if (t.tipo == 9) {
            aplicarEstilo(t)
            canvas.save()
            canvas.rotate(t.angulo, t.puntos[0].x, t.puntos[0].y)
            val altoLinea = t.ancho * t.interlineado
            for ((i, l) in lineasDe(t).withIndex()) {
                canvas.drawText(l, t.puntos[0].x, t.puntos[0].y + i * altoLinea, textoPaint)
            }
            canvas.restore()
            return
        }
        val camino = Path()
        camino.moveTo(t.puntos[0].x, t.puntos[0].y)
        for (p in t.puntos) camino.lineTo(p.x + 0.1f, p.y)
        val k = if (Ajustes.grosorFijo) 1f / escala else 1f
        pincel.color = t.color
        pincel.alpha = t.alfa
        pincel.strokeWidth = anchoTab(t)
        pincel.strokeCap = if (t.tipo == 1) Paint.Cap.SQUARE else Paint.Cap.ROUND
        pincel.pathEffect = if (t.tipo == 2) DiscretePathEffect(5f * k, 1.4f * k) else null
        canvas.drawPath(camino, pincel)
    }

    private fun dibujarPapel(c: Canvas, r: RectF) {
        if (papel == 0) return
        val paso = if (Ajustes.papelSeAmplia) 28 * d * escala else 28 * d
        if (paso < 6 * d) return
        val izq = maxOf(r.left, 0f)
        val der = minOf(r.right, width.toFloat())
        val arr = maxOf(r.top, 0f)
        val aba = minOf(r.bottom, height.toFloat())
        if (izq >= der || arr >= aba) return
        val kx = maxOf(1, ceil(((izq - r.left) / paso).toDouble()).toInt())
        val ky = maxOf(1, ceil(((arr - r.top) / paso).toDouble()).toInt())
        if (papel == 3) {
            lineasPapel.style = Paint.Style.FILL
            var y = r.top + ky * paso
            while (y <= aba) {
                var x = r.left + kx * paso
                while (x <= der) {
                    c.drawCircle(x, y, 1.6f * d, lineasPapel)
                    x += paso
                }
                y += paso
            }
            return
        }
        lineasPapel.style = Paint.Style.STROKE
        var y = r.top + ky * paso
        while (y <= aba) {
            c.drawLine(izq, y, der, y, lineasPapel)
            y += paso
        }
        if (papel == 2) {
            var x = r.left + kx * paso
            while (x <= der) {
                c.drawLine(x, arr, x, aba, lineasPapel)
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

    private fun calcularMedio(e: MotionEvent, saltar: Int) {
        var sx = 0f
        var sy = 0f
        var n = 0
        for (i in 0 until e.pointerCount) {
            if (i == saltar) continue
            sx += e.getX(i)
            sy += e.getY(i)
            n++
        }
        if (n > 0) {
            medioX = sx / n
            medioY = sy / n
        }
    }

    private fun anguloDedos(e: MotionEvent): Float {
        if (e.pointerCount < 2) return 0f
        return Math.toDegrees(atan2((e.getY(1) - e.getY(0)).toDouble(), (e.getX(1) - e.getX(0)).toDouble())).toFloat()
    }

    private fun cancelarEnCurso() {
        manejador.removeCallbacks(alMantener)
        if (dibujando) {
            if (trazos.isNotEmpty()) trazos.removeAt(trazos.size - 1)
            if (historial.isNotEmpty()) historial.removeAt(historial.size - 1)
            dibujando = false
        }
        if (moviendo && historial.isNotEmpty()) historial.removeAt(historial.size - 1)
        congelado = false
        lazo = null
        moviendo = false
    }

    // 1 = borde derecho, 2 = borde inferior, 3 = esquina
    private fun bordeEn(x: Float, y: Float): Int {
        val r = rectPagina()
        val m = 28 * d
        val dentroY = y >= r.top - m && y <= r.bottom + m
        val dentroX = x >= r.left - m && x <= r.right + m
        val der = dentroY && x >= r.right - 4 * d && x <= r.right + m
        val aba = dentroX && y >= r.bottom - 4 * d && y <= r.bottom + m
        return (if (der) 1 else 0) or (if (aba) 2 else 0)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        detector.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> multiple = false
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (!multiple) {
                    multiple = true
                    cancelarEnCurso()
                    manejador.removeCallbacks(alBorde)
                    bordeCand = 0
                    modoBorde = 0
                    inicioMultiple = e.eventTime
                    maxDedos = 2
                    escala0 = escala
                    despX0 = despX
                    despY0 = despY
                    transformando = false
                    calcularMedio(e, -1)
                    if (Ajustes.herramienta == 4 && seleccion.isNotEmpty() && Ajustes.gestosSobreSeleccion &&
                        cajaPantalla().contains(medioX, medioY)
                    ) {
                        transformando = true
                        factorSel = 1f
                        giroBruto = 0f
                        giroSel = 0f
                        anguloPrev = anguloDedos(e)
                        iniciarCambio()
                    }
                } else {
                    maxDedos = maxOf(maxDedos, e.pointerCount)
                    calcularMedio(e, -1)
                    reiniciarAngulo = true
                }
                invalidate()
                return true
            }
        }
        if (multiple) {
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> if (e.pointerCount >= 2) {
                    if (transformando) {
                        val a = anguloDedos(e)
                        if (reiniciarAngulo) {
                            anguloPrev = a
                            reiniciarAngulo = false
                        }
                        var delta = a - anguloPrev
                        while (delta > 180f) delta -= 360f
                        while (delta < -180f) delta += 360f
                        anguloPrev = a
                        giroBruto += delta
                        giroSel = if (abs(giroBruto) > 8f) giroBruto - (if (giroBruto > 0) 8f else -8f) else 0f
                        transformar({ factorSel }, { giroSel })
                    } else {
                        val ax = medioX
                        val ay = medioY
                        calcularMedio(e, -1)
                        despX += medioX - ax
                        despY += medioY - ay
                    }
                    invalidate()
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (e.pointerCount - 1 >= 2) calcularMedio(e, e.actionIndex)
                    reiniciarAngulo = true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    multiple = false
                    val toque = e.actionMasked == MotionEvent.ACTION_UP && maxDedos == 2 &&
                        e.eventTime - inicioMultiple < 300 &&
                        hypot(despX - despX0, despY - despY0) < 12 * d &&
                        abs(escala - escala0) < 0.02f &&
                        (!transformando || (abs(factorSel - 1f) < 0.03f && abs(giroSel) < 1f))
                    if (transformando) {
                        transformando = false
                        if (toque) {
                            if (historial.isNotEmpty()) historial.removeAt(historial.size - 1)
                        } else {
                            terminarCambio()
                        }
                        alCambiarSeleccion?.invoke()
                    } else {
                        guardar()
                    }
                    if (toque) {
                        if (e.eventTime - ultimoToqueDos < 500) {
                            ultimoToqueDos = 0
                            deshacer()
                        } else {
                            ultimoToqueDos = e.eventTime
                        }
                    }
                }
            }
            return true
        }

        // ----- Un dedo -----
        val h = Ajustes.herramienta

        // Borde de la hoja: mantener presionado 2 segundos para ampliarla
        if (e.action == MotionEvent.ACTION_DOWN) {
            modoBorde = 0
            ignorarGesto = false
            bordeCand = bordeEn(e.x, e.y)
            if (bordeCand != 0) {
                bordeX = e.x
                bordeY = e.y
                manejador.postDelayed(alBorde, 2000)
            }
        }
        if (modoBorde != 0) {
            when (e.action) {
                MotionEvent.ACTION_MOVE -> {
                    if ((modoBorde and 1) != 0) pagW = maxOf(px(e.x), 200 * d)
                    if ((modoBorde and 2) != 0) pagH = maxOf(py(e.y), 200 * d)
                    paginaModificada = true
                    invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    modoBorde = 0
                    bordeCand = 0
                    guardar()
                    invalidate()
                }
            }
            return true
        }
        if (bordeCand != 0) {
            if (e.action == MotionEvent.ACTION_MOVE && hypot(e.x - bordeX, e.y - bordeY) > 10 * d) {
                manejador.removeCallbacks(alBorde)
                bordeCand = 0
                invalidate()
            } else if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) {
                manejador.removeCallbacks(alBorde)
                bordeCand = 0
                invalidate()
            }
        }

        val x = px(e.x)
        val y = py(e.y)
        if (h != 4 && e.action == MotionEvent.ACTION_DOWN) ignorarGesto = !enPagina(x, y)
        if (ignorarGesto) {
            if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) ignorarGesto = false
            return true
        }
        if (h == 4) return tocarLazo(e)

        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                alEmpezar?.invoke()
                if (seleccion.isNotEmpty()) {
                    seleccion.clear()
                    alCambiarSeleccion?.invoke()
                }
                yaGuardadoBorrado = false
                congelado = false
                crudo = null
                anclaX = e.x
                anclaY = e.y
                if (h == 3) {
                    borrarEn(x, y)
                } else {
                    registrar()
                    dibujando = true
                    val alfa = Ajustes.alfa[h] * 255 / 100
                    val ancho = if (Ajustes.grosorFijo) Ajustes.ancho[h] else Ajustes.ancho[h] / escala
                    trazos.add(Trazo(h, Ajustes.color, ancho, alfa, mutableListOf(PointF(x, y))))
                    programarFigura()
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (h == 3) {
                    for (i in 0 until e.historySize) borrarEn(px(e.getHistoricalX(i)), py(e.getHistoricalY(i)))
                    borrarEn(x, y)
                } else {
                    if (congelado && hypot(e.x - anclaX, e.y - anclaY) > 14 * d) {
                        // Seguiste dibujando: se deshace la corrección y continúas
                        val actual = trazos.lastOrNull()
                        val original = crudo
                        if (actual != null && original != null) {
                            actual.puntos.clear()
                            actual.puntos.addAll(original)
                        }
                        congelado = false
                        anclaX = e.x
                        anclaY = e.y
                        programarFigura()
                    }
                    if (!congelado) {
                        val actual = trazos.lastOrNull()
                        if (actual != null && dibujando) {
                            val cx = x.coerceIn(0f, pagW)
                            val cy = y.coerceIn(0f, pagH)
                            if (Ajustes.regla) {
                                val fin = ajustar(actual.puntos[0], cx, cy)
                                while (actual.puntos.size > 1) actual.puntos.removeAt(actual.puntos.size - 1)
                                actual.puntos.add(fin)
                            } else {
                                for (i in 0 until e.historySize) {
                                    actual.puntos.add(PointF(
                                        px(e.getHistoricalX(i)).coerceIn(0f, pagW),
                                        py(e.getHistoricalY(i)).coerceIn(0f, pagH)
                                    ))
                                }
                                actual.puntos.add(PointF(cx, cy))
                            }
                        }
                        if (hypot(e.x - anclaX, e.y - anclaY) > 8 * d) {
                            anclaX = e.x
                            anclaY = e.y
                            programarFigura()
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                manejador.removeCallbacks(alMantener)
                dibujando = false
                congelado = false
                guardar()
            }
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
                lazoX0 = e.x
                lazoY0 = e.y
                lazoMov = 0f
                if (seleccion.isNotEmpty() && cajaPantalla().contains(e.x, e.y)) {
                    moviendo = true
                    ultimoX = e.x
                    ultimoY = e.y
                    registrar()
                    copiarSeleccion()
                } else {
                    moviendo = false
                    lazo = Path().apply { moveTo(px(e.x), py(e.y)) }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                lazoMov = maxOf(lazoMov, hypot(e.x - lazoX0, e.y - lazoY0))
                if (moviendo) {
                    val dx = (e.x - ultimoX) / escala
                    val dy = (e.y - ultimoY) / escala
                    for (t in seleccion) for (p in t.puntos) {
                        p.x += dx
                        p.y += dy
                    }
                    ultimoX = e.x
                    ultimoY = e.y
                } else {
                    lazo?.lineTo(px(e.x), py(e.y))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (moviendo) {
                    moviendo = false
                    if (lazoMov < 8 * d) {
                        // Fue un toque, no un arrastre
                        if (historial.isNotEmpty()) historial.removeAt(historial.size - 1)
                        if (e.action == MotionEvent.ACTION_UP && seleccion.size == 1 && seleccion[0].tipo == 9) {
                            alPedirEdicion?.invoke()
                        }
                    } else {
                        guardar()
                    }
                } else if (lazoMov < 12 * d && e.action == MotionEvent.ACTION_UP) {
                    // Un toque selecciona el elemento que tocas
                    val gx = px(e.x)
                    val gy = py(e.y)
                    val golpeado = trazos.lastOrNull { toca(it, gx, gy, 14 * d / escala) }
                    seleccion.clear()
                    if (golpeado != null) seleccion.add(golpeado)
                    lazo = null
                    alCambiarSeleccion?.invoke()
                } else {
                    seleccion.clear()
                    seleccionarDentro()
                    lazo = null
                    alCambiarSeleccion?.invoke()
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
        region.setPath(camino, Region(-1000000, -1000000, 1000000, 1000000))
        for (t in trazos) {
            val dentro = t.puntos.count { region.contains(it.x.toInt(), it.y.toInt()) }
            if (dentro > 0 && dentro * 2 >= t.puntos.size) seleccion.add(t)
        }
        alCambiarSeleccion?.invoke()
    }

    private fun limitesTablero(): RectF {
        val r = RectF(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        fun incluir(x: Float, y: Float) {
            if (x < r.left) r.left = x
            if (x > r.right) r.right = x
            if (y < r.top) r.top = y
            if (y > r.bottom) r.bottom = y
        }
        for (t in seleccion) {
            for (p in t.puntos) incluir(p.x, p.y)
            if (t.tipo == 9 && t.puntos.size >= 4) {
                val vx = t.puntos[1].x - t.puntos[0].x
                val vy = t.puntos[1].y - t.puntos[0].y
                incluir(t.puntos[2].x + vx, t.puntos[2].y + vy)
                incluir(t.puntos[3].x + vx, t.puntos[3].y + vy)
            }
        }
        return r
    }

    private fun cajaPantalla(): RectF {
        val r = limitesTablero()
        matriz().mapRect(r)
        val margen = 16 * d
        r.inset(-margen, -margen)
        return r
    }

    // Al mover, se trabaja con copias para no dañar el historial
    private fun copiarSeleccion() {
        val nuevas = seleccion.map { it.copia() }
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
        val desplazamiento = 24 * d / escala
        val nuevas = seleccion.map { t ->
            val c = t.copia(t.puntos.map { PointF(it.x + desplazamiento, it.y + desplazamiento) }.toMutableList())
            c
        }
        trazos.addAll(nuevas)
        seleccion.clear()
        seleccion.addAll(nuevas)
        alCambiarSeleccion?.invoke()
        guardar()
        invalidate()
    }

    // ---------- Texto ----------

    private fun lineasDe(t: Trazo) = (t.texto ?: "").split("\n")

    private fun aplicarEstilo(t: Trazo) {
        textoPaint.color = t.color
        textoPaint.textSize = t.ancho
        val letra = when (t.estilo and 3) {
            1 -> Typeface.BOLD
            2 -> Typeface.ITALIC
            3 -> Typeface.BOLD_ITALIC
            else -> Typeface.NORMAL
        }
        textoPaint.typeface = Typeface.create(Typeface.DEFAULT, letra)
        textoPaint.isUnderlineText = (t.estilo and 4) != 0
        textoPaint.letterSpacing = t.interletrado
    }

    // Recalcula las esquinas del cuadro de texto: [0] origen, [1] derecha, [2] arriba, [3] abajo
    private fun reajustarTexto(t: Trazo) {
        while (t.puntos.size < 4) t.puntos.add(PointF(0f, 0f))
        aplicarEstilo(t)
        val lineas = lineasDe(t)
        var anchoCaja = 0f
        for (l in lineas) anchoCaja = maxOf(anchoCaja, textoPaint.measureText(l))
        val r = Math.toRadians(t.angulo.toDouble())
        val ux = cos(r).toFloat()
        val uy = sin(r).toFloat()
        val vx = -uy
        val vy = ux
        val a = t.puntos[0]
        val abajo = (lineas.size - 1) * t.ancho * t.interlineado + 0.25f * t.ancho
        t.puntos[1].set(a.x + anchoCaja * ux, a.y + anchoCaja * uy)
        t.puntos[2].set(a.x - t.ancho * vx, a.y - t.ancho * vy)
        t.puntos[3].set(a.x + abajo * vx, a.y + abajo * vy)
    }

    fun textoSeleccionado(): String? = seleccion.firstOrNull { it.tipo == 9 }?.texto

    fun editarTexto(nuevo: String) {
        val original = seleccion.firstOrNull { it.tipo == 9 } ?: return
        registrar()
        if (nuevo.isBlank()) {
            trazos.remove(original)
            seleccion.clear()
        } else {
            copiarSeleccion()
            val t = seleccion.first { it.tipo == 9 }
            t.texto = nuevo
            reajustarTexto(t)
        }
        alCambiarSeleccion?.invoke()
        guardar()
        invalidate()
    }

    // Texto nuevo escrito con el teclado
    fun nuevoTexto(contenido: String) {
        if (contenido.isBlank()) return
        val t = Trazo(9, Ajustes.color, 12 * d, 255, MutableList(4) { PointF(0f, 0f) }, contenido)
        val cx = px(width / 2f).coerceIn(0f, pagW)
        val cy = py(height / 3f).coerceIn(0f, pagH)
        t.puntos[0].set((cx - 60 * d).coerceAtLeast(0f), cy)
        reajustarTexto(t)
        registrar()
        trazos.add(t)
        seleccion.clear()
        seleccion.add(t)
        alCambiarSeleccion?.invoke()
        guardar()
        invalidate()
    }

    // Escritura a mano -> texto. Lee línea por línea y crea un solo cuadro de texto
    fun convertirSeleccionATexto(idioma: String, avisar: (String) -> Unit) {
        val lapices = seleccion.filter { it.tipo in 0..2 }
        if (lapices.isEmpty()) {
            avisar("Primero rodea tu escritura con el lazo")
            return
        }
        val lineas = agruparLineas(lapices)
        val resultados = ArrayList<String>()
        avisar("Leyendo tu escritura…")
        fun leer(i: Int) {
            if (i >= lineas.size) {
                val texto = resultados.filter { it.isNotBlank() }.joinToString("\n")
                if (texto.isBlank()) avisar("No pude leer esa escritura") else colocarTexto(lapices, lineas, texto)
                return
            }
            val lista = lineas[i].map { t -> t.puntos.map { PointF(it.x, it.y) } }
            Reconocedor.reconocer(lista, idioma, avisar) { texto, error ->
                if (texto == null) {
                    avisar(error ?: "No pude leer esa escritura")
                } else {
                    resultados.add(texto)
                    leer(i + 1)
                }
            }
        }
        leer(0)
    }

    private fun agruparLineas(lapices: List<Trazo>): List<List<Trazo>> {
        fun centroY(t: Trazo) = (t.puntos.minOf { it.y } + t.puntos.maxOf { it.y }) / 2f
        val alturas = lapices.map { t -> t.puntos.maxOf { it.y } - t.puntos.minOf { it.y } }.sorted()
        val ref = maxOf(alturas[alturas.size / 2], 8 * d / escala)
        val grupos = mutableListOf<MutableList<Trazo>>()
        var centro = 0f
        for (t in lapices.sortedBy { centroY(it) }) {
            val c = centroY(t)
            if (grupos.isEmpty() || c - centro > 0.8f * ref) {
                grupos.add(mutableListOf(t))
                centro = c
            } else {
                val g = grupos.last()
                g.add(t)
                centro = (centro * (g.size - 1) + c) / g.size
            }
        }
        return grupos.map { g -> lapices.filter { it in g } }
    }

    private fun colocarTexto(lapices: List<Trazo>, lineas: List<List<Trazo>>, texto: String) {
        var izq = Float.MAX_VALUE
        for (t in lapices) for (p in t.puntos) izq = minOf(izq, p.x)
        val primera = lineas[0]
        val arr = primera.minOf { t -> t.puntos.minOf { it.y } }
        val aba = primera.maxOf { t -> t.puntos.maxOf { it.y } }
        val base = arr + 0.78f * (aba - arr)
        val t = Trazo(9, lapices[0].color, 12 * d, 255, MutableList(4) { PointF(0f, 0f) }, texto)
        t.puntos[0].set(izq, base)
        reajustarTexto(t)
        registrar()
        trazos.removeAll(lapices)
        trazos.add(t)
        seleccion.clear()
        seleccion.add(t)
        alCambiarSeleccion?.invoke()
        guardar()
        invalidate()
    }

    // ---------- Tamaño, giro, color y estilo de lo seleccionado ----------

    private fun normalizar(a: Float): Float = ((a % 360f) + 540f) % 360f - 180f

    private fun escalaDe(t: Trazo) = if (t.tipo == 9) t.ancho / (12 * d) else t.escalaAcum

    fun escalaSeleccionPct(): Int {
        val t = seleccion.firstOrNull() ?: return 100
        return round(escalaDe(t) * 100f).toInt().coerceIn(10, 500)
    }

    fun anguloSeleccion(): Int = round(seleccion.firstOrNull()?.angulo ?: 0f).toInt().coerceIn(-180, 180)

    fun estiloTexto(): Int = seleccion.firstOrNull { it.tipo == 9 }?.estilo ?: 0

    fun tamanoTextoPt(): Int =
        round((seleccion.firstOrNull { it.tipo == 9 }?.ancho ?: (12 * d)) / d).toInt().coerceIn(6, 120)

    fun interlineadoPct(): Int =
        round((seleccion.firstOrNull { it.tipo == 9 }?.interlineado ?: 1.3f) * 100f).toInt().coerceIn(80, 300)

    fun interletradoPct(): Int =
        round((seleccion.firstOrNull { it.tipo == 9 }?.interletrado ?: 0f) * 100f).toInt().coerceIn(-10, 50)

    fun colorSeleccion(): Int = seleccion.firstOrNull()?.color ?: Ajustes.color

    // Se llama al empezar a cambiar tamaño o giro: guarda el punto de partida
    fun iniciarCambio() {
        if (seleccion.isEmpty()) return
        registrar()
        copiarSeleccion()
        bases = seleccion.map { t -> Base(t.puntos.map { PointF(it.x, it.y) }, t.ancho, t.angulo, escalaDe(t)) }
        val r = limitesTablero()
        centroX = r.centerX()
        centroY = r.centerY()
    }

    // Escala y gira desde el centro de la selección, partiendo de lo guardado en iniciarCambio
    private fun transformar(factor: (Base) -> Float, giro: (Base) -> Float) {
        for (i in seleccion.indices) {
            val t = seleccion[i]
            val base = bases.getOrNull(i) ?: continue
            val f = factor(base)
            val g = giro(base)
            val rad = Math.toRadians(g.toDouble())
            val c = cos(rad).toFloat()
            val s = sin(rad).toFloat()
            for (j in t.puntos.indices) {
                val b = base.puntos[j]
                val dx = (b.x - centroX) * f
                val dy = (b.y - centroY) * f
                t.puntos[j].set(centroX + dx * c - dy * s, centroY + dx * s + dy * c)
            }
            t.angulo = normalizar(base.angulo + g)
            if (t.tipo == 9) {
                t.ancho = base.ancho * f
                reajustarTexto(t)
            } else {
                t.escalaAcum = base.esc * f
                if (!Ajustes.grosorFijo) t.ancho = base.ancho * f
            }
        }
        invalidate()
    }

    fun escalarSeleccion(porcentaje: Int) = transformar({ b -> (porcentaje / 100f) / b.esc }, { 0f })

    fun rotarSeleccion(grados: Int) = transformar({ 1f }, { b -> grados - b.angulo })

    private fun cambiarTextos(cambio: (Trazo) -> Unit) {
        for (t in seleccion) {
            if (t.tipo == 9) {
                cambio(t)
                reajustarTexto(t)
            }
        }
        invalidate()
    }

    fun tamanoTexto(pt: Int) = cambiarTextos { it.ancho = pt * d }
    fun ajustarInterlineado(pct: Int) = cambiarTextos { it.interlineado = pct / 100f }
    fun ajustarInterletrado(pct: Int) = cambiarTextos { it.interletrado = pct / 100f }

    fun cambiarEstilo(bit: Int) {
        val textos = seleccion.filter { it.tipo == 9 }
        if (textos.isEmpty()) return
        val activar = (textos[0].estilo and bit) == 0
        registrar()
        copiarSeleccion()
        cambiarTextos { it.estilo = if (activar) it.estilo or bit else it.estilo and bit.inv() }
        guardar()
    }

    // Cambia el color de lo seleccionado. Los cambios seguidos cuentan como un solo paso de deshacer
    fun colorearSeleccion(c: Int) {
        if (seleccion.isEmpty()) return
        val ahora = System.currentTimeMillis()
        if (ahora - ultimoColor > 800) {
            registrar()
            copiarSeleccion()
        }
        ultimoColor = ahora
        for (t in seleccion) t.color = c
        manejador.removeCallbacks(guardarLuego)
        manejador.postDelayed(guardarLuego, 400)
        invalidate()
    }

    fun terminarCambio() {
        guardar()
        invalidate()
    }

    // ---------- Figuras perfectas ----------

    private fun programarFigura() {
        manejador.removeCallbacks(alMantener)
        if (!Ajustes.regla && Ajustes.herramienta != 3) manejador.postDelayed(alMantener, 650)
    }

    private fun intentarFigura() {
        if (!dibujando || congelado) return
        val actual = trazos.lastOrNull() ?: return
        val figura = Figuras.reconocer(actual.puntos, 40 * d / escala) ?: return
        crudo = actual.puntos.map { PointF(it.x, it.y) }
        actual.puntos.clear()
        actual.puntos.addAll(figura)
        congelado = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        invalidate()
    }

    // Inserta una figura de la galería en el centro de la pantalla, ya seleccionada
    fun insertarFigura(id: Int) {
        val lineas = Figuras.catalogo(id)
        if (lineas.isEmpty()) return
        val mitad = 90 * d / escala
        val cx = px(width / 2f).coerceIn(0f, pagW)
        val cy = py(height / 2f).coerceIn(0f, pagH)
        registrar()
        seleccion.clear()
        val alfa = Ajustes.alfa[0] * 255 / 100
        val ancho = if (Ajustes.grosorFijo) Ajustes.ancho[0] else Ajustes.ancho[0] / escala
        for (linea in lineas) {
            val puntos = linea.map { PointF(cx + it.x * mitad, cy + it.y * mitad) }.toMutableList()
            val t = Trazo(0, Ajustes.color, ancho, alfa, puntos)
            trazos.add(t)
            seleccion.add(t)
        }
        alCambiarSeleccion?.invoke()
        guardar()
        invalidate()
    }

    // ---------- Borrador ----------

    private fun radio() = Ajustes.radioBorrador * d / escala

    private fun borrarEn(x: Float, y: Float) {
        val antes = trazos.toList()
        val nuevos = mutableListOf<Trazo>()
        var cambio = false
        for (t in antes) {
            if (!toca(t, x, y)) {
                nuevos.add(t)
                continue
            }
            if (t.tipo == 9 && Ajustes.modoPixel) {
                // En el texto, el borrador quita letra por letra
                val n = cortarTexto(t, x, y)
                if (n == null) {
                    cambio = true
                } else if (n.texto != t.texto) {
                    cambio = true
                    nuevos.add(n)
                } else {
                    nuevos.add(t)
                }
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

    // Quita las letras que toca el borrador (deja un espacio para que el resto no se mueva mucho)
    private fun cortarTexto(t: Trazo, x: Float, y: Float): Trazo? {
        val a = t.puntos[0]
        val rr = Math.toRadians(-t.angulo.toDouble())
        val c = cos(rr).toFloat()
        val s = sin(rr).toFloat()
        val dx = x - a.x
        val dy = y - a.y
        val lx = dx * c - dy * s
        val ly = dx * s + dy * c
        aplicarEstilo(t)
        val altoLinea = t.ancho * t.interlineado
        val rad = radio()
        val lineas = lineasDe(t)
        val sb = StringBuilder()
        for ((i, l) in lineas.withIndex()) {
            val base = i * altoLinea
            for (j in l.indices) {
                val x0 = textoPaint.measureText(l, 0, j)
                val x1 = textoPaint.measureText(l, 0, j + 1)
                val qx = lx.coerceIn(x0, x1)
                val qy = ly.coerceIn(base - 0.8f * t.ancho, base + 0.25f * t.ancho)
                sb.append(if (l[j] != ' ' && hypot(lx - qx, ly - qy) < rad) ' ' else l[j])
            }
            if (i < lineas.size - 1) sb.append('\n')
        }
        val nuevo = sb.toString()
        if (nuevo.isBlank()) return null
        val copia = t.copia()
        copia.texto = nuevo
        reajustarTexto(copia)
        return copia
    }

    private fun cortar(t: Trazo, x: Float, y: Float): List<Trazo> {
        val limite = radio() + anchoTab(t) / 2
        val piezas = mutableListOf<Trazo>()
        var actual = mutableListOf<PointF>()
        for (p in densificar(t.puntos)) {
            if (hypot(p.x - x, p.y - y) < limite) {
                if (actual.isNotEmpty()) {
                    piezas.add(t.copia(actual))
                    actual = mutableListOf()
                }
            } else {
                actual.add(p)
            }
        }
        if (actual.isNotEmpty()) piezas.add(t.copia(actual))
        return piezas
    }

    private fun densificar(puntos: List<PointF>): List<PointF> {
        val resultado = mutableListOf<PointF>()
        val separacion = 4f / escala
        for (i in puntos.indices) {
            resultado.add(puntos[i])
            if (i < puntos.size - 1) {
                val a = puntos[i]
                val b = puntos[i + 1]
                val pasos = (hypot(b.x - a.x, b.y - a.y) / separacion).toInt() + 1
                for (k in 1 until pasos) {
                    val f = k / pasos.toFloat()
                    resultado.add(PointF(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f))
                }
            }
        }
        return resultado
    }

    private fun toca(t: Trazo, x: Float, y: Float, rad: Float = radio()): Boolean {
        if (t.tipo == 9) {
            val a = t.puntos[0]
            val r = Math.toRadians(-t.angulo.toDouble())
            val c = cos(r).toFloat()
            val s = sin(r).toFloat()
            val dx = x - a.x
            val dy = y - a.y
            val lx = dx * c - dy * s
            val ly = dx * s + dy * c
            val anchoCaja = hypot(t.puntos[1].x - a.x, t.puntos[1].y - a.y)
            val abajo = hypot(t.puntos[3].x - a.x, t.puntos[3].y - a.y)
            val caja = RectF(0f, -t.ancho, anchoCaja, abajo)
            caja.inset(-rad, -rad)
            return caja.contains(lx, ly)
        }
        val limite = rad + anchoTab(t) / 2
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
        if (trazos.isEmpty() && papel == 0 && !paginaModificada) {
            archivo.delete()
            return
        }
        val cabecera = "#P|$papel\n" +
            "#V|$escala|$despX|$despY|${if (width > height) 1 else 0}\n" +
            (if (pagW > 0f) "#S|$pagW|$pagH\n" else "")
        archivo.writeText(cabecera + trazos.joinToString("\n") { t ->
            val base = "${t.tipo}|${t.color}|${t.ancho}|${t.alfa}|" + t.puntos.joinToString(";") { "${it.x},${it.y}" }
            val cuerpo = if (t.tipo == 9) {
                base + "|" + escapar(t.texto ?: "") + "|" + t.estilo + "|" + t.interlineado + "|" + t.interletrado
            } else {
                base
            }
            cuerpo + "|#A|" + t.escalaAcum + "|" + t.angulo
        })
    }
}
