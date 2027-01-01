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
fire = blank(a=255)
for y in range(16):
    for x in range(16):
        hot = min(1, max(0, 1.15 - math.hypot((x - 7.5) / 8.5, (y - 9.5) / 8) + .12 * math.sin(x * 2.1 + y * .9)))
        fire[y, x] = (255, round(112 + 126 * hot), round(26 + 130 * hot * hot), 255)
save('block/part/fire', fire)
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
save('item/door', letters([
    '....dddddddd....', '....dbbbbbbd....', '....dbllllbd....', '....dblgglbd....', '....dblgglbd....', '....dbllllbd....', '....dbbbbbbd....', '....dbmmmmbd....',
    '....dbmbbmnd....', '....dbmbbmbd....', '....dbmbbmbd....', '....dbmbbmbd....', '....dbmbbmbd....', '....dbmmmmbd....', '....dbbbbbbd....', '....dddddddd....'], C))
save('item/bed', letters([
    '................', '................', '................', '................', '..d.............', '.dbd............', '.dbdoooo........', '.dbooooossssss..',
    '.dbpooosssssssd.', '.dbrrrrrrrrrrbd.', '.dbrrrrrrrrrrbd.', '.dbbbbbbbbbbbbd.', '.dmddddddddddmd.', '.dmd........dmd.', '..d..........d..', '................'], C))
save('item/tile', letters([
    '................', '................', '.......cc.......', '.....cccccc.....', '...cccceecccc...', '..ccceeeeeeccc..', '.cccceeeeeecccc.', 'eecccceeeecccce'.ljust(16, 'e'),
    'eeecccccccccceee', '.eeecccccccceee.', '...eeecccceee...', '.....eeeeee.....', '.......ee.......', '................', '................', '................'], C))
save('item/torch', letters([
    '................', '................', '................', '.......ff.......', '.......yy.......', '.......yy.......', '.......bm.......', '.......bm.......',
    '.......bm.......', '.......bm.......', '.......bm.......', '.......bm.......', '.......bm.......', '.......bm.......', '.......dd.......', '................'], C))
