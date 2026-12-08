"""Arte del README (SVG animado, texto convertido a trazos).

Uso: python3 tools/marca/extras.py docs/marca
Requiere: pip install fonttools, y las fuentes Inter y JetBrains Mono.
"""
import math, os, random, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from texto import path, ancho
F = '/usr/share/fonts/opentype/inter/'
BLACKI = F + 'InterDisplay-BlackItalic.otf'
MONO = '/usr/share/fonts/truetype/jetbrains-mono/JetBrainsMono-Bold.ttf'
out = sys.argv[1]
GRAD = '''<linearGradient id="neon" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#FF2D95"/><stop offset="0.55" stop-color="#B44CFF"/><stop offset="1" stop-color="#00E5FF"/></linearGradient>'''
EQ = '''.b{transform-box:fill-box;transform-origin:50% 50%;animation:eq 1.2s ease-in-out infinite alternate}
@keyframes eq{from{transform:scaleY(.25)}to{transform:scaleY(1)}}
@media (prefers-reduced-motion:reduce){*{animation:none!important}}'''

GRAD_SEP = GRAD.replace('x1="0" y1="0" x2="1" y2="0"', 'gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="1280" y2="0"')
# Separador: onda de barras finas que respira
random.seed(3)
W, H, n = 1280, 44, 128
o = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" aria-hidden="true">',
     '<defs>' + GRAD_SEP + '</defs><style>' + EQ + '</style>']
for i in range(n):
    t = i / (n - 1)
    env = math.sin(math.pi * t) ** 1.5
    h = max(3, (6 + 32 * env) * (0.55 + 0.45 * random.random()))
    x = i * W / n + 2
    o.append(f'<rect class="b" x="{x:.1f}" y="{(H-h)/2:.1f}" width="4" height="{h:.1f}" rx="2" fill="url(#neon)" opacity="{0.35+0.65*env:.2f}" style="animation-delay:-{random.random()*1.2:.2f}s;animation-duration:{0.8+random.random()*0.8:.2f}s"/>')
o.append('</svg>')
open(out + '/separador.svg', 'w').write('\n'.join(o))

# Botón de descarga
W, H = 420, 84
txt = "DESCARGAR APK"
o = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" role="img" aria-label="Descargar APK">',
     f'<defs>{GRAD}<filter id="g" x="-20%" y="-60%" width="140%" height="220%"><feGaussianBlur stdDeviation="7"/></filter></defs>',
     '<style>.p{animation:p 2.6s ease-in-out infinite}@keyframes p{0%,100%{opacity:.55}50%{opacity:1}}@media (prefers-reduced-motion:reduce){*{animation:none!important}}</style>',
     f'<rect class="p" x="10" y="12" width="{W-20}" height="{H-24}" rx="30" fill="url(#neon)" filter="url(#g)"/>',
     f'<rect x="10" y="12" width="{W-20}" height="{H-24}" rx="30" fill="url(#neon)"/>']
# rayo
s = 0.32; cx, cy = 62, H/2
pts = [(12, -50), (-30, 6), (-4, 6), (-14, 50), (30, -8), (4, -8), (14, -50)]
o.append('<polygon points="' + ' '.join(f'{cx+x*s:.1f},{cy+y*s:.1f}' for x, y in pts) + '" fill="#07030A"/>')
o.append(f'<path d="{path(txt, BLACKI, 30, 92, H/2 + 11, 1.5)}" fill="#07030A"/>')
o.append('</svg>')
open(out + '/descargar.svg', 'w').write('\n'.join(o))
