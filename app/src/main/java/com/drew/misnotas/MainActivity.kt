package com.drew.misnotas

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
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

    // ---------- Pantalla 1: la lista de notas ----------

    private fun lista() {
        abierta = null
        val notas = carpeta.listFiles().orEmpty().sortedByDescending { it.lastModified() }
        val pantalla = columna()

        val cabecera = fila()
        cabecera.addView(texto("Notas", 34f).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, -2, 1f))
        val ayuda = texto("?", 18f, amarillo)
        ayuda.typeface = Typeface.DEFAULT_BOLD
        ayuda.gravity = Gravity.CENTER
        ayuda.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.WHITE)
            setStroke(dp(2), amarillo)
        }
        ayuda.setOnClickListener { mostrarAyuda() }
        cabecera.addView(ayuda, LinearLayout.LayoutParams(dp(34), dp(34)))
        pantalla.addView(cabecera)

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

    // ---------- Pantalla 2: una nota abierta ----------

    private fun abrir(nota: File) {
        abierta = nota
        val lienzo = Lienzo(this, nota)

        val paleta = listOf(
            Color.BLACK, Color.rgb(128, 128, 128), Color.rgb(255, 59, 48),
            Color.rgb(255, 149, 0), Color.rgb(255, 204, 0), Color.rgb(52, 199, 89),
            Color.rgb(0, 199, 190), Color.rgb(0, 122, 255), Color.rgb(88, 86, 214),
            Color.rgb(175, 82, 222), Color.rgb(255, 45, 85), Color.rgb(162, 132, 94)
        )
        val panel = columna()
        panel.setPadding(dp(12), dp(8), dp(12), dp(8))
        val panelScroll = ScrollView(this)
        panelScroll.visibility = View.GONE
        panelScroll.background = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(14).toFloat()
        }
        panelScroll.addView(panel)
        val medidasPanel = LinearLayout.LayoutParams(-1, -2)
        medidasPanel.topMargin = dp(6)

        val muestra = Muestra(this)
        val punto = View(this)
        val circulos = mutableListOf<View>()
        val iconos = (0..5).map { Icono(this, it) }
        var panelAbierto = false
        var leerColor: () -> Int = { Ajustes.color }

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
                    if (paleta[i] == leerColor()) setStroke(dp(3), Color.LTGRAY)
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
            barra.progressTintList = ColorStateList.valueOf(amarillo)
            barra.thumbTintList = ColorStateList.valueOf(amarillo)
            barra.progressBackgroundTintList = ColorStateList.valueOf(Color.rgb(222, 222, 228))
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
                pedirNumero(titulo, unidad, minimo, tope, barra.progress + minimo) { v ->
                    inicio()
                    barra.progress = v - minimo
                    fin()
                }
            }
            val linea = fila()
            linea.addView(texto(titulo, 14f, Color.GRAY), LinearLayout.LayoutParams(dp(80), -2))
            linea.addView(barra, LinearLayout.LayoutParams(0, -2, 1f))
            linea.addView(numero, LinearLayout.LayoutParams(dp(64), -2))
            return linea
        }

        // Herramientas de color (cuadrícula, espectro, deslizadores). Sirven para la pluma o para la selección
        fun agregarColor(obtener: () -> Int, poner: (Int) -> Unit, llenar: () -> Unit) {
            leerColor = obtener
            val pestanas = fila()
            pestanas.gravity = Gravity.CENTER
            listOf("Cuadrícula", "Espectro", "Deslizadores").forEachIndexed { i, nombre ->
                val activa = Ajustes.vistaColor == i
                val t = texto(nombre, 14f, if (activa) amarillo else Color.GRAY)
                t.typeface = if (activa) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                t.setPadding(dp(10), dp(8), dp(10), dp(8))
                t.setOnClickListener { Ajustes.vistaColor = i; llenar() }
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
                                poner(paleta[i])
                                pintarCirculos()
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
                    val espectro = Espectro(this) { c -> poner(c) }
                    val medidas = LinearLayout.LayoutParams(-1, dp(110))
                    medidas.topMargin = dp(4)
                    panel.addView(espectro, medidas)
                }
                else -> {
                    val hsv = FloatArray(3)
                    Color.colorToHSV(obtener(), hsv)
                    var tono = hsv[0].toInt()
                    var claridad = if (hsv[2] < 1f) (hsv[2] * 50).toInt() else (50 + (1 - hsv[1]) * 50).toInt()
                    fun calcularColor() {
                        val nuevo = if (claridad < 50) {
                            floatArrayOf(tono.toFloat(), 1f, claridad / 50f)
                        } else {
                            floatArrayOf(tono.toFloat(), 1f - (claridad - 50) / 50f, 1f)
                        }
                        poner(Color.HSVToColor(nuevo))
                    }
                    panel.addView(deslizador("Tono", 0, 360, tono) { tono = it; calcularColor() })
                    panel.addView(deslizador("Claridad", 0, 100, claridad) { claridad = it; calcularColor() })
                }
            }
        }

        fun llenarPanel() {
            panel.removeAllViews()
            circulos.clear()
            val h = Ajustes.herramienta
            val seleccionado = h == 4 && lienzo.haySeleccion
            medidasPanel.height = if (seleccionado) (resources.displayMetrics.heightPixels * 0.36f).toInt() else -2
            panelScroll.layoutParams = medidasPanel

            if (h == 4) { // lazo
                if (lienzo.haySeleccion) {
                    val acciones = fila()
                    acciones.gravity = Gravity.CENTER
                    acciones.addView(boton("Duplicar") { lienzo.duplicarSeleccion() })
                    acciones.addView(boton("Eliminar") { lienzo.eliminarSeleccion() })
                    acciones.addView(boton("A Texto") {
                        menuTexto("Idioma de la escritura", listOf("Español", "English")) { i ->
                            lienzo.convertirSeleccionATexto(if (i == 0) "es" else "en-US") { mensaje ->
                                Toast.makeText(this, mensaje, Toast.LENGTH_SHORT).show()
                            }
                        }
                    })
                    panel.addView(acciones)

                    panel.addView(deslizador("Tamaño", 25, 300, 100, "%",
                        inicio = { lienzo.iniciarCambio() },
                        fin = {
                            lienzo.terminarCambio()
                            panelScroll.post { llenarPanel() }
                        }
                    ) { lienzo.escalarSeleccion(it) })

                    panel.addView(deslizador("Girar", -180, 180, 0, "°",
                        inicio = { lienzo.iniciarCambio() },
                        fin = {
                            lienzo.terminarCambio()
                            panelScroll.post { llenarPanel() }
                        }
                    ) { lienzo.rotarSeleccion(it) })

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

                    val etiquetaColor = texto("Color", 14f, Color.GRAY)
                    etiquetaColor.setPadding(0, dp(10), 0, 0)
                    panel.addView(etiquetaColor)
                    agregarColor({ lienzo.colorSeleccion() }, { c -> lienzo.colorearSeleccion(c) }, { llenarPanel() })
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
            agregarColor({ Ajustes.color }, { c ->
                Ajustes.color = c
                actualizarPunto()
                muestra.invalidate()
            }, { llenarPanel() })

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
            panelScroll.visibility = if (panelAbierto) View.VISIBLE else View.GONE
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

        // Fila de arriba
        val arriba = fila()
        arriba.addView(boton("‹ Notas", tam = 16f) { lista() }, LinearLayout.LayoutParams(0, -2, 1f))
        arriba.addView(boton("Figuras", tam = 16f) {
            mostrarFiguras { id ->
                Ajustes.herramienta = 4
                lienzo.insertarFigura(id)
                panelAbierto = true
                refrescar()
            }
        })
        arriba.addView(boton("Papel", tam = 16f) { mostrarPapel(lienzo) })
        arriba.addView(boton("Borrar", tam = 16f) {
            confirmar("¿Borrar todo el dibujo?") { lienzo.borrar() }
        })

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
        pantalla.addView(panelScroll, medidasPanel)
        val medidasBarra = LinearLayout.LayoutParams(-1, -2)
        medidasBarra.topMargin = dp(8)
        pantalla.addView(barra, medidasBarra)
        mostrar(pantalla)
    }

    // ---------- Ventanas redondeadas ----------

    private fun ventana(contenido: View): Dialog {
        val v = Dialog(this)
        v.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val caja = FrameLayout(this)
        caja.background = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(26).toFloat()
        }
        caja.addView(contenido)
        v.setContentView(caja)
        v.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        v.window?.setLayout((resources.displayMetrics.widthPixels * 0.88f).toInt(), WindowManager.LayoutParams.WRAP_CONTENT)
        return v
    }

    private fun encabezado(t: String) = texto(t, 18f).apply {
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, 0, 0, dp(8))
    }

    private fun confirmar(pregunta: String, accion: () -> Unit) {
        val c = columna()
        c.setPadding(dp(24), dp(26), dp(24), dp(10))
        val mensaje = texto(pregunta, 17f)
        mensaje.gravity = Gravity.CENTER
        c.addView(mensaje, LinearLayout.LayoutParams(-1, -2))
        val v = ventana(c)
        val botones = fila()
        botones.addView(boton("Cancelar", centro = true) { v.dismiss() }, LinearLayout.LayoutParams(0, -2, 1f))
        botones.addView(boton("Sí", centro = true) { v.dismiss(); accion() }, LinearLayout.LayoutParams(0, -2, 1f))
        val m = LinearLayout.LayoutParams(-1, -2)
        m.topMargin = dp(12)
        c.addView(botones, m)
        v.show()
    }

    private fun menuTexto(nombre: String, opciones: List<String>, alElegir: (Int) -> Unit) {
        val c = columna()
        c.setPadding(dp(20), dp(22), dp(20), dp(12))
        c.addView(encabezado(nombre), LinearLayout.LayoutParams(-1, -2))
        val v = ventana(c)
        opciones.forEachIndexed { i, o ->
            val t = texto(o, 18f, amarillo)
            t.gravity = Gravity.CENTER
            t.setPadding(dp(8), dp(14), dp(8), dp(14))
            t.setOnClickListener { v.dismiss(); alElegir(i) }
            c.addView(t, LinearLayout.LayoutParams(-1, -2))
        }
        v.show()
    }

    private fun pedirNumero(nombre: String, unidad: String, minimo: Int, tope: Int, actual: Int, alAceptar: (Int) -> Unit) {
        val c = columna()
        c.setPadding(dp(24), dp(24), dp(24), dp(10))
        c.addView(encabezado(nombre), LinearLayout.LayoutParams(-1, -2))
        val campo = EditText(this)
        campo.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
        campo.setText("$actual")
        campo.textSize = 32f
        campo.gravity = Gravity.CENTER
        campo.setSelectAllOnFocus(true)
        campo.backgroundTintList = ColorStateList.valueOf(amarillo)
        val medidasCampo = LinearLayout.LayoutParams(dp(140), -2)
        medidasCampo.gravity = Gravity.CENTER_HORIZONTAL
        c.addView(campo, medidasCampo)
        val rango = texto("$minimo a $tope$unidad", 13f, Color.GRAY)
        rango.gravity = Gravity.CENTER
        c.addView(rango, LinearLayout.LayoutParams(-1, -2))
        val v = ventana(c)
        val botones = fila()
        botones.addView(boton("Cancelar", centro = true) { v.dismiss() }, LinearLayout.LayoutParams(0, -2, 1f))
        botones.addView(boton("Aceptar", centro = true) {
            val n = campo.text.toString().toIntOrNull()
            v.dismiss()
            if (n != null) alAceptar(n.coerceIn(minimo, tope))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val m = LinearLayout.LayoutParams(-1, -2)
        m.topMargin = dp(14)
        c.addView(botones, m)
        v.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        v.show()
        campo.requestFocus()
    }

    private fun mostrarPapel(lienzo: Lienzo) {
        val c = columna()
        c.setPadding(dp(16), dp(22), dp(16), dp(12))
        c.addView(encabezado("Papel"), LinearLayout.LayoutParams(-1, -2))
        val v = ventana(c)
        val renglon = fila()
        renglon.gravity = Gravity.CENTER
        for (i in 0..3) {
            val mini = MiniPapel(this, i)
            mini.elegido = lienzo.papel == i
            mini.setOnClickListener { lienzo.cambiarPapel(i); v.dismiss() }
            val m = LinearLayout.LayoutParams(dp(56), dp(76))
            m.setMargins(dp(4), dp(10), dp(4), dp(10))
            renglon.addView(mini, m)
        }
        c.addView(renglon, LinearLayout.LayoutParams(-1, -2))
        val vista = texto("Restablecer vista", 16f, amarillo)
        vista.gravity = Gravity.CENTER
        vista.setPadding(dp(8), dp(12), dp(8), dp(12))
        vista.setOnClickListener { lienzo.restablecerVista(); v.dismiss() }
        c.addView(vista, LinearLayout.LayoutParams(-1, -2))
        v.show()
    }

    private fun mostrarFiguras(alElegir: (Int) -> Unit) {
        val c = columna()
        c.setPadding(dp(16), dp(22), dp(16), dp(16))
        c.addView(encabezado("Figuras"), LinearLayout.LayoutParams(-1, -2))
        val v = ventana(c)
        val rejilla = columna()
        var i = 0
        while (i < Figuras.TOTAL) {
            val renglon = fila()
            for (k in 0 until 4) {
                val id = i + k
                val m = LinearLayout.LayoutParams(0, dp(64), 1f)
                m.setMargins(dp(4), dp(4), dp(4), dp(4))
                if (id < Figuras.TOTAL) {
                    val f = MiniFigura(this, id)
                    f.setOnClickListener { v.dismiss(); alElegir(id) }
                    renglon.addView(f, m)
                } else {
                    renglon.addView(View(this), m)
                }
            }
            rejilla.addView(renglon)
            i += 4
        }
        val desplazable = ScrollView(this)
        desplazable.addView(rejilla)
        c.addView(desplazable, LinearLayout.LayoutParams(-1, dp(340)))
        v.show()
    }

    private fun mostrarAyuda() {
        val c = columna()
        c.setPadding(dp(22), dp(22), dp(22), dp(12))
        c.addView(encabezado("Cómo usar Mis Notas"), LinearLayout.LayoutParams(-1, -2))
        val v = ventana(c)
        val cuerpo = columna()
        val secciones = listOf(
            "Notas" to "Toca ✎ Nueva para crear una nota y toca una nota para abrirla. Mantén presionada una nota para eliminarla. Todo se guarda solo.",
            "Dibujar" to "Con un dedo dibujas con la herramienta elegida en la barra de abajo: pluma, marcador o lápiz.",
            "Opciones de cada herramienta" to "Toca la herramienta elegida (o el círculo de color) para ver sus opciones: color, grosor y opacidad. Toca el número junto a un deslizador para escribir un valor exacto. Las opciones se ocultan al empezar a dibujar.",
            "Borrador" to "Píxeles borra solo la parte por donde pasas. Trazos quita el trazo completo. Ajusta su tamaño con el deslizador.",
            "Regla" to "Toca la regla en la barra: las líneas salen rectas y se ajustan a ángulos de 15°. Tócala otra vez para quitarla.",
            "Figuras perfectas" to "Dibuja una figura de un solo trazo y, al terminar, deja el dedo quieto sin levantarlo: se corrige sola. Reconoce línea, flecha, círculo, óvalo, triángulo, cuadrado, rectángulo, rombo, pentágono, hexágono, octágono y estrella de 5 puntas. Si sigues moviendo el dedo después de la corrección, se deshace y continúas dibujando. Para más figuras, toca Figuras (arriba) y elige una de la galería.",
            "Zoom y moverte" to "Con dos dedos, pellizca para acercar o alejar y arrastra para moverte por toda la nota. Esto también funciona con algo seleccionado, siempre que los dedos estén fuera del recuadro punteado. En Papel → Restablecer vista vuelves al inicio.",
            "Lazo" to "Elige el lazo, rodea lo que quieras y suelta. Arrastra la selección para moverla. Duplicar y Eliminar actúan sobre ella. Toca fuera con un dedo para quitar la selección.",
            "Tamaño, giro y color de lo seleccionado" to "Con dos dedos sobre el recuadro punteado: pellizca para cambiar el tamaño y gira los dedos en direcciones opuestas para rotar. También puedes usar los deslizadores Tamaño y Girar, y las herramientas de color (cuadrícula, espectro y deslizadores).",
            "Escritura a texto" to "Rodea una línea escrita a mano con el lazo, pulsa A Texto y elige el idioma. Se reemplaza por texto digital (la primera vez necesita internet para descargar el idioma). Con el texto seleccionado puedes usar Negrita, Cursiva, Subrayado y elegir su tamaño en pt.",
            "Papel" to "Arriba, toca Papel para elegir hoja en blanco, con rayas, cuadrícula o puntos.",
            "Deshacer y rehacer" to "Usa las flechas ↩ y ↪ de la barra, o toca dos veces rápido con dos dedos para deshacer. Borrar (arriba) limpia toda la nota, y también se puede deshacer."
        )
        for ((titulo, descripcion) in secciones) {
            val t = texto(titulo, 16f)
            t.typeface = Typeface.DEFAULT_BOLD
            t.setPadding(0, dp(14), 0, dp(2))
            cuerpo.addView(t)
            cuerpo.addView(texto(descripcion, 14f, Color.DKGRAY))
        }
        val desplazable = ScrollView(this)
        desplazable.addView(cuerpo)
        c.addView(desplazable, LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.55f).toInt()))
        val cerrar = texto("Listo", 17f, amarillo)
        cerrar.gravity = Gravity.CENTER
        cerrar.setPadding(dp(8), dp(14), dp(8), dp(8))
        cerrar.setOnClickListener { v.dismiss() }
        c.addView(cerrar, LinearLayout.LayoutParams(-1, -2))
        v.show()
    }

    // ---------- Piezas reutilizables ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun columna() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun fila() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }

    private fun texto(t: String, tam: Float, c: Int = Color.BLACK) = TextView(this).apply {
        text = t
        textSize = tam
        setTextColor(c)
    }

    private fun boton(t: String, tam: Float = 17f, centro: Boolean = false, accion: () -> Unit) =
        texto(t, tam, amarillo).apply {
            setPadding(dp(10), dp(12), dp(10), dp(12))
            if (centro) gravity = Gravity.CENTER
            setOnClickListener { accion() }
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
