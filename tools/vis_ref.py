"""Reference implementation of the glyph extraction used by the Kotlin vision module.
Kept in sync with vision/src/main/kotlin/poker/vision/Glyphs.kt (same math)."""
import math
import numpy as np
from PIL import Image

GW, GH = 16, 24          # normalised glyph size
INK_MAX = 150            # a pixel is ink if its darkest channel is below this

def load(path):
    return np.array(Image.open(path).convert("RGB")).astype(np.int32)

def extract(a, ox, oy, theta_deg, u0, u1, v0, v1, k=1.0):
    """Sample a card-local box (u right, v down) into an ink bitmap. Nearest-neighbour."""
    h, w, _ = a.shape
    t = math.radians(theta_deg)
    c, s = math.cos(t), math.sin(t)
    out = np.zeros((v1 - v0, u1 - u0), dtype=np.uint8)
    for v in range(v0, v1):
        for u in range(u0, u1):
            x = int(round(ox + k * (u * c - v * s)))
            y = int(round(oy + k * (u * s + v * c)))
            if 0 <= x < w and 0 <= y < h and a[y, x].min() < INK_MAX and a[y, x, 2] < INK_MAX:   # not cyan glow
                out[v - v0, u - u0] = 1
    return out

def tight(bm):
    ys, xs = np.where(bm > 0)
    if len(ys) == 0:
        return None
    return bm[ys.min():ys.max() + 1, xs.min():xs.max() + 1]

def resize(bm, tw=GW, th=GH):
    h, w = bm.shape
    out = np.zeros((th, tw), dtype=np.uint8)
    for j in range(th):
        y0 = j * h // th; y1 = max(y0 + 1, (j + 1) * h // th)
        for i in range(tw):
            x0 = i * w // tw; x1 = max(x0 + 1, (i + 1) * w // tw)
            blk = bm[y0:y1, x0:x1]
            out[j, i] = 1 if blk.sum() * 2 >= blk.size else 0
    return out

def components(bm):
    """4-connected components, returns list of (top, area, mask)."""
    h, w = bm.shape
    seen = np.zeros_like(bm, dtype=bool)
    comps = []
    for y in range(h):
        for x in range(w):
            if bm[y, x] and not seen[y, x]:
                stack = [(y, x)]; seen[y, x] = True; pts = []
                while stack:
                    cy, cx = stack.pop(); pts.append((cy, cx))
                    for dy, dx in ((1,0),(-1,0),(0,1),(0,-1)):
                        ny, nx = cy + dy, cx + dx
                        if 0 <= ny < h and 0 <= nx < w and bm[ny, nx] and not seen[ny, nx]:
                            seen[ny, nx] = True; stack.append((ny, nx))
                m = np.zeros_like(bm)
                for py, px in pts: m[py, px] = 1
                comps.append((min(p[0] for p in pts), len(pts), m))
    return comps

def similarity(a, b):
    return float((a == b).mean())


def glyph_ink(bm, min_area=20):
    """Keep only ink components that do not touch the box border (card edges, avatar, etc. do)."""
    h, w = bm.shape
    keep = np.zeros_like(bm)
    for top, area, m in components(bm):
        ys, xs = np.where(m > 0)
        if area < min_area:
            continue
        if ys.min() == 0 or xs.min() == 0 or ys.max() == h - 1 or xs.max() == w - 1:
            continue
        keep |= m
    return keep


# ---- geometry constants (reference resolution 2400x1080) -----------------------------------
RANK_BOX = (2, 56, 2, 40)    # u0,u1,v0,v1 in card-local pixels
PIP_BOX = (4, 44, 43, 80)
HERO = {"L": (1246, 800, -16.0, 1.5), "R": (1368, 762, 14.0, 1.4)}   # origin x, y, tilt (deg), card scale
MIN_AREA = 20
PIP_H = 34


def board_origin(n, i):
    return (1200 + 111 * (i - (n - 1) / 2) - 49, 440)


def board_count(a):
    for n in (5, 4, 3):
        ok = True
        for i in range(n):
            cx = int(1200 + 111 * (i - (n - 1) / 2))
            if not ((a[573, cx - 30:cx + 30].min(axis=1) > 215).mean() > 0.9):
                ok = False
                break
        if ok:
            return n
    return 0


def clean(bm, min_area=MIN_AREA):
    keep = np.zeros_like(bm)
    for _top, area, m in components(bm):
        if area >= min_area:
            keep |= m
    return keep


def rank_glyph(a, ox, oy, th, k=1.0):
    t = tight(clean(extract(a, ox, oy, th, *RANK_BOX, k)))
    if t is None:
        return None
    return resize(t)


def pip_glyph(a, ox, oy, th, k=1.0):
    """Returns (resized glyph, is_red) for the small suit pip, or (None, None)."""
    h, w, _ = a.shape
    u0, u1, v0, v1 = PIP_BOX
    bm = extract(a, ox, oy, th, u0, u1, v0, v1, k)
    comps = sorted(components(bm), key=lambda c: c[0])
    big = [c for c in comps if c[1] >= 60]
    if not big:
        return None, None
    ftop = big[0][0]
    fx = np.where(big[0][2].any(axis=0))[0]
    fx0, fx1 = fx.min(), fx.max()
    m = np.zeros_like(bm)
    for top, area, mm in comps:
        if area >= 20 and top < ftop + PIP_H:
            xs_ = np.where(mm.any(axis=0))[0]
            if xs_.max() >= fx0 and xs_.min() <= fx1:   # must overlap the pip's own columns
                m |= mm
    m[ftop + PIP_H:, :] = 0
    t = math.radians(th)
    c, s = math.cos(t), math.sin(t)
    red = 0
    n = 0
    ys, xs = np.where(m > 0)
    for y, x in zip(ys, xs):
        u, v = x + u0, y + v0
        px = int(round(ox + k * (u * c - v * s))); py = int(round(oy + k * (u * s + v * c)))
        n += 1
        red += int(a[py, px, 0]) - int(a[py, px, 1])
    is_red = (red / max(n, 1)) > 40
    return resize(tight(m)), is_red


# ---- number reading (pot, bets, raise slider) -------------------------------------------------
WHITE_MIN = 200
POT_BOX = (1138, 368, 1315, 406)
SLIDER_BOX = (1950, 105, 2150, 180)
# seat -> text box of the bet pill (to the right of its chip icon)
BET_BOXES = {
    "TL": (645, 385, 780, 420),
    "TR": (1660, 385, 1790, 420),
    "L": (455, 508, 580, 545),
    "R": (1858, 508, 1985, 545),
    "BL": (575, 623, 705, 660),
    "HERO": (1155, 597, 1285, 633),
}


def text_comps(a, box):
    """Digit-like components (sorted by x) and separator components of a white-on-dark text box."""
    x0, y0, x1, y1 = box
    reg = a[y0:y1, x0:x1]
    mc = reg.min(axis=2)
    thr = max(110, int(0.8 * mc.max()))     # adaptive: text is dimmer under the raise slider's shadow
    bm = (mc > thr).astype(np.uint8)
    comps = []
    for top, area, m in components(bm):
        ys, xs = np.where(m > 0)
        h = ys.max() - ys.min() + 1
        w = xs.max() - xs.min() + 1
        if h < 4 or area < 10:
            continue
        comps.append(dict(x=xs.min() + x0, y0=ys.min() + y0, y1=ys.max() + y0, h=h, w=w, area=area,
                          glyph=resize(m[ys.min():ys.max() + 1, xs.min():xs.max() + 1])))
    if not comps:
        return [], []
    max_h = max(c["h"] for c in comps)
    digits = [c for c in comps if c["h"] >= 0.6 * max_h and c["area"] >= 40]
    seps = [c for c in comps if c["h"] < 0.6 * max_h]
    return sorted(digits, key=lambda c: c["x"]), sorted(seps, key=lambda c: c["x"])


MIN_MARGIN = 0.05


def read_number(a, box, templates, min_sim=0.72):
    """Returns the value (float) or None when nothing/unreadable. templates: list of (label, glyph)."""
    digits, seps = text_comps(a, box)
    if not digits:
        return None
    chars = []
    for c in digits:
        per = {}
        for lab, t in templates:
            sim = similarity(c["glyph"], t)
            if sim > per.get(lab, -1.0):
                per[lab] = sim
        ranked = sorted(per.items(), key=lambda kv: kv[1], reverse=True)
        l, s = ranked[0]
        runner = ranked[1][1] if len(ranked) > 1 else 0.0
        # accept a clear winner even when the font size differs (min_sim), but never a near-tie
        if s < min_sim or s - runner < MIN_MARGIN:
            return None
        chars.append(l)
    txt = "".join(chars).replace("$", "")
    suffix = 1.0
    if txt and txt[-1] in "KM":
        suffix = 1e3 if txt[-1] == "K" else 1e6
        txt = txt[:-1]
    if not txt or any(ch not in "0123456789" for ch in txt):
        return None
    base = max(c["y1"] for c in digits if c["h"] >= 0.6 * max(d["h"] for d in digits))
    # a '.' sits on the baseline, a ',' hangs below it
    point_at = None
    if suffix != 1.0:
        for sp in seps:
            if sp["y1"] <= base + 2:
                n_before = sum(1 for d in digits if d["x"] < sp["x"] and chars[digits.index(d)] != "$")
                if 1 <= n_before < len(txt):
                    point_at = n_before
    if point_at is not None:
        txt = txt[:point_at] + "." + txt[point_at:]
    return float(txt) * suffix


MIN_BET_COMPS = 3     # a bet pill shows at least 4 digits; fewer comps means noise (avatar glints etc.)
SEATS = {"TL": (550, 343), "TR": (1847, 343), "L": (215, 646), "R": (2160, 646), "BL": (480, 916)}


def bet_value(a, box, templates):
    """0 = no pill, None = pill present but unreadable, else the amount."""
    d, _ = text_comps(a, box)
    if len(d) < MIN_BET_COMPS:
        return 0
    v = read_number(a, box, templates)
    return None if v is None else int(v)


def seat_active(a, cx, cy, hw=70, hh=16, t=130):
    reg = a[cy - hh:cy + hh, cx - hw:cx + hw]
    r, g, b = reg[..., 0], reg[..., 1], reg[..., 2]
    n = int(((r > t) & (g > t) & (b < 0.45 * r) & (abs(r - g) < 45)).sum())
    return n >= 60


def slider_open(a):
    reg = a[1000:1050, 1930:2250]
    w = reg.min(axis=2) > 200
    c = np.where(w.any(axis=0))[0]
    return len(c) > 0 and (c.max() - c.min()) > 135
