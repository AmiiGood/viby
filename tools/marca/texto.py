"""Convierte texto en paths SVG (para que el banner no dependa de las fuentes del visitante)."""
from fontTools.ttLib import TTFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen

_cache = {}
def fuente(ruta):
    if ruta not in _cache:
        f = TTFont(ruta)
        _cache[ruta] = (f, f.getGlyphSet(), f.getBestCmap(), f['head'].unitsPerEm, f['hmtx'])
    return _cache[ruta]

def ancho(texto, ruta, tam, espaciado=0.0):
    f, gs, cmap, upm, hmtx = fuente(ruta)
    s = tam / upm
    w = 0
    for ch in texto:
        g = cmap.get(ord(ch))
        if g is None: continue
        w += hmtx[g][0] * s + espaciado
    return w - espaciado if texto else 0

def path(texto, ruta, tam, x, y, espaciado=0.0, anclaje="start"):
    f, gs, cmap, upm, hmtx = fuente(ruta)
    s = tam / upm
    if anclaje == "middle": x -= ancho(texto, ruta, tam, espaciado) / 2
    elif anclaje == "end": x -= ancho(texto, ruta, tam, espaciado)
    pen = SVGPathPen(gs)
    cx = x
    for ch in texto:
        g = cmap.get(ord(ch))
        if g is None: continue
        tp = TransformPen(pen, (s, 0, 0, -s, cx, y))
        gs[g].draw(tp)
        cx += hmtx[g][0] * s + espaciado
    return pen.getCommands()
