"""Writes every model, blockstate, recipe, tag and name of the mod into build/resources."""
import json, os, subprocess, sys
HERE = os.path.dirname(os.path.abspath(__file__))
OUT, VAN = sys.argv[1:3]  # output, vanilla assets
ID = 'framewright'
A, D = f'{OUT}/assets/{ID}', f'{OUT}/data/{ID}'
F, FULL = f'{ID}:block/frame', f'{ID}:block/frame_full'
T = lambda n: f'{ID}:block/{n}'
SIDES = ('down', 'up', 'north', 'south', 'west', 'east')


def put(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        json.dump(data, f, indent=1)


def inside(f, a, b):
    """The piece of the picture that Minecraft itself would take, moved until it lies on the picture."""
    (x0, y0, z0), (x1, y1, z1) = a, b
    u, w = {'down': ((x0, x1), (16 - z1, 16 - z0)), 'up': ((x0, x1), (z0, z1)), 'north': ((16 - x1, 16 - x0), (16 - y1, 16 - y0)), 'south': ((x0, x1), (16 - y1, 16 - y0)),
            'west': ((z0, z1), (16 - y1, 16 - y0)), 'east': ((16 - z1, 16 - z0), (16 - y1, 16 - y0))}[f]
    move = lambda r: [v - min(r[0], 0) - max(r[1] - 16, 0) for v in r]
    u, w = move(u), move(w)
    return [u[0], w[0], u[1], w[1]]


def el(a, b, tex='#f', faces=SIDES, tint=None, uv=None, rot=None):
    edge = {'down': a[1] == 0, 'up': b[1] == 16, 'north': a[2] == 0, 'south': b[2] == 16, 'west': a[0] == 0, 'east': b[0] == 16}
    out = {'from': list(a), 'to': list(b), 'faces': {}}
    for f in faces:
        face = {'texture': tex}
        if edge[f]:
            face['cullface'] = f
        if tint is not None:
            face['tintindex'] = tint
        if uv:
            face['uv'] = uv
        elif min(a) < 0 or max(b) > 16:  # a part that sticks out would show the next picture on the sheet
            face['uv'] = inside(f, a, b)
        out['faces'][f] = face
    if rot:
        out['rotation'] = rot
    return out


def model(name, elements=None, parent='minecraft:block/block', **tex):
    data = {'parent': parent, 'textures': {'particle': F, 'f': F, **tex}}
    if elements is not None:
        data['elements'] = elements
    put(f'{A}/models/block/{name}.json', data)


def item(name, parent=None, flat=None, hand='generated'):
    put(f'{A}/models/item/{name}.json', {'parent': f'minecraft:item/{hand}', 'textures': {'layer0': flat}} if flat else {'parent': parent or T(name)})


def state(name, variants=None, **other):
    put(f'{A}/blockstates/{name}.json', {'variants': variants} if variants is not None else other)


def v(m, x=0, y=0, **kw):
    out = {'model': T(m), **kw}
    if x % 360:
        out['x'] = x % 360
    if y % 360:
        out['y'] = y % 360
    return out


def vanilla(name, source, swaps):
    text = open(f'{VAN}/blockstates/{source}.json', encoding='utf-8').read()
    for old, new in swaps:
        text = text.replace(f'"minecraft:block/{old}"', f'"{T(new)}"')
    assert 'minecraft:' not in text, text
    put(f'{A}/blockstates/{name}.json', json.loads(text))


NORTH = {'north': 0, 'east': 90, 'south': 180, 'west': 270}
# ---- cube, slopes, stairs
put(f'{A}/models/block/block.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': FULL}})
put(f'{A}/models/block/shape.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': F}})
boxes = [((0, 0, 0), (16, 8, 16)), ((0, 8, 0), (16, 16, 16)), ((0, 0, 0), (16, 16, 8)), ((0, 0, 8), (16, 16, 16)), ((0, 0, 0), (8, 16, 16)), ((8, 0, 0), (16, 16, 16))]
for i, (a, b) in enumerate(boxes, 1):
    model(f'slab{i}', [el(a, b)])
state('block', {'shape=0': v('block'), **{f'shape={i}': v(f'slab{i}') for i in range(1, 7)}})
item('block')
# drawn by Shapes3d; the model file only tells it which textures to use
for n in ('slope', 'inner_corner_slope', 'outer_corner_slope', 'ridge', 'ridge_junction', 'flat_slope', 'steep_slope', 'half_slope', 'adjustable_block',
          'garage_door', 'castle_gate', 'portcullis', 'sliding_gate', 'window', 'gutter', 'trim', 'pillar', 'arch', 'round_wall', 'scaffold',
          'chair', 'table', 'shelf', 'cabinet', 'lantern', 'hanging_light', 'corner_light', 'light_panel', 'light_block', 'street_light', 'bright_street_light', 'brightest_street_light', 'street_light_arm', 'pane', 'chain', 'carpet', 'bookshelf', 'sign', 'hanging_sign'):
    state(n, {'': v('shape')})
    item(n, T('shape'))
for n, p in (('stairs', 'stairs'), ('stairs_inner', 'inner_stairs'), ('stairs_outer', 'outer_stairs')):
    put(f'{A}/models/block/{n}.json', {'parent': f'minecraft:block/{p}', 'textures': {'bottom': F, 'top': F, 'side': F}})
vanilla('stairs', 'oak_stairs', [('oak_stairs', 'stairs'), ('oak_stairs_inner', 'stairs_inner'), ('oak_stairs_outer', 'stairs_outer')])
item('stairs')
state('slab', {'type=bottom': v('slab1'), 'type=top': v('slab2'), 'type=double': v('block')})
item('slab', T('slab1'))
put(f'{A}/models/block/nothing.json', {'textures': {'particle': F}})
state('light_source', {'': v('nothing')})
# ---- wall, from the same models as Minecraft's
for n, p in (('wall_post', 'template_wall_post'), ('wall_side', 'template_wall_side'), ('wall_side_tall', 'template_wall_side_tall'), ('wall_item', 'wall_inventory')):
    put(f'{A}/models/block/{n}.json', {'parent': f'minecraft:block/{p}', 'textures': {'wall': F}})
vanilla('wall', 'cobblestone_wall', [('cobblestone_wall_post', 'wall_post'), ('cobblestone_wall_side', 'wall_side'), ('cobblestone_wall_side_tall', 'wall_side_tall')])
item('wall', T('wall_item'))
# ---- fence and its gate
for n, p in (('fence_post0', 'fence_post'), ('fence_side0', 'fence_side'), ('fence_item', 'fence_inventory')):
    put(f'{A}/models/block/{n}.json', {'parent': f'minecraft:block/{p}', 'textures': {'texture': F}})
model('fence_post1', [el((6.5, 0, 6.5), (9.5, 16, 9.5))])
model('fence_side1', [el((7.5, 3, 0), (8.5, 5, 6.5)), el((7.5, 10, 0), (8.5, 12, 6.5)), el((7, 0, 0), (9, 14, 1.5)), el((7, 0, 3.5), (9, 14, 5.5))])
model('fence_post2', [el((6, 0, 6), (10, 16, 10))])
model('fence_side2', [el((7, 0, 0), (9, 14, 6)), el((6.5, 14, 0), (9.5, 16, 6))])
state('fence', multipart=[{'when': {'style': str(s)}, 'apply': v(f'fence_post{s}')} for s in range(3)] +
      [{'when': {'style': str(s), d: 'true'}, 'apply': v(f'fence_side{s}', y=r, uvlock=True)} for s in range(3) for d, r in NORTH.items()])
item('fence', T('fence_item'))
for n in ('', '_open', '_wall', '_wall_open'):
    put(f'{A}/models/block/fence_gate{n}.json', {'parent': f'minecraft:block/template_fence_gate{n}', 'textures': {'texture': F}})
vanilla('fence_gate', 'oak_fence_gate', [(f'oak_fence_gate{n}', f'fence_gate{n}') for n in ('', '_open', '_wall', '_wall_open')])
item('fence_gate')
# ---- door: lies at x 0 to 3, the knob is at the low or high end of z
GLASS = {1: (None, 'part/glass'), 2: ('part/glass',) * 2, 3: ('part/glass',) * 2, 4: ('part/lattice',) * 2}


def door(style, top, high):
    out, tex = [], None
    if style == 5:
        out.append(el((0, 0, 0), (3, 16, 16)))
    else:
        out += [el((0, 0, 0), (3, 16, 3)), el((0, 0, 13), (3, 16, 16))]
        tall = style in (3, 4)
        low, up = (0 if tall else 0, 13) if top else (3, 16 if tall else 13)
        out.append(el((0, 13, 3), (3, 16, 13)) if top or not tall else el((0, 0, 3), (3, 3, 13)))
        if not tall:
            if top:
                out.append(el((0, 0, 3), (3, 3, 13)))
                low = 3
            else:
                out.append(el((0, 0, 3), (3, 3, 13)))
        tex = GLASS.get(style, (None, None))[top]
        if tex:
            out.append(el((1.5, 0, 0), (1.5, 16, 16), '#g', ('west', 'east')))
            if style == 2:
                out.append(el((0.8, low, 7), (2.2, up, 9)))
                mid = (7, 9) if not top else (8, 10)
                out.append(el((0.8, mid[0], 3), (2.2, mid[1], 13)))
        else:
            out.append(el((1, low, 3), (2, up, 13)))
    if not top:
        z = 13.5 if high else 1.5
        out.append(el((-0.7, 14, z), (3.7, 15, z + 1), '#k', ('west', 'east', 'up', 'down', 'north', 'south')))
    return out, tex


for s in range(6):
    for top in (0, 1):
        for high in (0, 1):
            e, tex = door(s, top, high)
            model(f'door{s}_{"top" if top else "bottom"}{high}', e, k='minecraft:block/iron_block', **({'g': T(tex)} if tex else {}))
turn = {'east': {'left': 'south', 'right': 'north'}, 'south': {'right': 'east', 'left': 'west'},
        'west': {'right': 'south', 'left': 'north'}, 'north': {'right': 'west', 'left': 'east'}}
EAST = {'east': 0, 'south': 90, 'west': 180, 'north': 270}
state('door', {f'facing={f},half={h},hinge={hi},open={str(o).lower()},style={s}':
      v(f'door{s}_{"top" if h == "upper" else "bottom"}{int((hi == "left") != o)}', y=EAST[turn[f][hi] if o else f])
      for f in EAST for h in ('lower', 'upper') for hi in ('left', 'right') for o in (False, True) for s in range(6)})
item('door', flat=f'{ID}:item/door')


# ---- trapdoor: (a, b) across, t through the 3 pixel thickness
def panel(style):
    if style == 0:
        return [((0, 0, 0), (16, 16, 3), '#f')]
    out = [((0, 0, 0), (3, 16, 3), '#f'), ((13, 0, 0), (16, 16, 3), '#f'), ((3, 0, 0), (13, 3, 3), '#f'), ((3, 13, 0), (13, 16, 3), '#f')]
    if style == 1:
        return out + [((3, 3, 1), (13, 13, 2), '#f')]
    out.append(((0, 0, 1.5), (16, 16, 1.5), '#g'))
    if style == 3:
        out += [((7, 3, .8), (9, 13, 2.2), '#f'), ((3, 7, .8), (13, 9, 2.2), '#f')]
    return out


HGLASS = {2: 'part/glass', 3: 'part/glass', 4: 'part/lattice'}
for s in range(5):
    for where, off in (('bottom', 0), ('top', 13), ('open', 13)):
        e = []
        for a, b, tex in panel(s):
            q = (lambda p: (p[0], p[1], p[2] + off)) if where == 'open' else (lambda p: (p[0], p[2] + off, p[1]))
            plane = a[2] == b[2]
            e.append(el(q(a), q(b), tex, (('north', 'south') if where == 'open' else ('up', 'down')) if plane else SIDES))
        model(f'trapdoor{s}_{where}', e, **({'g': T(HGLASS[s])} if s in HGLASS else {}))
state('trapdoor', {f'facing={f},half={h},open={str(o).lower()},style={s}': v(f'trapdoor{s}_open' if o else f'trapdoor{s}_{h}', y=r)
      for f, r in NORTH.items() for h in ('bottom', 'top') for o in (False, True) for s in range(5)})
item('trapdoor', T('trapdoor1_bottom'))
# ---- small things
model('ladder', [el((1, 0, 14), (3, 16, 16)), el((13, 0, 14), (15, 16, 16))] + [el((3, y, 14.5), (13, y + 2, 15.5)) for y in (1, 5, 9, 13)])
state('ladder', {f'facing={f}': v('ladder', y=r) for f, r in NORTH.items()})
item('ladder')
for n, p in (('button', 'button'), ('button_pressed', 'button_pressed'), ('button_inventory', 'button_inventory')):
    put(f'{A}/models/block/{n}.json', {'parent': f'minecraft:block/{p}', 'textures': {'texture': F}})
vanilla('button', 'oak_button', [('oak_button', 'button'), ('oak_button_pressed', 'button_pressed')])
item('button', T('button_inventory'))
for n in ('lever', 'lever_on'):
    put(f'{A}/models/block/{n}.json', {'parent': f'minecraft:block/{n}', 'textures': {'particle': F, 'base': F, 'lever': 'minecraft:block/lever'}})
vanilla('lever', 'lever', [('lever', 'lever'), ('lever_on', 'lever_on')])
item('lever', flat='minecraft:block/lever')
for n, p in (('pressure_plate', 'pressure_plate_up'), ('pressure_plate_down', 'pressure_plate_down')):
    put(f'{A}/models/block/{n}.json', {'parent': f'minecraft:block/{p}', 'textures': {'texture': F}})
state('pressure_plate', {'powered=false': v('pressure_plate'), 'powered=true': v('pressure_plate_down')})
item('pressure_plate')
for n, t in (('daylight_sensor', 'daylight_detector_top'), ('daylight_sensor_inverted', 'daylight_detector_inverted_top')):
    model(n, [el((0, 0, 0), (16, 4, 16), faces=('down', 'north', 'south', 'west', 'east')), el((1, 4, 1), (15, 4, 15), '#c', ('up',)),
              el((0, 4, 0), (16, 6, 1)), el((0, 4, 15), (16, 6, 16)), el((0, 4, 1), (1, 6, 15)), el((15, 4, 1), (16, 6, 15)),
              el((1, 5.5, 1), (15, 5.5, 15), '#g', ('up', 'down'))], c=f'minecraft:block/{t}', g=T('part/glass'))
state('daylight_sensor', {'inverted=false': v('daylight_sensor'), 'inverted=true': v('daylight_sensor_inverted')})
item('daylight_sensor')
# ---- torch and lantern
HEAD, CAP = [7, 0, 9, 2], [7, 0, 9, 2]
R = {'origin': [0, 3.5, 8], 'axis': 'z', 'angle': -22.5}
model('torch', [el((7, 0, 7), (9, 8, 9)), el((7, 8, 7), (9, 10, 9), '#h', uv=HEAD)], h=T('part/flame'))
model('torch_wall', [el((-1, 3.5, 7), (1, 11.5, 9), rot=R), el((-1, 11.5, 7), (1, 13.5, 9), '#h', uv=HEAD, rot=R)], h=T('part/flame'))


def lantern(x):
    return [el((x - 2, 0 + LY, 6), (x + 2, 1 + LY, 10)), el((x - 2, 7 + LY, 6), (x + 2, 8 + LY, 10)), el((x - 1, 8 + LY, 7), (x + 1, 9 + LY, 9)),
            el((x - 1.5, 1 + LY, 6.5), (x + 1.5, 7 + LY, 9.5), '#g', ('north', 'south', 'west', 'east'), uv=[6, 4, 10, 10]),
            el((x - .7, 1 + LY, 7.3), (x + .7, 5 + LY, 8.7), '#h', uv=HEAD)]


LY = 0
model('lantern', lantern(8), h=T('part/flame'), g=T('part/lantern'))
LY = 3
model('lantern_wall', lantern(2.5) + [el((0, 12, 7.5), (3, 13, 8.5)), el((0, 9, 7), (1, 13, 9))], h=T('part/flame'), g=T('part/lantern'))
state('torch', {f'facing={f},style={s}': v(m if f == 'up' else m + '_wall', y=EAST.get(f, 0)) for s, m in enumerate(('torch', 'lantern')) for f in ('up', *EAST)})
item('torch', flat=f'{ID}:item/torch')
put(f'{A}/models/block/flower_pot.json', {'parent': 'minecraft:block/flower_pot', 'textures': {'particle': F, 'flowerpot': F}})
state('flower_pot', {'': v('flower_pot')})
item('flower_pot', flat='minecraft:item/flower_pot')
# ---- bed: the head end is north
W = 'minecraft:block/white_wool'
model('bed_head', [el((0, 0, 0), (16, 14, 2)), el((0, 2, 2), (16, 5, 16)), el((.5, 5, 2), (15.5, 8.5, 9), '#w'),
                   el((3, 8.5, 3), (13, 10, 8), '#w'), el((0.3, 4.5, 9), (15.7, 9, 16), '#w', tint=7)], w=W)
model('bed_foot', [el((0, 0, 14), (16, 9.5, 16)), el((0, 2, 0), (16, 5, 14)), el((0.3, 4.5, 0), (15.7, 9, 14), '#w', tint=7)], w=W)
state('bed', {f'facing={f},part={p}': v(f'bed_{p}', y=r) for f, r in NORTH.items() for p in ('head', 'foot')})
item('bed', flat=f'{ID}:item/bed')
# ---- safe: the front is north
model('safe', [el((0, 0, 1), (16, 16, 16)), el((0, 0, 0), (16, 2, 1)), el((0, 14, 0), (16, 16, 1)), el((0, 2, 0), (2, 14, 1)), el((14, 2, 0), (16, 14, 1)),
               el((3, 3, .4), (13, 13, 1)), el((4, 7, -.4), (5, 11, .4), '#k'), el((6, 9, 0), (8, 11, .4), '#k'), el((11, 11, .1), (12, 12, .4), '#l')],
      k='minecraft:block/iron_block', l=T('part/light'))
state('safe', {f'facing={f}': v('safe', y=r) for f, r in NORTH.items()})
item('safe')
model('tile', [el((0, 0, 0), (16, 1, 16), '#t')], t=T('tile/blank'), particle=T('tile/blank'))
state('tile', {'facing=up': v('tile'), 'facing=down': v('tile', x=180), **{f'facing={f}': v('tile', x=90, y=r) for f, r in NORTH.items()}})
item('tile', flat=f'{ID}:item/tile')
for n in ('hammer', 'chisel', 'stencil'):
    item(n, flat=f'{ID}:item/{n}', hand='handheld')
# the hammer is drawn upright, other tools slanted, so it is turned less in the hand
put(f'{A}/models/item/hammer.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{ID}:item/hammer'}, 'display': {
    'thirdperson_righthand': {'rotation': [0, -90, 10], 'translation': [0, 3, 0.5], 'scale': [0.85] * 3}, 'thirdperson_lefthand': {'rotation': [0, 90, -10], 'translation': [0, 3, 0.5], 'scale': [0.85] * 3},
    'firstperson_righthand': {'rotation': [0, -90, -20], 'translation': [1.13, 2.2, 1.13], 'scale': [0.68] * 3}, 'firstperson_lefthand': {'rotation': [0, 90, 20], 'translation': [1.13, 2.2, 1.13], 'scale': [0.68] * 3}}})
# ---- the bench: the front is north, with a vice; a saw lies on top
IR = 'minecraft:block/iron_block'
model('bench', [el((0, 12, 0), (16, 16, 16), '#t'), *(el((x, 0, z), (x + 3, 12, z + 3)) for x in (1, 12) for z in (1, 12)), el((1, 3, 1), (15, 5, 15), '#t'),
                el((1, 9, 2), (15, 12, 14)), el((2, 12, -1), (7, 15, 0), '#i', uv=[2, 1, 7, 4]), el((4, 13, -3), (5, 14, -1), '#i', uv=[4, 2, 6, 3]), el((3, 13, -4), (6, 14, -3), '#i', uv=[3, 2, 6, 3]),
                el((8, 16, 4), (14, 16.5, 7), '#i', uv=[8, 4, 14, 7]), el((6, 16, 4.5), (8, 17, 6.5), uv=[6, 4, 8, 6]), el((3, 16, 9), (9, 18, 11), uv=[3, 6, 9, 8]), el((3, 18, 9), (5, 19, 11), uv=[3, 6, 5, 8])], t=FULL, i=IR)
state('bench', {f'facing={f}': v('bench', y=r) for f, r in NORTH.items()})
item('bench')
put(f'{D}/loot_tables/blocks/bench.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': f'{ID}:bench'}], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
# ---- textures
subprocess.run([sys.executable, f'{HERE}/art.py', f'{A}/textures'], check=True)
# ---- names
NAMES = {n: n.replace('_', ' ').title() for n in (
    'block', 'slope', 'inner_corner_slope', 'outer_corner_slope', 'ridge', 'ridge_junction', 'flat_slope', 'steep_slope', 'half_slope', 'stairs', 'slab', 'adjustable_block',
    'gutter', 'trim', 'pillar', 'arch', 'round_wall', 'wall', 'pane', 'chain', 'fence', 'fence_gate', 'door', 'trapdoor', 'garage_door', 'castle_gate', 'portcullis', 'sliding_gate', 'window',
    'bench', 'lantern', 'hanging_light', 'corner_light', 'light_panel', 'light_block', 'street_light', 'bright_street_light', 'brightest_street_light', 'street_light_arm', 'scaffold', 'ladder', 'sign', 'hanging_sign', 'chair', 'table', 'shelf', 'bookshelf', 'cabinet', 'carpet', 'button', 'lever', 'pressure_plate', 'daylight_sensor', 'torch', 'flower_pot', 'bed', 'safe', 'tile')}
M = f'message.{ID}.'
WHO = ('everything', 'players', 'monsters', 'animals')
put(f'{A}/lang/en_us.json', {'itemGroup.framewright': 'Framewright', **{f'block.{ID}.{k}': f'Framewright {n}' for k, n in NAMES.items()},
    f'item.{ID}.hammer': 'Framewright Hammer', f'item.{ID}.chisel': 'Framewright Chisel', f'item.{ID}.stencil': 'Framewright Stencil',
    f'item.{ID}.hammer.use': 'Use: change shape, style or direction', f'item.{ID}.hammer.sneak': 'Sneak and use: take off the last thing added',
    f'item.{ID}.chisel.use': 'Use: next design', f'item.{ID}.chisel.sneak': 'Sneak and use: previous design',
    f'item.{ID}.chisel.side': 'With a block or dye in the other hand: change only the clicked side',
    f'item.{ID}.stencil.use': 'Use: give a block the copied look, with items you carry', f'item.{ID}.stencil.sneak': 'Sneak and use: copy the look of a block',
    f'item.{ID}.sign.tip': 'Empty hand: write. Hammer: other size. Honeycomb: locks the text', f'item.{ID}.panel.tip': 'Place while sneaking: fill the whole opening',
    M + 'copied': 'Look copied', M + 'nothing_copied': 'Nothing copied yet. Sneak and use the stencil on a block first', M + 'missing': 'You need: %s',
    M + 'opening': 'This opening needs %s, you have %s',
    M + 'light_on': 'Light: always on', M + 'light_night': 'Light: on at night', M + 'light_redstone': 'Light: on with a redstone signal',
    f'item.{ID}.street_light.further': 'Lights %s blocks further. Only the top piece has to be this kind', f'item.{ID}.light.dye': 'Dye it to colour the bulb', f'item.{ID}.light.tip': 'Empty hand: always on, at night, or with redstone', f'item.{ID}.hanging_light.tip': 'Use more on it to make the cord longer', f'item.{ID}.street_light.tip': 'Stack to any height, and add arms at the sides',
    f'item.{ID}.street_light.side': 'Use on the side of a block: hangs there. Sneak on the ground: stands at the edge', f'item.{ID}.street_light.looks': 'Hammer: 8 looks, from medieval to modern',
    **{M + f'look{i}': f'Look: {w}' for i, w in enumerate(('classic lantern', 'slim modern', 'globe', 'candle lantern', 'fire basket', 'paper lantern', 'flat modern', 'ring of light'))},
    M + 'covered': 'Covered with %s', M + 'normal': 'Normal redstone signal', M + 'inverted': 'Inverted redstone signal',
    **{M + f'trigger{i}': f'Pressed by {w}' for i, w in enumerate(WHO)}, **{M + f'trigger{i}_inverted': f'Pressed by {w}, inverted signal' for i, w in enumerate(WHO)},
    M + 'lock': 'Safe locked. Only you can open it', M + 'unlock': 'Safe unlocked. Anyone can open it', M + 'locked': 'This safe is locked',
    M + 'automation0': 'Pipes and hoppers: blocked', M + 'automation1': 'Pipes and hoppers: in and out', M + 'automation2': 'Pipes and hoppers: in only',
    M + 'automation3': 'Pipes and hoppers: out only'})
# ---- recipes
B, S, I = {'item': f'{ID}:block'}, {'tag': 'forge:rods/wooden'}, {'tag': 'forge:ingots/iron'}


def shaped(name, count, rows, **key):
    put(f'{D}/recipes/{name}.json', {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': rows, 'key': key,
                                     'result': {'item': f'{ID}:{name}', 'count': count}})


# only the frames, the tools and the bench are made in a crafting grid; the bench makes everything else
shaped('block', 5, ['XXX', 'XYX', 'XXX'], X=S, Y={'tag': 'minecraft:planks'})
shaped('hammer', 1, ['XX ', ' YX', ' Y '], X=I, Y=B)
shaped('chisel', 1, ['X', 'Y'], X=I, Y=B)
shaped('stencil', 1, ['XP', 'B '], X=I, P={'item': 'minecraft:paper'}, B=B)
shaped('bench', 1, ['BBB', 'PIP', 'P P'], B=B, I=I, P={'tag': 'minecraft:planks'})
TABS = {'basics': 'Building blocks', 'roofs': 'Slopes and roofs', 'walls': 'Walls and windows', 'doors': 'Doors and gates', 'lights': 'Lights', 'furniture': 'Furniture and more'}
# what may be used, and what a colonist asks for
STUFF = {'glass': ('#forge:glass', 'minecraft:glass'), 'nugget': ('#forge:nuggets/iron', 'minecraft:iron_nugget'), 'iron': ('#forge:ingots/iron', 'minecraft:iron_ingot'),
         'glow': ('#forge:dusts/glowstone', 'minecraft:glowstone_dust'), 'glowstone': ('minecraft:glowstone', 'minecraft:glowstone'), 'coal': ('#minecraft:coals', 'minecraft:coal'),
         'wool': ('#minecraft:wool', 'minecraft:white_wool'), 'string': ('#forge:string', 'minecraft:string'), 'torch': ('minecraft:torch',) * 2, 'book': ('minecraft:book',) * 2,
         'chest': ('#forge:chests/wooden', 'minecraft:chest'), 'iron_block': ('#forge:storage_blocks/iron', 'minecraft:iron_block'), 'redstone': ('#forge:dusts/redstone', 'minecraft:redstone'),
         'lapis': ('#forge:gems/lapis', 'minecraft:lapis_lazuli'), 'terracotta': ('minecraft:terracotta',) * 2, 'frame': (f'{ID}:block',) * 2,
         'street': (f'{ID}:street_light',) * 2, 'bright': (f'{ID}:bright_street_light',) * 2}
ORDER = []


def bench(tab, name, count, frames=0, **more):
    costs = ([('frame', frames)] if frames else []) + list(more.items())
    both = [(*STUFF[k], n) for k, n in costs]
    put(f'{D}/recipes/bench/{name}.json', {'type': f'{ID}:bench', 'group': tab, 'order': list(TABS).index(tab) * 100 + len(ORDER),
        'costs': [{'ingredient': {'tag': w[1:]} if w[0] == '#' else {'item': w}, 'count': n} for w, _, n in both], 'result': {'item': f'{ID}:{name}', 'count': count}})
    # the sawmill of a colony knows all of them by itself. Such recipes do not count for how many it can be taught
    put(f'{D}/crafterrecipes/sawmill/{name}.json', {'type': 'recipe', 'crafter': 'sawmill_crafting', 'inputs': [{'item': w, 'count': n} for _, w, n in both],
        'result': f'{ID}:{name}', 'count': count, 'intermediate': 'minecraft:air'})
    ORDER.append(name)


bench('basics', 'stairs', 1, 1)
bench('basics', 'slab', 2, 1)
bench('basics', 'adjustable_block', 1, 1)
bench('basics', 'pillar', 1, 1)
bench('basics', 'arch', 1, 1)
bench('basics', 'round_wall', 1, 1)
bench('basics', 'trim', 4, 1)
bench('basics', 'tile', 4, 1, terracotta=1)
bench('basics', 'carpet', 6, 1, wool=2)
bench('basics', 'scaffold', 6, 5, string=1)
bench('basics', 'ladder', 1, 1)
for n, c in (('slope', 2), ('inner_corner_slope', 2), ('outer_corner_slope', 2), ('ridge', 2), ('ridge_junction', 2), ('flat_slope', 2), ('steep_slope', 1), ('half_slope', 4), ('gutter', 1)):
    bench('roofs', n, c, 1)
bench('walls', 'wall', 1, 1)
bench('walls', 'fence', 2, 1)
bench('walls', 'fence_gate', 1, 2)
bench('walls', 'pane', 4, 1)
bench('walls', 'chain', 6, 1, nugget=2)
bench('walls', 'window', 8, 8, glass=1)
bench('doors', 'door', 1, 2)
bench('doors', 'trapdoor', 1, 2)
bench('doors', 'garage_door', 1, 1)
bench('doors', 'castle_gate', 8, 8, iron=2)
bench('doors', 'portcullis', 8, 5, iron=4)
bench('doors', 'sliding_gate', 8, 6, iron=3)
bench('lights', 'lantern', 4, 2, nugget=4, glass=2, torch=1)
bench('lights', 'hanging_light', 4, 1, nugget=3, glass=1, glow=1)
bench('lights', 'corner_light', 6, 2, glass=2, glow=1)
bench('lights', 'light_panel', 6, 3, glass=2, glow=1)
bench('lights', 'light_block', 4, 4, glass=4, glow=1)
bench('lights', 'torch', 8, 1, coal=1)
bench('lights', 'street_light', 6, 2, iron=2, glow=1)
bench('lights', 'bright_street_light', 1, street=1, glow=3)
bench('lights', 'brightest_street_light', 1, bright=1, glowstone=3)
bench('lights', 'street_light_arm', 2, 2, iron=1, glow=1)
bench('furniture', 'sign', 3, 1)
bench('furniture', 'hanging_sign', 3, 1, nugget=2)
bench('furniture', 'chair', 1, 2)
bench('furniture', 'table', 1, 2)
bench('furniture', 'shelf', 1, 2)
bench('furniture', 'cabinet', 1, 8, chest=1)
bench('furniture', 'bookshelf', 1, 6, book=3)
bench('furniture', 'bed', 1, 3, wool=3)
bench('furniture', 'safe', 1, 7, iron_block=1, redstone=1)
bench('furniture', 'flower_pot', 1, 1)
bench('furniture', 'button', 1, 1)
bench('furniture', 'lever', 1, 1)
bench('furniture', 'pressure_plate', 1, 2)
bench('furniture', 'daylight_sensor', 1, 3, glass=3, redstone=2, lapis=1)
assert set(ORDER) | {'block', 'bench'} == set(NAMES), set(NAMES) ^ set(ORDER)
# frames too; only from oak, so that the list stays short. Other planks can be taught
put(f'{D}/crafterrecipes/sawmill/block.json', {'type': 'recipe', 'crafter': 'sawmill_crafting', 'inputs': [{'item': 'minecraft:stick', 'count': 8}, {'item': 'minecraft:oak_planks'}],
    'result': f'{ID}:block', 'count': 5, 'intermediate': 'minecraft:air'})
lang = json.load(open(f'{A}/lang/en_us.json', encoding='utf-8'))
put(f'{A}/lang/en_us.json', {**lang, **{f'gui.{ID}.tab.{k}': n for k, n in TABS.items()}, f'gui.{ID}.tab.other': 'Other', f'gui.{ID}.make': 'Make %s', f'gui.{ID}.search': 'Search', f'gui.{ID}.sign.front': 'Front of the sign', f'gui.{ID}.sign.back': 'Back of the sign', f'gui.{ID}.sign.line': 'Line %s', f'gui.{ID}.shift': 'Shift-click: make a stack'})
SLOPES = ['slope', 'inner_corner_slope', 'outer_corner_slope', 'ridge', 'ridge_junction', 'flat_slope', 'steep_slope', 'half_slope']
# ---- tags


def tag(name, *values, kinds=('blocks', 'items')):
    space, path = name.split(':')
    for k in kinds:
        put(f'{OUT}/data/{space}/tags/{k}/{path}.json', {'replace': False, 'values': [x if ':' in x or x.startswith('#') else f'{ID}:{x}' for x in values]})


put(f'{D}/tags/blocks/cannot_cover.json', {'replace': False, 'values': []})
tag(f'{ID}:slopes', *SLOPES)
tag('minecraft:mineable/axe', *NAMES, kinds=('blocks',))
tag('minecraft:climbable', 'ladder', 'scaffold', kinds=('blocks',))
# walls join what has this tag, and put a post under what has the other
tag('minecraft:walls', 'wall', 'street_light', 'bright_street_light', 'brightest_street_light', kinds=('blocks',))
tag('minecraft:walls', 'wall', kinds=('items',))
tag('minecraft:wall_post_override', 'street_light', 'bright_street_light', 'brightest_street_light', 'lantern', kinds=('blocks',))
tag('minecraft:enchantment_power_provider', 'bookshelf', kinds=('blocks',))
tag('forge:bookshelves', 'bookshelf')
for n, b in (('slabs', 'slab'), ('wooden_slabs', 'slab'), ('stairs', 'stairs'), ('wooden_stairs', 'stairs'), ('fences', 'fence'), ('wooden_fences', 'fence'), ('fence_gates', 'fence_gate'), ('doors', 'door'),
             ('wooden_doors', 'door'), ('trapdoors', 'trapdoor'), ('wooden_trapdoors', 'trapdoor'), ('buttons', 'button'), ('wooden_buttons', 'button'), ('beds', 'bed')):
    tag(f'minecraft:{n}', b)
tag('minecraft:pressure_plates', 'pressure_plate', kinds=('blocks',))
tag('minecraft:wooden_pressure_plates', 'pressure_plate')
tag('forge:fences/wooden', 'fence')
tag('forge:fence_gates/wooden', 'fence_gate')
# the sawmill of a colony may make these
put(f'{OUT}/data/minecolonies/tags/items/sawmill_product.json', {'replace': False, 'values': [f'{ID}:{n}' for n in NAMES]})
put(f'{OUT}/pack.mcmeta', {'pack': {'description': 'Framewright', 'pack_format': 15}})
