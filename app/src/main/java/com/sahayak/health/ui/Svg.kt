package com.sahayak.health.ui

import android.graphics.Path
import android.graphics.RectF

/**
 * A small SVG reader for the line icons in Arav's design (24-unit grid, 2-unit strokes).
 * Understands path data (M L H V C S Q T A Z, absolute and relative), circles and
 * rounded rectangles, written as a tiny list: "p:<d>", "c:cx,cy,r", "r:x,y,w,h,rx",
 * and "f:" in front of any of them to fill it instead of stroking it.
 */
object Svg {
    class Shape(val path: Path, val filled: Boolean)

    private val cache = HashMap<String, List<Shape>>()

    fun shapes(spec: String): List<Shape> = cache[spec] ?: parse(spec).also { cache[spec] = it }

    private fun parse(spec: String): List<Shape> {
        val out = ArrayList<Shape>()
        for (raw in spec.split('|')) {
            var item = raw.trim()
            if (item.isEmpty()) continue
            var filled = false
            if (item.startsWith("f:")) { filled = true; item = item.substring(2) }
            val kind = item.substring(0, 2)
            val body = item.substring(2)
            val path = when (kind) {
                "p:" -> pathData(body)
                "c:" -> { val n = nums(body); Path().apply { addCircle(n[0], n[1], n[2], Path.Direction.CW) } }
                "r:" -> {
                    val n = nums(body); val rx = if (n.size > 4) n[4] else 0f
                    Path().apply { addRoundRect(RectF(n[0], n[1], n[0] + n[2], n[1] + n[3]), rx, rx, Path.Direction.CW) }
                }
                else -> Path()
            }
            out += Shape(path, filled)
        }
        return out
    }

    private fun nums(s: String): FloatArray {
        val r = ArrayList<Float>()
        val m = NUM.findAll(s)
        for (x in m) r += x.value.toFloat()
        return r.toFloatArray()
    }

    private val NUM = Regex("-?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")

    /** Splits path data into commands and numbers, including the SVG arc flag shorthand like "0 0 1". */
    private fun tokens(d: String): List<Any> {
        val out = ArrayList<Any>()
        var i = 0
        var cmd = ' '
        var argIndex = 0
        while (i < d.length) {
            val ch = d[i]
            when {
                ch.isLetter() && ch != 'e' && ch != 'E' -> { out += ch; cmd = ch; argIndex = 0; i++ }
                ch == ',' || ch.isWhitespace() -> i++
                else -> {
                    // Arc flags (4th and 5th arc numbers) are single digits that may have no space after them.
                    val isArc = cmd == 'a' || cmd == 'A'
                    val pos = argIndex % 7
                    if (isArc && (pos == 3 || pos == 4) && (ch == '0' || ch == '1')) {
                        out += (ch - '0').toFloat(); i++; argIndex++
                        continue
                    }
                    val m = NUM.find(d, i)
                    if (m == null || m.range.first != i) { i++; continue }
                    out += m.value.toFloat()
                    i = m.range.last + 1
                    argIndex++
                }
            }
        }
        return out
    }

    fun pathData(d: String): Path {
        val p = Path()
        val t = tokens(d)
        var i = 0
        var cmd = 'M'
        var x = 0f; var y = 0f
        var sx = 0f; var sy = 0f
        var lcx = 0f; var lcy = 0f   // last control point, for S and T
        var lastCubic = false; var lastQuad = false
        fun n(): Float { val v = t[i] as Float; i++; return v }
        while (i < t.size) {
            val tok = t[i]
            if (tok is Char) { cmd = tok; i++; if (cmd == 'z' || cmd == 'Z') { p.close(); x = sx; y = sy; lastCubic = false; lastQuad = false; continue } }
            if (i >= t.size || t[i] !is Float) continue
            val rel = cmd.isLowerCase()
            var cubic = false; var quad = false
            when (cmd.uppercaseChar()) {
                'M' -> {
                    var nx = n(); var ny = n(); if (rel) { nx += x; ny += y }
                    p.moveTo(nx, ny); x = nx; y = ny; sx = x; sy = y
                    cmd = if (rel) 'l' else 'L'   // further pairs are lines
                }
                'L' -> { var nx = n(); var ny = n(); if (rel) { nx += x; ny += y }; p.lineTo(nx, ny); x = nx; y = ny }
                'H' -> { var nx = n(); if (rel) nx += x; p.lineTo(nx, y); x = nx }
                'V' -> { var ny = n(); if (rel) ny += y; p.lineTo(x, ny); y = ny }
                'C' -> {
                    var x1 = n(); var y1 = n(); var x2 = n(); var y2 = n(); var nx = n(); var ny = n()
                    if (rel) { x1 += x; y1 += y; x2 += x; y2 += y; nx += x; ny += y }
                    p.cubicTo(x1, y1, x2, y2, nx, ny); lcx = x2; lcy = y2; x = nx; y = ny; cubic = true
                }
                'S' -> {
                    var x2 = n(); var y2 = n(); var nx = n(); var ny = n()
                    if (rel) { x2 += x; y2 += y; nx += x; ny += y }
                    val x1 = if (lastCubic) 2 * x - lcx else x; val y1 = if (lastCubic) 2 * y - lcy else y
                    p.cubicTo(x1, y1, x2, y2, nx, ny); lcx = x2; lcy = y2; x = nx; y = ny; cubic = true
                }
                'Q' -> {
                    var x1 = n(); var y1 = n(); var nx = n(); var ny = n()
                    if (rel) { x1 += x; y1 += y; nx += x; ny += y }
                    p.quadTo(x1, y1, nx, ny); lcx = x1; lcy = y1; x = nx; y = ny; quad = true
                }
                'T' -> {
                    var nx = n(); var ny = n(); if (rel) { nx += x; ny += y }
                    val x1 = if (lastQuad) 2 * x - lcx else x; val y1 = if (lastQuad) 2 * y - lcy else y
                    p.quadTo(x1, y1, nx, ny); lcx = x1; lcy = y1; x = nx; y = ny; quad = true
                }
                'A' -> {
                    val rx = n(); val ry = n(); val rot = n(); val large = n() != 0f; val sweep = n() != 0f
                    var nx = n(); var ny = n(); if (rel) { nx += x; ny += y }
                    arc(p, x, y, nx, ny, rx, ry, rot, large, sweep); x = nx; y = ny
                }
                else -> i++
            }
            lastCubic = cubic; lastQuad = quad
        }
        return p
    }

    /** SVG endpoint arc to cubic Bézier curves (the standard conversion from the SVG spec, appendix F.6). */
    private fun arc(p: Path, x1: Float, y1: Float, x2: Float, y2: Float, rx0: Float, ry0: Float, angle: Float, large: Boolean, sweep: Boolean) {
        if (x1 == x2 && y1 == y2) return
        var rx = Math.abs(rx0.toDouble()); var ry = Math.abs(ry0.toDouble())
        if (rx == 0.0 || ry == 0.0) { p.lineTo(x2, y2); return }
        val phi = Math.toRadians(angle.toDouble())
        val cos = Math.cos(phi); val sin = Math.sin(phi)
        val dx = (x1 - x2) / 2.0; val dy = (y1 - y2) / 2.0
        val x1p = cos * dx + sin * dy; val y1p = -sin * dx + cos * dy
        val lambda = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry)
        if (lambda > 1) { val s = Math.sqrt(lambda); rx *= s; ry *= s }
        val num = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p
        val den = rx * rx * y1p * y1p + ry * ry * x1p * x1p
        var coef = Math.sqrt(Math.max(0.0, num / den))
        if (large == sweep) coef = -coef
        val cxp = coef * rx * y1p / ry; val cyp = -coef * ry * x1p / rx
        val cx = cos * cxp - sin * cyp + (x1 + x2) / 2.0
        val cy = sin * cxp + cos * cyp + (y1 + y2) / 2.0
        fun ang(ux: Double, uy: Double, vx: Double, vy: Double): Double {
            val a = Math.atan2(ux * vy - uy * vx, ux * vx + uy * vy)
            return a
        }
        val t1 = ang(1.0, 0.0, (x1p - cxp) / rx, (y1p - cyp) / ry)
        var dt = ang((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry)
        if (!sweep && dt > 0) dt -= 2 * Math.PI else if (sweep && dt < 0) dt += 2 * Math.PI
        val segs = Math.ceil(Math.abs(dt) / (Math.PI / 2)).toInt().coerceAtLeast(1)
        val step = dt / segs
        val k = 4.0 / 3.0 * Math.tan(step / 4)
        var a = t1
        for (s in 0 until segs) {
            val b = a + step
            val ca = Math.cos(a); val sa = Math.sin(a); val cb = Math.cos(b); val sb = Math.sin(b)
            // Points on the unit circle, then scaled, rotated and moved.
            val p1x = ca - k * sa; val p1y = sa + k * ca
            val p2x = cb + k * sb; val p2y = sb - k * cb
            fun mx(ux: Double, uy: Double) = (cos * rx * ux - sin * ry * uy + cx).toFloat()
            fun my(ux: Double, uy: Double) = (sin * rx * ux + cos * ry * uy + cy).toFloat()
            p.cubicTo(mx(p1x, p1y), my(p1x, p1y), mx(p2x, p2y), my(p2x, p2y), if (s == segs - 1) x2 else mx(cb, sb), if (s == segs - 1) y2 else my(cb, sb))
            a = b
        }
    }
}
