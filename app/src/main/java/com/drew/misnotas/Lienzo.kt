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
    var papelSeAmplia = true  // true: la hoja y el dibujo se amplían con el zoom
    var grosorFijo = true     // true: el grosor del trazo no cambia con el zoom
    var gestosSobreSeleccion = true // true: dos dedos sobre la selección la cambian de tamaño o la giran
}

// tipo 0 pluma, 1 marcador, 2 lápiz, 9 texto digital
class Trazo(
    val tipo: Int,
    var color: Int,
    var ancho: Float,
    val alfa: Int,
    val puntos: MutableList<PointF>,
    val texto: String? = null,
    var estilo: Int = 0,   // 1 negrita, 2 cursiva, 4 subrayado
    var angulo: Float = 0f // giro del texto, en grados
)

private class Base(val puntos: List<PointF>, val ancho: Float, val angulo: Float)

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
    private var dibujando = false

    // Vista: pantalla = tablero * escala + desplazamiento
    private var escala = 1f
    private var despX = 0f
    private var despY = 0f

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
            val nueva = (escala * g.scaleFactor).coerceIn(0.25f, 8f)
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
                if (linea.startsWith("#V|")) {
                    val v = linea.split("|")
                    escala = v[1].toFloat()
                    despX = v[2].toFloat()
                    despY = v[3].toFloat()
                    continue
                }
                val partes = linea.split("|")
                val coordenadas = when {
                    partes.size >= 6 -> partes[4]
                    partes.size >= 4 -> partes.last()
                    else -> linea
                }
                val puntos = coordenadas.split(";").map {
                    val (x, y) = it.split(",")
                    PointF(x.toFloat(), y.toFloat())
                }.toMutableList()
                val t = when (partes.size) {
                    8 -> Trazo(partes[0].toInt(), partes[1].toInt(), partes[2].toFloat(), partes[3].toInt(), puntos,
                        partes[5], partes[6].toIntOrNull() ?: 0, partes[7].toFloatOrNull() ?: 0f)
                    7 -> Trazo(partes[0].toInt(), partes[1].toInt(), partes[2].toFloat(), partes[3].toInt(), puntos,
                        partes[5], partes[6].toIntOrNull() ?: 0)
                    6 -> Trazo(partes[0].toInt(), partes[1].toInt(), partes[2].toFloat(), partes[3].toInt(), puntos, partes[5])
                    5 -> Trazo(partes[0].toInt(), partes[1].toInt(), partes[2].toFloat(), partes[3].toInt(), puntos)
                    4 -> Trazo(if (partes[1].toFloat() > 20f) 1 else 0, partes[0].toInt(), partes[1].toFloat(), partes[2].toInt(), puntos)
                    else -> Trazo(0, Color.BLACK, 6f, 255, puntos)
                }
                trazos.add(t)
            }
        }
    }

    // ---------- Coordenadas ----------

    private fun px(x: Float) = (x - despX) / escala
    private fun py(y: Float) = (y - despY) / escala
    private fun matriz() = Matrix().apply {
        postScale(escala, escala)
        postTranslate(despX, despY)
    }

    // Grosor en unidades del tablero (el texto usa su propio tamaño)
    private fun anchoTab(t: Trazo) = if (t.tipo == 9 || !Ajustes.grosorFijo) t.ancho else t.ancho / escala

    fun restablecerVista() {
        escala = 1f
        despX = 0f
        despY = 0f
        guardar()
        invalidate()
    }

    // ---------- Dibujo ----------

    override fun onDraw(canvas: Canvas) {
        dibujarPapel(canvas)
        canvas.save()
        canvas.translate(despX, despY)
        canvas.scale(escala, escala)
        for (t in trazos) dibujar(canvas, t)
        canvas.restore()
        lazo?.let {
            val p = Path(it)
            p.transform(matriz())
            canvas.drawPath(p, lazoPaint)
        }
        if (seleccion.isNotEmpty()) canvas.drawRoundRect(cajaPantalla(), 10f, 10f, marco)
    }

    private fun dibujar(canvas: Canvas, t: Trazo) {
        if (t.tipo == 9) {
            aplicarEstilo(t)
            canvas.save()
            canvas.rotate(t.angulo, t.puntos[0].x, t.puntos[0].y)
            canvas.drawText(t.texto ?: "", t.puntos[0].x, t.puntos[0].y, textoPaint)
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

    private fun dibujarPapel(c: Canvas) {
        if (papel == 0) return
        val paso = (if (Ajustes.papelSeAmplia) 28 * d * escala else 28 * d).coerceAtLeast(8 * d)
        val w = width.toFloat()
        val h = height.toFloat()
        val ox = ((despX % paso) + paso) % paso
        val oy = ((despY % paso) + paso) % paso
        if (papel == 3) {
            lineasPapel.style = Paint.Style.FILL
            var y = oy
            while (y < h) {
                var x = ox
                while (x < w) {
                    c.drawCircle(x, y, 1.6f * d, lineasPapel)
                    x += paso
                }
                y += paso
            }
            return
        }
        lineasPapel.style = Paint.Style.STROKE
        var y = oy
        while (y < h) {
            c.drawLine(0f, y, w, y, lineasPapel)
            y += paso
        }
        if (papel == 2) {
            var x = ox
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

    override fun onTouchEvent(e: MotionEvent): Boolean {
        detector.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> multiple = false
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (!multiple) {
                    multiple = true
                    cancelarEnCurso()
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
                        transformar(factorSel, giroSel)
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

        val h = Ajustes.herramienta
        if (h == 4) return tocarLazo(e)
        val x = px(e.x)
        val y = py(e.y)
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
                            if (Ajustes.regla) {
                                val fin = ajustar(actual.puntos[0], x, y)
                                while (actual.puntos.size > 1) actual.puntos.removeAt(actual.puntos.size - 1)
                                actual.puntos.add(fin)
                            } else {
                                for (i in 0 until e.historySize) {
                                    actual.puntos.add(PointF(px(e.getHistoricalX(i)), py(e.getHistoricalY(i))))
                                }
                                actual.puntos.add(PointF(x, y))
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
                    guardar()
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
            if (t.tipo == 9 && t.puntos.size >= 3) {
                incluir(t.puntos[1].x + t.puntos[2].x - t.puntos[0].x, t.puntos[1].y + t.puntos[2].y - t.puntos[0].y)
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
        val nuevas = seleccion.map { t ->
            Trazo(t.tipo, t.color, t.ancho, t.alfa, t.puntos.map { PointF(it.x, it.y) }.toMutableList(), t.texto, t.estilo, t.angulo)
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
        val desplazamiento = 24 * d / escala
        val nuevas = seleccion.map { t ->
            Trazo(t.tipo, t.color, t.ancho, t.alfa,
                t.puntos.map { PointF(it.x + desplazamiento, it.y + desplazamiento) }.toMutableList(),
                t.texto, t.estilo, t.angulo)
        }
        trazos.addAll(nuevas)
        seleccion.clear()
        seleccion.addAll(nuevas)
        alCambiarSeleccion?.invoke()
        guardar()
        invalidate()
    }

    // ---------- Escritura a texto ----------

    fun convertirSeleccionATexto(idioma: String, avisar: (String) -> Unit) {
        val lapices = seleccion.filter { it.tipo in 0..2 }
        if (lapices.isEmpty()) {
            avisar("Primero rodea tu escritura con el lazo")
            return
        }
        avisar("Leyendo tu escritura…")
        val lista = lapices.map { t -> t.puntos.map { PointF(it.x, it.y) } }
        Reconocedor.reconocer(lista, idioma, avisar) { texto, error ->
            if (texto.isNullOrBlank()) {
                avisar(error ?: "No pude leer esa escritura")
            } else {
                colocarTexto(lapices, texto)
            }
        }
    }

    private fun colocarTexto(lapices: List<Trazo>, texto: String) {
        var izq = Float.MAX_VALUE
        var arr = Float.MAX_VALUE
        var aba = -Float.MAX_VALUE
        for (t in lapices) for (p in t.puntos) {
            izq = minOf(izq, p.x)
            arr = minOf(arr, p.y)
            aba = maxOf(aba, p.y)
        }
        val tam = ((aba - arr) * 0.75f).coerceIn(16 * d / escala, 120 * d / escala)
        val limpio = texto.replace("|", "/").replace("\n", " ")
        textoPaint.textSize = tam
        textoPaint.typeface = Typeface.DEFAULT
        textoPaint.isUnderlineText = false
        val largo = textoPaint.measureText(limpio)
        val base = aba - tam * 0.2f
        registrar()
        trazos.removeAll(lapices)
        trazos.add(Trazo(9, lapices[0].color, tam, 255,
            mutableListOf(PointF(izq, base), PointF(izq + largo, base), PointF(izq, base - tam)), limpio))
        seleccion.clear()
        alCambiarSeleccion?.invoke()
        guardar()
        invalidate()
    }

    // ---------- Tamaño, giro, color y estilo de lo seleccionado ----------

    val haySeleccionTexto: Boolean get() = seleccion.any { it.tipo == 9 }

    fun estiloTexto(): Int = seleccion.firstOrNull { it.tipo == 9 }?.estilo ?: 0

    fun tamanoTextoPt(): Int =
        ((seleccion.firstOrNull { it.tipo == 9 }?.ancho ?: (16 * d)) / d).toInt().coerceIn(8, 120)

    fun colorSeleccion(): Int = seleccion.firstOrNull()?.color ?: Ajustes.color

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
    }

    // Recalcula la caja del texto (esquina derecha y esquina superior) según su tamaño y giro
    private fun reajustarTexto(t: Trazo) {
        aplicarEstilo(t)
        val a = t.puntos[0]
        val largo = textoPaint.measureText(t.texto ?: "")
        val r = Math.toRadians(t.angulo.toDouble())
        val c = cos(r).toFloat()
        val s = sin(r).toFloat()
        t.puntos[1].set(a.x + largo * c, a.y + largo * s)
        t.puntos[2].set(a.x + t.ancho * s, a.y - t.ancho * c)
    }

    // Se llama al empezar a cambiar tamaño o giro: guarda el punto de partida
    fun iniciarCambio() {
        if (seleccion.isEmpty()) return
        registrar()
        copiarSeleccion()
        bases = seleccion.map { t -> Base(t.puntos.map { PointF(it.x, it.y) }, t.ancho, t.angulo) }
        val r = limitesTablero()
        centroX = r.centerX()
        centroY = r.centerY()
    }

    // Escala y gira la selección desde su centro, tomando como partida lo guardado en iniciarCambio
    private fun transformar(f: Float, grados: Float) {
        val rad = Math.toRadians(grados.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        for (i in seleccion.indices) {
            val t = seleccion[i]
            val base = bases.getOrNull(i) ?: continue
            for (j in t.puntos.indices) {
                val b = base.puntos[j]
                val dx = (b.x - centroX) * f
                val dy = (b.y - centroY) * f
                t.puntos[j].set(centroX + dx * c - dy * s, centroY + dx * s + dy * c)
            }
            if (t.tipo == 9) {
                t.ancho = base.ancho * f
                t.angulo = base.angulo + grados
            } else if (!Ajustes.grosorFijo) {
                t.ancho = base.ancho * f
            }
        }
        invalidate()
    }

    fun escalarSeleccion(porcentaje: Int) = transformar(porcentaje / 100f, 0f)

    fun rotarSeleccion(grados: Int) = transformar(1f, grados.toFloat())

    fun tamanoTexto(pt: Int) {
        for (t in seleccion) {
            if (t.tipo == 9) {
                t.ancho = pt * d
                reajustarTexto(t)
            }
        }
        invalidate()
    }

    fun cambiarEstilo(bit: Int) {
        val textos = seleccion.filter { it.tipo == 9 }
        if (textos.isEmpty()) return
        val activar = (textos[0].estilo and bit) == 0
        registrar()
        copiarSeleccion()
        for (t in seleccion) {
            if (t.tipo == 9) {
                t.estilo = if (activar) t.estilo or bit else t.estilo and bit.inv()
                reajustarTexto(t)
            }
        }
        guardar()
        invalidate()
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
        val cx = px(width / 2f)
        val cy = py(height / 2f)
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
        if (t.tipo == 9) return emptyList() // el texto se borra completo
        val limite = radio() + anchoTab(t) / 2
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

    private fun toca(t: Trazo, x: Float, y: Float): Boolean {
        if (t.tipo == 9) {
            val a = t.puntos[0]
            val r = Math.toRadians(-t.angulo.toDouble())
            val c = cos(r).toFloat()
            val s = sin(r).toFloat()
            val dx = x - a.x
            val dy = y - a.y
            val lx = a.x + dx * c - dy * s
            val ly = a.y + dx * s + dy * c
            val largo = hypot(t.puntos[1].x - a.x, t.puntos[1].y - a.y)
            val caja = RectF(a.x, a.y - t.ancho, a.x + largo, a.y + t.ancho * 0.25f)
            caja.inset(-radio(), -radio())
            return caja.contains(lx, ly)
        }
        val limite = radio() + anchoTab(t) / 2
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
            archivo.writeText("#P|$papel\n#V|$escala|$despX|$despY\n" + trazos.joinToString("\n") { t ->
                "${t.tipo}|${t.color}|${t.ancho}|${t.alfa}|" +
                    t.puntos.joinToString(";") { "${it.x},${it.y}" } +
                    (if (t.texto != null) "|" + t.texto + "|" + t.estilo + "|" + t.angulo else "")
            })
        }
    }
}
