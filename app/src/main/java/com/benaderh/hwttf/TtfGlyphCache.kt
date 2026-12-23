package com.benaderh.hwttf

import android.content.res.AssetManager
import android.graphics.Matrix
import android.graphics.Path
import android.util.SparseArray
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TtfGlyphFont(bytes: ByteArray) {
    val unitsPerEm: Float
    var fallbackFont: TtfGlyphFont? = null
    private val buf: ByteBuffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
    private val glyfOffset: Int
    private val locaOffsets: IntArray
    private val cache = SparseArray<Path>()

    init {
        val numTables = buf.getShort(4).toInt() and 0xFFFF
        var headOff = 0
        var maxpOff = 0
        var locaOff = 0
        var gOff = 0
        for (i in 0 until numTables) {
            val rec = 12 + i * 16
            val tag = String(bytes, rec, 4, Charsets.US_ASCII)
            val off = buf.getInt(rec + 8)
            when (tag) {
                "head" -> headOff = off
                "maxp" -> maxpOff = off
                "loca" -> locaOff = off
                "glyf" -> gOff = off
            }
        }
        glyfOffset = gOff
        unitsPerEm = (buf.getShort(headOff + 18).toInt() and 0xFFFF).toFloat()
        val indexToLocFormat = buf.getShort(headOff + 50).toInt()
        val numGlyphs = buf.getShort(maxpOff + 4).toInt() and 0xFFFF
        locaOffsets = IntArray(numGlyphs + 1)
        if (indexToLocFormat == 0) {
            for (i in 0..numGlyphs) {
                locaOffsets[i] = (buf.getShort(locaOff + i * 2).toInt() and 0xFFFF) * 2
            }
        } else {
            for (i in 0..numGlyphs) {
                locaOffsets[i] = buf.getInt(locaOff + i * 4)
            }
        }
    }

    fun getPath(gid: Int): Path? {
        if (gid < 0 || gid + 1 >= locaOffsets.size) return null
        val cached = cache.get(gid)
        if (cached != null) return cached
        val start = locaOffsets[gid]
        val end = locaOffsets[gid + 1]
        if (end <= start) return null

        val path = buildGlyphPath(glyfOffset + start)
        if (path != null) cache.put(gid, path)
        return path
    }

    private fun buildGlyphPath(offset: Int): Path? {
        val numContours = buf.getShort(offset).toInt()
        if (numContours == 0) return null
        if (numContours > 0) {
            return buildSimpleGlyph(offset, numContours)
        }
        return buildCompositeGlyph(offset + 10)
    }

    private fun buildSimpleGlyph(offset: Int, numContours: Int): Path {
        var pos = offset + 10
        val endPts = IntArray(numContours)
        for (i in 0 until numContours) {
            endPts[i] = buf.getShort(pos).toInt() and 0xFFFF
            pos += 2
        }
        val numPoints = endPts[numContours - 1] + 1
        val instrLen = buf.getShort(pos).toInt() and 0xFFFF
        pos += 2 + instrLen

        val flags = IntArray(numPoints)
        var fi = 0
        while (fi < numPoints) {
            val f = buf.get(pos++).toInt() and 0xFF
            flags[fi++] = f
            if ((f and 0x08) != 0) {
                val rep = buf.get(pos++).toInt() and 0xFF
                for (r in 0 until rep) {
                    if (fi < numPoints) flags[fi++] = f
                }
            }
        }

        val xs = FloatArray(numPoints)
        var x = 0
        for (i in 0 until numPoints) {
            val f = flags[i]
            val dx = when {
                (f and 0x02) != 0 -> {
                    val v = buf.get(pos++).toInt() and 0xFF
                    if ((f and 0x10) != 0) v else -v
                }
                (f and 0x10) != 0 -> 0
                else -> {
                    val v = buf.getShort(pos).toInt()
                    pos += 2
                    v
                }
            }
            x += dx
            xs[i] = x.toFloat()
        }

        val ys = FloatArray(numPoints)
        var y = 0
        for (i in 0 until numPoints) {
            val f = flags[i]
            val dy = when {
                (f and 0x04) != 0 -> {
                    val v = buf.get(pos++).toInt() and 0xFF
                    if ((f and 0x20) != 0) v else -v
                }
                (f and 0x20) != 0 -> 0
                else -> {
                    val v = buf.getShort(pos).toInt()
                    pos += 2
                    v
                }
            }
            y += dy
            ys[i] = -y.toFloat() // Flip Y for Android Canvas
        }

        val path = Path()
        var startIdx = 0
        for (c in 0 until numContours) {
            val endIdx = endPts[c]
            val len = endIdx - startIdx + 1
            if (len <= 0) {
                startIdx = endIdx + 1
                continue
            }

            fun onCurve(idx: Int): Boolean = (flags[idx] and 0x01) != 0

            // Find starting on-curve point (or midpoint between first two off-curve points)
            val firstOn = onCurve(startIdx)
            val lastOn = onCurve(endIdx)
            var curX: Float
            var curY: Float
            var loopStart: Int
            if (firstOn) {
                curX = xs[startIdx]
                curY = ys[startIdx]
                loopStart = 1
            } else if (lastOn) {
                curX = xs[endIdx]
                curY = ys[endIdx]
                loopStart = 0
            } else {
                curX = (xs[startIdx] + xs[endIdx]) * 0.5f
                curY = (ys[startIdx] + ys[endIdx]) * 0.5f
                loopStart = 0
            }
            path.moveTo(curX, curY)

            var step = loopStart
            while (step < len) {
                val pIdx = startIdx + step
                if (onCurve(pIdx)) {
                    path.lineTo(xs[pIdx], ys[pIdx])
                    step++
                } else {
                    val nextStep = (step + 1) % len
                    val nIdx = startIdx + nextStep
                    if (onCurve(nIdx)) {
                        path.quadTo(xs[pIdx], ys[pIdx], xs[nIdx], ys[nIdx])
                        step += 2
                    } else {
                        val midX = (xs[pIdx] + xs[nIdx]) * 0.5f
                        val midY = (ys[pIdx] + ys[nIdx]) * 0.5f
                        path.quadTo(xs[pIdx], ys[pIdx], midX, midY)
                        step += 1
                    }
                }
            }
            path.close()
            startIdx = endIdx + 1
        }
        return path
    }

    private fun buildCompositeGlyph(startPos: Int): Path {
        val path = Path()
        var pos = startPos
        val matrix = Matrix()
        while (true) {
            val flags = buf.getShort(pos).toInt() and 0xFFFF
            val gid = buf.getShort(pos + 2).toInt() and 0xFFFF
            pos += 4

            var arg1 = 0
            var arg2 = 0
            if ((flags and 0x0001) != 0) {
                arg1 = buf.getShort(pos).toInt()
                arg2 = buf.getShort(pos + 2).toInt()
                pos += 4
            } else {
                arg1 = buf.get(pos).toInt()
                arg2 = buf.get(pos + 1).toInt()
                pos += 2
            }

            var a = 1f
            var b = 0f
            var c = 0f
            var d = 1f
            if ((flags and 0x0008) != 0) {
                val s = buf.getShort(pos).toFloat() / 16384f
                pos += 2
                a = s
                d = s
            } else if ((flags and 0x0040) != 0) {
                a = buf.getShort(pos).toFloat() / 16384f
                d = buf.getShort(pos + 2).toFloat() / 16384f
                pos += 4
            } else if ((flags and 0x0080) != 0) {
                a = buf.getShort(pos).toFloat() / 16384f
                b = buf.getShort(pos + 2).toFloat() / 16384f
                c = buf.getShort(pos + 4).toFloat() / 16384f
                d = buf.getShort(pos + 6).toFloat() / 16384f
                pos += 8
            }

            val sub = getPath(gid) ?: fallbackFont?.getPath(gid)
            if (sub != null) {
                val dx = if ((flags and 0x0002) != 0) arg1.toFloat() else 0f
                val dy = if ((flags and 0x0002) != 0) -arg2.toFloat() else 0f
                matrix.setValues(floatArrayOf(a, -b, dx, -c, d, dy, 0f, 0f, 1f))
                path.addPath(sub, matrix)
            }
            if ((flags and 0x0020) == 0) break
        }
        return path
    }
}

object TtfGlyphCache {
    private val fonts = HashMap<String, Array<TtfGlyphFont>>()

    fun init(am: AssetManager) {
        if (fonts.isNotEmpty()) return
        for (r in listOf("hafs", "warsh")) {
            val ndFont = TtfGlyphFont(am.open("${r}_nd.ttf").use { it.readBytes() })
            val doFont = TtfGlyphFont(am.open("${r}_do.ttf").use { it.readBytes() })
            ndFont.fallbackFont = doFont
            val arr = arrayOf(
                ndFont,
                doFont,
                TtfGlyphFont(am.open("${r}_dag.ttf").use { it.readBytes() }),
                TtfGlyphFont(am.open("${r}_waqf.ttf").use { it.readBytes() })
            )
            fonts[r] = arr
        }
    }

    fun getFont(riwaya: String, layer: Int): TtfGlyphFont = fonts[riwaya]!![layer]
}
