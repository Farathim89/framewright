"""Draws every picture of the mod, pixel by pixel. Everything here is our own work and free to use."""
import os, sys
import numpy as np
from PIL import Image
OUT = sys.argv[1]  # the textures folder
rng = np.random.default_rng(20270101)


def save(name, px):
    path = f'{OUT}/{name}.png'
    os.makedirs(os.path.dirname(path), exist_ok=True)
    Image.fromarray(np.clip(px, 0, 255).astype('uint8'), 'RGBA').save(path)


def blank(rgb=(0, 0, 0), a=0):
    px = np.zeros((16, 16, 4))
    px[..., :3] = rgb
    px[..., 3] = a
    return px


def letters(rows, colours):
    """A picture typed as 16 rows of letters."""
    px = blank()
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), [len(r) for r in rows]
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != '.':
                px[y, x] = (*colours[c], 255)
    return px


def noise(px, amount):
    px[..., :3] += rng.integers(-amount, amount + 1, (16, 16, 1))
    return px


# ---- bare wood: pale boards between beams, pegged where the beams meet
BOARD, BEAM, DARK, PEG = (205, 170, 118), (176, 136, 84), (128, 94, 54), (96, 68, 38)


def frame(beams, boards_down):
    px = blank(BOARD, 255)
    for i in range(16):
        line = (px[:, i] if boards_down else px[i, :])
        line[:, :3] += rng.integers(-7, 8) + rng.integers(-4, 5, (16, 1))
    for a, b in beams:
        for way in (0, 1):
            view = px if way else px.transpose(1, 0, 2)
            view[a:b + 1, :, :3] = np.array(BEAM) + rng.integers(-6, 7, (1, 16, 1))
            for edge in (a - 1, b + 1):
                if 0 <= edge < 16:
                    view[edge, :, :3] *= 0.86
    spots = [a if a else b for a, b in beams]
    for y in spots:
        for x in spots:
            px[min(y, 15), min(x, 15), :3] = PEG
    px[0, :, :3] *= 0.9
    px[:, 0, :3] *= 0.9
    px[15, :, :3] *= 0.82
    px[:, 15, :3] *= 0.82
    return px


save('block/frame', frame([(0, 1), (7, 8), (14, 15)], False))
full = frame([(0, 1), (14, 15)], True)
for i in range(3, 13):  # one brace from corner to corner
    for x in (i - 1, i, i + 1):
        if 2 <= x <= 13:
            full[15 - i, x, :3] = np.array(BEAM if x == i else DARK) + (8 if x == i else 14)
save('block/frame_full', full)


# ---- chisel patterns: only shadow and light, so that they fit on everything
def relief(lines, strength=110, light=70):
    """Dark where lines is true, light just below and right of it."""
    px = blank()
    lit = np.roll(lines, (1, 1), (0, 1)) & ~lines
    px[lit] = (255, 255, 255, light)
    px[lines] = (0, 0, 0, strength)
    return px


def grid(f):
    return np.array([[bool(f(x, y)) for x in range(16)] for y in range(16)])


def brick(high, wide):
    return grid(lambda x, y: y % high == high - 1 or (x + (y // high % 2) * (wide // 2)) % wide == wide - 1)


save('block/chisel/bricks', relief(brick(4, 8)))
save('block/chisel/small_bricks', relief(brick(2, 4), 80, 0))
save('block/chisel/planks', relief(grid(lambda x, y: y % 4 == 3 or y // 4 in (0, 2) and x == 5 and y % 4 < 3 or y // 4 in (1, 3) and x == 12)))
save('block/chisel/boards', relief(grid(lambda x, y: x % 4 == 3)))
save('block/chisel/panel', relief(grid(lambda x, y: max(abs(x - 7.5), abs(y - 7.5)) in (7.5, 4.5))))
save('block/chisel/tiles', relief(grid(lambda x, y: x % 8 == 7 or y % 8 == 7)))


def herringbone(x, y):  # bricks of two squares, lying and standing by turns
    kind, right, low = (x // 4 - y // 4) % 4, x % 4 == 3, y % 4 == 3
    return low or right if kind in (1, 2) else low if kind == 0 else right


save('block/chisel/herringbone', relief(grid(herringbone)))
px = blank()
for x in range(16):
    px[:, x] = [(0, 0, 0, 105), (0, 0, 0, 40), (255, 255, 255, 60), (0, 0, 0, 30)][x % 4]
save('block/chisel/fluted', px)
save('block/chisel/diamond', relief(grid(lambda x, y: abs(x - 7.5) + abs(y - 7.5) in (7, 3))))
px = blank()
for cy in (2, 7, 12):
    for cx in (2, 7, 12):
        px[cy:cy + 2, cx:cx + 2] = (255, 255, 255, 95)
        px[cy + 2, cx:cx + 3] = (0, 0, 0, 110)
        px[cy:cy + 2, cx + 2] = (0, 0, 0, 110)
save('block/chisel/studs', px)
crack = np.zeros((16, 16), bool)
for y, x in [(0, 4), (1, 4), (2, 5), (3, 6), (4, 6), (5, 7), (6, 7), (7, 8), (8, 7), (9, 7), (10, 6), (11, 6), (12, 5), (13, 5), (14, 6), (15, 6), (5, 8), (4, 9), (4, 10),
             (3, 11), (3, 12), (2, 13), (2, 14), (8, 9), (9, 10), (9, 11), (10, 12), (11, 12), (12, 13), (13, 13), (11, 4), (12, 3), (12, 2), (13, 1)]:
    crack[y, x] = True
save('block/chisel/cracked', relief(crack, 130, 60))
knot = grid(lambda x, y: abs((x - 7.5) ** 2 + (y - 7.5) ** 2 - 36) < 7 or abs(x - y) == 0 and 4 < x < 11 or x + y == 15 and 4 < x < 11)
save('block/chisel/knot', relief(knot))

# ---- tiles: pale clay, so that dye shows, with the pattern a little darker
CLAY = (236, 232, 222)


def tile(name, f, deep=0.68):
    px = noise(blank(CLAY, 255), 3)
    marks = grid(f) if f else np.zeros((16, 16), bool)
    px[marks, :3] *= deep
    px[15, :, :3] *= 0.8
    px[:, 15, :3] *= 0.8
    px[0, :15, :3] = px[0, :15, :3] * 0.5 + 127
    px[:15, 0, :3] = px[:15, 0, :3] * 0.5 + 127
    save(f'block/tile/{name}', px)


import math
polar = lambda x, y: (math.hypot(x - 7.5, y - 7.5), math.atan2(y - 7.5, x - 7.5))
LEAF = ['................', '.#......##......', '.##....###......', '.###..###.......', '..##..##....##..', '..###.#....###..', '...####...###...', '.....##..###....',
        '......####......', '..##...##.......', '.####..##..###..', '.#####.##.####..', '..############..', '....######......', '.......##.......', '................']
GREEK = ['................', '.##############.', '.#............#.', '.#.##########.#.', '.#.#........#.#.', '.#.#.######.#.#.', '.#.#.#....#.#.#.', '.#.#.#.##.#.#.#.',
         '.#.#.#.##.#.#.#.', '.#.#.#..#.#.#.#.', '.#.#.####.#.#.#.', '.#.#......#.#.#.', '.#.########.#.#.', '.#..........#.#.', '.############.#.', '................']
tile('blank', None)
tile('checker', lambda x, y: (x // 4 + y // 4) % 2)
tile('star', lambda x, y: polar(x, y)[0] < 2.6 + 4.4 * abs(math.cos(4 * polar(x, y)[1])) ** 2)
tile('cross', lambda x, y: 5 < x < 10 and 1 < y < 14 or 5 < y < 10 and 1 < x < 14)
tile('fish_scale', lambda x, y: abs(math.hypot((x + y // 4 % 2 * 4) % 8 - 3.5, y % 4 - 0) - 3.7) < .6)
tile('waves', lambda x, y: (y + round(1.6 * math.sin(x * math.pi / 4))) % 5 < 2)
tile('stripes', lambda x, y: (x + y) % 8 < 4)
tile('dots', lambda x, y: math.hypot(x % 8 - 3.5, y % 8 - 3.5) < 2.3)
tile('grid', lambda x, y: x % 5 == 0 or y % 5 == 0)
tile('leaves', lambda x, y: LEAF[y][x] == '#')
tile('weave', lambda x, y: (y % 4 == 0 or y % 4 == 3) if (x // 4 + y // 4) % 2 else (x % 4 == 0 or x % 4 == 3))
tile('quilt', lambda x, y: (x % 8 > y % 8) if (x // 8 + y // 8) % 2 else (x % 8 + y % 8 > 7))
tile('flower', lambda x, y: polar(x, y)[0] < 1.6 or 2.4 < polar(x, y)[0] < 2.6 + 4.2 * abs(math.cos(2.5 * polar(x, y)[1])))
tile('greek', lambda x, y: GREEK[y][x] == '#')

# ---- parts
glass = blank((214, 236, 240))
for x, y in [(3, 7), (4, 6), (5, 5), (6, 4), (7, 3), (4, 8), (5, 7), (6, 6), (9, 12), (10, 11), (11, 10), (12, 9)]:
    glass[y, x] = (226, 244, 247, 255)
save('block/part/glass', glass)
lattice = blank()
for y in range(16):
    for x in range(16):
        if (x + y) % 4 == 0 or (x - y) % 4 == 0:
            lattice[y, x] = (*(np.array((108, 108, 112)) + (18 if (x + y) % 4 == 0 else 0)), 255)
save('block/part/lattice', lattice)
flame = blank((255, 196, 74), 255)
flame[0] = (255, 244, 176, 255)
flame[1] = (255, 214, 102, 255)
save('block/part/flame', flame)
lamp = blank()
for y in range(16):
    for x in range(16):
        if x in (6, 9) or y in (4, 9) or y == 6 and x in (7, 8):
            lamp[y, x] = (246, 222, 158, 255) if y == 6 else (92, 86, 78, 255)
save('block/part/lantern', lamp)
for name, middle, rim in (('lamp_on', (255, 250, 214), (255, 222, 142)), ('lamp_off', (178, 170, 150), (138, 130, 114)),
                          ('lamp_dyed_on', (255, 255, 255), (222, 222, 222)), ('lamp_dyed_off', (186, 186, 186), (146, 146, 146))):
    bulb = blank(a=255)
    for y in range(16):
        for x in range(16):
            far = min(1, math.hypot(x - 7.5, y - 7.5) / 9)
            bulb[y, x] = (*(np.array(middle) * (1 - far) + np.array(rim) * far), 255)
    save(f'block/part/{name}', bulb)
wax = blank(a=255)
for y in range(16):
    for x in range(16):
        wax[y, x] = (*(np.array((238, 226, 196)) - (x * 5 % 7) * 2 - y // 4 * 4), 255)
save('block/part/wax', wax)
net = blank()
for y in range(16):
    for x in range(16):
        if (x + y) % 8 == 0 or (x - y) % 8 == 0:
            knot = (x + y) % 8 == 0 and (x - y) % 8 == 0
            net[y, x] = (*((150, 124, 84) if knot else (206, 184, 138) if (x + y) % 8 == 0 else (188, 164, 118)), 255)
save('block/part/net', net)
rope = blank()
for y in range(16):
    for x in range(6):  # two strips of three pixels, turned around each other
        twist = (x % 3 + y) % 4
        rope[y, x] = (*((222, 200, 156), (204, 180, 134), (178, 152, 106), (150, 124, 82))[twist], 255)
save('block/part/rope', rope)
cloth = blank((238, 234, 224), 255)
for y in range(16):
    for x in range(16):  # threads over and under each other
        cloth[y, x, :3] += (5 if (x // 2 + y // 2) % 2 else -4) + rng.integers(-3, 4)
save('block/part/cloth', cloth)

# ---- for bells, hands of clocks, and water in the hand (in the world it is the game's own)
brass = blank(a=255)
ink = blank(a=255)
water = blank(a=255)
for y in range(16):
    for x in range(16):
        shine = 26 * math.exp(-((x - 5) / 2.2) ** 2) - 16 * (x > 12)
        brass[y, x] = (*(np.array((206, 158, 62)) + shine + rng.integers(-5, 6)), 255)
        ink[y, x] = (*(np.array((44, 42, 46)) + (8 if (x + y) % 7 == 0 else 0) + rng.integers(-3, 4)), 255)
        wave = math.sin(x * .8 + math.sin(y * .8) * 1.6)
        water[y, x] = (*(np.array((58, 112, 214)) + 20 * wave), 255)
save('block/part/brass', brass)
save('block/part/ink', ink)
save('block/part/water', water)
# ---- leaves: small ovals over each other, light ones on top
leaf = blank((46, 78, 30), 255)
grow = np.random.default_rng(23)
for n in range(74):
    cx, cy = grow.integers(0, 16, 2)
    tone = np.array((62, 104, 38)) + (n / 74) * np.array((34, 48, 18)) + grow.integers(-6, 7)
    for dx, dy, c in ((0, 0, 1.12), (1, 0, 1), (0, 1, .95), (1, 1, .82)) if n % 3 else ((0, 0, 1.1), (1, 0, .9), (-1, 0, 1)):
        leaf[(cy + dy) % 16, (cx + dx) % 16, :3] = tone * c
save('block/part/leaf', leaf)
roses = leaf.copy()
for cx, cy, tone in ((3, 2, (206, 44, 58)), (11, 4, (232, 104, 130)), (6, 9, (216, 60, 72)), (13, 12, (206, 44, 58)), (2, 13, (240, 150, 168))):
    for dx, dy, c in ((0, 0, .7), (1, 0, 1.1), (-1, 0, 1), (0, 1, .9), (0, -1, 1.15), (1, -1, 1)):
        roses[(cy + dy) % 16, (cx + dx) % 16, :3] = np.array(tone) * c
save('block/part/roses', roses)
# ---- pictures for flags: three greys that take the colour of the ink
PICTURES = {
'lion': """
....++.++.++....
..++++++++++++..
.++++######++++.
.+++########+++.
+++##########+++
+++#--####--#+++
++##--####--##++
+++##########+++
+++###----###+++
++++###--###++++
+++##-#--#-##+++
.+++##----##+++.
.++++######++++.
..++++####++++..
...++++++++++...
....++.++.++....
""",
'crown': """
................
................
.......##.......
.......##.......
.#....####....#.
###...####...###
.##...####...##.
.###.######.###.
.###.######.###.
.##############.
.##############.
.#-##-##-##-##..
.##############.
..++++++++++++..
..############..
................
""",
'anchor': """
.......##.......
......#..#......
......#..#......
.......##.......
...##########...
...+##++++##+...
.......##.......
.......##.......
.......##.......
.#.....##.....#.
###....##....###
##.....##.....##
.##....##....##.
..###..##..###..
....########....
......####......
""",
'pickaxes': """
................
...####..####...
..#++++##++++#..
.##...+##+...##.
.#...########.#.
##...##.+.##..##
#.....##.##....#
......+###......
.......##.......
......###+......
.....##.##+.....
....##...##.....
...##.....##....
..##.......##...
.##.........##..
................
""",
'wheat': """
.......##.......
......####......
...#..####..#...
..##...##...##..
..###..##..###..
...###.##.###...
..#.###..###.#..
..##..####..##..
..###..##..###..
...###.##.###...
.....######.....
.......##.......
....+++##+++....
.......##.......
......#..#......
.....#....#.....
""",
'swords': """
##............##
###..........###
.###........###.
..###......###..
...###....###...
....###..###....
.....######.....
......####......
......####......
..#..######..#..
..##+##..##+##..
...###....###...
...####..####...
..##.##..##.##..
.##..........##.
.#............#.
""",
'tree': """
......####......
....########....
...####+#####...
..#####++#####..
..###+########..
.####++########.
.##########+###.
.###+######++##.
..##++########..
...####--####...
.....#.--.#.....
.......--.......
.......--.......
......----......
.....--..--.....
................
""",
'tower': """
................
..##..####..##..
..##..####..##..
..############..
..############..
...##########...
...####--####...
...###----###...
...###----###...
...##########...
...##########...
...####--####...
...###----###...
...###----###...
..####----####..
..####----####..
""",
'ship': """
.......##.......
.......####.....
.......##.......
..############..
...##########...
...####++####...
...###++++###...
...####++####...
...##########...
..############..
.......##.......
##.....##.....##
################
.+############+.
..++########++..
-..-..-..-..-..-
""",
'fish': """
................
................
......###.......
.....#####......
...########...##
..##########.###
.##-##+######## 
####+##+######..
#####+##+#####..
.###+##+########
..##########.###
...########...##
.....####.......
......##........
................
................
""",
'star': """
.......##.......
.......##.......
......####......
......####......
......####......
################
.##############.
..############..
...##########...
....########....
....########....
...##########...
...####..####...
..###......###..
..#..........#..
................
""",
'sun': """
.......##.......
.##....##....##.
.###........###.
..##..####..##..
.....######.....
....########....
...##########...
##.##########.##
##.##########.##
...##########...
....########....
.....######.....
..##..####..##..
.###........###.
.##....##....##.
.......##.......
""",
'moon': """
......####......
....####........
...####.........
..####.......#..
..####......###.
.####........#..
.####...........
.####...........
.#####....#.....
.#####..........
..#####.........
..########...##.
...############.
....##########..
......######....
................
""",
'rose': """
.....######.....
....##++++##....
...##+####+##...
...#+##--##+#...
...#+#-##-#+#...
...#+##--##+#...
...##+####+##...
....##++++##....
.....######.....
.##....--....##.
.###...--...###.
..###..--..###..
...###.--.###...
.....######.....
.......--.......
.......--.......
""",
'heart': """
................
..####....####..
.######..######.
.##+###########.
###+############
##++############
###+############
################
.##############.
.##############.
..############..
...##########...
....########....
.....######.....
......####......
.......##.......
""",
'skull': """
.....######.....
...##########...
..############..
..############..
..#--#####--##..
..#---###---##..
..#---###---##..
..##--#-##--##..
...####--####...
....########....
....#-#--#-#....
#....#-##-#....#
###...####...###
..###......###..
###..######..###
#..............#
""",
}
for name, rows in PICTURES.items():
    rows = rows.strip('\n').split('\n')
    px = blank()
    for y, row in enumerate(rows):
        for x, c in enumerate(row[:16]):
            if c in '#+-':
                px[y, x] = (*({'#': (255,) * 3, '+': (160,) * 3, '-': (110,) * 3}[c]), 255)
    save(f'block/picture/{name}', px)


# ---- flames move: their pictures stand below each other in one file
def moving(name, frames, ticks):
    """Saves a moving picture, and a grey one that gets the colour of the dye."""
    px = np.concatenate(frames)
    grey = px.copy()
    grey[..., :3] = (110 + 145 * (px[..., :3] @ (.3, .59, .11) / 245).clip(0, 1))[..., None]
    for end, p in (('', px), ('_dyed', grey)) if name != 'fire' else (('_dyed', grey),):  # the game has its own fire
        save(f'block/part/{name}{end}', p)
        with open(f'{OUT}/block/part/{name}{end}.png.mcmeta', 'w') as f:
            f.write('{"animation": {"frametime": %d}}' % ticks)


HEAT = ((.8, (255, 250, 200)), (.55, (255, 222, 104)), (.32, (255, 164, 44)), (.12, (240, 98, 24)))
draft = np.random.default_rng(7).random((32, 16))
draft = sum(np.roll(draft, (a, b), (0, 1)) * w for a, b, w in ((0, 0, 4), (1, 0, 3), (-1, 0, 3), (0, 1, 2), (0, -1, 2), (2, 0, 1), (-2, 0, 1))) / 16
draft = (draft - draft.mean()) / draft.std()
frames = []
for n in range(32):
    px = blank()
    turn = n / 32 * 2 * math.pi
    for y in range(16):
        up = (15 - y) / 15
        bend = .16 * up * math.sin(turn * 2 + up * 4) + .08 * up * math.sin(turn * 3 + 1)
        for x in range(16):
            side = abs((x - 7.5) / 7.5 - bend)
            heat = 1.35 - 1.15 * up - side * (.75 + .9 * up) + .2 * (.3 + up) * draft[(y + n) % 32, x] + .12 * up * draft[(y + 2 * n + 9) % 32, 15 - x]
            for least, colour in HEAT:
                if heat > least:
                    px[y, x] = (*colour, 255)
                    break
    frames.append(px)
moving('fire', frames, 2)
SMALL = ('....|.o..|.yo.|.wy.', '.o..|.y..|.yo.|.wy.', '....|.o..|.yy.|.wy.', '....|..o.|.oy.|.wy.', '..o.|..y.|.oy.|.wy.', '....|..o.|.oy.|.wy.', '....|.o..|.yo.|.wy.', '....|....|.yy.|.wy.')
TONE = {'o': (255, 158, 44), 'y': (255, 218, 102), 'w': (255, 250, 206)}
frames = []
for small in SMALL:
    px = blank()
    for y, row in enumerate(small.split('|')):
        for x, c in enumerate(row):
            if c != '.':
                px[y * 4:y * 4 + 4, x * 4:x * 4 + 4] = (*TONE[c], 255)
    frames.append(px)
moving('candle', frames, 4)
embers = blank(a=255)
coals = np.random.default_rng(11).random((8, 8))
for y in range(16):
    for x in range(16):
        glow = coals[y // 2, x // 2] * .7 + coals[y % 8, x % 8] * .3
        embers[y, x] = (110 + 145 * glow, 26 + 110 * glow ** 2, 12 + 30 * glow ** 3, 255)
save('block/part/embers', embers)
COLOURS = ((126, 52, 44), (58, 84, 122), (74, 104, 60), (150, 118, 62), (96, 62, 104), (64, 96, 98), (138, 84, 48))
books = blank(a=255)
books[:, :, :3] = (44, 32, 22)
for shelf, backs in ((0, (2, 3, 2, 2, 3, 2, 2)), (1, (3, 2, 2, 3, 2, 2, 2))):
    at = 0
    for i, wide in enumerate(backs):
        colour = np.array(COLOURS[(i * 3 + shelf * 2) % 7])
        top = 2 + shelf * 7 + (i * 5 + shelf) % 3 // 2
        for x in range(at, min(16, at + wide)):
            shade = 1.12 if x == at else 0.82 if x == at + wide - 1 else 1
            books[top:7 + shelf * 7, x, :3] = np.clip(colour * shade, 0, 255)
            books[top + 1, x, :3] = np.clip(colour * shade + 46, 0, 255)
        at += wide
save('block/part/books', books)
save('block/part/light', blank((92, 224, 104), 255))


# ---- overlays hang over the edge
def fringe(name, colours, deep):
    px = blank()
    for x in range(16):
        for y in range(deep[x]):
            px[y, x] = (*colours[rng.integers(len(colours))], 255)
    save(f'block/overlay/{name}', px)


fringe('grass_side', [(104, 159, 56), (92, 146, 48), (116, 172, 66)], [4, 3, 3, 5, 4, 3, 4, 3, 5, 3, 3, 4, 3, 4, 5, 3])
fringe('snow_side', [(248, 254, 254), (238, 248, 252)], [4, 4, 3, 3, 4, 5, 5, 4, 3, 4, 4, 3, 4, 5, 4, 4])
fringe('hay_side', [(204, 166, 30), (182, 142, 20), (222, 190, 60)], [5, 3, 6, 4, 5, 3, 5, 4, 6, 3, 4, 5, 3, 6, 4, 5])
fringe('mycelium_side', [(122, 106, 112), (110, 94, 102), (138, 122, 126)], [3, 4, 3, 3, 5, 4, 3, 3, 4, 3, 4, 5, 3, 3, 4, 3])

# ---- items
C = {'k': (40, 30, 22), 'w': (150, 110, 62), 'v': (182, 140, 86), 'd': (112, 78, 42), 'i': (200, 204, 210), 'j': (150, 156, 164), 'h': (236, 238, 242), 'n': (92, 98, 106),
     'r': (178, 44, 44), 's': (206, 66, 60), 'o': (240, 238, 232), 'p': (212, 208, 198), 'b': (205, 170, 118), 'm': (176, 136, 84), 'y': (255, 214, 102), 'f': (255, 244, 176),
     'c': (236, 232, 222), 'e': (160, 156, 148), 'g': (70, 128, 150), 'l': (110, 176, 196)}
save('item/hammer', letters([
    '................', '..nnnnnnnnn.....', '.nhhhhihhhinn...', '.nhiiiniiiiijn..', '.nhiiiniiiijjkn.', '.nijjjnjjjkkkkkn', '.njkkknkkkknnkkn', '.nnnnnnvwnn..nkn',
    '......dvwd....n.', '......dvwd......', '......dvwd......', '......dvwd......', '......dvwd......', '......dvwd......', '......dvwd......', '.......dd.......'], {'n': (58, 64, 74), 'h': (240, 242, 248), 'i': (200, 204, 216), 'j': (150, 156, 168), 'k': (108, 114, 126), 'd': (72, 46, 24), 'v': (190, 146, 88), 'w': (150, 108, 60)}))
save('item/chisel', letters([
    '................', '............nn..', '...........nhin.', '..........nhijn.', '.........nhijn..', '........nhijn...', '.......nhijn....', '......ndijn.....',
    '.....ddvdn......', '....dvvwd.......', '...dvvwd........', '..dvvwd.........', '..dvwd..........', '...dd...........', '................', '................'], C))
save('item/stencil', letters([
    '................', '..kkkkkkkkkkkk..', '..kllllllllllk..', '..klgggggggglk..', '..klg......glk..', '..klg.gggg.glk..', '..klg.g..g.glk..', '..klg.g....glk..',
    '..klg.gggg.glk..', '..klg....g.glk..', '..klg.gggg.glk..', '..klg......glk..', '..klgggggggglk..', '..kllllllllllk..', '..kkkkkkkkkkkk..', '................'], C))
WOOD = {**C, 'k': (74, 50, 26), 'a': (190, 152, 98), 'u': (164, 124, 74), 'z': (134, 98, 56)}
save('item/door', letters([
    '....zzzzzzzz....', '....zkaaaakz....', '....zaaaaaaz....', '....zazzzzaz....', '....zazuuaaz....', '....zazuuaaz....', '....zazuuaaz....', '....zaaaaaaz....',
    '....zuuuuiuz....', '....zazzzzaz....', '....zazuuaaz....', '....zazuuaaz....', '....zazuuaaz....', '....zaaaaaaz....', '....zkaaaakz....', '....zzzzzzzz....'], WOOD))
save('item/bed', letters([
    '................', '................', '................', '................', '..z.............', '.zaz............', '.zazhhhh........', '.zahhhhhoooooo..',
    '.zaphhhoooooooz.', '.zapppppppppeaz.', '.zaeeeeeeeeeeaz.', '.zkaauaauaauakz.', '.zuzzzzzzzzzzuz.', '.zuz........zuz.', '..z..........z..', '................'], WOOD))
save('item/flower_pot', letters([
    '................', '................', '................', '................', '................', '...zzzzzzzzzz...', '...zaakkkkaaz...', '...zkaaauaakz...',
    '....zzzzzzzz....', '....zaauuauz....', '....zkauuakz....', '....zaauuauz....', '.....zkuukz.....', '.....zzzzzz.....', '................', '................'], WOOD))
save('item/lever', letters([
    '................', '...nn...........', '..njin..........', '..niijn.........', '...nzaz.........', '....zaaz........', '.....zauz.......', '......zauz......',
    '.......zauz.....', '........zauz....', '....zzzzzzuzzz..', '....zkaaaaaakz..', '....zauuuuuuaz..', '....zkuuuuuukz..', '....zzzzzzzzzz..', '................'], WOOD))
save('item/tile', letters([
    '................', '................', '.......cc.......', '.....cccccc.....', '...cccceecccc...', '..ccceeeeeeccc..', '.cccceeeeeecccc.', 'eecccceeeecccce'.ljust(16, 'e'),
    'eeecccccccccceee', '.eeecccccccceee.', '...eeecccceee...', '.....eeeeee.....', '.......ee.......', '................', '................', '................'], C))
save('item/torch', letters([
    '................', '................', '................', '.......ff.......', '.......yy.......', '.......yy.......', '.......bm.......', '.......bm.......',
    '.......bm.......', '.......bm.......', '.......bm.......', '.......bm.......', '.......bm.......', '.......bm.......', '.......dd.......', '................'], C))
# ---- the guide book: a green cover with a frame on it
guide = blank()
for y in range(1, 15):
    for x in range(2, 14):
        edge = x in (2, 13) or y in (1, 14)
        guide[y, x] = (*((24, 62, 40) if edge else (30, 78, 50) if x == 3 else (46, 112, 70)), 255)
for y in range(2, 15):
    guide[y, 13] = (236, 226, 198, 255) if y % 2 else (206, 192, 158, 255)
guide[14, 3:14] = (214, 200, 166, 255)
for y in range(4, 11):
    for x in range(5, 12):
        if x in (5, 11) or y in (4, 10) or x - 5 == y - 4:
            guide[y, x] = (*((232, 184, 84) if (x + y) % 3 else (250, 212, 120)), 255)
save('item/guide', guide)
