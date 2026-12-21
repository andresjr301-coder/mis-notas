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

        // Barra de herramientas
        val nombres = listOf("Lápiz", "Marcador", "Borrador")
        val etiquetas = nombres.map { texto(it, 16f, Color.GRAY) }
        val colores = listOf(
            Color.BLACK, Color.rgb(0, 122, 255), Color.rgb(255, 59, 48),
            Color.rgb(52, 199, 89), Color.rgb(255, 204, 0)
        )
        val circulos = colores.map { View(this) }

        fun resaltar() {
            etiquetas.forEachIndexed { i, t ->
                val activa = i == lienzo.herramienta
                t.setTextColor(if (activa) amarillo else Color.GRAY)
                t.typeface = if (activa) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            circulos.forEachIndexed { i, c ->
                c.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(colores[i])
                    if (colores[i] == lienzo.color) setStroke(dp(3), Color.LTGRAY)
                }
            }
        }

        val herramientas = fila()
        herramientas.gravity = Gravity.CENTER
        etiquetas.forEachIndexed { i, t ->
            t.setPadding(dp(14), dp(10), dp(14), dp(10))
            t.setOnClickListener { lienzo.herramienta = i; resaltar() }
            herramientas.addView(t)
        }
        val paleta = fila()
        paleta.gravity = Gravity.CENTER
        circulos.forEachIndexed { i, c ->
            c.setOnClickListener {
                lienzo.color = colores[i]
                if (lienzo.herramienta == 2) lienzo.herramienta = 0
                resaltar()
            }
            val medidas = LinearLayout.LayoutParams(dp(30), dp(30))
            medidas.setMargins(dp(8), dp(4), dp(8), dp(8))
            paleta.addView(c, medidas)
        }
        resaltar()

        val pantalla = columna()
        pantalla.addView(arriba)
        pantalla.addView(lienzo, LinearLayout.LayoutParams(-1, 0, 1f))
        pantalla.addView(herramientas)
        pantalla.addView(paleta)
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

class Trazo(val color: Int, val ancho: Float, val alfa: Int, val puntos: MutableList<PointF>)

class Lienzo(context: Context, private val archivo: File) : View(context) {
    var herramienta = 0 // 0 = lápiz, 1 = marcador, 2 = borrador
    var color = Color.BLACK

    private val trazos = mutableListOf<Trazo>()
    private val historial = mutableListOf<List<Trazo>>()
    private var yaGuardadoBorrado = false
    private val radioBorrador = 20 * context.resources.displayMetrics.density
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
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                yaGuardadoBorrado = false
                if (herramienta == 2) {
                    borrarEn(e.x, e.y)
                } else {
                    historial.add(trazos.toList())
                    val ancho = if (herramienta == 1) 30f else 6f
                    val alfa = if (herramienta == 1) 90 else 255
                    trazos.add(Trazo(color, ancho, alfa, mutableListOf(PointF(e.x, e.y))))
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (herramienta == 2) {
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

    private fun borrarEn(x: Float, y: Float) {
        val antes = trazos.toList()
        trazos.removeAll { toca(it, x, y) }
        if (trazos.size != antes.size && !yaGuardadoBorrado) {
            historial.add(antes)
            yaGuardadoBorrado = true
        }
    }

    private fun toca(t: Trazo, x: Float, y: Float): Boolean {
        val radio = radioBorrador + t.ancho / 2
        val p = t.puntos
        if (p.size == 1) return hypot(x - p[0].x, y - p[0].y) < radio
        for (i in 1 until p.size) {
            if (distancia(x, y, p[i - 1], p[i]) < radio) return true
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
