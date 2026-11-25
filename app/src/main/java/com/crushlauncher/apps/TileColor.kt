package com.crushlauncher.apps

private const val DEFAULT_TILE = 0xFF1B1B22.toInt()
private const val MAX_LUMINANCE = 0.18 // white text keeps >= 4.5:1 contrast at or below this

private fun lin(c: Int): Double = (c / 255.0).let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }

private fun luminance(r: Int, g: Int, b: Int) = 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)

/** Average colour of the opaque ARGB [pixels], darkened until white text is readable on it. Returns opaque ARGB. */
fun tileColor(pixels: IntArray): Int {
    var r = 0L; var g = 0L; var b = 0L; var n = 0
    for (p in pixels) {
        if ((p ushr 24) < 32) continue
        r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF; n++
    }
    if (n == 0) return DEFAULT_TILE
    var cr = (r / n).toInt(); var cg = (g / n).toInt(); var cb = (b / n).toInt()
    while (luminance(cr, cg, cb) > MAX_LUMINANCE) {
        cr = cr * 9 / 10; cg = cg * 9 / 10; cb = cb * 9 / 10
    }
    return (0xFF shl 24) or (cr shl 16) or (cg shl 8) or cb
}
