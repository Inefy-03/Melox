package com.melox.player.playback

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal fun fft(real: DoubleArray, imaginary: DoubleArray) {
    var j = 0
    for (i in 1 until real.size) {
        var bit = real.size shr 1
        while (j and bit != 0) {
            j = j xor bit
            bit = bit shr 1
        }
        j = j xor bit
        if (i < j) {
            val tr = real[i]; real[i] = real[j]; real[j] = tr
            val ti = imaginary[i]; imaginary[i] = imaginary[j]; imaginary[j] = ti
        }
    }
    var length = 2
    while (length <= real.size) {
        val angle = -2 * PI / length
        val wLengthReal = cos(angle)
        val wLengthImaginary = sin(angle)
        var start = 0
        while (start < real.size) {
            var wr = 1.0
            var wi = 0.0
            for (offset in 0 until length / 2) {
                val even = start + offset
                val odd = even + length / 2
                val oddReal = real[odd] * wr - imaginary[odd] * wi
                val oddImaginary = real[odd] * wi + imaginary[odd] * wr
                real[odd] = real[even] - oddReal
                imaginary[odd] = imaginary[even] - oddImaginary
                real[even] += oddReal
                imaginary[even] += oddImaginary
                val nextWr = wr * wLengthReal - wi * wLengthImaginary
                wi = wr * wLengthImaginary + wi * wLengthReal
                wr = nextWr
            }
            start += length
        }
        length = length shl 1
    }
}
