package com.thurble.editor.domain

enum class CanvasPreset(val label: String, val width: Int, val height: Int) {
    PORTRAIT("9:16 Vertikal", 1080, 1920),
    LANDSCAPE("16:9 Lanskap", 1920, 1080),
    SQUARE("1:1 Persegi", 1080, 1080),
    FEED("4:5 Feed", 1080, 1350),
    CLASSIC("4:3 Klasik", 1440, 1080),
    CINEMA("21:9 Sinema", 2520, 1080)
}

enum class TemplateStyle(val label: String) {
    BLANK("Kosong"),
    TITLE_BOUNCE("Judul Bounce"),
    TYPEWRITER("Mesin Ketik"),
    WAVE("Gelombang"),
    SPOTLIGHT("Sorotan")
}

data class TemplateDef(val id: String, val name: String, val preset: CanvasPreset, val style: TemplateStyle) {
    fun build(projectName: String = name): ThurbleProject {
        var p = ThurbleProject(name = projectName, width = preset.width, height = preset.height)
        fun text(t: String, anim: TextPreset, size: Float) = LayerFactory.text(
            TextSpec(text = t, sizeFrac = size, preset = anim, strokeWidth = 0.04f, shadow = true),
            0L, 4f, 0.7f, p.layers.size
        )
        when (style) {
            TemplateStyle.BLANK -> Unit
            TemplateStyle.TITLE_BOUNCE -> p = p.addLayer(text("Judul Anda", TextPreset.BOUNCE, 0.09f))
            TemplateStyle.TYPEWRITER -> p = p.addLayer(text("Ketik cerita Anda di sini", TextPreset.TYPEWRITER, 0.06f))
            TemplateStyle.WAVE -> p = p.addLayer(text("Halo Dunia", TextPreset.WAVE, 0.09f))
            TemplateStyle.SPOTLIGHT -> {
                val shape = LayerFactory.shape(ShapeKind.ELLIPSE, 0L, 3)
                    .copy(base = mapOf(AnimProp.SCALE_X to 1.8f, AnimProp.SCALE_Y to 1.8f, AnimProp.OPACITY to 0.35f))
                p = p.addLayer(shape)
                p = p.addLayer(text("Sorotan", TextPreset.NONE, 0.08f))
            }
        }
        return p
    }
}

object Templates {
    val all: List<TemplateDef> = CanvasPreset.values().flatMap { preset ->
        TemplateStyle.values().map { style ->
            TemplateDef("${preset.name}_${style.name}", "${preset.label} - ${style.label}", preset, style)
        }
    }
}
