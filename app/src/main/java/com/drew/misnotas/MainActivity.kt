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

        val pantalla = columna()
        pantalla.addView(arriba)
        pantalla.addView(lienzo, LinearLayout.LayoutParams(-1, 0, 1f))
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

class Lienzo(context: Context, private val archivo: File) : View(context) {
    private val trazos = mutableListOf<MutableList<PointF>>()
    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    init {
        setBackgroundColor(Color.WHITE)
        if (archivo.exists()) {
            for (linea in archivo.readLines()) {
                trazos.add(linea.split(";").map {
                    val (x, y) = it.split(",")
                    PointF(x.toFloat(), y.toFloat())
                }.toMutableList())
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        for (trazo in trazos) {
            val camino = Path()
            camino.moveTo(trazo[0].x, trazo[0].y)
            for (p in trazo) camino.lineTo(p.x + 0.1f, p.y)
            canvas.drawPath(camino, pincel)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> trazos.add(mutableListOf(PointF(e.x, e.y)))
            MotionEvent.ACTION_MOVE -> trazos.lastOrNull()?.add(PointF(e.x, e.y))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> guardar()
        }
        invalidate()
        return true
    }

    fun deshacer() {
        trazos.removeLastOrNull()
        guardar()
        invalidate()
    }

    fun borrar() {
        trazos.clear()
        guardar()
        invalidate()
    }

    private fun guardar() {
        if (trazos.isEmpty()) {
            archivo.delete()
        } else {
            archivo.writeText(trazos.joinToString("\n") { trazo ->
                trazo.joinToString(";") { "${it.x},${it.y}" }
            })
        }
    }
}
