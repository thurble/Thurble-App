package com.thurble.editor.domain

enum class EffectCategory(val label: String) {
    ALL("Semua"), COLOR("Warna & Cahaya"), BLUR("Blur"), DISTORT("Distorsi"), MOTION("Gerak"), AUDIO("Audio")
}

enum class ShaderKind(val file: String) {
    BLUR("blur"), GLITCH("glitch"), COLOR("color_grade")
}

data class ParamDef(val key: String, val label: String, val min: Float, val max: Float, val default: Float)

data class EffectDef(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: EffectCategory,
    val shader: ShaderKind?,
    val mode: Int,
    val params: List<ParamDef>,
    val needsFile: Boolean = false
)

object EffectCatalog {
    const val DUCKING = "ducking"
    const val LUT = "lut"

    val all: List<EffectDef> = listOf(
        EffectDef("tiles", "Ubin (Tiles)", "Mengulang video secara berpola & mirror", EffectCategory.DISTORT, ShaderKind.GLITCH, 5,
            listOf(ParamDef("count", "Jumlah", 2f, 6f, 2f), ParamDef("mirror", "Mirror", 0f, 1f, 1f))),
        EffectDef("exposure", "Paparan / Gamma (Exposure)", "Meningkatkan kecerahan & tone warna", EffectCategory.COLOR, ShaderKind.COLOR, 0,
            listOf(ParamDef("exposure", "Exposure", -3f, 3f, 0.5f), ParamDef("gamma", "Gamma", 0.3f, 3f, 1f))),
        EffectDef("motion_blur", "Blur Gerak (Motion Blur)", "Efek blur gerakan sinematik", EffectCategory.BLUR, ShaderKind.BLUR, 1,
            listOf(ParamDef("radius", "Radius", 0f, 80f, 30f), ParamDef("angle", "Sudut", 0f, 360f, 0f))),
        EffectDef("oscillate", "Ombang-Ambing (Oscillate)", "Gerakan dinamis berframe", EffectCategory.MOTION, ShaderKind.GLITCH, 4,
            listOf(ParamDef("amplitude", "Amplitudo", 0f, 0.1f, 0.02f), ParamDef("frequency", "Frekuensi", 1f, 20f, 6f), ParamDef("speed", "Kecepatan", 0f, 10f, 2f))),
        EffectDef("glow", "Cahaya (Glow)", "Pendaran warna di tepi objek", EffectCategory.COLOR, ShaderKind.BLUR, 2,
            listOf(ParamDef("intensity", "Intensitas", 0f, 2f, 0.8f), ParamDef("radius", "Radius", 0f, 60f, 20f), ParamDef("threshold", "Ambang", 0f, 1f, 0.6f))),
        EffectDef("blur", "Blur (Gaussian)", "Memburamkan seluruh bingkai", EffectCategory.BLUR, ShaderKind.BLUR, 0,
            listOf(ParamDef("radius", "Radius", 0f, 60f, 20f))),
        EffectDef("bloom", "Bloom", "Cahaya lembut menyebar di area terang", EffectCategory.COLOR, ShaderKind.BLUR, 3,
            listOf(ParamDef("intensity", "Intensitas", 0f, 2f, 0.7f), ParamDef("radius", "Radius", 0f, 80f, 30f), ParamDef("threshold", "Ambang", 0f, 1f, 0.5f))),
        EffectDef("sharpen", "Pertajam (Sharpen)", "Menegaskan detail dan tepi", EffectCategory.BLUR, ShaderKind.BLUR, 4,
            listOf(ParamDef("amount", "Jumlah", 0f, 3f, 1f))),
        EffectDef("glitch", "Glitch", "Pergeseran blok digital acak", EffectCategory.DISTORT, ShaderKind.GLITCH, 0,
            listOf(ParamDef("amount", "Jumlah", 0f, 1f, 0.5f), ParamDef("speed", "Kecepatan", 0f, 5f, 1.5f))),
        EffectDef("rgb_split", "RGB Split", "Memisahkan kanal merah dan biru", EffectCategory.DISTORT, ShaderKind.GLITCH, 1,
            listOf(ParamDef("amount", "Jumlah", 0f, 1f, 0.4f), ParamDef("angle", "Sudut", 0f, 360f, 0f))),
        EffectDef("chromatic", "Aberasi Kromatik", "Pinggiran warna seperti lensa kamera", EffectCategory.DISTORT, ShaderKind.GLITCH, 2,
            listOf(ParamDef("amount", "Jumlah", 0f, 1f, 0.4f))),
        EffectDef("pixelate", "Pikselasi (Pixelate)", "Mengubah gambar menjadi kotak piksel", EffectCategory.DISTORT, ShaderKind.GLITCH, 3,
            listOf(ParamDef("size", "Ukuran", 2f, 64f, 12f))),
        EffectDef("vignette", "Vinyet (Vignette)", "Menggelapkan tepi bingkai", EffectCategory.COLOR, ShaderKind.COLOR, 1,
            listOf(ParamDef("strength", "Kekuatan", 0f, 1f, 0.6f))),
        EffectDef("grain", "Grain", "Butiran film analog", EffectCategory.COLOR, ShaderKind.COLOR, 2,
            listOf(ParamDef("amount", "Jumlah", 0f, 1f, 0.25f))),
        EffectDef(LUT, "LUT (.cube)", "Color grading dari berkas LUT 3D", EffectCategory.COLOR, ShaderKind.COLOR, 3,
            listOf(ParamDef("mix", "Campuran", 0f, 1f, 1f)), needsFile = true),
        EffectDef(DUCKING, "Ducking Audio", "Menurunkan audio lain saat layer ini bersuara", EffectCategory.AUDIO, null, 0,
            listOf(ParamDef("depth", "Kedalaman", 0f, 1f, 0.65f)))
    )

    fun find(id: String): EffectDef? = all.firstOrNull { it.id == id }

    fun defaults(def: EffectDef): Map<String, Float> = def.params.associate { it.key to it.default }

    fun create(def: EffectDef, file: String? = null): EffectInstance =
        EffectInstance(effectId = def.id, params = defaults(def), file = file)

    fun param(effect: EffectInstance, key: String): Float {
        val def = find(effect.effectId)?.params?.firstOrNull { it.key == key }
        return effect.params[key] ?: def?.default ?: 0f
    }
}
