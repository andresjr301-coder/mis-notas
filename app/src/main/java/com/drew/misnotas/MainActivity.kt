package com.drew.misnotas

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.*
import android.widget.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot

// Ajustes de las herramientas (se mantienen mientras la app está abierta)
object Ajustes {
    var herramienta = 0 // 0 = lápiz, 1 = marcador, 2 = borrador
    var color = Color.BLACK
    val ancho = floatArrayOf(6f, 30f)
    val alfa = intArrayOf(100, 35) // porcentaje de opacidad
    var radioBorrador = 20f
    var modoPixel = true
}

class MainActivity : Activity() {
    private val fondo = Color.rgb(242, 242, 247)
    private val amarillo = Color.rgb(224, 165, 0)
    private var abierta: File? = null
    private val carpeta by lazy { File(filesDir, "notas").apply { mkdirs() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = fondo
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val nombre = savedInstanceState?.getString("nota")
        if (nombre != null) abrir(File(carpeta, nombre)) else lista()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("nota", abierta?.name)
    }

    override fun onBackPressed() {
        if (abierta != null) lista() else super.onBackPressed()
    }

    // Pantalla 1: la lista de notas
    private fun lista() {
        abierta = null
        val notas = carpeta.listFiles().orEmpty().sortedByDescending { it.lastModified() }
        val pantalla = columna()
        pantalla.addView(texto("Notas", 34f).apply { typeface = Typeface.DEFAULT_BOLD })

        val tarjetas = columna()
        val formato = SimpleDateFormat("d MMM yyyy, h:mm a", Locale("es"))
        for (nota in notas) {
            val tarjeta = columna()
            tarjeta.setPadding(dp(16), dp(12), dp(16), dp(12))
            tarjeta.background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(12).toFloat()
            }
            tarjeta.addView(texto("Nota dibujada", 17f))
            tarjeta.addView(texto(formato.format(Date(nota.lastModified())), 14f, Color.GRAY))
            tarjeta.setOnClickListener { abrir(nota) }
            tarjeta.setOnLongClickListener {
                confirmar("¿Eliminar esta nota?") { nota.delete(); lista() }
                true
            }
            val medidas = LinearLayout.LayoutParams(-1, -2)
            medidas.topMargin = dp(8)
            tarjetas.addView(tarjeta, medidas)
        }
        val desplazable = ScrollView(this)
        desplazable.addView(tarjetas)
        pantalla.addView(desplazable, LinearLayout.LayoutParams(-1, 0, 1f))

        val abajo = fila()
        abajo.addView(texto("${notas.size} notas", 13f, Color.GRAY), LinearLayout.LayoutParams(0, -2, 1f))
        abajo.addView(boton("✎ Nueva") {
            abrir(File(carpeta, "${System.currentTimeMillis()}.txt"))
        })
        pantalla.addView(abajo)
        mostrar(pantalla)
    }

    // Pantalla 2: una nota abierta
    private fun abrir(nota: File) {
        abierta = nota
        val lienzo = Lienzo(this, nota)
        val arriba = fila()
        arriba.addView(boton("‹ Notas") { lista() }, LinearLayout.LayoutParams(0, -2, 1f))
        arriba.addView(boton("Deshacer") { lienzo.deshacer() })
        arriba.addView(boton("Borrar") { confirmar("¿Borrar todo el dibujo?") { lienzo.borrar() } })

        val paleta = listOf(
            Color.BLACK, Color.rgb(128, 128, 128), Color.rgb(255, 59, 48),
            Color.rgb(255, 149, 0), Color.rgb(255, 204, 0), Color.rgb(52, 199, 89),
            Color.rgb(0, 199, 190), Color.rgb(0, 122, 255), Color.rgb(88, 86, 214),
            Color.rgb(175, 82, 222), Color.rgb(255, 45, 85), Color.rgb(162, 132, 94)
        )
        val panel = columna()
        panel.visibility = View.GONE
        panel.setPadding(dp(12), dp(8), dp(12), dp(8))
        panel.background = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(14).toFloat()
        }
        val muestra = Muestra(this)
        val punto = View(this)
        val circulos = mutableListOf<View>()
        val etiquetas = listOf("Lápiz", "Marcador", "Borrador").map { texto(it, 16f, Color.GRAY) }
        var panelAbierto = false

        fun actualizarPunto() {
            punto.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Ajustes.color)
                setStroke(dp(2), Color.LTGRAY)
            }
            punto.visibility = if (Ajustes.herramienta == 2) View.INVISIBLE else View.VISIBLE
        }

        fun pintarCirculos() {
            circulos.forEachIndexed { i, v ->
                v.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(paleta[i])
                    if (paleta[i] == Ajustes.color) setStroke(dp(3), Color.LTGRAY)
                }
            }
        }

        fun deslizador(titulo: String, minimo: Int, tope: Int, valor: Int, cambio: (Int) -> Unit): LinearLayout {
            val barra = SeekBar(this)
            barra.max = tope - minimo
            barra.progress = valor - minimo
            barra.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, deUsuario: Boolean) { cambio(p + minimo) }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            val linea = fila()
            linea.addView(texto(titulo, 14f, Color.GRAY), LinearLayout.LayoutParams(dp(80), -2))
            linea.addView(barra, LinearLayout.LayoutParams(0, -2, 1f))
            return linea
        }

        fun llenarPanel() {
            panel.removeAllViews()
            circulos.clear()
            val h = Ajustes.herramienta
            if (h == 2) {
                val modos = fila()
                modos.gravity = Gravity.CENTER
                listOf("Píxeles" to true, "Trazos" to false).forEach { (nombre, esPixel) ->
                    val activo = Ajustes.modoPixel == esPixel
                    val t = texto(nombre, 16f, if (activo) amarillo else Color.GRAY)
                    t.typeface = if (activo) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    t.setPadding(dp(16), dp(10), dp(16), dp(10))
                    t.setOnClickListener { Ajustes.modoPixel = esPixel; llenarPanel() }
                    modos.addView(t)
                }
                panel.addView(modos)
                panel.addView(deslizador("Tamaño", 5, 60, Ajustes.radioBorrador.toInt()) {
                    Ajustes.radioBorrador = it.toFloat()
                })
                return
            }

            panel.addView(muestra, LinearLayout.LayoutParams(-1, dp(48)))
            for (inicio in listOf(0, 6)) {
                val renglon = fila()
                renglon.gravity = Gravity.CENTER
                for (i in inicio until inicio + 6) {
                    val c = View(this)
                    circulos.add(c)
                    c.setOnClickListener {
                        Ajustes.color = paleta[i]
                        pintarCirculos()
                        actualizarPunto()
                        muestra.invalidate()
                    }
                    val medidas = LinearLayout.LayoutParams(dp(32), dp(32))
                    medidas.setMargins(dp(6), dp(4), dp(6), dp(4))
                    renglon.addView(c, medidas)
                }
                panel.addView(renglon)
            }
            pintarCirculos()

            val hsv = FloatArray(3)
            Color.colorToHSV(Ajustes.color, hsv)
            var tono = hsv[0].toInt()
            var claridad = if (hsv[2] < 1f) (hsv[2] * 50).toInt() else (50 + (1 - hsv[1]) * 50).toInt()
            fun calcularColor() {
                val hsvNuevo = if (claridad < 50) {
                    floatArrayOf(tono.toFloat(), 1f, claridad / 50f)
                } else {
                    floatArrayOf(tono.toFloat(), 1f - (claridad - 50) / 50f, 1f)
                }
                Ajustes.color = Color.HSVToColor(hsvNuevo)
                pintarCirculos()
                actualizarPunto()
                muestra.invalidate()
            }
            panel.addView(deslizador("Tono", 0, 360, tono) { tono = it; calcularColor() })
            panel.addView(deslizador("Claridad", 0, 100, claridad) { claridad = it; calcularColor() })

            val minA = if (h == 0) 2 else 10
            val maxA = if (h == 0) 40 else 90
            panel.addView(deslizador("Grosor", minA, maxA, Ajustes.ancho[h].toInt().coerceIn(minA, maxA)) {
                Ajustes.ancho[h] = it.toFloat()
                muestra.invalidate()
            })
            panel.addView(deslizador("Opacidad", 10, 100, Ajustes.alfa[h]) {
                Ajustes.alfa[h] = it
                muestra.invalidate()
            })
        }

        fun refrescar() {
            etiquetas.forEachIndexed { i, t ->
                val activa = i == Ajustes.herramienta
                t.setTextColor(if (activa) amarillo else Color.GRAY)
                t.typeface = if (activa) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            actualizarPunto()
            llenarPanel()
            panel.visibility = if (panelAbierto) View.VISIBLE else View.GONE
        }

        val herramientas = fila()
        herramientas.gravity = Gravity.CENTER
        etiquetas.forEachIndexed { i, t ->
            t.setPadding(dp(14), dp(10), dp(14), dp(10))
            t.setOnClickListener {
                if (Ajustes.herramienta == i) {
                    panelAbierto = !panelAbierto
                } else {
                    Ajustes.herramienta = i
                    panelAbierto = true
                }
                refrescar()
            }
            herramientas.addView(t)
        }
        punto.setOnClickListener {
            if (Ajustes.herramienta != 2) {
                panelAbierto = !panelAbierto
                refrescar()
            }
        }
        val medidasPunto = LinearLayout.LayoutParams(dp(26), dp(26))
        medidasPunto.leftMargin = dp(10)
        herramientas.addView(punto, medidasPunto)

        lienzo.alEmpezar = {
            if (panelAbierto) {
                panelAbierto = false
                refrescar()
            }
        }
        refrescar()

        val pantalla = columna()
        pantalla.addView(arriba)
        pantalla.addView(lienzo, LinearLayout.LayoutParams(-1, 0, 1f))
        val medidasPanel = LinearLayout.LayoutParams(-1, -2)
        medidasPanel.topMargin = dp(6)
        pantalla.addView(panel, medidasPanel)
        pantalla.addView(herramientas)
        mostrar(pantalla)
    }

    // Piezas reutilizables
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun columna() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun fila() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }

    private fun texto(t: String, tam: Float, c: Int = Color.BLACK) = TextView(this).apply {
        text = t
        textSize = tam
        setTextColor(c)
    }

    private fun boton(t: String, accion: () -> Unit) = texto(t, 17f, amarillo).apply {
        setPadding(dp(10), dp(12), dp(10), dp(12))
        setOnClickListener { accion() }
    }

    private fun confirmar(pregunta: String, accion: () -> Unit) {
        AlertDialog.Builder(this)
            .setMessage(pregunta)
            .setPositiveButton("Sí") { _, _ -> accion() }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun mostrar(contenido: LinearLayout) {
        contenido.setPadding(dp(16), dp(8), dp(16), dp(8))
        val marco = FrameLayout(this)
        marco.fitsSystemWindows = true
        marco.setBackgroundColor(fondo)
        marco.addView(contenido)
        setContentView(marco)
    }
}

// Vista previa del trazo en el panel
class Muestra(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        val h = Ajustes.herramienta
        if (h == 2) return
        p.color = Ajustes.color
        p.alpha = Ajustes.alfa[h] * 255 / 100
        p.strokeWidth = Ajustes.ancho[h]
        canvas.drawLine(width * 0.1f, height / 2f, width * 0.9f, height / 2f, p)
    }
}

class Trazo(val color: Int, val ancho: Float, val alfa: Int, val puntos: MutableList<PointF>)

class Lienzo(context: Context, private val archivo: File) : View(context) {
    var alEmpezar: (() -> Unit)? = null

    private val trazos = mutableListOf<Trazo>()
    private val historial = mutableListOf<List<Trazo>>()
    private var yaGuardadoBorrado = false
    private val densidad = context.resources.displayMetrics.density
    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    init {
        setBackgroundColor(Color.WHITE)
        if (archivo.exists()) {
            for (linea in archivo.readLines()) {
                val partes = linea.split("|")
                val coordenadas = if (partes.size == 4) partes[3] else linea
                val puntos = coordenadas.split(";").map {
                    val (x, y) = it.split(",")
                    PointF(x.toFloat(), y.toFloat())
                }.toMutableList()
                if (partes.size == 4) {
                    trazos.add(Trazo(partes[0].toInt(), partes[1].toFloat(), partes[2].toInt(), puntos))
                } else {
                    trazos.add(Trazo(Color.BLACK, 6f, 255, puntos))
                }
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        for (t in trazos) {
            val camino = Path()
            camino.moveTo(t.puntos[0].x, t.puntos[0].y)
            for (p in t.puntos) camino.lineTo(p.x + 0.1f, p.y)
            pincel.color = t.color
            pincel.alpha = t.alfa
            pincel.strokeWidth = t.ancho
            canvas.drawPath(camino, pincel)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val h = Ajustes.herramienta
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                alEmpezar?.invoke()
                yaGuardadoBorrado = false
                if (h == 2) {
                    borrarEn(e.x, e.y)
                } else {
                    historial.add(trazos.toList())
                    val alfa = Ajustes.alfa[h] * 255 / 100
                    trazos.add(Trazo(Ajustes.color, Ajustes.ancho[h], alfa, mutableListOf(PointF(e.x, e.y))))
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (h == 2) {
                    for (i in 0 until e.historySize) borrarEn(e.getHistoricalX(i), e.getHistoricalY(i))
                    borrarEn(e.x, e.y)
                } else {
                    val actual = trazos.lastOrNull()
                    for (i in 0 until e.historySize) {
                        actual?.puntos?.add(PointF(e.getHistoricalX(i), e.getHistoricalY(i)))
                    }
                    actual?.puntos?.add(PointF(e.x, e.y))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> guardar()
        }
        invalidate()
        return true
    }

    private fun radio() = Ajustes.radioBorrador * densidad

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
                yaGuardadoBorrado = true
            }
        }
    }

    // Borrado por píxeles: quita los puntos cercanos y parte el trazo en pedazos
    private fun cortar(t: Trazo, x: Float, y: Float): List<Trazo> {
        val limite = radio() + t.ancho / 2
        val piezas = mutableListOf<Trazo>()
        var actual = mutableListOf<PointF>()
        for (p in densificar(t.puntos)) {
            if (hypot(p.x - x, p.y - y) < limite) {
                if (actual.isNotEmpty()) {
                    piezas.add(Trazo(t.color, t.ancho, t.alfa, actual))
                    actual = mutableListOf()
                }
            } else {
                actual.add(p)
            }
        }
        if (actual.isNotEmpty()) piezas.add(Trazo(t.color, t.ancho, t.alfa, actual))
        return piezas
    }

    // Agrega puntos intermedios para que el borrador no se salte partes del trazo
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

    fun deshacer() {
        if (historial.isEmpty()) return
        val anterior = historial.removeAt(historial.size - 1)
        trazos.clear()
        trazos.addAll(anterior)
        guardar()
        invalidate()
    }

    fun borrar() {
        historial.add(trazos.toList())
        trazos.clear()
        guardar()
        invalidate()
    }

    private fun guardar() {
        if (trazos.isEmpty()) {
            archivo.delete()
        } else {
            archivo.writeText(trazos.joinToString("\n") { t ->
                "${t.color}|${t.ancho}|${t.alfa}|" + t.puntos.joinToString(";") { "${it.x},${it.y}" }
            })
        }
    }
}
