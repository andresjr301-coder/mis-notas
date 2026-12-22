package com.drew.misnotas

import android.app.Activity
import android.app.AlertDialog
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.*
import android.widget.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.text.InputType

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
        arriba.addView(boton("Papel") {
            AlertDialog.Builder(this)
                .setTitle("Papel")
                .setItems(arrayOf("En blanco", "Con rayas", "Cuadrícula", "Puntos", "Restablecer vista")) { _, i ->
                    if (i == 4) lienzo.restablecerVista() else lienzo.cambiarPapel(i)
                }
                .show()
        })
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
        val iconos = (0..5).map { Icono(this, it) }
        var panelAbierto = false

        fun actualizarPunto() {
            punto.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Ajustes.color)
                setStroke(dp(2), Color.LTGRAY)
            }
            punto.visibility = if (Ajustes.herramienta >= 3) View.INVISIBLE else View.VISIBLE
            iconos.forEach { it.invalidate() }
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

        fun deslizador(
            titulo: String, minimo: Int, tope: Int, valor: Int, unidad: String = "",
            inicio: () -> Unit = {}, fin: () -> Unit = {}, cambio: (Int) -> Unit
        ): LinearLayout {
            val numero = texto("$valor$unidad", 15f, amarillo)
            numero.gravity = Gravity.END
            val barra = SeekBar(this)
            barra.max = tope - minimo
            barra.progress = valor - minimo
            barra.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, deUsuario: Boolean) {
                    numero.text = "${p + minimo}$unidad"
                    cambio(p + minimo)
                }
                override fun onStartTrackingTouch(s: SeekBar?) { inicio() }
                override fun onStopTrackingTouch(s: SeekBar?) { fin() }
            })
            numero.setOnClickListener {
                val campo = EditText(this)
                campo.inputType = InputType.TYPE_CLASS_NUMBER
                campo.setText("${barra.progress + minimo}")
                campo.selectAll()
                AlertDialog.Builder(this)
                    .setTitle("$titulo ($minimo a $tope$unidad)")
                    .setView(campo)
                    .setPositiveButton("Aceptar") { _, _ ->
                        val v = campo.text.toString().toIntOrNull()
                        if (v != null) {
                            inicio()
                            barra.progress = v.coerceIn(minimo, tope) - minimo
                            fin()
                        }
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
            val linea = fila()
            linea.addView(texto(titulo, 14f, Color.GRAY), LinearLayout.LayoutParams(dp(80), -2))
            linea.addView(barra, LinearLayout.LayoutParams(0, -2, 1f))
            linea.addView(numero, LinearLayout.LayoutParams(dp(64), -2))
            return linea
        }

        fun llenarPanel() {
            panel.removeAllViews()
            circulos.clear()
            val h = Ajustes.herramienta

            if (h == 4) { // lazo
                if (lienzo.haySeleccion) {
                    val acciones = fila()
                    acciones.gravity = Gravity.CENTER
                    acciones.addView(boton("Duplicar") { lienzo.duplicarSeleccion() })
                    acciones.addView(boton("Eliminar") { lienzo.eliminarSeleccion() })
                    acciones.addView(boton("A Texto") {
                        AlertDialog.Builder(this)
                            .setTitle("Idioma de la escritura")
                            .setItems(arrayOf("Español", "English")) { _, i ->
                                lienzo.convertirSeleccionATexto(if (i == 0) "es" else "en-US") { mensaje ->
                                    Toast.makeText(this, mensaje, Toast.LENGTH_SHORT).show()
                                }
                            }
                            .show()
                    })
                    panel.addView(acciones)

                    panel.addView(deslizador("Tamaño", 25, 300, 100, "%",
                        inicio = { lienzo.iniciarCambio() },
                        fin = {
                            lienzo.terminarCambio()
                            panel.post { llenarPanel() }
                        }
                    ) { lienzo.escalarSeleccion(it) })

                    if (lienzo.haySeleccionTexto) {
                        val estilos = fila()
                        estilos.gravity = Gravity.CENTER
                        val actual = lienzo.estiloTexto()
                        listOf("Negrita" to 1, "Cursiva" to 2, "Subrayado" to 4).forEach { (nombre, bit) ->
                            val activo = (actual and bit) != 0
                            val t = texto(nombre, 16f, if (activo) amarillo else Color.GRAY)
                            t.typeface = when (bit) {
                                1 -> Typeface.DEFAULT_BOLD
                                2 -> Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                                else -> Typeface.DEFAULT
                            }
                            if (bit == 4) t.paintFlags = t.paintFlags or Paint.UNDERLINE_TEXT_FLAG
                            t.setPadding(dp(12), dp(10), dp(12), dp(10))
                            t.setOnClickListener {
                                lienzo.cambiarEstilo(bit)
                                llenarPanel()
                            }
                            estilos.addView(t)
                        }
                        panel.addView(estilos)
                        panel.addView(deslizador("Letra", 8, 120, lienzo.tamanoTextoPt(), " pt",
                            inicio = { lienzo.iniciarCambio() },
                            fin = { lienzo.terminarCambio() }
                        ) { lienzo.tamanoTexto(it) })
                    }
                } else {
                    panel.addView(texto("Dibuja un círculo alrededor de lo que quieras mover", 14f, Color.GRAY))
                }
                return
            }
            if (h == 3) { // borrador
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

            // pluma, marcador y lápiz
            panel.addView(muestra, LinearLayout.LayoutParams(-1, dp(44)))
            val pestanas = fila()
            pestanas.gravity = Gravity.CENTER
            listOf("Cuadrícula", "Espectro", "Deslizadores").forEachIndexed { i, nombre ->
                val activa = Ajustes.vistaColor == i
                val t = texto(nombre, 14f, if (activa) amarillo else Color.GRAY)
                t.typeface = if (activa) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                t.setPadding(dp(10), dp(8), dp(10), dp(8))
                t.setOnClickListener { Ajustes.vistaColor = i; llenarPanel() }
                pestanas.addView(t)
            }
            panel.addView(pestanas)

            when (Ajustes.vistaColor) {
                0 -> {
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
                }
                1 -> {
                    val espectro = Espectro(this) { c ->
                        Ajustes.color = c
                        actualizarPunto()
                        muestra.invalidate()
                    }
                    val medidas = LinearLayout.LayoutParams(-1, dp(110))
                    medidas.topMargin = dp(4)
                    panel.addView(espectro, medidas)
                }
                else -> {
                    val hsv = FloatArray(3)
                    Color.colorToHSV(Ajustes.color, hsv)
                    var tono = hsv[0].toInt()
                    var claridad = if (hsv[2] < 1f) (hsv[2] * 50).toInt() else (50 + (1 - hsv[1]) * 50).toInt()
                    fun calcularColor() {
                        val nuevo = if (claridad < 50) {
                            floatArrayOf(tono.toFloat(), 1f, claridad / 50f)
                        } else {
                            floatArrayOf(tono.toFloat(), 1f - (claridad - 50) / 50f, 1f)
                        }
                        Ajustes.color = Color.HSVToColor(nuevo)
                        actualizarPunto()
                        muestra.invalidate()
                    }
                    panel.addView(deslizador("Tono", 0, 360, tono) { tono = it; calcularColor() })
                    panel.addView(deslizador("Claridad", 0, 100, claridad) { claridad = it; calcularColor() })
                }
            }

            val minA = if (h == 1) 10 else 1
            val maxA = if (h == 1) 90 else 24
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
            iconos.forEachIndexed { i, ic ->
                val activo = if (i == 5) Ajustes.regla else Ajustes.herramienta == i
                ic.translationY = if (activo) dp(2).toFloat() else dp(18).toFloat()
            }
            actualizarPunto()
            llenarPanel()
            panel.visibility = if (panelAbierto) View.VISIBLE else View.GONE
        }

        // Barra flotante
        val pildora = fila()
        pildora.setPadding(dp(12), 0, dp(12), 0)
        pildora.background = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(32).toFloat()
            setStroke(dp(1), Color.rgb(220, 220, 228))
        }
        val deshacerV = texto("↩\uFE0E", 24f, Color.DKGRAY)
        val rehacerV = texto("↪\uFE0E", 24f, Color.DKGRAY)
        for (v in listOf(deshacerV, rehacerV)) {
            v.gravity = Gravity.CENTER
            pildora.addView(v, LinearLayout.LayoutParams(dp(36), -1))
        }
        deshacerV.setOnClickListener { lienzo.deshacer() }
        rehacerV.setOnClickListener { lienzo.rehacer() }

        iconos.forEachIndexed { i, ic ->
            ic.setOnClickListener {
                if (i == 5) {
                    Ajustes.regla = !Ajustes.regla
                } else if (Ajustes.herramienta == i) {
                    if (i != 4) panelAbierto = !panelAbierto
                } else {
                    Ajustes.herramienta = i
                    lienzo.limpiarSeleccion()
                    panelAbierto = true
                }
                refrescar()
            }
            val medidas = LinearLayout.LayoutParams(dp(32), dp(64))
            medidas.leftMargin = dp(2)
            pildora.addView(ic, medidas)
        }
        punto.setOnClickListener {
            if (Ajustes.herramienta <= 2) {
                panelAbierto = !panelAbierto
                refrescar()
            }
        }
        val medidasPunto = LinearLayout.LayoutParams(dp(28), dp(28))
        medidasPunto.leftMargin = dp(12)
        pildora.addView(punto, medidasPunto)

        val barra = HorizontalScrollView(this)
        barra.isHorizontalScrollBarEnabled = false
        barra.isFillViewport = true
        barra.addView(pildora, FrameLayout.LayoutParams(-2, dp(64), Gravity.CENTER_HORIZONTAL))

        lienzo.alEmpezar = {
            if (panelAbierto && Ajustes.herramienta != 4) {
                panelAbierto = false
                refrescar()
            }
        }
        lienzo.alCambiarSeleccion = { llenarPanel() }
        refrescar()

        val pantalla = columna()
        pantalla.addView(arriba)
        pantalla.addView(lienzo, LinearLayout.LayoutParams(-1, 0, 1f))
        val medidasPanel = LinearLayout.LayoutParams(-1, -2)
        medidasPanel.topMargin = dp(6)
        pantalla.addView(panel, medidasPanel)
        val medidasBarra = LinearLayout.LayoutParams(-1, -2)
        medidasBarra.topMargin = dp(8)
        pantalla.addView(barra, medidasBarra)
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
