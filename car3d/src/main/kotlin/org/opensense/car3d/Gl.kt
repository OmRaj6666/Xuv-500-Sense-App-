package org.opensense.car3d

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The few OpenGL ES 3.0 calls the car needs. Kept behind an interface so the drawing can be checked without a phone. */
interface Gl {
    fun program(vertex: String, fragment: String): Int
    fun uniform(program: Int, name: String): Int
    /** @return a vertex array. Each attribute is location, size, type, normalised, stride, offset. */
    fun mesh(vertices: ByteBuffer, attributes: List<IntArray>, indices: ByteBuffer): Int
    /** Fills one square picture per value, each painted by [program] with that value at [location], and keeps them ready for the car to look up. */
    fun paint(program: Int, location: Int, values: FloatArray, size: Int)
    fun use(program: Int)
    fun set(location: Int, value: Float)
    fun set(location: Int, value: Int)
    fun set3(location: Int, x: Float, y: Float, z: Float)
    fun setAll(location: Int, values: FloatArray)
    fun setMatrix(location: Int, value: FloatArray)
    fun draw(mesh: Int, first: Int, count: Int, wide: Boolean)
    fun enable(what: Int, on: Boolean)
    fun cullFace(face: Int)
    fun writeDepth(on: Boolean)
    /** Blends colours that are already multiplied by their transparency. */
    fun blendOver()
    fun viewport(width: Int, height: Int)
    fun clear(mask: Int)
    /** Uploads an RGBA 8-bit image as a 2D texture and returns its ID (0 if unsupported). */
    fun uploadTexture2D(rgba: ByteArray, width: Int, height: Int): Int = 0
    fun bindTexture2D(unit: Int, texture: Int) {}
    fun deleteTexture(texture: Int) {}

    companion object {
        const val DEPTH_TEST = 0x0B71; const val CULL_FACE = 0x0B44; const val BLEND = 0x0BE2
        const val FRONT = 0x0404; const val BACK = 0x0405
        const val COLOR = 0x4000; const val DEPTH = 0x0100
        const val SHORT = 0x1402; const val UNSIGNED_BYTE = 0x1401; const val FLOAT = 0x1406
    }
}
class GlException(message: String) : RuntimeException(message)

internal class DeviceGl : Gl {
    override fun program(vertex: String, fragment: String): Int {
        val program = GLES30.glCreateProgram()
        for ((type, source) in listOf(GLES30.GL_VERTEX_SHADER to vertex, GLES30.GL_FRAGMENT_SHADER to fragment)) {
            val shader = GLES30.glCreateShader(type)
            GLES30.glShaderSource(shader, source); GLES30.glCompileShader(shader)
            val ok = IntArray(1); GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) throw GlException("shader: ${GLES30.glGetShaderInfoLog(shader)}")
            GLES30.glAttachShader(program, shader); GLES30.glDeleteShader(shader)
        }
        GLES30.glLinkProgram(program)
        val ok = IntArray(1); GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) throw GlException("link: ${GLES30.glGetProgramInfoLog(program)}")
        return program
    }
    override fun uniform(program: Int, name: String) = GLES30.glGetUniformLocation(program, name)
    override fun mesh(vertices: ByteBuffer, attributes: List<IntArray>, indices: ByteBuffer): Int {
        val array = IntArray(1); GLES30.glGenVertexArrays(1, array, 0); GLES30.glBindVertexArray(array[0])
        val buffers = IntArray(2); GLES30.glGenBuffers(2, buffers, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buffers[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.remaining(), vertices, GLES30.GL_STATIC_DRAW)
        for ((location, size, type, normalised, stride, offset) in attributes.map { Attribute(it) }) {
            GLES30.glEnableVertexAttribArray(location)
            GLES30.glVertexAttribPointer(location, size, type, normalised == 1, stride, offset)
        }
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, buffers[1])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.remaining(), indices, GLES30.GL_STATIC_DRAW)
        GLES30.glBindVertexArray(0)
        return array[0]
    }
    private data class Attribute(val location: Int, val size: Int, val type: Int, val normalised: Int, val stride: Int, val offset: Int) {
        constructor(v: IntArray) : this(v[0], v[1], v[2], v[3], v[4], v[5])
    }
    override fun paint(program: Int, location: Int, values: FloatArray, size: Int) {
        val id = IntArray(1); val array = GLES30.GL_TEXTURE_2D_ARRAY
        GLES30.glGenTextures(1, id, 0); GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(array, id[0])
        // Ten bits a colour, and always paintable in OpenGL ES 3.0.
        GLES30.glTexStorage3D(array, 1, GLES30.GL_RGB10_A2, size, size, values.size)
        for ((name, value) in listOf(GLES30.GL_TEXTURE_MIN_FILTER to GLES30.GL_LINEAR, GLES30.GL_TEXTURE_MAG_FILTER to GLES30.GL_LINEAR, GLES30.GL_TEXTURE_WRAP_S to GLES30.GL_CLAMP_TO_EDGE, GLES30.GL_TEXTURE_WRAP_T to GLES30.GL_CLAMP_TO_EDGE)) GLES30.glTexParameteri(array, name, value)
        val frame = IntArray(1); GLES30.glGenFramebuffers(1, frame, 0); GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, frame[0])
        GLES30.glDisable(GLES30.GL_BLEND); GLES30.glDisable(GLES30.GL_DEPTH_TEST); GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glViewport(0, 0, size, size); GLES30.glUseProgram(program); GLES30.glBindVertexArray(0)
        for (layer in values.indices) {
            GLES30.glFramebufferTextureLayer(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, id[0], 0, layer)
            if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) throw GlException("studio lights")
            GLES30.glUniform1f(location, values[layer]); GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0); GLES30.glDeleteFramebuffers(1, frame, 0)
    }
    override fun use(program: Int) = GLES30.glUseProgram(program)
    override fun set(location: Int, value: Float) = GLES30.glUniform1f(location, value)
    override fun set(location: Int, value: Int) = GLES30.glUniform1i(location, value)
    override fun set3(location: Int, x: Float, y: Float, z: Float) = GLES30.glUniform3f(location, x, y, z)
    override fun setAll(location: Int, values: FloatArray) = GLES30.glUniform1fv(location, values.size, values, 0)
    override fun setMatrix(location: Int, value: FloatArray) = GLES30.glUniformMatrix4fv(location, 1, false, value, 0)
    override fun draw(mesh: Int, first: Int, count: Int, wide: Boolean) {
        GLES30.glBindVertexArray(mesh)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, count, if (wide) GLES30.GL_UNSIGNED_INT else GLES30.GL_UNSIGNED_SHORT, first * if (wide) 4 else 2)
    }
    override fun enable(what: Int, on: Boolean) = if (on) GLES30.glEnable(what) else GLES30.glDisable(what)
    override fun cullFace(face: Int) = GLES30.glCullFace(face)
    override fun writeDepth(on: Boolean) = GLES30.glDepthMask(on)
    override fun blendOver() { GLES30.glEnable(GLES30.GL_BLEND); GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA) }
    override fun viewport(width: Int, height: Int) = GLES30.glViewport(0, 0, width, height)
    override fun clear(mask: Int) { GLES30.glClearColor(0f, 0f, 0f, 0f); GLES30.glClear(mask) }
    override fun uploadTexture2D(rgba: ByteArray, width: Int, height: Int): Int {
        val ids = IntArray(1); GLES30.glGenTextures(1, ids, 0)
        val buf = bytes(rgba.size).apply { put(rgba); flip() }
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, width, height, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        return ids[0]
    }
    override fun bindTexture2D(unit: Int, texture: Int) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }
    override fun deleteTexture(texture: Int) { if (texture != 0) GLES30.glDeleteTextures(1, intArrayOf(texture), 0) }
}

internal fun bytes(size: Int): ByteBuffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
