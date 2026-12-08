"""Social preview del repo (1280x640): la ilustración de fondo + logo y frase en trazos.

Uso: python3 tools/marca/social.py fondo.(png|webp) salida.svg
Luego se rasteriza a PNG (GitHub pide PNG/JPG en Settings → Social preview).
"""
import base64, io, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from texto import path, ancho
from PIL import Image

F = '/usr/share/fonts/opentype/inter/'
BLACKI, EXTRA, SEMI = F + 'InterDisplay-BlackItalic.otf', F + 'Inter-ExtraBold.otf', F + 'Inter-SemiBold.otf'
MONO = '/usr/share/fonts/truetype/jetbrains-mono/JetBrainsMono-Bold.ttf'
W, H = 1280, 640

im = Image.open(sys.argv[1]).convert('RGB')
alto = round(im.height * W / im.width)
im = im.resize((W, alto), Image.LANCZOS).crop((0, (alto - H) // 2, W, (alto - H) // 2 + H))
buf = io.BytesIO(); im.save(buf, 'JPEG', quality=92)
fondo = base64.b64encode(buf.getvalue()).decode()

def rayo(cx, cy, h):
    s = h / 100
    pts = [(12, -50), (-30, 6), (-4, 6), (-14, 50), (30, -8), (4, -8), (14, -50)]
    return ' '.join(f'{cx + x * s:.1f},{cy + y * s:.1f}' for x, y in pts)

x0 = 70
marca = path("JINX", BLACKI, 196, x0 - 6, 330, -4)
wm = ancho("JINX", BLACKI, 196, -4)
o = f'''<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}">
<defs>
  <linearGradient id="neon" x1="0" y1="0" x2="1" y2="0.3"><stop offset="0" stop-color="#FF2D95"/><stop offset="0.55" stop-color="#B44CFF"/><stop offset="1" stop-color="#00E5FF"/></linearGradient>
  <linearGradient id="sombra" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#07030A" stop-opacity="0.92"/><stop offset="0.42" stop-color="#07030A" stop-opacity="0.70"/><stop offset="0.62" stop-color="#07030A" stop-opacity="0"/></linearGradient>
  <filter id="glow" x="-20%" y="-40%" width="140%" height="180%"><feGaussianBlur stdDeviation="9" result="b"/><feMerge><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge></filter>
</defs>
<image href="data:image/jpeg;base64,{fondo}" width="{W}" height="{H}"/>
<rect width="{W}" height="{H}" fill="url(#sombra)"/>
<path d="{path("// REPRODUCTOR DE MÚSICA PARA ANDROID", MONO, 15, x0, 140, 2.2)}" fill="#00E5FF"/>
<g style="mix-blend-mode:screen"><path d="{marca}" transform="translate(5,-1)" fill="#00E5FF" opacity="0.5"/><path d="{marca}" transform="translate(-5,1)" fill="#FF2D95" opacity="0.5"/></g>
<path d="{marca}" fill="url(#neon)" filter="url(#glow)"/>
<polygon points="{rayo(x0 + wm + 44, 262, 128)}" fill="#FFE600" filter="url(#glow)"/>
<path d="{path("Tu música, con locutora propia.", EXTRA, 34, x0, 398, -0.4)}" fill="#fff"/>
<path d="{path("Letras en vivo · Playlists con IA · Radio Caimán FM", SEMI, 19, x0, 440, 0.2)}" fill="#fff" fill-opacity="0.7"/>
</svg>'''
open(sys.argv[2], 'w').write(o)
