import math
import os
import sys

from PIL import Image, ImageDraw, ImageFont

RAW = sys.argv[1]
OUT = sys.argv[2]
os.makedirs(OUT, exist_ok=True)
S = 2
W, H = 768 * S, 432 * S
FONTS = 'C:/Windows/Fonts/'

HL = (255, 112, 67)
HL_FILL = (255, 112, 67, 40)
ACC = (79, 209, 255)
BG_PAGE = (21, 26, 34)
TEXT = (200, 208, 218)
MUTED = (139, 152, 165)


def F(size, weight='r'):
    name = {'r': 'segoeui.ttf', 'b': 'segoeuib.ttf', 's': 'seguisb.ttf', 'l': 'segoeuil.ttf', 'm': 'consola.ttf'}[weight]
    return ImageFont.truetype(FONTS + name, size * S)


def P(*v):
    return tuple(int(round(x * S)) for x in v)


def raw(name):
    return Image.open(os.path.join(RAW, name + '.png')).convert('RGB')


class Canvas:
    def __init__(self):
        self.img = Image.new('RGB', (W, H), BG_PAGE)
        self.d = ImageDraw.Draw(self.img, 'RGBA')

    def rect(self, box, fill=None, outline=None, width=1, r=0):
        self.d.rounded_rectangle(P(*box), radius=r * S, fill=fill, outline=outline, width=width * S)

    def text(self, xy, s, font, fill=TEXT, anchor='la'):
        self.d.text(P(*xy), s, font=font, fill=fill, anchor=anchor)

    def shot(self, img, box, x, y, scale, pixel=False):
        cr = img.crop(box)
        w, h = cr.size
        k = scale * S
        tw, th = round(w * k), round(h * k)
        crisp = pixel and abs(k - round(k)) < 1e-6
        cr = cr.resize((tw, th), Image.NEAREST if crisp else Image.LANCZOS)
        x1, y1 = x + tw / S, y + th / S
        self.rect((x + 2, y + 4, x1 + 2, y1 + 4), fill=(0, 0, 0, 110), r=7)
        mask = Image.new('L', (tw, th), 0)
        ImageDraw.Draw(mask).rounded_rectangle((0, 0, tw - 1, th - 1), radius=6 * S, fill=255)
        self.img.paste(cr, P(x, y), mask)
        self.rect((x, y, x1, y1), outline=(78, 90, 108), width=1, r=6)

        def at(b):
            return (x + (b[0] - box[0]) * scale, y + (b[1] - box[1]) * scale,
                    x + (b[2] - box[0]) * scale, y + (b[3] - box[1]) * scale)
        return at

    def outline(self, box, pad=3):
        x0, y0, x1, y1 = box
        self.rect((x0 - pad, y0 - pad, x1 + pad, y1 + pad), fill=HL_FILL, outline=HL, width=2, r=5)

    def highlight(self, box, n, label=None, side='below'):
        x0, y0, x1, y1 = box
        pad = 3
        self.rect((x0 - pad, y0 - pad, x1 + pad, y1 + pad), fill=HL_FILL, outline=HL, width=3, r=6)
        bx, by = x0 - pad - 2, y0 - pad - 2
        self.d.ellipse(P(bx - 11, by - 11, bx + 11, by + 11), fill=HL, outline=(255, 255, 255), width=2 * S)
        self.text((bx, by + 0.5), str(n), F(13, 'b'), (255, 255, 255), 'mm')
        if label:
            self.tag(box, label, side, pad)

    def tag(self, box, label, side='below', pad=3):
        x0, y0, x1, y1 = box
        f = F(12, 's')
        tw = self.d.textlength(label, font=f) / S
        if side == 'below':
            lx, ly = x0, y1 + pad + 6
        elif side == 'above':
            lx, ly = x0, y0 - pad - 28
        elif side == 'right':
            lx, ly = x1 + pad + 10, (y0 + y1) / 2 - 11
        else:
            lx, ly = x0 - pad - 10 - tw - 14, (y0 + y1) / 2 - 11
        lx = min(max(lx, 6), 762 - tw - 14)
        self.rect((lx, ly, lx + tw + 14, ly + 22), fill=HL, r=5)
        self.text((lx + 7, ly + 11), label, f, (255, 255, 255), 'lm')

    def arrow(self, a, b, color=HL, width=4):
        (x0, y0), (x1, y1) = a, b
        self.d.line(P(x0, y0, x1, y1), fill=color, width=width * S)
        ang = math.atan2(y1 - y0, x1 - x0)
        L = 14
        p1 = (x1 - L * math.cos(ang - 0.45), y1 - L * math.sin(ang - 0.45))
        p2 = (x1 - L * math.cos(ang + 0.45), y1 - L * math.sin(ang + 0.45))
        self.d.polygon([P(x1, y1), P(*p1), P(*p2)], fill=color)

    def caption(self, s, y=418):
        self.text((384, y), s, F(12), TEXT, 'mm')

    def save(self, name):
        self.img.resize((768, 432), Image.LANCZOS).save(os.path.join(OUT, name), optimize=True)


def mid(b):
    return (b[0] + b[2]) / 2, (b[1] + b[3]) / 2


PANEL = (341, 137, 939, 505)
G_URL = (360, 209, 751, 242)
G_PASTE = (762, 209, 918, 242)
G_SECRET = (360, 278, 751, 311)
G_GENERATE = (762, 278, 918, 310)
G_TOGGLE = (361, 329, 634, 366)
G_RULES = (645, 329, 918, 366)
G_FRIENDS = (645, 378, 918, 413)
G_STATUS = (359, 458, 918, 500)
G_DONE = (645, 529, 918, 566)


def step1():
    c = Canvas()
    at = c.shot(raw('fb_console'), (200, 265, 870, 690), 82, 12, 0.9)
    c.highlight(at((228, 324, 843, 463)), 1, 'Click', 'below')
    c.caption('console.firebase.google.com — sign in with any Google account (free Spark plan)', 412)
    c.save('step1.png')


def step2():
    c = Canvas()
    a = c.shot(raw('fb_name'), (100, 100, 1060, 800), 14, 40, 0.385)
    b = c.shot(raw('fb_analytics'), (100, 100, 1060, 810), 384, 40, 0.385)
    c.highlight(a((165, 478, 914, 548)), 1, 'Any name', 'below')
    c.highlight(a((765, 704, 1035, 774)), 2)
    c.highlight(b((155, 595, 600, 650)), 3, 'Analytics can be off', 'above')
    c.highlight(b((765, 720, 1035, 790)), 4)
    c.text((199, 334), 'Name the project → Continue', F(12), TEXT, 'mm')
    c.text((569, 338), 'Turn Google Analytics off → Create project', F(12), TEXT, 'mm')
    c.caption('Wait for "Your Firebase project is ready" → Continue', 384)
    c.save('step2.png')


def step3():
    c = Canvas()
    a = c.shot(raw('fb_menu'), (0, 230, 620, 590), 14, 22, 0.5)
    b = c.shot(raw('fb_create'), (470, 215, 910, 445), 30, 236, 0.6)
    d = c.shot(raw('fb_locked'), (525, 88, 1395, 783), 345, 22, 0.47)
    c.outline(a((10, 268, 310, 308)))
    c.highlight(a((326, 441, 610, 481)), 1)
    c.highlight(b((491, 384, 672, 429)), 2)
    c.highlight(d((560, 352, 790, 384)), 3)
    c.highlight(d((1269, 706, 1365, 750)), 4)
    c.caption('Databases & Storage → Realtime Database → Create Database → any location → Next → locked mode → Enable', 400)
    c.save('step3.png')


def step4():
    c = Canvas()
    a = c.shot(raw('fb_data'), (340, 55, 1000, 430), 12, 84, 0.55)
    b = c.shot(raw('game_pasted'), PANEL, 385, 76, 0.62, True)
    c.outline(a((351, 140, 391, 175)))
    url = a((372, 322, 882, 350))
    c.highlight(url, 1, 'Copy this address', 'below')
    paste = b(G_PASTE)
    c.highlight(paste, 2)
    c.outline(b(G_STATUS))
    c.arrow((url[2] - 30, url[1] - 6), (paste[0] - 10, paste[3] + 2))
    c.text((190, 314), 'Firebase → Realtime Database → Data', F(12), TEXT, 'mm')
    c.text((570, 324), 'Map → World tab → "Shared..."', F(12), TEXT, 'mm')
    c.caption('The address ends with firebaseio.com or firebasedatabase.app', 384)
    c.save('step4.png')


def step5():
    c = Canvas()
    a = c.shot(raw('game_generated'), PANEL, 85, 18, 1.0, True)
    c.highlight(a(G_GENERATE), 1)
    c.outline(a(G_SECRET))
    c.outline(a(G_STATUS))
    c.caption('Everyone who shares marks uses the same secret', 404)
    c.save('step5.png')


def step6():
    c = Canvas()
    a = c.shot(raw('game_rules'), (341, 320, 939, 505), 10, 160, 0.5, True)
    b = c.shot(raw('fb_rules'), (340, 50, 1210, 700), 328, 22, 0.5)
    c.highlight(a(G_RULES), 1, 'Copy rules', 'above')
    c.highlight(b((426, 58, 484, 98)), 2)
    ed = b((360, 290, 1200, 690))
    c.outline(ed)
    c.tag((ed[2] - 128, ed[3] - 40, ed[2], ed[3] - 40), 'Ctrl+A, Ctrl+V', 'below')
    c.highlight(b((617, 173, 716, 217)), 3)
    rules = a(G_RULES)
    c.arrow((rules[2] + 4, mid(rules)[1]), (b((360, 330, 400, 330))[0] - 8, b((360, 330, 400, 330))[1]))
    c.text((160, 280), 'In the game', F(12), TEXT, 'mm')
    c.caption('Realtime Database → Rules → replace everything → Publish (only the database owner, once)', 372)
    c.save('step6.png')


def step7():
    c = Canvas()
    a = c.shot(raw('game_connected'), PANEL, 12, 52, 0.6, True)
    b = c.shot(raw('game_friend_pasted'), (341, 137, 939, 583), 397, 52, 0.6, True)
    c.text((191, 36), 'You', F(13, 'b'), ACC, 'mm')
    c.text((576, 36), 'Your friend', F(13, 'b'), ACC, 'mm')
    f = a(G_FRIENDS)
    c.highlight(f, 1)
    p = b(G_PASTE)
    c.highlight(p, 2)
    c.highlight(b(G_DONE), 3)
    c.arrow((f[2] + 6, mid(f)[1]), (p[0] - 12, mid(p)[1]))
    c.caption('Send the copied text in any messenger. Works on servers and in singleplayer worlds', 360)
    c.save('step7.png')


def step8():
    c = Canvas()
    c.rect((40, 50, 360, 330), fill=(30, 33, 40), r=8)
    c.text((56, 72), 'sync-server/', F(13, 'b'), ACC, 'lm')
    lines = ['$ docker build -t seedmap-sync .', '$ docker run -d -p 127.0.0.1:8790:8790 \\', '    --env-file sync.env seedmap-sync', '',
             'sync.env:', 'SYNC_TOKEN=4f1c…9ab2']
    for i, l in enumerate(lines):
        c.text((56, 104 + i * 22), l, F(10, 'm'), (220, 220, 220), 'lm')
    c.rect((408, 50, 728, 330), fill=(30, 33, 40), r=8)
    c.text((424, 72), 'config/zhivchiks_seedmap.json', F(12, 'b'), ACC, 'lm')
    cfg = ['{', '  "syncEnabled": true,', '  "syncUrl": "https://example.com/seedmap-sync",', '  "syncToken": "4f1c…9ab2"', '}']
    for i, l in enumerate(cfg):
        c.text((424, 104 + i * 22), l, F(10, 'm'), (190, 220, 160) if '"' in l else (220, 220, 220), 'lm')
    c.highlight((420, 139, 718, 157), 1, None)
    c.highlight((420, 161, 620, 179), 2, 'Same token as the server', 'below')
    c.arrow((362, 200), (404, 200))
    c.caption('Optional: only if you do not want to use Firebase', 372)
    c.save('step8.png')


for fn in [step1, step2, step3, step4, step5, step6, step7, step8]:
    fn()
print('done')
