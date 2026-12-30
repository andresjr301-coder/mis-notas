package com.drew.misnotas

import android.graphics.PointF
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

object Figuras {
    const val TOTAL = 24

    // ---------- Galería (coordenadas de -1 a 1) ----------

    private fun abierto(vararg v: Float): List<PointF> {
        val l = ArrayList<PointF>()
        var i = 0
        while (i < v.size - 1) {
            l.add(PointF(v[i], v[i + 1]))
            i += 2
        }
        return l
    }

    private fun cerrado(vararg v: Float): List<PointF> {
        val l = ArrayList<PointF>(abierto(*v))
        l.add(PointF(v[0], v[1]))
        return l
    }

    private fun curva(a: Float, b: Float): List<PointF> {
        val l = ArrayList<PointF>()
        for (i in 0..72) {
            val t = 2 * Math.PI * i / 72
            l.add(PointF((a * cos(t)).toFloat(), (b * sin(t)).toFloat()))
        }
        return l
    }

    private fun regular(n: Int, inicio: Double): List<PointF> {
        val l = ArrayList<PointF>()
        for (i in 0..n) {
            val a = Math.toRadians(inicio + 360.0 * (i % n) / n)
            l.add(PointF(cos(a).toFloat(), sin(a).toFloat()))
        }
        return l
    }

    private fun estrella(n: Int, interior: Float): List<PointF> {
        val l = ArrayList<PointF>()
        for (k in 0..2 * n) {
            val j = k % (2 * n)
            val r = if (j % 2 == 0) 1f else interior
            val a = Math.toRadians(-90.0 + 180.0 * j / n)
            l.add(PointF((r * cos(a)).toFloat(), (r * sin(a)).toFloat()))
        }
        return l
    }

    private fun corazon(): List<PointF> {
        val l = ArrayList<PointF>()
        for (i in 0..72) {
            val t = 2 * Math.PI * i / 72
            val s = sin(t)
            val x = 16 * s * s * s
            val y = 13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t)
            l.add(PointF((x / 17).toFloat(), (-y / 17).toFloat()))
        }
        return l
    }

    fun catalogo(id: Int): List<List<PointF>> = when (id) {
        0 -> listOf(abierto(-1f, 0f, 1f, 0f))
        1 -> listOf(abierto(-1f, 0f, 1f, 0f), abierto(0.45f, -0.5f, 1f, 0f, 0.45f, 0.5f))
        2 -> listOf(
            abierto(-1f, 0f, 1f, 0f),
            abierto(0.45f, -0.5f, 1f, 0f, 0.45f, 0.5f),
            abierto(-0.45f, -0.5f, -1f, 0f, -0.45f, 0.5f)
        )
        3 -> listOf(curva(1f, 1f))
        4 -> listOf(curva(1f, 0.62f))
        5 -> listOf(cerrado(-0.85f, -0.85f, 0.85f, -0.85f, 0.85f, 0.85f, -0.85f, 0.85f))
        6 -> listOf(cerrado(-1f, -0.65f, 1f, -0.65f, 1f, 0.65f, -1f, 0.65f))
        7 -> listOf(cerrado(0f, -1f, 1f, 0.8f, -1f, 0.8f))
        8 -> listOf(cerrado(-0.9f, -0.9f, -0.9f, 0.9f, 0.9f, 0.9f))
        9 -> listOf(cerrado(0f, -1f, 0.8f, 0f, 0f, 1f, -0.8f, 0f))
        10 -> listOf(cerrado(-0.6f, -0.65f, 0.6f, -0.65f, 1f, 0.65f, -1f, 0.65f))
        11 -> listOf(cerrado(-0.55f, -0.6f, 1f, -0.6f, 0.55f, 0.6f, -1f, 0.6f))
        12 -> listOf(regular(5, -90.0))
        13 -> listOf(regular(6, 0.0))
        14 -> listOf(regular(8, -67.5))
        15 -> listOf(estrella(5, 0.382f))
        16 -> listOf(estrella(4, 0.45f))
        17 -> listOf(estrella(6, 0.55f))
        18 -> listOf(corazon())
        19 -> listOf(abierto(-1f, 0f, 1f, 0f), abierto(0f, -1f, 0f, 1f))
        20 -> listOf(abierto(-0.8f, -0.8f, 0.8f, 0.8f), abierto(0.8f, -0.8f, -0.8f, 0.8f))
        21 -> listOf(abierto(-0.85f, 0.05f, -0.3f, 0.6f, 0.85f, -0.65f))
        22 -> listOf(cerrado(0.25f, -1f, -0.6f, 0.1f, -0.05f, 0.1f, -0.25f, 1f, 0.6f, -0.15f, 0.05f, -0.15f))
        23 -> listOf(cerrado(-1f, -0.7f, 1f, -0.7f, 1f, 0.4f, 0.15f, 0.4f, -0.5f, 1f, -0.4f, 0.4f, -1f, 0.4f))
        else -> emptyList()
    }

    // ---------- Reconocimiento de lo dibujado ----------

    private fun dist(a: PointF, b: PointF) = hypot(a.x - b.x, a.y - b.y)

    private fun distSeg(p: PointF, a: PointF, b: PointF): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val l2 = dx * dx + dy * dy
        if (l2 < 1e-6f) return dist(p, a)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / l2).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }

    private fun simplificar(p: List<PointF>, eps: Float): List<PointF> {
        if (p.size < 3) return p
        val a = p.first()
        val b = p.last()
        var maxd = 0f
        var idx = 0
        for (i in 1 until p.size - 1) {
            val d = distSeg(p[i], a, b)
            if (d > maxd) {
                maxd = d
                idx = i
            }
        }
        if (maxd <= eps) return listOf(a, b)
        val izq = simplificar(p.subList(0, idx + 1), eps)
        val der = simplificar(p.subList(idx, p.size), eps)
        return izq.dropLast(1) + der
    }

    // Quita vértices casi alineados
    private fun podar(v: MutableList<PointF>): MutableList<PointF> {
        while (v.size > 3) {
            var menor = 999.0
            var idx = -1
            for (i in v.indices) {
                val a = v[(i + v.size - 1) % v.size]
                val b = v[i]
                val c = v[(i + 1) % v.size]
                val a1 = atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())
                val a2 = atan2((c.y - b.y).toDouble(), (c.x - b.x).toDouble())
                var d = abs(Math.toDegrees(a2 - a1)) % 360.0
                if (d > 180.0) d = 360.0 - d
                if (d < menor) {
                    menor = d
                    idx = i
                }
            }
            if (menor < 25.0 && idx >= 0) v.removeAt(idx) else break
        }
        return v
    }

    private fun centro(v: List<PointF>): PointF {
        var sx = 0f
        var sy = 0f
        for (p in v) {
            sx += p.x
            sy += p.y
        }
        return PointF(sx / v.size, sy / v.size)
    }

    private fun cerrar(v: List<PointF>): List<PointF> {
        val l = ArrayList<PointF>()
        for (p in v) l.add(PointF(p.x, p.y))
        l.add(PointF(v[0].x, v[0].y))
        return l
    }

    private fun rect(l: Float, t: Float, r: Float, b: Float) =
        listOf(PointF(l, t), PointF(r, t), PointF(r, b), PointF(l, b), PointF(l, t))

    private fun elipseAjustada(izq: Float, arr: Float, w: Float, h: Float): List<PointF> {
        var a = w / 2
        var b = h / 2
        if (abs(a - b) / max(a, b) < 0.15f) {
            a = (a + b) / 2
            b = a
        }
        val cx = izq + w / 2
        val cy = arr + h / 2
        val l = ArrayList<PointF>()
        for (i in 0..72) {
            val t = 2 * Math.PI * i / 72
            l.add(PointF(cx + (a * cos(t)).toFloat(), cy + (b * sin(t)).toFloat()))
        }
        return l
    }

    private fun errorElipse(pts: List<PointF>, cx: Float, cy: Float, a: Float, b: Float): Float {
        if (a < 1f || b < 1f) return 1f
        var s = 0f
        for (p in pts) {
            val u = (p.x - cx) / a
            val v = (p.y - cy) / b
            s += abs(sqrt(u * u + v * v) - 1f)
        }
        return s / pts.size
    }

    private fun seCruzan(a: PointF, b: PointF, c: PointF, d: PointF): Boolean {
        fun o(p: PointF, q: PointF, r: PointF) = (q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x)
        return o(a, b, c) * o(a, b, d) < 0 && o(c, d, a) * o(c, d, b) < 0
    }

    private fun cruces(v: List<PointF>): Int {
        val n = v.size
        var c = 0
        for (i in 0 until n) for (j in i + 1 until n) {
            if (j == i + 1 || (i == 0 && j == n - 1)) continue
            if (seCruzan(v[i], v[(i + 1) % n], v[j], v[(j + 1) % n])) c++
        }
        return c
    }

    private fun estrellaCon(c: PointF, radio: Float, interior: Float, grados: Double): List<PointF> {
        val l = ArrayList<PointF>()
        for (k in 0..10) {
            val j = k % 10
            val r = if (j % 2 == 0) radio else interior
            val a = Math.toRadians(grados + 36.0 * j)
            l.add(PointF(c.x + (r * cos(a)).toFloat(), c.y + (r * sin(a)).toFloat()))
        }
        return l
    }

    // Estrella dibujada por su contorno (10 vértices que alternan punta y hueco)
    private fun estrellaDe10(v: List<PointF>): List<PointF>? {
        val c = centro(v)
        var pares = 0f
        var impares = 0f
        for (i in v.indices) {
            if (i % 2 == 0) pares += dist(v[i], c) else impares += dist(v[i], c)
        }
        pares /= 5
        impares /= 5
        val grande = max(pares, impares)
        val chico = min(pares, impares)
        if (chico / grande > 0.8f) return null
        for (i in v.indices) {
            val media = if (i % 2 == 0) pares else impares
            if (abs(dist(v[i], c) - media) / media > 0.3f) return null
        }
        val idx = if (pares >= impares) 0 else 1
        val grados = Math.toDegrees(atan2((v[idx].y - c.y).toDouble(), (v[idx].x - c.x).toDouble()))
        return estrellaCon(c, grande, chico, grados)
    }

    // Estrella dibujada de un solo trazo, con las líneas cruzadas
    private fun estrella5(v: List<PointF>): List<PointF> {
        val c = centro(v)
        var radio = 0f
        for (p in v) radio += dist(p, c)
        radio /= v.size
        val grados = Math.toDegrees(atan2((v[0].y - c.y).toDouble(), (v[0].x - c.x).toDouble()))
        return estrellaCon(c, radio, radio * 0.382f, grados)
    }

    private fun regularOLimpio(v: List<PointF>): List<PointF> {
        val c = centro(v)
        val ds = v.map { dist(it, c) }
        val media = ds.average().toFloat()
        var peor = 0f
        for (d in ds) peor = max(peor, abs(d - media) / media)
        if (peor >= 0.22f) return cerrar(v)
        var grados = Math.toDegrees(atan2((v[0].y - c.y).toDouble(), (v[0].x - c.x).toDouble()))
        if (abs(grados + 90.0) < 12.0) grados = -90.0
        val n = v.size
        val l = ArrayList<PointF>()
        for (i in 0..n) {
            val a = Math.toRadians(grados + 360.0 * (i % n) / n)
            l.add(PointF(c.x + (media * cos(a)).toFloat(), c.y + (media * sin(a)).toFloat()))
        }
        return l
    }

    private fun cuadrilatero(v: List<PointF>, izq: Float, arr: Float, w: Float, h: Float): List<PointF> {
        var ejes = true
        var minL = Float.MAX_VALUE
        var maxL = 0f
        for (i in 0 until 4) {
            val a = v[i]
            val b = v[(i + 1) % 4]
            val l = dist(a, b)
            minL = min(minL, l)
            maxL = max(maxL, l)
            val ang = abs(Math.toDegrees(atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble()))) % 90.0
            if (min(ang, 90.0 - ang) > 14.0) ejes = false
        }
        if (ejes) {
            var l = Float.MAX_VALUE
            var t = Float.MAX_VALUE
            var r = -Float.MAX_VALUE
            var b = -Float.MAX_VALUE
            for (p in v) {
                l = min(l, p.x)
                r = max(r, p.x)
                t = min(t, p.y)
                b = max(b, p.y)
            }
            val bw = r - l
            val bh = b - t
            if (abs(bw - bh) / max(bw, bh) < 0.12f) {
                val lado = (bw + bh) / 2
                val cx = (l + r) / 2
                val cy = (t + b) / 2
                return rect(cx - lado / 2, cy - lado / 2, cx + lado / 2, cy + lado / 2)
            }
            return rect(l, t, r, b)
        }
        if (minL / maxL > 0.75f) {
            val cx = izq + w / 2
            val cy = arr + h / 2
            val medios = listOf(PointF(cx, arr), PointF(izq + w, cy), PointF(cx, arr + h), PointF(izq, cy))
            val tol = 0.2f * hypot(w, h)
            if (v.all { p -> medios.any { dist(p, it) < tol } }) return cerrar(medios)
        }
        return cerrar(v)
    }

    private fun lineaRecta(pts: List<PointF>, largo: Float): List<PointF>? {
        val a = pts.first()
        val b = pts.last()
        val cuerda = dist(a, b)
        if (cuerda < 1f || cuerda / largo < 0.9f) return null
        var maxd = 0f
        for (p in pts) {
            val d = abs((b.x - a.x) * (a.y - p.y) - (a.x - p.x) * (b.y - a.y)) / cuerda
            if (d > maxd) maxd = d
        }
        if (maxd > 0.06f * cuerda) return null
        var ang = Math.toDegrees(atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble()))
        val m = round(ang / 45.0) * 45.0
        if (abs(ang - m) < 5.0) ang = m
        val r = Math.toRadians(ang)
        return listOf(
            PointF(a.x, a.y),
            PointF(a.x + (cuerda * cos(r)).toFloat(), a.y + (cuerda * sin(r)).toFloat())
        )
    }

    // Flecha de un solo trazo: un cuerpo largo y dos alas en V junto a la punta
    private fun flecha(pts: List<PointF>, diag: Float): List<PointF>? {
        val v = simplificar(pts, 0.05f * diag)
        if (v.size < 4 || v.size > 8) return null
        var mejor = 0
        var largoMax = 0f
        for (i in 0 until v.size - 1) {
            val l = dist(v[i], v[i + 1])
            if (l > largoMax) {
                largoMax = l
                mejor = i
            }
        }
        if (largoMax < 0.5f * diag) return null
        for (orden in 0..1) {
            val cola = if (orden == 0) v[mejor] else v[mejor + 1]
            val punta = if (orden == 0) v[mejor + 1] else v[mejor]
            val ux = (punta.x - cola.x) / largoMax
            val uy = (punta.y - cola.y) / largoMax
            var alaA: PointF? = null
            var alaB: PointF? = null
            var valido = true
            for (p in v) {
                if (dist(p, cola) < 0.13f * largoMax || dist(p, punta) < 0.13f * largoMax) continue
                val rx = p.x - cola.x
                val ry = p.y - cola.y
                val avance = (rx * ux + ry * uy) / largoMax
                val lado = rx * (-uy) + ry * ux
                val ala = dist(p, punta)
                if (avance < 0.5f || avance > 0.99f || abs(lado) < 0.07f * largoMax || ala > 0.5f * largoMax) {
                    valido = false
                    break
                }
                if (lado > 0) {
                    if (alaA != null) valido = false
                    alaA = p
                } else {
                    if (alaB != null) valido = false
                    alaB = p
                }
            }
            val a1 = alaA
            val a2 = alaB
            if (!valido || a1 == null || a2 == null) continue

            var ang = Math.toDegrees(atan2((punta.y - cola.y).toDouble(), (punta.x - cola.x).toDouble()))
            val m = round(ang / 45.0) * 45.0
            if (abs(ang - m) < 6.0) ang = m
            val rad = Math.toRadians(ang)
            val dx = cos(rad).toFloat()
            val dy = sin(rad).toFloat()
            val fin = PointF(cola.x + largoMax * dx, cola.y + largoMax * dy)
            val ala = ((dist(a1, punta) + dist(a2, punta)) / 2f).coerceIn(0.12f * largoMax, 0.3f * largoMax)
            fun ladoDe(grados: Double): PointF {
                val c = cos(grados).toFloat()
                val s = sin(grados).toFloat()
                return PointF(fin.x + ala * (-dx * c + dy * s), fin.y + ala * (-dx * s - dy * c))
            }
            val abre = Math.toRadians(28.0)
            return listOf(PointF(cola.x, cola.y), fin, ladoDe(abre), PointF(fin.x, fin.y), ladoDe(-abre))
        }
        return null
    }
    
    // Devuelve la figura perfecta, o null si no parece ninguna
    fun reconocer(pts: List<PointF>, minimo: Float): List<PointF>? {
        if (pts.size < 10) return null
        var izq = Float.MAX_VALUE
        var arr = Float.MAX_VALUE
        var der = -Float.MAX_VALUE
        var aba = -Float.MAX_VALUE
        var largo = 0f
        for (i in pts.indices) {
            val p = pts[i]
            izq = min(izq, p.x)
            der = max(der, p.x)
            arr = min(arr, p.y)
            aba = max(aba, p.y)
            if (i > 0) largo += dist(pts[i - 1], p)
        }
        val w = der - izq
        val h = aba - arr
        val diag = hypot(w, h)
        if (diag < minimo) return null
        if (dist(pts.first(), pts.last()) > 0.2f * diag) return flecha(pts, diag) ?: lineaRecta(pts, largo)

        var v = simplificar(pts, 0.04f * diag).toMutableList()
        if (v.size > 1 && dist(v.first(), v.last()) < 0.2f * diag) v.removeAt(v.size - 1)
        val cx = izq + w / 2
        val cy = arr + h / 2

        if (v.size >= 9) {
            if (v.size == 10) {
                val e = estrellaDe10(v)
                if (e != null) return e
            }
            return elipseAjustada(izq, arr, w, h)
        }
        v = podar(v)
        val n = v.size
        if (n < 3) return null
        if (n >= 6 && errorElipse(pts, cx, cy, w / 2, h / 2) < 0.05f) return elipseAjustada(izq, arr, w, h)
        return when (n) {
            3 -> cerrar(v)
            4 -> cuadrilatero(v, izq, arr, w, h)
            5 -> if (cruces(v) >= 4) estrella5(v) else regularOLimpio(v)
            6, 8 -> regularOLimpio(v)
            else -> cerrar(v)
        }
    }
}
