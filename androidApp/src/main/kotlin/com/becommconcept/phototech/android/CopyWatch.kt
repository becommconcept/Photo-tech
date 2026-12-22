package com.becommconcept.phototech.android

import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream

/** Suit la copie d'un gros fichier : avancement de 0 à 1, et arrêt rapide si l'opération est annulée. */
class CopyWatch(private val job: Job, private val totalBytes: Long, private val onProgress: (Float) -> Unit) {
    private var done = 0L
    private var shown = -1

    private fun add(bytes: Int) {
        job.ensureActive()
        if (bytes <= 0 || totalBytes <= 0) return
        done += bytes
        val percent = (done * 100 / totalBytes).toInt().coerceAtMost(100)
        if (percent != shown) {
            shown = percent
            onProgress(percent / 100f)
        }
    }

    fun reading(input: InputStream): InputStream = object : FilterInputStream(input) {
        override fun read(): Int = super.read().also { if (it >= 0) add(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { add(it) }
    }

    fun writing(output: OutputStream): OutputStream = object : FilterOutputStream(output) {
        override fun write(b: Int) {
            out.write(b)
            add(1)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            add(len)
        }
    }
}
