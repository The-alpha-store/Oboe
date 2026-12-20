package com.example.gl

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interleaved VBO/IBO mesh container (stride = 8 floats: pos3 + normal3 + uv2).
 */
class GlMesh(vertices: FloatArray, indices: ShortArray) {
  val indexCount: Int = indices.size
  private val vao = IntArray(1)
  private val vbo = IntArray(1)
  private val ibo = IntArray(1)

  init {
    val vBuf: FloatBuffer =
      ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(vertices)
        position(0)
      }
    val iBuf: ShortBuffer =
      ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().apply {
        put(indices)
        position(0)
      }

    GLES30.glGenVertexArrays(1, vao, 0)
    GLES30.glGenBuffers(1, vbo, 0)
    GLES30.glGenBuffers(1, ibo, 0)

    GLES30.glBindVertexArray(vao[0])
    GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
    GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, vBuf, GLES30.GL_STATIC_DRAW)

    GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo[0])
    GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, iBuf, GLES30.GL_STATIC_DRAW)

    val stride = 8 * 4
    GLES30.glEnableVertexAttribArray(0)
    GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
    GLES30.glEnableVertexAttribArray(1)
    GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
    GLES30.glEnableVertexAttribArray(2)
    GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)

    GLES30.glBindVertexArray(0)
  }

  fun draw() {
    GLES30.glBindVertexArray(vao[0])
    GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_SHORT, 0)
    GLES30.glBindVertexArray(0)
  }

  fun release() {
    GLES30.glDeleteVertexArrays(1, vao, 0)
    GLES30.glDeleteBuffers(1, vbo, 0)
    GLES30.glDeleteBuffers(1, ibo, 0)
  }
}

object MeshBuilder {

  private fun MutableList<Float>.pushVert(
    px: Float, py: Float, pz: Float,
    nx: Float, ny: Float, nz: Float,
    u: Float, v: Float,
  ) {
    add(px); add(py); add(pz)
    add(nx); add(ny); add(nz)
    add(u); add(v)
  }

  fun createFloorQuad(halfSize: Float = 9.0f): GlMesh {
    val v = floatArrayOf(
      -halfSize, 0f, -halfSize, 0f, 1f, 0f, 0f, 0f,
      halfSize, 0f, -halfSize, 0f, 1f, 0f, 1f, 0f,
      halfSize, 0f, halfSize, 0f, 1f, 0f, 1f, 1f,
      -halfSize, 0f, halfSize, 0f, 1f, 0f, 0f, 1f,
    )
    val idx = shortArrayOf(0, 2, 1, 0, 3, 2)
    return GlMesh(v, idx)
  }

  /**
   * Upright quad facing +Z with UVs aligned to Android Bitmap texImage2D (v=0 top, v=1 bottom).
   */
  fun createScreenQuad(width: Float, height: Float): GlMesh {
    val hw = width * 0.5f
    val hh = height * 0.5f
    val v = floatArrayOf(
      -hw, -hh, 0f, 0f, 0f, 1f, 0f, 1f,
      hw, -hh, 0f, 0f, 0f, 1f, 1f, 1f,
      hw, hh, 0f, 0f, 0f, 1f, 1f, 0f,
      -hw, hh, 0f, 0f, 0f, 1f, 0f, 0f,
    )
    val idx = shortArrayOf(0, 1, 2, 0, 2, 3)
    return GlMesh(v, idx)
  }

  fun createBox(w: Float, h: Float, d: Float): GlMesh {
    val x = w * 0.5f
    val y = h * 0.5f
    val z = d * 0.5f
    val verts = mutableListOf<Float>()
    val idxs = mutableListOf<Short>()

    fun face(
      p0: FloatArray, p1: FloatArray, p2: FloatArray, p3: FloatArray,
      n: FloatArray,
    ) {
      val base = (verts.size / 8).toShort()
      verts.pushVert(p0[0], p0[1], p0[2], n[0], n[1], n[2], 0f, 0f)
      verts.pushVert(p1[0], p1[1], p1[2], n[0], n[1], n[2], 1f, 0f)
      verts.pushVert(p2[0], p2[1], p2[2], n[0], n[1], n[2], 1f, 1f)
      verts.pushVert(p3[0], p3[1], p3[2], n[0], n[1], n[2], 0f, 1f)
      idxs.add(base); idxs.add((base + 1).toShort()); idxs.add((base + 2).toShort())
      idxs.add(base); idxs.add((base + 2).toShort()); idxs.add((base + 3).toShort())
    }

    // Top (+Y)
    face(floatArrayOf(-x, y, z), floatArrayOf(x, y, z), floatArrayOf(x, y, -z), floatArrayOf(-x, y, -z), floatArrayOf(0f, 1f, 0f))
    // Bottom (-Y)
    face(floatArrayOf(-x, -y, -z), floatArrayOf(x, -y, -z), floatArrayOf(x, -y, z), floatArrayOf(-x, -y, z), floatArrayOf(0f, -1f, 0f))
    // Front (+Z)
    face(floatArrayOf(-x, -y, z), floatArrayOf(x, -y, z), floatArrayOf(x, y, z), floatArrayOf(-x, y, z), floatArrayOf(0f, 0f, 1f))
    // Back (-Z)
    face(floatArrayOf(x, -y, -z), floatArrayOf(-x, -y, -z), floatArrayOf(-x, y, -z), floatArrayOf(x, y, -z), floatArrayOf(0f, 0f, -1f))
    // Right (+X)
    face(floatArrayOf(x, -y, z), floatArrayOf(x, -y, -z), floatArrayOf(x, y, -z), floatArrayOf(x, y, z), floatArrayOf(1f, 0f, 0f))
    // Left (-X)
    face(floatArrayOf(-x, -y, -z), floatArrayOf(-x, -y, z), floatArrayOf(-x, y, z), floatArrayOf(-x, y, -z), floatArrayOf(-1f, 0f, 0f))

    return GlMesh(verts.toFloatArray(), idxs.toShortArray())
  }

  fun createDisc(radius: Float, segments: Int = 64): GlMesh {
    val verts = mutableListOf<Float>()
    val idxs = mutableListOf<Short>()
    verts.pushVert(0f, 0f, 0f, 0f, 1f, 0f, 0.5f, 0.5f)
    for (i in 0..segments) {
      val a = (i.toDouble() / segments) * 2.0 * PI
      val ca = cos(a).toFloat()
      val sa = sin(a).toFloat()
      verts.pushVert(ca * radius, 0f, sa * radius, 0f, 1f, 0f, 0.5f + 0.5f * ca, 0.5f + 0.5f * sa)
    }
    for (i in 1..segments) {
      idxs.add(0)
      idxs.add((i + 1).toShort())
      idxs.add(i.toShort())
    }
    return GlMesh(verts.toFloatArray(), idxs.toShortArray())
  }

  fun createCylinder(radius: Float, height: Float, segments: Int = 48): GlMesh {
    val verts = mutableListOf<Float>()
    val idxs = mutableListOf<Short>()
    val halfH = height * 0.5f

    // Side wall
    for (i in 0..segments) {
      val u = i.toFloat() / segments
      val a = u * 2.0 * PI
      val ca = cos(a).toFloat()
      val sa = sin(a).toFloat()
      verts.pushVert(ca * radius, -halfH, sa * radius, ca, 0f, sa, u, 0f)
      verts.pushVert(ca * radius, halfH, sa * radius, ca, 0f, sa, u, 1f)
    }
    for (i in 0 until segments) {
      val b = (i * 2).toShort()
      idxs.add(b); idxs.add((b + 1).toShort()); idxs.add((b + 3).toShort())
      idxs.add(b); idxs.add((b + 3).toShort()); idxs.add((b + 2).toShort())
    }

    // Top cap
    val topCenter = (verts.size / 8).toShort()
    verts.pushVert(0f, halfH, 0f, 0f, 1f, 0f, 0.5f, 0.5f)
    for (i in 0..segments) {
      val a = (i.toDouble() / segments) * 2.0 * PI
      val ca = cos(a).toFloat()
      val sa = sin(a).toFloat()
      verts.pushVert(ca * radius, halfH, sa * radius, 0f, 1f, 0f, 0.5f + 0.5f * ca, 0.5f + 0.5f * sa)
    }
    for (i in 1..segments) {
      idxs.add(topCenter)
      idxs.add((topCenter + i + 1).toShort())
      idxs.add((topCenter + i).toShort())
    }

    return GlMesh(verts.toFloatArray(), idxs.toShortArray())
  }

  /**
   * Segmented torus arc lying flat on the XZ plane (centered at origin).
   * UV.x runs 0..1 along the arc sweep for dynamic LED progress rendering.
   */
  fun createTorusArc(
    majorRadius: Float,
    minorRadius: Float,
    startDeg: Float = 0f,
    sweepDeg: Float = 360f,
    arcSegs: Int = 64,
    tubeSegs: Int = 10,
  ): GlMesh {
    val verts = mutableListOf<Float>()
    val idxs = mutableListOf<Short>()

    for (i in 0..arcSegs) {
      val u = i.toFloat() / arcSegs
      val theta = ((startDeg + u * sweepDeg) * PI / 180.0)
      val ct = cos(theta).toFloat()
      val st = sin(theta).toFloat()

      for (j in 0..tubeSegs) {
        val v = j.toFloat() / tubeSegs
        val phi = v * 2.0 * PI
        val cp = cos(phi).toFloat()
        val sp = sin(phi).toFloat()

        val r = majorRadius + minorRadius * cp
        val px = r * ct
        val py = minorRadius * sp
        val pz = r * st
        verts.pushVert(px, py, pz, cp * ct, sp, cp * st, u, v)
      }
    }

    val ringStride = tubeSegs + 1
    for (i in 0 until arcSegs) {
      for (j in 0 until tubeSegs) {
        val a = (i * ringStride + j).toShort()
        val b = ((i + 1) * ringStride + j).toShort()
        val c = ((i + 1) * ringStride + j + 1).toShort()
        val d = (i * ringStride + j + 1).toShort()
        idxs.add(a); idxs.add(b); idxs.add(c)
        idxs.add(a); idxs.add(c); idxs.add(d)
      }
    }
    return GlMesh(verts.toFloatArray(), idxs.toShortArray())
  }

  /**
   * Articulated S-shaped metallic tonearm tube swept along a polyline of 3D points.
   */
  fun createTubeAlongPath(points: List<FloatArray>, radius: Float, tubeSegs: Int = 10): GlMesh {
    val verts = mutableListOf<Float>()
    val idxs = mutableListOf<Short>()
    for (i in points.indices) {
      val p = points[i]
      val pPrev = points[(i - 1).coerceAtLeast(0)]
      val pNext = points[(i + 1).coerceAtMost(points.lastIndex)]
      var tx = pNext[0] - pPrev[0]
      var ty = pNext[1] - pPrev[1]
      var tz = pNext[2] - pPrev[2]
      val tLen = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-5f)
      tx /= tLen; ty /= tLen; tz /= tLen

      // Pick stable up vector
      var bx = -tz
      var by = 0f
      var bz = tx
      val bLen = sqrt(bx * bx + bz * bz).coerceAtLeast(1e-5f)
      bx /= bLen; bz /= bLen
      // n = b x t
      val nx = by * tz - bz * ty
      val ny = bz * tx - bx * tz
      val nz = bx * ty - by * tx

      val u = i.toFloat() / (points.size - 1).coerceAtLeast(1)
      for (j in 0..tubeSegs) {
        val v = j.toFloat() / tubeSegs
        val a = v * 2.0 * PI
        val ca = cos(a).toFloat()
        val sa = sin(a).toFloat()
        val rx = bx * ca + nx * sa
        val ry = by * ca + ny * sa
        val rz = bz * ca + nz * sa
        verts.pushVert(p[0] + rx * radius, p[1] + ry * radius, p[2] + rz * radius, rx, ry, rz, u, v)
      }
    }
    val ringStride = tubeSegs + 1
    for (i in 0 until points.size - 1) {
      for (j in 0 until tubeSegs) {
        val a = (i * ringStride + j).toShort()
        val b = ((i + 1) * ringStride + j).toShort()
        val c = ((i + 1) * ringStride + j + 1).toShort()
        val d = (i * ringStride + j + 1).toShort()
        idxs.add(a); idxs.add(b); idxs.add(c)
        idxs.add(a); idxs.add(c); idxs.add(d)
      }
    }
    return GlMesh(verts.toFloatArray(), idxs.toShortArray())
  }
}
