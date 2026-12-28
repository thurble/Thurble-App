package com.thurble.editor.render

import android.opengl.GLES30

/** Pembungkus program GLSL ES 3.0: compile, link, dan setter uniform dengan cache lokasi. */
class ShaderProgram(vertexSource: String, fragmentSource: String) {
    val id: Int
    private val locations = HashMap<String, Int>()

    init {
        val vs = compile(GLES30.GL_VERTEX_SHADER, vertexSource)
        val fs = compile(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
        id = GLES30.glCreateProgram()
        GLES30.glAttachShader(id, vs)
        GLES30.glAttachShader(id, fs)
        GLES30.glLinkProgram(id)
        val status = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, status, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (status[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(id)
            GLES30.glDeleteProgram(id)
            throw IllegalStateException("Gagal link shader: $log")
        }
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            throw IllegalStateException("Gagal compile shader: $log")
        }
        return shader
    }

    fun use() = GLES30.glUseProgram(id)

    private fun loc(name: String): Int = locations.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }

    fun setInt(name: String, v: Int) = GLES30.glUniform1i(loc(name), v)
    fun setFloat(name: String, v: Float) = GLES30.glUniform1f(loc(name), v)
    fun setVec2(name: String, x: Float, y: Float) = GLES30.glUniform2f(loc(name), x, y)
    fun setMat4(name: String, m: FloatArray) = GLES30.glUniformMatrix4fv(loc(name), 1, false, m, 0)

    fun delete() = GLES30.glDeleteProgram(id)
}

object ShaderSources {
    const val VERTEX = """#version 300 es
layout(location = 0) in vec2 aPos;
uniform mat4 uMvp;
out vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = uMvp * vec4(aPos, 0.0, 1.0);
}
"""

    private const val PASS0_BODY = """
precision highp float;
in vec2 vUv;
out vec4 o;
#ifdef OES
precision mediump samplerExternalOES;
uniform samplerExternalOES uTex;
#else
uniform sampler2D uTex;
#endif
uniform vec2 uFit;
uniform vec2 uCanvasPx;
uniform float uRadius;
uniform float uFlipY;
uniform mat4 uTexMat;
void main() {
    vec2 p = (vUv - 0.5) / uFit + 0.5;
    if (p.x < 0.0 || p.x > 1.0 || p.y < 0.0 || p.y > 1.0) {
        o = vec4(0.0);
        return;
    }
    vec2 sizePx = uFit * uCanvasPx;
    float r = clamp(uRadius, 0.0, 0.5) * min(sizePx.x, sizePx.y);
    vec2 q = abs(p - 0.5) * sizePx - (sizePx * 0.5 - vec2(r));
    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    float aa = 1.0 - smoothstep(-1.0, 0.5, d);
    vec2 uv = p;
#ifdef OES
    uv = (uTexMat * vec4(p, 0.0, 1.0)).xy;
#else
    if (uFlipY > 0.5) uv.y = 1.0 - uv.y;
#endif
    vec4 c = texture(uTex, uv);
    o = vec4(c.rgb * aa, c.a * aa);
}
"""

    const val PASS0_2D = "#version 300 es\n$PASS0_BODY"
    const val PASS0_OES = "#version 300 es\n#extension GL_OES_EGL_image_external_essl3 : require\n#define OES 1\n$PASS0_BODY"

    const val COMPOSITE = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 o;
uniform sampler2D uTex;
uniform float uOpacity;
void main() {
    o = texture(uTex, vUv) * uOpacity;
}
"""
}
