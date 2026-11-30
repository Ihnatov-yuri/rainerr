import math, os, sys
OUT_RES = sys.argv[1]
PREVIEW = sys.argv[2]

SUN="#FFB300"; RAY="#FFC23D"; MOON="#F2D98A"
CL="#EEF3F9"; CL_SH="#93A5BC"; CG="#C3CEDB"; CG_SH="#8A98AA"; CD="#8592A6"; CD_SH="#5A6679"
RAIN="#3D9BFF"; SNOW="#8CC6FF"; BOLT="#FFC531"; FOG="#B9C5D3"

def f(x): return ("%.2f" % x).rstrip('0').rstrip('.')
def circle(cx,cy,r):
    return f"M{f(cx-r)},{f(cy)} a{f(r)},{f(r)} 0 1,0 {f(2*r)},0 a{f(r)},{f(r)} 0 1,0 {f(-2*r)},0 z"

# element kinds: fill(path,color), stroke(path,color,width), group(tx,ty,s,[elements]),
# lin(path,(x1,y1,x2,y2),stops) and rad(path,(cx,cy,r),stops) for gradient fills; stops are (offset,color).
def fill(p,c): return ("fill",p,c)
def stroke(p,c,w): return ("stroke",p,c,w)
def group(tx,ty,s,els): return ("group",tx,ty,s,els)
def lin(p,coords,stops): return ("lin",p,coords,stops)
def rad(p,coords,stops): return ("rad",p,coords,stops)

def cloud_shape():
    return " ".join([circle(17,29,7), circle(25,23,9.5), circle(34,28.5,7.5), "M17,26 V36 H34 V26 Z"])
def cloud(color=CL, shadow=CL_SH):
    s = cloud_shape()
    # Lit from above: the top of the cloud a little brighter than its base.
    top = {"#EEF3F9":"#FFFFFF", "#C3CEDB":"#D9E2EC", "#8592A6":"#9DA9BB"}.get(color, color)
    return [group(0,1.7,1,[fill(s,shadow)]), lin(s,(0,13.5,0,36),[(0,top),(1,color)])]

def sun(cx,cy,r,ray_in,ray_out):
    rays_long=[]; rays_short=[]
    for i in range(8):
        a=i*math.pi/4 - math.pi/8*0
        out = ray_out if i%2==0 else ray_in+(ray_out-ray_in)*0.62
        (rays_long if i%2==0 else rays_short).append(
            f"M{f(cx+ray_in*math.cos(a))},{f(cy+ray_in*math.sin(a))} L{f(cx+out*math.cos(a))},{f(cy+out*math.sin(a))}")
    w=max(1.6,r*0.26)
    return [stroke(" ".join(rays_long),RAY,w), stroke(" ".join(rays_short),RAY,w*0.85),
            rad(circle(cx,cy,r*1.18),(cx,cy,r*1.18),[(0.78,"#55FFC531"),(1,"#00FFC531")]),
            rad(circle(cx,cy,r),(cx-r*0.35,cy-r*0.35,r*1.6),[(0,"#FFE992"),(0.55,"#FFC21F"),(1,"#FFA000")])]

def crescent_path(cx,cy,R):
    # crescent = circle(c1,R) minus circle(c2,r2)
    c2x,c2y,r2 = cx+R*0.55, cy-R*0.45, R*0.85
    d=math.hypot(c2x-cx,c2y-cy)
    a=(R*R-r2*r2+d*d)/(2*d); h=math.sqrt(R*R-a*a)
    mx,my=cx+a*(c2x-cx)/d, cy+a*(c2y-cy)/d
    p1=(mx+h*(c2y-cy)/d, my-h*(c2x-cx)/d); p2=(mx-h*(c2y-cy)/d, my+h*(c2x-cx)/d)
    def ang(px,py,ox,oy): return math.atan2(py-oy,px-ox)
    def passes(o,pa,pb,target,sweep):
        a0=ang(*pa,*o); a1=ang(*pb,*o); t=ang(*target,*o)
        if sweep==1:
            span=(a1-a0)%(2*math.pi); tt=(t-a0)%(2*math.pi)
        else:
            span=(a0-a1)%(2*math.pi); tt=(a0-t)%(2*math.pi)
        return tt<span, span
    far=(cx-(c2x-cx)/d*R, cy-(c2y-cy)/d*R)
    near=(c2x+(cx-c2x)/d*r2, c2y+(cy-c2y)/d*r2)
    s1 = 1 if passes((cx,cy),p1,p2,far,1)[0] else 0
    span1 = passes((cx,cy),p1,p2,far,s1)[1]
    s2 = 1 if passes((c2x,c2y),p2,p1,near,1)[0] else 0
    span2 = passes((c2x,c2y),p2,p1,near,s2)[1]
    return (f"M{f(p1[0])},{f(p1[1])} A{f(R)},{f(R)} 0 {1 if span1>math.pi else 0},{s1} {f(p2[0])},{f(p2[1])} "
            f"A{f(r2)},{f(r2)} 0 {1 if span2>math.pi else 0},{s2} {f(p1[0])},{f(p1[1])} Z")

def moon(cx,cy,R):
    p=crescent_path(cx,cy,R)
    # Brightest on the outer edge, which faces the Sun, warmer towards the horns.
    return [lin(p,(cx-R,cy-R*0.2,cx+R*0.2,cy+R),[(0,"#FFF6D2"),(1,"#E8C766")])]

def star(cx,cy,r):
    k=r*0.28
    return (f"M{f(cx)},{f(cy-r)} Q{f(cx+k)},{f(cy-k)} {f(cx+r)},{f(cy)} Q{f(cx+k)},{f(cy+k)} {f(cx)},{f(cy+r)} "
            f"Q{f(cx-k)},{f(cy+k)} {f(cx-r)},{f(cy)} Q{f(cx-k)},{f(cy-k)} {f(cx)},{f(cy-r)} Z")

def drops(points,length,color=RAIN,w=2.6):
    p=" ".join(f"M{f(x)},{f(y)} l{f(-length*0.35)},{f(length)}" for x,y in points)
    return [stroke(p,color,w)]
def flakes(points,r=2.0):
    return [fill(" ".join(circle(x,y,r) for x,y in points),SNOW)]

UP=-7
ICONS = {
 "clear_day": sun(24,24,9,13,17.5),
 "clear_night": moon(22,25,14) + [fill(star(36.5,11.5,3.4),"#FFDD7A"), fill(star(30.5,19.5,1.9),"#F0CE6A")],
 "mostly_clear_day": sun(21,20,8.5,12,16) + [group(20,24,0.62,cloud())],
 "mostly_clear_night": moon(21,20,12.5) + [group(20,24,0.62,cloud())],
 "partly_day": sun(17,16,7,10.5,14) + [group(4,6,0.95,cloud())],
 "partly_night": moon(17,15,10) + [group(4,6,0.95,cloud())],
 "cloudy": [group(14,-3,0.78,cloud(CG,CG_SH)), group(-2,4,1,cloud())],
 "fog": [group(0,UP,1,cloud(CG,CG_SH)), stroke("M10,35 H38 M14,41 H34",FOG,2.8)],
 "drizzle": [group(0,UP,1,cloud())] + drops([(18,34),(25,36),(32,34),(21.5,41),(28.5,41)],2.2,RAIN,2.4),
 "rain": [group(0,UP,1,cloud())] + drops([(18,34),(25.5,34),(33,34)],7.5),
 "showers_day": sun(15,12,6,9,12) + [group(2,UP+4,0.95,cloud())] + drops([(20,36),(29,36)],6.5),
 "showers_night": moon(15,12,8.5) + [group(2,UP+4,0.95,cloud())] + drops([(20,36),(29,36)],6.5),
 "sleet": [group(0,UP,1,cloud())] + drops([(18,34),(32,34)],6.5) + flakes([(25,37.5),(25,44)],2.0),
 "snow": [group(0,UP,1,cloud())] + flakes([(17,35),(25,35),(33,35),(21,42),(29,42)],2.1),
 "thunder": [group(0,UP,1,cloud(CD,CD_SH))] + drops([(15,34),(35,34)],5.5) +
            [fill("M27,25 L19,36.5 H24.5 L21.5,46 L31.5,32.5 H26 L29.5,25 Z",BOLT)],
}

def to_vector(els, ind="    "):
    out=[]
    for e in els:
        if e[0]=="fill":
            out.append(f'{ind}<path android:fillColor="{e[2]}" android:pathData="{e[1]}" />')
        elif e[0] in ("lin","rad"):
            kind,p,co,stops=e
            if kind=="lin":
                g=f'android:type="linear" android:startX="{f(co[0])}" android:startY="{f(co[1])}" android:endX="{f(co[2])}" android:endY="{f(co[3])}"'
            else:
                g=f'android:type="radial" android:centerX="{f(co[0])}" android:centerY="{f(co[1])}" android:gradientRadius="{f(co[2])}"'
            items="".join(f'\n{ind}            <item android:offset="{o}" android:color="{argb(c)}" />' for o,c in stops)
            out.append(f'{ind}<path android:pathData="{p}">\n{ind}    <aapt:attr name="android:fillColor">\n{ind}        <gradient {g}>{items}\n{ind}        </gradient>\n{ind}    </aapt:attr>\n{ind}</path>')
        elif e[0]=="stroke":
            out.append(f'{ind}<path android:strokeColor="{e[2]}" android:strokeWidth="{f(e[3])}" android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{e[1]}" />')
        else:
            _,tx,ty,s,sub=e
            out.append(f'{ind}<group android:translateX="{f(tx)}" android:translateY="{f(ty)}" android:scaleX="{f(s)}" android:scaleY="{f(s)}">')
            out+=to_vector(sub,ind+"    ").split("\n")
            out.append(f'{ind}</group>')
    return "\n".join(out)

def argb(c):
    # "#AARRGGBB" stays, "#RRGGBB" becomes opaque.
    return c if len(c)==9 else "#FF"+c[1:]

def css(c):
    if len(c)==9:
        return f"rgba({int(c[3:5],16)},{int(c[5:7],16)},{int(c[7:9],16)},{int(c[1:3],16)/255:.3f})"
    return c

_gid=[0]
def to_svg(els):
    out=[]
    for e in els:
        if e[0]=="fill": out.append(f'<path fill="{css(e[2])}" d="{e[1]}"/>')
        elif e[0] in ("lin","rad"):
            kind,p,co,stops=e; _gid[0]+=1; gid=f"g{_gid[0]}"
            st="".join(f'<stop offset="{o}" stop-color="{css(c)}"/>' for o,c in stops)
            if kind=="lin": g=f'<linearGradient id="{gid}" gradientUnits="userSpaceOnUse" x1="{co[0]}" y1="{co[1]}" x2="{co[2]}" y2="{co[3]}">{st}</linearGradient>'
            else: g=f'<radialGradient id="{gid}" gradientUnits="userSpaceOnUse" cx="{co[0]}" cy="{co[1]}" r="{co[2]}">{st}</radialGradient>'
            out.append(f'<defs>{g}</defs><path fill="url(#{gid})" d="{p}"/>')
        elif e[0]=="stroke": out.append(f'<path fill="none" stroke="{e[2]}" stroke-width="{e[3]}" stroke-linecap="round" stroke-linejoin="round" d="{e[1]}"/>')
        else:
            _,tx,ty,s,sub=e
            out.append(f'<g transform="translate({tx},{ty}) scale({s})">{to_svg(sub)}</g>')
    return "".join(out)

html=['<html><body style="margin:0;font-family:sans-serif">']
for bg,fg in (("#1f3b63","#fff"),("#f4f6f9","#111")):
    html.append(f'<div style="background:{bg};color:{fg};padding:12px;display:flex;flex-wrap:wrap;gap:10px">')
    for name,els in ICONS.items():
        html.append(f'<div style="text-align:center;font-size:10px;width:110px"><svg width="96" height="96" viewBox="0 0 48 48">{to_svg(els)}</svg><br>{name}</div>')
    html.append('</div>')
html.append('</body></html>')
open(PREVIEW,"w").write("".join(html))

for name,els in ICONS.items():
    open(os.path.join(OUT_RES,f"ic_w_{name}.xml"),"w").write(
f'''<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="48dp"
    android:height="48dp"
    android:viewportWidth="48"
    android:viewportHeight="48">
{to_vector(els)}
</vector>
''')
print("generated", len(ICONS))
