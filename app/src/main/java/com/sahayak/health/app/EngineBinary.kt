package com.sahayak.health.app

import android.content.Context
import java.io.File

/**
 * Picks the engine program that suits this phone's CPU. The APK carries three
 * builds of the same program (see engine/build_engine.sh):
 *  - v86: needs dot-product, half-precision and i8mm instructions (newest phones)
 *  - v82: needs dot-product and half-precision instructions (most phones from 2019 on)
 *  - v80: runs on every 64-bit ARM phone, slowest
 */
object EngineBinary {

    data class Choice(val file: File, val flavour: String, val cpuFeatures: Set<String>)

    fun cpuFeatures(): Set<String> = try {
        File("/proc/cpuinfo").readLines()
            .filter { it.startsWith("Features") }
            .flatMap { it.substringAfter(":").trim().split(" ") }
            .filter { it.isNotBlank() }
            .toSet()
    } catch (e: Exception) {
        emptySet()
    }

    /** The best flavour first, then the safer ones to fall back to. */
    fun candidates(context: Context): List<Choice> {
        val dir = File(context.applicationInfo.nativeLibraryDir)
        val f = cpuFeatures()
        val dot = "asimddp" in f
        val half = "asimdhp" in f && "fphp" in f
        val order = mutableListOf<String>()
        if (dot && half && "i8mm" in f) order += "v86"
        if (dot && half) order += "v82"
        order += "v80"
        return order.map { Choice(File(dir, "libsahayak_engine_$it.so"), it, f) }.filter { it.file.exists() }
    }
}
