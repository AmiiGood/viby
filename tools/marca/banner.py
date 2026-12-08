"""Arte del README (SVG animado, texto convertido a trazos).

Uso: python3 tools/marca/banner.py docs/marca/banner.svg
Requiere: pip install fonttools, y las fuentes Inter y JetBrains Mono.
"""
import math, os, random, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from texto import path, ancho

F = '/usr/share/fonts/opentype/inter/'
BLACKI = F + 'InterDisplay-BlackItalic.otf'
BOLD = F + 'Inter-Bold.otf'
SEMI = F + 'Inter-SemiBold.otf'
EXTRA = F + 'Inter-ExtraBold.otf'
MONO = '/usr/share/fonts/truetype/jetbrains-mono/JetBrainsMono-Bold.ttf'

MAG, CIAN, ROJO = '#FF2D95', '#00E5FF', '#D4232E'
W, H = 1280, 560
random.seed(7)

def rayo(cx, cy, h):
    """El rayo de Jinx (forma propia), centrado en cx,cy con alto h."""
    s = h / 100
    pts = [(12, -50), (-30, 6), (-4, 6), (-14, 50), (30, -8), (4, -8), (14, -50)]
    return ' '.join(f'{cx + x * s:.1f},{cy + y * s:.1f}' for x, y in pts)

o = []
o.append(f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" role="img" aria-label="Jinx: tu música, con locutora propia">')
o.append('''<defs>
  <linearGradient id="neon" x1="0" y1="0" x2="1" y2="0.3">
    <stop offset="0" stop-color="#FF2D95"/><stop offset="0.55" stop-color="#B44CFF"/><stop offset="1" stop-color="#00E5FF"/>
  </linearGradient>
  <linearGradient id="neonV" x1="0" y1="1" x2="0" y2="0">
    <stop offset="0" stop-color="#FF2D95"/><stop offset="1" stop-color="#00E5FF"/>
  </linearGradient>
  <radialGradient id="glowM" cx="0.12" cy="0.15" r="0.6"><stop offset="0" stop-color="#FF2D95" stop-opacity="0.38"/><stop offset="1" stop-color="#FF2D95" stop-opacity="0"/></radialGradient>
  <radialGradient id="glowC" cx="0.85" cy="0.85" r="0.55"><stop offset="0" stop-color="#00E5FF" stop-opacity="0.26"/><stop offset="1" stop-color="#00E5FF" stop-opacity="0"/></radialGradient>
  <radialGradient id="vinilo" cx="0.5" cy="0.5" r="0.5"><stop offset="0.35" stop-color="#151318"/><stop offset="1" stop-color="#050406"/></radialGradient>
  <linearGradient id="brillo" x1="0" y1="0" x2="1" y2="1">
    <stop offset="0.30" stop-color="#fff" stop-opacity="0"/><stop offset="0.48" stop-color="#fff" stop-opacity="0.10"/>
    <stop offset="0.52" stop-color="#fff" stop-opacity="0.10"/><stop offset="0.70" stop-color="#fff" stop-opacity="0"/>
  </linearGradient>
  <filter id="glow" x="-20%" y="-40%" width="140%" height="180%">
    <feGaussianBlur stdDeviation="9" result="b"/><feMerge><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge>
  </filter>
  <filter id="glowSuave" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="14"/></filter>
  <filter id="grano"><feTurbulence type="fractalNoise" baseFrequency="0.85" numOctaves="2" stitchTiles="stitch"/>
    <feColorMatrix values="0 0 0 0 1  0 0 0 0 1  0 0 0 0 1  0 0 0 0.07 0"/></filter>
  <pattern id="lineas" width="4" height="4" patternUnits="userSpaceOnUse"><rect width="4" height="1" fill="#fff" fill-opacity="0.025"/></pattern>
  <clipPath id="marco"><rect width="1280" height="560" rx="28"/></clipPath>
</defs>''')
o.append('''<style>
  .disco{transform-origin:1010px 262px;animation:gira 10s linear infinite}
  @keyframes gira{to{transform:rotate(360deg)}}
  .brazo{transform-origin:1222px 58px;animation:brazo 6s ease-in-out infinite}
  @keyframes brazo{0%,100%{transform:rotate(0deg)}50%{transform:rotate(1.6deg)}}
  .gm{animation:gm 5s steps(1) infinite}.gc{animation:gc 5s steps(1) infinite}
  @keyframes gm{0%,88%,100%{transform:translate(0,0)}90%{transform:translate(-7px,2px)}93%{transform:translate(5px,-1px)}96%{transform:translate(-3px,0)}}
  @keyframes gc{0%,88%,100%{transform:translate(0,0)}90%{transform:translate(7px,-2px)}93%{transform:translate(-5px,1px)}96%{transform:translate(3px,0)}}
  .rayo{animation:late 2.4s ease-in-out infinite}
  @keyframes late{0%,100%{opacity:1}45%{opacity:.55}50%{opacity:1}55%{opacity:.7}}
  .burbuja{animation:habla 9s ease-in-out infinite}
  @keyframes habla{0%,8%{opacity:0;transform:translateY(10px)}14%,78%{opacity:1;transform:translateY(0)}86%,100%{opacity:0;transform:translateY(10px)}}
  .b{transform-box:fill-box;transform-origin:50% 100%;animation:eq 1.1s ease-in-out infinite alternate}
  @keyframes eq{from{transform:scaleY(.15)}to{transform:scaleY(1)}}
  @media (prefers-reduced-motion:reduce){*{animation:none!important}}
</style>''')
o.append('<g clip-path="url(#marco)">')
o.append('<rect width="1280" height="560" fill="#07030A"/><rect width="1280" height="560" fill="url(#glowM)"/><rect width="1280" height="560" fill="url(#glowC)"/>')

# Ecualizador de fondo
n = 72; bw = W / n
o.append('<g opacity="0.30">')
for i in range(n):
    h = 26 + random.random() * 84
    d = random.random() * 1.1
    dur = 0.7 + random.random() * 0.9
    o.append(f'<rect class="b" x="{i*bw+2:.1f}" y="{H-h:.1f}" width="{bw-4:.1f}" height="{h:.1f}" rx="2" fill="url(#neonV)" style="animation-delay:-{d:.2f}s;animation-duration:{dur:.2f}s"/>')
o.append('</g>')

# --- Texto
x0 = 84
o.append(f'<path d="{path("// REPRODUCTOR DE MÚSICA PARA ANDROID", MONO, 15, x0, 132, 2.2)}" fill="{CIAN}"/>')
marca = path("JINX", BLACKI, 228, x0 - 6, 336, -4)
o.append(f'<g style="mix-blend-mode:screen"><path class="gc" d="{marca}" fill="{CIAN}" opacity="0.55"/><path class="gm" d="{marca}" fill="{MAG}" opacity="0.55"/></g>')
o.append(f'<path d="{marca}" fill="url(#neon)" filter="url(#glow)"/>')
wm = ancho("JINX", BLACKI, 228, -4)
o.append(f'<polygon class="rayo" points="{rayo(x0 + wm + 52, 258, 150)}" fill="#FFE600" filter="url(#glow)"/>')
o.append(f'<path d="{path("Tu música, con locutora propia.", EXTRA, 36, x0, 404, -0.4)}" fill="#fff"/>')
o.append(f'<path d="{path("Letras en vivo  ·  Playlists con IA  ·  Radio Caimán FM  ·  Cero anuncios", SEMI, 18, x0, 444, 0.2)}" fill="#fff" fill-opacity="0.6"/>')

# --- Vinilo
cx, cy, r = 1010, 262, 214
o.append(f'<circle cx="{cx}" cy="{cy}" r="{r+18}" fill="url(#neon)" opacity="0.35" filter="url(#glowSuave)"/>')
o.append('<g class="disco">')
o.append(f'<circle cx="{cx}" cy="{cy}" r="{r}" fill="url(#vinilo)"/>')
rr = r - 8
while rr > 92:
    o.append(f'<circle cx="{cx}" cy="{cy}" r="{rr:.1f}" fill="none" stroke="#fff" stroke-opacity="{0.03 + random.random()*0.05:.3f}" stroke-width="1"/>')
    rr -= 3.2 + random.random() * 2.4
o.append(f'<circle cx="{cx}" cy="{cy}" r="84" fill="url(#neon)"/>')
o.append(f'<circle cx="{cx}" cy="{cy}" r="84" fill="url(#lineas)"/>')
o.append(f'<path d="{path("JINX", BLACKI, 30, cx, cy - 28, -1, "middle")}" fill="#07030A"/>')
o.append(f'<polygon points="{rayo(cx, cy + 34, 40)}" fill="#07030A"/>')
o.append(f'<path d="{path("LADO A · 33 RPM", MONO, 9, cx, cy + 72, 1.2, "middle")}" fill="#07030A" fill-opacity="0.75"/>')
o.append(f'<circle cx="{cx}" cy="{cy}" r="6" fill="#07030A"/>')
o.append('</g>')
# brillo fijo (el disco gira debajo)
o.append(f'<circle cx="{cx}" cy="{cy}" r="{r}" fill="url(#brillo)"/>')
# brazo
o.append('<g class="brazo">')
o.append('<circle cx="1222" cy="58" r="22" fill="#1b1a1f" stroke="#fff" stroke-opacity="0.15"/><circle cx="1222" cy="58" r="8" fill="#fff" fill-opacity="0.5"/>')
o.append('<path d="M1222 58 L1196 250 L1120 340" fill="none" stroke="#d9d9de" stroke-width="7" stroke-linecap="round" stroke-linejoin="round"/>')
o.append('<rect x="1094" y="330" width="40" height="22" rx="4" transform="rotate(-48 1114 341)" fill="#2a2930" stroke="#fff" stroke-opacity="0.25"/>')
o.append('</g>')

# --- Subtítulo de Jinx (como en la app)
FRASE = "Tres, dos, uno… ¡kabum! Sube el volumen, que viene lo bueno."
bwid = ancho(FRASE, SEMI, 16) + 52 + 22
bh = 64
bx, by = 1236 - bwid, 466
o.append('<g class="burbuja">')
o.append(f'<rect x="{bx}" y="{by}" width="{bwid}" height="{bh}" rx="18" fill="#000" fill-opacity="0.68" stroke="url(#neon)" stroke-width="1.5"/>')
for k, hh in enumerate([10, 18, 13, 20, 9]):
    o.append(f'<rect class="b" x="{bx+18+k*5}" y="{by+22+(20-hh)/2:.0f}" width="3" height="{hh}" rx="1.5" fill="{MAG}" style="animation-duration:.{5+k}s"/>')
o.append(f'<path d="{path("JINX", BLACKI, 12, bx+52, by+25, 1.5)}" fill="{MAG}"/>')
o.append(f'<path d="{path(FRASE, SEMI, 16, bx+52, by+47, 0)}" fill="#fff"/>')
o.append('</g>')

# textura
o.append('<rect width="1280" height="560" filter="url(#grano)"/><rect width="1280" height="560" fill="url(#lineas)"/>')
o.append('</g>')
o.append('<rect x="0.75" y="0.75" width="1278.5" height="558.5" rx="27.5" fill="none" stroke="url(#neon)" stroke-opacity="0.45" stroke-width="1.5"/>')
o.append('</svg>')
open(sys.argv[1], 'w').write('\n'.join(o))
