package com.drew.misnotas

import android.graphics.PointF
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.Ink

// Convierte trazos (listas de puntos) en texto usando ML Kit
object Reconocedor {
    private var reconocedor: DigitalInkRecognizer? = null
    private var idiomaActual = ""

    fun reconocer(
        trazos: List<List<PointF>>,
        idioma: String,
        avisar: (String) -> Unit,
        alTerminar: (String?, String?) -> Unit
    ) {
        val id = try {
            DigitalInkRecognitionModelIdentifier.fromLanguageTag(idioma)
        } catch (e: Exception) {
            null
        }
        if (id == null) {
            alTerminar(null, "Idioma no disponible")
            return
        }
        val modelo = DigitalInkRecognitionModel.builder(id).build()
        val gestor = RemoteModelManager.getInstance()
        gestor.isModelDownloaded(modelo)
            .addOnSuccessListener { yaEsta ->
                if (yaEsta) {
                    leer(modelo, idioma, trazos, alTerminar)
                } else {
                    avisar("Descargando el idioma (solo la primera vez, unos 20 MB)…")
                    gestor.download(modelo, DownloadConditions.Builder().build())
                        .addOnSuccessListener { leer(modelo, idioma, trazos, alTerminar) }
                        .addOnFailureListener { alTerminar(null, "No se pudo descargar el idioma. Revisa tu internet.") }
                }
            }
            .addOnFailureListener { alTerminar(null, "No se pudo comprobar el idioma") }
    }

    private fun leer(
        modelo: DigitalInkRecognitionModel,
        idioma: String,
        trazos: List<List<PointF>>,
        alTerminar: (String?, String?) -> Unit
    ) {
        var lector = reconocedor
        if (lector == null || idiomaActual != idioma) {
            lector = DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(modelo).build())
            reconocedor = lector
            idiomaActual = idioma
        }
        val tinta = Ink.builder()
        var t = 0L
        for (trazo in trazos) {
            val lapiz = Ink.Stroke.builder()
            for (p in trazo) {
                lapiz.addPoint(Ink.Point.create(p.x, p.y, t))
                t += 8
            }
            tinta.addStroke(lapiz.build())
            t += 250
        }
        lector!!.recognize(tinta.build())
            .addOnSuccessListener { r -> alTerminar(r.candidates.firstOrNull()?.text, null) }
            .addOnFailureListener { alTerminar(null, "No se pudo leer la escritura") }
    }
}
