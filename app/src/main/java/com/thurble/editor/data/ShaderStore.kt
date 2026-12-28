package com.thurble.editor.data

import android.content.Context
import com.thurble.editor.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Cache shader di filesDir/shaders (diperbarui otomatis setiap app diupdate). */
@Singleton
class ShaderStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val dir = File(context.filesDir, "shaders")
    private val raw = mapOf("blur" to R.raw.blur, "glitch" to R.raw.glitch, "color_grade" to R.raw.color_grade)
    val names: List<String> get() = raw.keys.toList()

    private fun readRaw(name: String): String =
        context.resources.openRawResource(raw.getValue(name)).bufferedReader().use { it.readText() }

    @Synchronized
    fun source(name: String): String {
        dir.mkdirs()
        val stampFile = File(dir, ".stamp")
        val stamp = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString() }
            .getOrDefault("0")
        if (!stampFile.exists() || stampFile.readText() != stamp) {
            raw.keys.forEach { File(dir, "$it.frag").writeText(readRaw(it)) }
            stampFile.writeText(stamp)
        }
        val f = File(dir, "$name.frag")
        return if (f.exists()) f.readText() else readRaw(name)
    }
}
