import cairocffi as cairo, math, sys, os

def new(size):
    s = cairo.ImageSurface(cairo.FORMAT_ARGB32, size, size)
    c = cairo.Context(s)
    c.scale(size/48.0, size/48.0)   # Zeichnen in einem 48er Raster
    c.set_antialias(cairo.ANTIALIAS_BEST)
    return s, c

def rgb(c, h, a=1.0):
    h = h.lstrip('#'); c.set_source_rgba(int(h[0:2],16)/255, int(h[2:4],16)/255, int(h[4:6],16)/255, a)

def rrect(c, x, y, w, h, r):
    c.new_sub_path()
    c.arc(x+w-r, y+r, r, -math.pi/2, 0); c.arc(x+w-r, y+h-r, r, 0, math.pi/2)
    c.arc(x+r, y+h-r, r, math.pi/2, math.pi); c.arc(x+r, y+r, r, math.pi, 1.5*math.pi); c.close_path()

def cockpit(size):
    s, c = new(size)
    # Ring-/Kreisdiagramm links oben, Balken rechts unten: Kreis + Balken wie im Cockpit
    cx, cy, R, r0 = 17.0, 17.0, 14.0, 7.0
    segs = [(-90, 150, '#257de0'), (150, 270, '#f47230'), (270, 270+0, '#00b894')]
    parts = [(-90, 40, '#257de0'), (40, 160, '#f47230'), (160, 270, '#00b894')]
    for a0, a1, col in parts:
        g = 5  # kleine Luecke zwischen den Segmenten statt weisser Kontur (wirkt auf hellem und dunklem Grund)
        c.new_path()
        c.arc(cx, cy, R, math.radians(a0+g), math.radians(a1-g)); c.arc_negative(cx, cy, r0, math.radians(a1-g*1.6), math.radians(a0+g*1.6)); c.close_path()
        rgb(c, col); c.fill()
    # herausgezogenes Stueck
    # Balken
    bars = [(27, 34, 6, 10, '#257de0'), (34, 26, 6, 18, '#f47230'), (41, 20, 5.5, 24, '#00b894')]
    base = 44
    for x, y, w, h_, col in bars:
        rgb(c, col); rrect(c, x, base-h_, w, h_, 1.4); c.fill()
    rgb(c, '#6b7280'); c.set_line_width(2); c.move_to(2, base+1.5); c.line_to(46, base+1.5); c.stroke()
    return s

def depot(size):
    s, c = new(size)
    green, red = '#00a888', '#ec4647'
    cands = [(10, 'g', 14, 8, 30, 6), (24, 'r', 10, 8, 26, 4), (38, 'g', 8, 6, 22, 3)]
    # (mitte x, farbe, docht oben, koerper oben, koerper unten, docht unten-offset)
    spec = [(9, green, 16, 22, 36, 40), (24, red, 8, 14, 28, 34), (39, green, 5, 9, 22, 28)]
    for x, col, hi, bt, bb, lo in spec:
        rgb(c, col); c.set_line_width(3); c.set_line_cap(cairo.LINE_CAP_ROUND)
        c.move_to(x, hi); c.line_to(x, lo); c.stroke()
        rrect(c, x-4.5, bt, 9, bb-bt, 1.6); c.fill()
    rgb(c, '#6b7280'); c.set_line_width(2); c.set_line_cap(cairo.LINE_CAP_BUTT); c.move_to(2, 45.5); c.line_to(46, 45.5); c.stroke()
    return s

def save(fn, name, base):
    for sub, size in (('', 16), ('150', 24), ('200', 32), ('300', 48)):
        d = os.path.join(base, sub) if sub else base
        os.makedirs(d, exist_ok=True)
        fn(size).write_to_png(os.path.join(d, name))

if __name__ == '__main__':
    out = sys.argv[1]
    save(cockpit, 'hibiscus-cockpit.png', os.path.join(out, 'cockpit'))
    save(depot, 'hibiscus-depot.png', os.path.join(out, 'depot'))
    # Vorschau: alle Groessen auf hellem und dunklem Grund
    for nm, fn in (('cockpit', cockpit), ('depot', depot)):
        big = fn(192); big.write_to_png(os.path.join(out, nm + '-192.png'))
