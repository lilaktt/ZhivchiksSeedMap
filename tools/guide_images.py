import math
import os
import sys

from PIL import Image, ImageDraw, ImageFont

OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)
S = 2
W, H = 768 * S, 432 * S
FONTS = 'C:/Windows/Fonts/'


def F(size, weight='r'):
    name = {'r': 'segoeui.ttf', 'b': 'segoeuib.ttf', 's': 'seguisb.ttf', 'l': 'segoeuil.ttf', 'm': 'consola.ttf'}[weight]
    return ImageFont.truetype(FONTS + name, size * S)


HL = (255, 112, 67)
HL_FILL = (255, 112, 67, 40)
ACC = (79, 209, 255)
BG_PAGE = (21, 26, 34)


def P(*v):
    return tuple(int(x * S) for x in v)


class Canvas:
    def __init__(self):
        self.img = Image.new('RGB', (W, H), BG_PAGE)
        self.d = ImageDraw.Draw(self.img, 'RGBA')

    def rect(self, box, fill=None, outline=None, width=1, r=0):
        self.d.rounded_rectangle(P(*box), radius=r * S, fill=fill, outline=outline, width=width * S)

    def text(self, xy, s, font, fill=(30, 30, 30), anchor='la'):
        self.d.text(P(*xy), s, font=font, fill=fill, anchor=anchor)

    def highlight(self, box, n, label=None, side='below'):
        x0, y0, x1, y1 = box
        pad = 4
        self.rect((x0 - pad, y0 - pad, x1 + pad, y1 + pad), fill=HL_FILL, outline=HL, width=3, r=6)
        bx, by = x0 - pad - 2, y0 - pad - 2
        self.d.ellipse(P(bx - 11, by - 11, bx + 11, by + 11), fill=HL, outline=(255, 255, 255), width=2 * S)
        self.text((bx, by + 0.5), str(n), F(13, 'b'), (255, 255, 255), 'mm')
        if label:
            f = F(12, 's')
            tw = self.d.textlength(label, font=f) / S
            if side == 'below':
                lx, ly = min(max(x0, 8), 768 - tw - 22), y1 + pad + 8
            elif side == 'above':
                lx, ly = min(max(x0, 8), 768 - tw - 22), y0 - pad - 30
            elif side == 'inside':
                lx, ly = x0 + 10, y1 - 32
            elif side == 'right':
                lx, ly = x1 + pad + 10, (y0 + y1) / 2 - 11
            else:
                lx, ly = x0 - pad - 14 - tw - 10, (y0 + y1) / 2 - 11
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

    def save(self, name):
        self.img.convert('RGB').resize((768, 432), Image.LANCZOS).save(os.path.join(OUT, name), optimize=True)


def browser(c, box, url, title='Firebase console'):
    x0, y0, x1, y1 = box
    c.rect(box, fill=(245, 246, 248), outline=(70, 78, 92), width=1, r=8)
    c.rect((x0, y0, x1, y0 + 34), fill=(222, 225, 230), r=8)
    c.d.rectangle(P(x0, y0 + 20, x1, y0 + 34), fill=(222, 225, 230))
    for i, col in enumerate([(255, 95, 86), (255, 189, 46), (39, 201, 63)]):
        c.d.ellipse(P(x0 + 12 + i * 16, y0 + 11, x0 + 22 + i * 16, y0 + 21), fill=col)
    c.rect((x0 + 70, y0 + 7, x1 - 14, y0 + 27), fill=(255, 255, 255), r=10)
    c.text((x0 + 84, y0 + 17), '🔒 ' + url if False else url, F(11), (60, 64, 72), 'lm')
    return (x0 + 70, y0 + 7, x1 - 14, y0 + 27)


def console_shell(c, box, project='seedmap', active=None, items=None):
    x0, y0, x1, y1 = box
    top = y0 + 34
    c.d.rectangle(P(x0 + 1, top, x0 + 170, y1 - 1), fill=(32, 39, 52))
    c.text((x0 + 14, top + 18), 'Firebase', F(14, 'b'), (255, 196, 0), 'lm')
    c.text((x0 + 14, top + 44), project, F(11), (200, 205, 214), 'lm')
    ys = top + 74
    rows = items or ['Project Overview', 'Build', '  Authentication', '  Firestore Database', '  Realtime Database', '  Storage', '  Hosting']
    hits = {}
    for r in rows:
        bold = r == 'Build'
        col = (255, 255, 255) if r.strip() == active else (190, 196, 206)
        if r.strip() == active:
            c.rect((x0 + 6, ys - 11, x0 + 164, ys + 11), fill=(60, 90, 140), r=4)
        c.text((x0 + 14, ys), r, F(11, 'b' if bold else 'r'), col, 'lm')
        hits[r.strip()] = (x0 + 8, ys - 11, x0 + 162, ys + 11)
        ys += 26
    return (x0 + 171, top, x1, y1), hits


def mod_window(c, box, title='Shared marks', url='', secret='', hl=None):
    x0, y0, x1, y1 = box
    c.rect(box, fill=(15, 20, 27), outline=(43, 53, 66), width=2, r=4)
    cx = (x0 + x1) / 2
    c.text((cx, y0 + 16), title, F(12, 'b'), ACC, 'mm')
    fx0, fx1 = x0 + 12, x1 - 92
    hits = {}
    c.text((fx0, y0 + 34), 'Database address', F(9), (139, 152, 165), 'lm')
    c.rect((fx0, y0 + 42, fx1, y0 + 62), fill=(0, 0, 0), outline=(160, 160, 160), width=1)
    c.text((fx0 + 5, y0 + 52), url or 'https://…firebasedatabase.app', F(9), (230, 237, 243) if url else (110, 110, 110), 'lm')
    hits['paste'] = (fx1 + 6, y0 + 42, x1 - 12, y0 + 62)
    c.text((x0 + 12, y0 + 74), 'Secret', F(9), (139, 152, 165), 'lm')
    c.rect((fx0, y0 + 82, fx1, y0 + 102), fill=(0, 0, 0), outline=(160, 160, 160), width=1)
    c.text((fx0 + 5, y0 + 92), secret or 'the same for everyone who shares', F(9), (230, 237, 243) if secret else (110, 110, 110), 'lm')
    hits['generate'] = (fx1 + 6, y0 + 82, x1 - 12, y0 + 102)
    hw = (x1 - x0 - 28) / 2
    hits['toggle'] = (x0 + 12, y0 + 114, x0 + 12 + hw, y0 + 134)
    hits['rules'] = (x0 + 16 + hw, y0 + 114, x1 - 12, y0 + 134)
    hits['guide'] = (x0 + 12, y0 + 140, x0 + 12 + hw, y0 + 160)
    hits['friends'] = (x0 + 16 + hw, y0 + 140, x1 - 12, y0 + 160)
    hits['reconnect'] = (x0 + 12, y1 - 30, x0 + 12 + hw, y1 - 10)
    hits['done'] = (x0 + 16 + hw, y1 - 30, x1 - 12, y1 - 10)
    labels = {'paste': 'Paste', 'generate': 'Generate', 'toggle': 'Shared: YES', 'rules': 'Copy rules', 'guide': 'Guide', 'friends': 'Copy for friends',
              'reconnect': 'Reconnect', 'done': 'Done'}
    for k, b in hits.items():
        c.rect(b, fill=(110, 110, 110), outline=(30, 30, 30), width=1)
        c.d.rectangle(P(b[0] + 1, b[1] + 1, b[2] - 1, b[1] + 3), fill=(150, 150, 150))
        col = (120, 255, 140) if k == 'done' else (255, 255, 255)
        c.text(((b[0] + b[2]) / 2, (b[1] + b[3]) / 2), labels[k], F(9, 's'), col, 'mm')
    return hits


def btn(c, box, label, primary=True):
    c.rect(box, fill=(26, 115, 232) if primary else (255, 255, 255), outline=None if primary else (190, 194, 200), width=1, r=4)
    c.text(((box[0] + box[2]) / 2, (box[1] + box[3]) / 2), label, F(11, 's'), (255, 255, 255) if primary else (26, 115, 232), 'mm')


def step1():
    c = Canvas()
    box = (24, 20, 744, 412)
    urlbox = browser(c, box, 'console.firebase.google.com')
    c.text((384, 120), 'Welcome to Firebase', F(26, 'l'), (40, 44, 52), 'mm')
    c.text((384, 156), 'Sign in to create and manage your projects', F(12), (100, 106, 116), 'mm')
    b = (304, 196, 464, 230)
    btn(c, b, 'Sign in with Google')
    c.rect((290, 260, 478, 330), fill=(255, 255, 255), outline=(220, 222, 226), r=8)
    c.text((384, 285), 'Spark plan', F(12, 'b'), (40, 44, 52), 'mm')
    c.text((384, 308), 'Free — no card needed', F(11), (60, 140, 80), 'mm')
    c.highlight(urlbox, 1, 'Open this address', 'below')
    c.highlight(b, 2, 'Sign in', 'right')
    c.save('step1.png')


def step2():
    c = Canvas()
    box = (24, 20, 744, 412)
    browser(c, box, 'console.firebase.google.com/u/0/')
    c.text((70, 90), 'Create a project', F(22, 'l'), (40, 44, 52))
    c.text((70, 138), 'Enter your project name', F(11), (90, 96, 106))
    field = (70, 156, 320, 190)
    c.rect(field, fill=(255, 255, 255), outline=(26, 115, 232), width=2, r=4)
    c.text((82, 173), 'seedmap', F(13), (30, 30, 30), 'lm')
    c.rect((70, 204, 84, 218), fill=(26, 115, 232), r=2)
    c.d.line([P(73, 211), P(76, 215), P(81, 207)], fill=(255, 255, 255), width=2 * S)
    c.text((92, 211), 'I accept the Firebase terms', F(10), (60, 64, 72), 'lm')
    cont = (70, 236, 180, 268)
    btn(c, cont, 'Continue')
    c.rect((440, 120, 720, 330), fill=(255, 255, 255), outline=(220, 222, 226), r=8)
    c.text((456, 144), 'Google Analytics', F(13, 's'), (40, 44, 52), 'lm')
    c.text((456, 168), 'Enable Google Analytics for this project', F(10), (90, 96, 106), 'lm')
    tog = (456, 190, 498, 212)
    c.rect(tog, fill=(200, 204, 210), r=11)
    c.d.ellipse(P(459, 193, 475, 209), fill=(255, 255, 255))
    create = (456, 270, 590, 302)
    btn(c, create, 'Create project')
    c.highlight(field, 1, 'Any name', 'right')
    c.highlight(cont, 2, None)
    c.highlight(tog, 3, 'Off is fine', 'right')
    c.highlight(create, 4, None)
    c.save('step2.png')


def step3():
    c = Canvas()
    box = (16, 20, 470, 412)
    browser(c, box, 'console.firebase.google.com/project/seedmap')
    main, hits = console_shell(c, box, active='Realtime Database')
    c.text((200, 92), 'Realtime Database', F(16, 'l'), (40, 44, 52))
    c.text((320, 210), 'Store and sync data in real time', F(10), (100, 106, 116), 'mm')
    create = (260, 236, 380, 268)
    btn(c, create, 'Create Database')
    c.highlight(hits['Realtime Database'], 1, 'Build → Realtime Database', 'below')
    c.highlight(create, 2, None)
    c.rect((488, 52, 756, 380), fill=(255, 255, 255), outline=(70, 78, 92), width=1, r=8)
    c.text((502, 74), 'Set up database', F(14, 's'), (40, 44, 52), 'lm')
    c.text((502, 100), 'Realtime Database location', F(10), (90, 96, 106), 'lm')
    loc = (502, 112, 742, 140)
    c.rect(loc, fill=(255, 255, 255), outline=(190, 194, 200), r=4)
    c.d.polygon([P(726, 122), P(736, 122), P(731, 129)], fill=(90, 96, 106))
    c.text((512, 126), 'Belgium (europe-west1)', F(11), (30, 30, 30), 'lm')
    c.text((502, 168), 'Security rules', F(10), (90, 96, 106), 'lm')
    locked = (502, 182, 742, 214)
    c.d.ellipse(P(510, 191, 524, 205), outline=(26, 115, 232), width=2 * S)
    c.d.ellipse(P(514, 195, 520, 201), fill=(26, 115, 232))
    c.text((532, 198), 'Start in locked mode', F(11, 's'), (30, 30, 30), 'lm')
    c.d.ellipse(P(510, 229, 524, 243), outline=(150, 150, 150), width=2 * S)
    c.text((532, 236), 'Start in test mode', F(11), (120, 120, 120), 'lm')
    enable = (650, 330, 742, 362)
    btn(c, enable, 'Enable')
    c.highlight(loc, 3, None)
    c.highlight(locked, 4, None)
    c.highlight(enable, 5, None)
    c.save('step3.png')


def step4():
    c = Canvas()
    box = (16, 20, 520, 412)
    browser(c, box, 'console.firebase.google.com/project/seedmap/database')
    main, hits = console_shell(c, box, active='Realtime Database')
    c.text((200, 88), 'Realtime Database', F(16, 'l'), (40, 44, 52))
    for i, t in enumerate(['Data', 'Rules', 'Backups', 'Usage']):
        x = 200 + i * 66
        c.text((x, 124), t, F(11, 's' if i == 0 else 'r'), (26, 115, 232) if i == 0 else (90, 96, 106), 'lm')
    c.d.line(P(198, 138, 232, 138), fill=(26, 115, 232), width=3 * S)
    c.rect((196, 150, 508, 380), fill=(255, 255, 255), outline=(220, 222, 226), r=6)
    url = (204, 158, 500, 182)
    c.rect(url, fill=(241, 243, 246), r=4)
    c.text((212, 170), 'https://seedmap-1a2b3-default-rtdb.firebaseio.com/', F(9), (30, 30, 30), 'lm')
    c.rect((484, 163, 494, 175), outline=(26, 115, 232), width=2, r=1)
    c.rect((488, 166, 498, 178), fill=(241, 243, 246), outline=(26, 115, 232), width=2, r=1)
    c.text((212, 204), 'seedmap-1a2b3-default-rtdb: null', F(10), (120, 120, 120), 'lm')
    c.highlight(url, 1, 'Copy the address', 'below')
    hits2 = mod_window(c, (544, 60, 752, 300), url='')
    c.highlight(hits2['paste'], 2, None)
    c.arrow((420, 240), (hits2['paste'][0] - 10, hits2['paste'][3] + 6))
    c.text((648, 330), 'In the game:', F(11, 's'), (230, 237, 243), 'mm')
    c.text((648, 350), 'Map → World → Shared…', F(11), ACC, 'mm')
    c.save('step4.png')


def step5():
    c = Canvas()
    hits = mod_window(c, (214, 40, 554, 330), url='https://seedmap-1a2b3-default-rtdb.firebaseio.com/', secret='')
    c.highlight(hits['generate'], 1, 'Generate a secret', 'right')
    c.text((384, 360), 'The secret encrypts all marks — keep it among your team', F(12), (200, 208, 218), 'mm')
    c.text((384, 384), 'Everyone who shares marks must use the same secret', F(11), (139, 152, 165), 'mm')
    c.save('step5.png')


def step6():
    c = Canvas()
    hits = mod_window(c, (16, 60, 300, 330), url='https://seedmap-1a2b3-default-rtdb…', secret='k3Hq9TzP2mXa7LwR5yVb')
    c.highlight(hits['rules'], 1, None)
    box = (324, 20, 756, 412)
    browser(c, box, 'console.firebase.google.com/project/seedmap/database/rules')
    for i, t in enumerate(['Data', 'Rules', 'Backups']):
        x = 340 + i * 66
        c.text((x, 74), t, F(11, 's' if i == 1 else 'r'), (26, 115, 232) if i == 1 else (90, 96, 106), 'lm')
    rules_tab = (390, 62, 432, 86)
    c.d.line(P(402, 88, 434, 88), fill=(26, 115, 232), width=3 * S)
    ed = (340, 100, 740, 360)
    c.rect(ed, fill=(30, 33, 40), r=6)
    lines = ['{', '  "rules": {', '    "seedmap": {', '      "$key": {', '        ".read": "$key === \'k2872…\'",',
             '        ".write": "$key === \'k2872…\'",', '        "v1": { … }', '      }', '    }', '  }', '}']
    for i, l in enumerate(lines):
        c.text((352, 116 + i * 20), l, F(10, 'm'), (190, 220, 160) if '"' in l else (220, 220, 220), 'lm')
    pub = (650, 368, 740, 398)
    btn(c, pub, 'Publish')
    c.highlight(rules_tab, 2, None)
    c.highlight(ed, 3, 'Select all → Ctrl+V', 'inside')
    c.highlight(pub, 4, None)
    c.arrow((hits['rules'][2] + 4, hits['rules'][1] + 10), (336, 200))
    c.save('step6.png')


def step7():
    c = Canvas()
    hits = mod_window(c, (20, 50, 330, 320), title='You', url='https://seedmap-1a2b3-default-rtdb…', secret='k3Hq9TzP2mXa7LwR5yVb')
    c.highlight(hits['friends'], 1, None)
    hits2 = mod_window(c, (438, 50, 748, 320), title='Your friend')
    c.highlight(hits2['paste'], 2, None)
    c.highlight(hits2['done'], 3, None)
    c.arrow((hits['friends'][2] + 10, hits['friends'][1] + 8), (hits2['paste'][0] - 12, hits2['paste'][1] + 6))
    c.text((384, 368), 'Send the copied text in any messenger', F(12), (200, 208, 218), 'mm')
    c.text((384, 392), 'Works on servers and in singleplayer worlds', F(11), (139, 152, 165), 'mm')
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
    c.text((384, 372), 'Optional: only if you do not want to use Firebase', F(12), (200, 208, 218), 'mm')
    c.save('step8.png')


for f in [step1, step2, step3, step4, step5, step6, step7, step8]:
    f()
print('done')
