package com.drew.misnotas

import android.app.Activity
import android.content.Context
import android.graphics.*
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val lienzo = Lienzo(this)

        val deshacer = Button(this)
        deshacer.text = "Deshacer"
        deshacer.setOnClickListener { lienzo.deshacer() }

        val borrar = Button(this)
        borrar.text = "Borrar todo"
        borrar.setOnClickListener { lienzo.borrar() }

        val botones = LinearLayout(this)
        botones.addView(deshacer)
        botones.addView(borrar)

        val pantalla = LinearLayout(this)
        pantalla.orientation = LinearLayout.VERTICAL
        pantalla.fitsSystemWindows = true
        pantalla.addView(botones)
        pantalla.addView(lienzo)
        setContentView(pantalla)
    }
}

class Lienzo(context: Context) : View(context) {
    private val trazos = mutableListOf<Path>()
    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        for (trazo in trazos) canvas.drawPath(trazo, pincel)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> trazos.add(Path().apply { moveTo(e.x, e.y) })
            MotionEvent.ACTION_MOVE -> trazos.lastOrNull()?.lineTo(e.x, e.y)
        }
        invalidate()
        return true
    }

    fun deshacer() {
        trazos.removeLastOrNull()
        invalidate()
    }

    fun borrar() {
        trazos.clear()
        invalidate()
    }
}
