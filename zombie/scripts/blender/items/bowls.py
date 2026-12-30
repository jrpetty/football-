"""Hot food in enamel bowls: bowl = body (empty it still looks right), the food = liquid."""
from contents import *

def dish(id, fn, z=0.043, R=0.0708, target=1500, extra=None, **k):
    p = Item(id, 10); p.add(bowl()); hi = fn(R - 0.001); apply(hi, T(0, 0, z)); lo = cap(hi, R, target, z0=z - 0.004, edge=0.003); up = T(0, 0, 0.25); p.sculpt(hi, 0, 'liquid', at=(0, 0, 0.0055), shift=up, low=lo, k=1.35)
    if extra: p.add(extra())
    p.ship(512, hold='two', ao=0.03, cage=0.006, icon=dict(az=-20, el=44), **k)


@item
def stew(): dish('stew', c_stew)
@item
def veg_soup(): dish('veg_soup', c_veg)
@item
def fish_stew(): dish('fish_stew', c_fishstew)
@item
def boiled_rice(): dish('boiled_rice', c_rice, target=1100)
@item
def pasta_dish():
    p = Item('pasta_dish', 10); p.add(bowl()); L_ = []; hi = c_pasta(0.0698, L_); lo = join(L_); [apply(o, T(0, 0, 0.043)) for o in (hi, lo)]; bm = bmesh.new(); bm.from_mesh(lo.data); bmesh.ops.delete(bm, geom=[f for f in bm.faces if f.calc_center_median().xy.length > 0.0712 or f.normal.z < -0.6], context='FACES'); bm.to_mesh(lo.data); bm.free(); prune(lo, 60, reach=0.2)
    p.sculpt(hi, 0, 'liquid', at=(0, 0, 0.0055), shift=T(0, 0, 0.25), low=lo, k=1.35); p.ship(512, hold='two', ao=0.03, cage=0.0035, icon=dict(az=-20, el=44))
@item
def porridge(): dish('porridge', c_porridge, target=1100)


# servings that are only photographed, for the pictures on labels
@item
def _beans(): dish('_beans', c_beans)
@item
def _soup(): dish('_soup', c_soup)
@item
def _corn(): dish('_corn', c_corn)
@item
def _peach(): dish('_peach', c_peach)

@item
def _penne():
    """a square of dry pasta, only to be photographed for the bag"""
    p = Item('_penne', 9); r = random.Random(3); pt = mk('dryp', lambda g: dict(col=ramp3(g, nz(g, 90, 5), [(0.34, '#b8842c'), (0.5, '#d8a848'), (0.66, '#e8c474')]), rough=0.45, h=nz(g, 500, 3)), bump=0.0003); dk = look_of('pdark2', color='#6a4414', rough=0.8); fs = [bx((0.22, 0.20, 0.002), (0, 0, -0.004), dk, b=0)]
    for lay in range(3):
        for i in range(120): fs.append(apply(penne(pt, dk), T(r.uniform(-0.085, 0.085), r.uniform(-0.075, 0.075), 0.003 + lay * 0.0062 + r.uniform(-0.002, 0.002)) @ R(0, r.uniform(-12, 12), r.random() * 360)))
    p.add([thin(f, 150) for f in fs]); p.ship(1024, hold='two', ao=0.012)


if __name__ == '__main__': go()
