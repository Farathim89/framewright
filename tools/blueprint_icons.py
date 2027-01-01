"""Draws the pictures that the build tool shows for our blueprints. Run it after a build:
python blueprint_icons.py <built resources folder> <blueprints folder>"""
import json, os, sys
import numpy as np
from PIL import Image
RES, OUT = sys.argv[1], sys.argv[2]
TEX = RES + '/assets/framewright/textures/'


def face(img, size, light):
    px = np.asarray(img.convert('RGBA').crop((0, 0, 16, 16)).resize((size, size), 0)).astype(float)
    px[..., :3] *= light
    return Image.fromarray(px.clip(0, 255).astype('uint8'), 'RGBA')


def cube(top, left, right, size):
    """A block seen from a corner."""
    big = Image.new('RGBA', (size, size))
    h = size / 2
    q = size / 4
    for img, light, (a, b, c) in ((top, 1.0, ((0, q), (h, 0), (h, 2 * q))), (left, .8, ((0, q), (h, 2 * q), (0, q + h))), (right, .62, ((h, 2 * q), (size, q), (h, 2 * q + h)))):
        s = 256
        m = np.array([[b[0] - a[0], c[0] - a[0], a[0]], [b[1] - a[1], c[1] - a[1], a[1]], [0, 0, 1]], float)
        m[:, :2] /= s
        inv = np.linalg.inv(m)
        big.alpha_composite(face(img, s, light).transform((size, size), Image.AFFINE, inv[:2].flatten(), 0))
    return big


def grey(img):
    px = np.asarray(img.convert('RGBA')).astype(float)
    px[..., :3] = px[..., :3].mean(-1, keepdims=True) * .6 + 40
    return Image.fromarray(px.astype('uint8'), 'RGBA')


frame = Image.open(TEX + 'block/frame_full.png')
base = f'{OUT}/framewright/framewright'
os.makedirs(base, exist_ok=True)
back = Image.new('RGBA', (400, 400), (38, 46, 60, 255))
back.alpha_composite(cube(frame, frame, frame, 340), (30, 30))
back.convert('RGB').save(base + '/framewright.png')
S = {'decorations': ['................', '...hh......hh...', '..hnnh....hnnh..', '..hyyh....hyyh..', '..hyyh....hyyh..', '...hh......hh...', '....dddddddd....', '.......dd.......',
                     '.......dd.......', '.......dd.......', '.......dd.......', '.......dd.......', '.......dd.......', '......dddd......', '.....dddddd.....', '................'],
     'lights': ['.......nn.......', '.....nnnnnn.....', '....nnnnnnnn....', '....nyyyyyyn....', '....nyffffyn....', '....nyffffyn....', '....nyffffyn....', '....nyffffyn....',
                '....nyyyyyyn....', '....nnnnnnnn....', '.......nn.......', '.......nn.......', '.......nn.......', '.......nn.......', '......nnnn......', '.....nnnnnn.....'],
     'walls': ['................', '.ii..iii..iii.i.', '.ii..iii..iii.i.', '.iiiiiiiiiiiiii.', '.jjjjjjjjjjjjjj.', '.iiijiiiijiiiji.', '.iiijiiiijiiiji.', '.jjjjjjjjjjjjjj.',
               '.ijiiiijiiiijii.', '.ijiiiijiiiijii.', '.jjjjjjjjjjjjjj.', '.iiijiiiijiiiji.', '.iiijiiiijiiiji.', '.jjjjjjjjjjjjjj.', '.ijiiiijiiiijii.', '................'],
     'gates': ['................', '.iiiiiiiiiiiiii.', '.iiiiiiiiiiiiii.', '.iiiddddddddiii.', '.iidbbdbbdbbdii.', '.iidbbdbbdbbdii.', '.iidnnnnnnnndii.', '.iidbbdbbdbbdii.',
               '.iidbbdbbdbbdii.', '.iidbbdbbdbbdii.', '.iidbbdbbdbbdii.', '.iidnnnnnnnndii.', '.iidbbdbbdbbdii.', '.iidbbdbbdbbdii.', '.iidbbdbbdbbdii.', '................'],
     'signs': ['................', '.dddddddddddddd.', '.dbbbbbbbbbbbbd.', '.dbkkkkkkkkkkbd.', '.dbbbbbbbbbbbbd.', '.dbkkkkkkkkbbbd.', '.dbbbbbbbbbbbbd.', '.dbkkkkkkkkkbbd.',
               '.dbbbbbbbbbbbbd.', '.dddddddddddddd.', '.......dd.......', '.......dd.......', '.......dd.......', '.......dd.......', '.......dd.......', '................']}
C = {'h': (236, 238, 242), 'n': (70, 74, 84), 'y': (255, 214, 102), 'f': (255, 244, 176), 'd': (112, 78, 42), 'i': (160, 164, 170), 'j': (112, 116, 124), 'b': (205, 170, 118), 'k': (40, 30, 22)}
for name, rows in S.items():
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), name
    img = Image.new('RGBA', (16, 16))
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != '.':
                img.putpixel((x, y), (*C[c], 255))
    where = f'{base}/decorations' + ('' if name == 'decorations' else '/' + name)
    os.makedirs(where, exist_ok=True)
    img.save(where + '/icon.png')
    grey(img).save(where + '/icon_disabled.png')
json.dump({'icon': 'framewright.png', 'name': 'Framewright', 'authors': ['Farathim'], 'desc': 'Street lights, lit walls, gates and signs made from Framewright blocks. Cover them with other blocks after they are built to change the look.',
           'mods': ['structurize', 'framewright'], 'version': '1', 'pack-format': '1'}, open(base + '/pack.json', 'w'), indent=2)
