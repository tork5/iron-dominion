"""Produce Iron Dominion's own cuboid equipment, recipes, and wear patterns.
The hand, GUI and worn versions of a piece share the same coordinates.
No game textures or external models are read or copied.
"""
from pathlib import Path
from math import sin, cos, radians
from collections import defaultdict
import json, random, struct, zlib

ROOT=Path(__file__).resolve().parents[1]/'src/main/resources'
R=ROOT/'assets/iron_dominion'
DATA=ROOT/'data/iron_dominion'
TAGS=ROOT/'data/minecraft/tags/item'
A='iron_dominion:'
def save(p, data, pretty=False):
    p.parent.mkdir(parents=True,exist_ok=True)
    p.write_text(json.dumps(data,ensure_ascii=False,indent=2 if pretty else None,
                            separators=None if pretty else (',',':'))+'\n','utf-8')
langs={l:json.loads((R/'lang'/(l+'.json')).read_text('utf-8')) for l in ['ru_ru','en_us']}
def translate(key,ru,en):
    langs['ru_ru'][key]=ru
    langs['en_us'][key]=en
translate('itemGroup.iron_dominion.equipment','Держава · Оружие и одежда','Dominion · Arms and attire')
tags=defaultdict(list)
wear={}
names=[]
def register(path,ru,en,keywords=()):
    assert path not in names
    names.append(path)
    translate('item.iron_dominion.'+path,ru,en)
    for k in keywords:tags[k].append(A+path)
def recipe(path,rows,**ingredients):
    assert set(''.join(rows).replace(' ',''))==set(ingredients)
    def key(v):return v if ':' in v else ('#minecraft:'+v[1:] if v.startswith('#') else 'minecraft:'+v)
    save(DATA/'recipe'/(path+'.json'),{'type':'minecraft:crafting_shaped','category':'equipment',
        'pattern':rows,'key':{k:key(v) for k,v in ingredients.items()},'result':{'id':A+path}},True)

# Swatches consist of a dark core, a main surface, a bevel, and a highlight.
colors=[
    '241c1b','573322','996444','d89b62', # oiled hide
    '54251b','98432c','cf7043','ffb977', # copper
    '293344','59697d','9cabba','e2f0f3', # iron
    '583424','ad6426','eaa937','fff18b', # gold
    '10323f','166775','28bac4','a5feee', # diamond
    '16121f','312739','534662','9487aa', # netherite
    '342923','645447','968375','d2c8b3', # stone
    '171c21','34292b','634131','aa7850', # buckle, straps
    '70301e','ad4330','da6042','ee9874', # scarlet
    '20283b','32475b','4a7084','7094a8', # indigo
    '1a332f','29504a','43745c','76a775', # green
    '422c1f','865131','c9813d','f7bd4c', # gold canvas
    '513745','976060','d79c80','f3cd9c', # skin
    '332739','644e62','9b7c8f','c8afac', # plum
    '352733','756864','c0ad89','f3e7c7', # cream
    '12101a','50244c','c43a8e','ff8fcd'  # obsidian inlay
]
def texture():
    # A new 256 x 512 pixel atlas used by both entity and item renderers.
    rng=random.Random(600)
    buf=bytearray()
    for y in range(512):
        buf.append(0)
        for x in range(256):
            i=y//32*4+x//64
            rgb=bytes.fromhex(colors[i])
            u,v=x%64,y%32
            metal=4<=i<24
            if metal:
                tone=(2 if (u+v//2)%10<6 else -3)+(7 if (u+v//2)%17 in (1,2) else 0)+rng.randrange(-5,5)
            elif i in (0,1,2,3,28,29,30,31,44,45,46):
                tone=rng.randrange(-7,7)+(-6 if (v+u//7)%6==0 else 0)
            else:
                tone=rng.randrange(-4,4)+(-5 if (u+v)%2 else 1)
            buf.extend(max(0,min(255,c+tone)) for c in rgb)
            buf.append(255)
    def chunk(t,v):return struct.pack('!I',len(v))+t+v+struct.pack('!I',zlib.crc32(t+v))
    path=R/'textures/item/ordnance.png'
    path.write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('!IIBBBBB',256,512,8,6,0,0,0))+
                     chunk(b'IDAT',zlib.compress(bytes(buf),9))+chunk(b'IEND',b''))
texture()

# Each form uses pixel units on a biped armature. +Y runs down, -Z is forward.
# The same cuboids are projected into a hand-size 3D item with no sprite fallback.
anchors={'head':(0,0,0),'body':(0,0,0),'left_arm':(5,2,0),'right_arm':(-5,2,0),
         'left_leg':(1.9,12,0),'right_leg':(-1.9,12,0)}
class Form:
    def __init__(self):self.cubes=[]
    def b(self,bone,sw,x,y,z,w,h,d,az=0,ax=0,ay=0):
        assert 0<=sw<64 and min(w,h,d)>0 and 2*(w+d)<63 and h+d<31,(sw,w,h,d)
        self.cubes.append([bone,sw,*[round(float(a),4) for a in (x,y,z,w,h,d,ax,ay,az)]])
    def head(self,*args,**kw):self.b('head',*args,**kw)
    def body(self,*args,**kw):self.b('body',*args,**kw)
    def arm(self,sign,sw,x,y,z,*args,**kw):
        self.b('left_arm' if sign>0 else 'right_arm',sw,sign*(x+1),y,z,*args,**kw)
    def leg(self,sign,sw,x,y,z,*args,**kw):
        self.b('left_leg' if sign>0 else 'right_leg',sw,sign*x,y,z,*args,**kw)
    def store(self,path):
        assert self.cubes and path not in wear
        wear[path]=self.cubes
    def icon(self,path,center=0,scale=1,rotation=(12,152,0),shift=(0,0,0),only=None):
        blocks=[]
        for bone,sw,x,y,z,dx,dy,dz,ax,ay,az in self.cubes:
            if only and bone not in only:continue
            u,v,t=anchors[bone]
            blocks.append(element(sw,8+(x+u)*scale,8+(center-y-dy/2-v)*scale,8+(z+t)*scale,dx*scale,dy*scale,dz*scale,-ax,ay,-az))
        info=display(rotation,shift,1)
        for hand in ('lefthand','righthand'):
            info['firstperson_'+hand]=transform((2,16,0),(1,2,0),.78)
            info['thirdperson_'+hand]=transform((72,0,0),(0,1,-1),.6)
        model(path,blocks,info)

def transform(rot,tr,scale):
    return {'rotation':rot,'translation':tr,'scale':[scale]*3}
def display(rot,shift,scale):
    return {'gui':transform(rot,shift,scale),'ground':transform((0,0,0),(0,3,0),scale*.55),
            'fixed':transform((0,180,0),(0,0,0),scale*.9)}
def element(sw,x,y,z,dx,dy,dz,ax=0,ay=0,az=0):
    u,v=(sw%4)*4,(sw//4)
    center=(x,y,z)
    sz=(dx,dy,dz)
    block={'from':[round(t-a/2,4) for t,a in zip(center,sz)],
           'to':[round(t+a/2,4) for t,a in zip(center,sz)]}
    assert min(block['from'])>=-16 and max(block['to'])<=32,(block,sw)
    faces={}
    for i,face in enumerate(['north','east','south','west','up','down']):
        a,b=((dx,dy),(dz,dy),(dx,dy),(dz,dy),(dx,dz),(dx,dz))[i]
        du,dv=min(3.88,max(.13,a/14)),min(.92,max(.075,b/30))
        faces[face]={'texture':'#forge','uv':[u+.05,round(v+.03,3),round(u+.05+du,3),round(v+.03+dv,3)]}
    block['faces']=faces
    for axis,angle in zip('xyz',(ax,ay,az)):
        if angle:
            assert 'rotation' not in block
            block['rotation']={'angle':angle,'axis':axis,'origin':[round(a,4) for a in center]}
    return block

def ref(path):return {'type':'minecraft:model','model':A+'item/'+path}
def rotate(pt,rotation):
    x,y,z=pt
    a,b,c=map(radians,rotation)
    x,y=cos(c)*x-sin(c)*y,sin(c)*x+cos(c)*y
    x,z=cos(b)*x+sin(b)*z,-sin(b)*x+cos(b)*z
    y,z=cos(a)*y-sin(a)*z,sin(a)*y+cos(a)*z
    return (x,y,z)

def vertices(blocks,faces):
    for b in blocks:
        for i in range(8):
            point=[b['to' if i&(1<<k) else 'from'][k] for k in range(3)]
            if 'rotation' in b:
                rot=b['rotation']
                axis=['xyz'.index(rot['axis'])]
                origin=rot['origin']
                angular=[rot['angle'] if j in axis else 0 for j in range(3)]
                point=[u+v for u,v in zip(origin,rotate([p-v for p,v in zip(point,origin)],angular))]
            yield tuple(round(p-8,6) for p in point)
    for f in faces or ():
        for i in range(1,13,3):
            yield f[i:i+3]

def fit(bounds,rot,size,bottom=None):
    points=[rotate(p,rot) for p in bounds]
    x,y,z=zip(*points)
    scale=round(size/max(max(x)-min(x),max(y)-min(y)),5)
    trans=[round(-scale*(max(a)+min(a))/2,5) for a in (x,y,z)]
    if bottom!=None:trans[1]=round(bottom-scale*min(y),5)
    for p in points:
        assert all(abs(p[i]*scale+trans[i])<7.98 for i in range(2))
    return transform(rot,trans,scale)

def model(path,blocks,info,faces=None):
    # Fit the projected silhouette of every corner, including the rotated quillons.
    points=list(vertices(blocks,faces))
    info['gui']=fit(points,info['gui']['rotation'],14.85)
    info['fixed']=fit(points,info['fixed']['rotation'],14.48)
    info['ground']=fit(points,info['ground']['rotation'],8.68,-2.14)
    assert blocks
    data={'textures':{'forge':A+'item/ordnance','particle':'#forge'},'gui_light':'side','display':info,'elements':blocks}
    if faces:
        data['fabric:type']=A+'forged'
        data['facets']=faces
    save(R/'models/item'/(path+'.json'),data)
def item(name,node=None):save(R/'items'/(name+'.json'),{'model':node or ref(name)},True)

# Helmets have distinct profiles at every forge tier.
def helm(f,kind,m):
    a,d,e,l=m,m+1,m+2,m+3
    for s in (-1,1):
        f.head(d,4.24*s,-7.3,.5,.75,4.4,7.65)
    f.head(d,0,-8.56,.04,8.85,1.3,8.8)
    f.head(a,0,-7.65,4.27,8.6,6.6,.68)
    if kind=='heavy':
        f.head(e,0,-9,0,8.5,1.1,8.9)
        f.head(l,0,-7.96,-4.43,9.3,.55,.72)
        f.head(e,0,-7.53,-4.36,9.45,1.95,.7)
        f.head(a,0,-5.88,-4.42,8.54,.48,.8)
        f.head(d,0,-3.3,-4.22,8.55,3,.8)
        for s in (-1,1):
            f.head(e,4.32*s,-7,.1,1.17,6.6,8.6)
            f.head(d,4.72*s,-3,.65,.62,3.55,7.6)
            f.head(l,s*3.86,-7.2,-4.87,.5,.6,.4)
        if m in (8,20): # iron death mask, obsidian horned mask
            ivory=m==8
            f.head(a if ivory else 60,0,-5.56,-4.57,8.1,3.22,.55)
            f.head(l if ivory else 22,0,-6.27,-4.89,1.36,2.1,1.04)
            for s in (-1,1):
                f.head(l,s*2.15,-6.3,-4.89,4.03,1.1,.73,-s*12)
                f.head(e,s*3.92,-5.41,-4.73,.79,3.2,.9)
                f.head(28 if ivory else 62,s*2.19,-4.04,-4.96,2.03,.58,.21)
                f.head(l if ivory else 23,s*2.67,-3.09,-4.94,2.75,.87,.96,s*11)
                f.head(e,s*1.72,-2.62,-4.88,1.2,1.39,.87)
            f.head(a,0,-2.85,-5.07,1.1,.94,.62)
            f.head(28,0,-1.98,-4.62,5.82,1.87,.89)
            for k in range(-2,3):
                f.head(l if ivory else 23,k*1.08,-1.78,-5.08,.75,1.31 if abs(k)<2 else 1.05,.72)
            if not ivory:
                for s in (-1,1):
                    f.head(61,4.75*s,-7.87,-.25,1.2,3.07,3.3)
                    f.head(22,5.61*s,-8.14,-.4,2.21,2.24,2.5,s*31)
                    f.head(23,6.67*s,-10.26,-.45,1.7,3.7,1.72,s*19)
                    f.head(58,6.87*s,-12.59,-.48,1.13,3.08,1.18,-s*15)
                    f.head(59,6.33*s,-13.75,-.53,.61,1.6,.81,-s*29)
                f.head(62,0,-7.37,-4.95,1.26,1.26,.41,45)
            else:
                f.head(9,0,-9.41,0,1.43,.68,8.11)
                f.head(10,0,-9.23,-4,.64,2.34,1.23)
        elif m==12: # gilded tournament sallet, swept red plume
            f.head(28,0,-5.26,-4.42,8.45,1.27,1)
            f.head(15,0,-4.04,-4.96,8.79,.65,1.16)
            f.head(14,0,-3.48,-4.9,7.6,2.93,1.32)
            f.head(15,0,-5.71,-5,1,5.08,1.5)
            for s in (-1,1):
                for i in range(3): f.head(12,s*(1.1+i*.92),-3.1,-5.6,.37,1.79,.25,s*6)
                f.head(15,4.99*s,-6.62,-2.76,.71,2.3,2.31)
                f.head(33,5.39*s,-6,-2.7,.28,1.05,1)
            f.head(13,0,-9.75,-.25,2.65,.85,6.5)
            f.head(15,0,-10.67,-1.12,1.65,1.55,2.02)
            f.head(32,0,-12.9,.45,1.58,2.9,4.36,ax=-21)
            f.head(34,0,-13.8,1.5,1.49,1.62,6.91,ax=-6)
            f.head(33,0,-13.35,5.2,1.51,2.03,4.14,ax=-28)
            f.head(32,0,-11.91,7.58,1.04,1.68,3.58,ax=-54)
            f.head(35,0,-13.48,-1.77,1.59,1.29,1.17)
        elif m==16:
            f.head(17,0,-8.4,-5.03,1.45,7.7,.98)
            for s in (-1,1):
                f.head(19,2.42*s,-6.4,-4.96,4.45,1.09,.77,-s*16)
                f.head(18,2.13*s,-3.48,-4.97,3.15,2.4,.74,s*17)
                f.head(19,4.5*s,-10.7,.34,1.38,4.21,3.39,s*25)
                f.head(17,5.4*s,-9.8,2.27,.61,3.52,2.23,s*18)
            f.head(19,0,-8.61,-5.69,1.5,1.5,.4,45)
        else:
            f.head(l,0,-8.06,-4.91,1.03,5.52,.62)
            for s in (-1,1):
                f.head(e,s*2.45,-3.21,-4.75,3.4,2.43,.62)
                f.head(l,s*3.34,-5.38,-4.68,.78,3.37,.64)
            if m==4:
                f.head(7,0,-9.53,-.2,1.62,1.18,8.2)
                for i in range(3):f.head(6,0,-10.96+i*.31,i*2.15-2.67,.88,2.2,1.48)
            else:
                for s in (-1,1):f.head(14,s*3.3,-2.78,-5.31,.45,.53,.45)
    elif kind=='archer':
        # A soft hood with folded brim, a cheek guard and a fletching pin.
        f.head(41,0,-8.92,.2,9.1,1.9,8.72)
        f.head(42,0,-8.19,-4.48,9.28,1.83,1.86)
        f.head(l,0,-6.57,-5.3,8.17,.43,.61)
        for s in (-1,1):
            f.head(40,4.3*s,-7.33,1.74,1.14,7.76,6.46)
            f.head(42,3.97*s,-7.52,-3.51,1.55,6.9,2.07)
            f.head(e,4.22*s,-5.93,-3.49,1.44,.65,2.43)
        f.head(41,0,-2.44,-4.15,7.15,2.46,.98)
        f.head(e,0,-2.46,-4.74,5.15,.46,.39)
        f.head(l,4.32,-8.31,-2.3,.74,2.84,.77,24)
        f.head(59,5.21,-10.73,-2.3,.88,3.55,1.56,24)
        f.head(34,5.72,-10.82,-2.3,.97,1.63,1.62,24)
    else:
        f.head(29,0,-7.44,-4.23,8.36,1.72,.8)
        f.head(e,0,-7.36,-4.45,8.77,1.08,.79)
        for s in (-1,1):
            f.head(e,s*4.29,-6.75,-2.64,.98,2.29,2.78)
            f.head(l,s*4.79,-6.23,-2.74,.34,.92,.89)
        if m==0:
            f.head(2,0,-8.66,.25,7.87,1.26,8.64)
            f.head(30,0,-6.69,-5.09,7.22,.52,1.83)
            f.head(14,2.67,-7.24,-4.91,.73,.77,.39)
        elif m==4:
            for s in (-1,1):
                f.head(7,s*3.94,-6.73,-3.81,.68,3.66,1.01,8*s)
                f.head(6,s*4.52,-9,.4,.81,3.21,2.98,s*14)
            f.head(43,0,-7.45,-4.98,1.23,1.23,.37,45)
        elif m==8:
            f.head(10,0,-8.95,-.31,7.77,.88,7.9)
            f.head(11,0,-6.56,-5.13,9.02,.52,1.41)
            for s in (-1,1):
                f.head(9,4.21*s,-4.83,-2.34,.91,3.1,1.85)
                f.head(10,3.89*s,-4.67,-3.93,.84,3.16,1.02,s*9)
        elif m==12:
            f.head(14,0,-8.54,-4.3,2.34,2,1.29,45)
            f.head(33,0,-7.97,-5.04,1.1,1.09,.54,45)
            for s in (-1,1):
                f.head(15,3.75*s,-9.39,-3.48,.8,3.4,.82,s*16)
                f.head(14,4.54*s,-8.6,-1.47,.74,2.71,1.4,s*22)
                f.head(15,4.53*s,-8.07,.42,.71,2,1.42,s*18)
        elif m==16:
            f.head(18,0,-7.37,-4.96,1.16,2.14,.42)
            for s in (-1,1):
                f.head(19,3.42*s,-6.24,-4.45,1.77,.8,.82,13*s)
                f.head(18,4.5*s,-8.47,1.57,.96,2.49,4.3,ax=22)
                f.head(17,4.51*s,-5.3,-2.77,.8,2.83,1.67)
        else:
            f.head(21,0,-9,.25,8.91,1.49,8.44)
            f.head(21,0,-8.31,-4.41,9.12,1.79,1.71)
            f.head(61,0,-6.8,-5.31,8.53,.59,.63)
            f.head(22,0,-2.51,-4.24,7.94,2.56,1.03)
            for s in (-1,1):
                f.head(21,4.43*s,-7.31,.46,1.15,6.92,7.59)
                for n in range(3):
                    f.head(23 if n==0 else 22,4.9*s,-6.11+n*1.49,-1.41+n*.81,.86,1.23,4.64,ax=19)
                f.head(62,2.59*s,-2.33,-4.82,1.38,.36,.33)

def quiver(f,thick=False):
    z=4.8 if thick else 4.07
    f.body(29,1.3,1.3,z,3.98,9.3,2.52,16)
    f.body(30,1.39,1.59,z+.4,3.46,8.35,2.02,16)
    f.body(14,2.49,.89,z,4.35,.8,2.84,16)
    f.body(30,2.73,.19,z,4.63,.93,2.95,16)
    f.body(14,.14,9.55,z,4.18,.92,2.73,16)
    for i in range(3):
        x=2.73+i*1.23
        y=-3.43+(i%2)*.91
        f.body(2,x,y,z,.38,5.63,.4,16)
        f.body(34 if i==1 else 59,x+.52,y,z,.94,1.67,.51,16)
        f.body(59 if i==1 else 34,x+.7,y-.28,z,.98,.63,.54,16)

def tunic(f,kind,m):
    a,d,e,l=m,m+1,m+2,m+3
    # Buckle and straps stay attached to the chest as the shoulders move independently.
    if kind=='heavy':
        f.body(a,0,-.17,0,9.23,11.02,5.36)
        f.body(d,0,.28,-.32,9.36,6.03,5.62)
        f.body(e,0,.38,-2.83,8.32,4.18,1.18)
        f.body(l,0,.49,-3.47,6.97,.48,.53)
        f.body(d,0,4.26,-3.11,7.26,1.31,1.01)
        for i in range(3):
            f.body(e if i!=1 else d,0,5.86+i*1.49,-.16,9.11-i*.17,1.37,5.93-i*.26)
            f.body(l,0,6.98+i*1.49,-3.14+i*.13,8.03-i*.16,.23,.49)
        f.body(29,0,10.05,0,9.24,1.32,5.24)
        f.body(14,0,9.99,-2.87,2.38,1.49,.67)
        f.body(0,0,10.3,-3.22,1.03,.82,.22)
        for s in (-1,1):
            f.body(l,s*2.15,1.34,-3.55,3.18,.49,.59,-s*16)
            f.body(l,s*1.74,2.59,-3.58,2.68,.37,.45,-s*16)
            f.arm(s,d,.15,-2.61,0,5.25,4.42,5.48)
            f.arm(s,e,.08,-2.52,0,5.58,2.85,5.71)
            f.arm(s,l,.19,-.12,0,5.56,.54,5.78)
            f.arm(s,d,.31,.52,0,5.12,2.03,5.09)
            f.arm(s,e,.23,2,0,5.1,.63,5.27)
            f.arm(s,a,0,3.05,0,4.55,4.95,4.64)
            f.arm(s,e,.16,4.52,0,4.92,3.92,4.98)
            f.arm(s,l,.16,4.48,0,5.07,.59,5.03)
            f.arm(s,d,.18,7.7,0,5.03,.84,5.08)
            f.arm(s,29,0,8.51,.05,4.41,1.41,4.49)
            for x in (-1,1):f.arm(s,l,1.64*x,-1.89,-2.91,.54,.51,.28)
            if m==20:
                f.arm(s,23,1.76,-4.33,0,1.24,2.23,1.16,17*s)
                f.arm(s,62,2.86,-1.7,-.07,.41,1.09,2.18)
            elif m==12:
                f.arm(s,33,1.09,.72,0,3.77,.57,5.26)
                f.body(14,s*3.86,-.47,1.55,1.1,2.03,2.61)
            elif m==8:
                f.arm(s,11,2.56,-1.92,-.31,.72,1.77,3.21)
            elif m==16:
                f.arm(s,19,.03,-2.95,-.1,3.86,.5,4.92)
        f.body(62 if m==20 else 33 if m==12 else 14,0,1.51,-3.7,1.75,1.75,.56,45)
        f.body(l,0,2.03,-4.01,.71,.71,.39,45)
    else:
        cloth=41 if kind=='archer' else 37
        f.body(cloth,0,.07,0,8.58,11.18,4.58)
        f.body(29,0,8.71,0,8.89,1.93,4.93)
        f.body(14,-.94,8.96,-2.43,1.88,1.42,.54)
        f.body(30,2.27,8.5,-2.51,2.44,2.47,1.46)
        f.body(3,2.27,8.47,-2.94,2.56,.94,.87)
        f.body(15,2.27,9.13,-3.32,.56,.58,.23)
        f.body(e,0,1.54,-2.49,7.43,3.18,.59)
        f.body(d,0,4.68,-2.43,6.27,2.48,.65)
        f.body(29,0,-.1,-2.95,1.3,9.81,.61,39)
        f.body(l,-1,5.2,-3.27,1.55,.58,.41,39)
        f.body(l,1.73,1.97,-3.28,1.52,.62,.44,39)
        for s in (-1,1):
            if s==1 or kind!='archer':
                f.arm(s,d,.21,-2.43,0,4.66,2.87,4.82)
                f.arm(s,e,.21,-.31,0,4.76,.99,4.87)
                f.arm(s,l,.22,.33,-2.42,4.72,.42,.29)
            f.arm(s,30,0,4.88,0,4.48,3.13,4.51)
            f.arm(s,e,.13,4.81,0,4.64,.72,4.72)
            f.arm(s,l,.12,7.58,0,4.6,.65,4.64)
            f.arm(s,d,.2,5.24,-2.27,2.93,2.36,.54)
        if kind=='archer':
            quiver(f)
            f.body(42,0,-.26,0,8.79,1.57,5.27)
            f.body(43,0,1.28,-2.55,5.14,.55,.69)
        elif m==20:
            f.body(22,0,-.42,0,9.15,2.1,5.68)
            f.body(62,2.7,.4,-2.93,1.21,.41,.22)
        elif m==12:
            f.body(15,0,-.06,-2.6,6.82,.81,1.05)
            f.body(33,2.52,1.63,-3.13,.91,.93,.53,45)
        elif m==16:
            f.body(19,-1.87,3.22,-2.83,1.32,1.33,.44,45)
        elif m==8:
            f.arm(1,11,2.42,-1.6,.07,.63,1.36,3.47)

def legs(f,kind,m,boots):
    a,d,e,l=m,m+1,m+2,m+3
    heavy=kind=='heavy'
    work=kind in ('builder','miner','logger') or kind in rural_suits
    for s in (-1,1):
        if boots:
            f.leg(s,29,.13,7.68,0,4.25,4.39,4.51)
            f.leg(s,e,.18,7.27,0,4.47,.84,4.8)
            f.leg(s,28,.15,11.4,-.23,4.52,.68,5.18)
            f.leg(s,d,.17,9.8,-1.76,4.44,1.6,2.26)
            f.leg(s,l,.17,9.62,-2.19,3.63,.55,1.09)
            if heavy:
                f.leg(s,e,.26,7.94,-2.26,3.6,2.2,.83)
                f.leg(s,l,.26,8.17,-2.74,.56,1.68,.22)
            if work:f.leg(s,14,.08,8.45,-2.31,1.64,.66,.29)
        else:
            f.leg(s,a,.12,.04,.05,4.23,7.49,4.47)
            f.leg(s,d,.26,.12,-.1,4.33,4.01,4.55)
            f.leg(s,30,.19,4.68,0,4.35,1.86,4.7)
            f.leg(s,e,.22,4.39,-2.38,3.33,2.34,.77)
            if heavy:
                for i in range(2):
                    f.leg(s,e,.23,.48+1.75*i,-.05,4.41,1.16,4.96)
                    f.leg(s,l,.25,1.44+1.75*i,-2.63,3.96,.28,.36)
                f.leg(s,l,.17,4.79,-2.91,1.23,1.25,.48,45)
            else:
                f.leg(s,30,2.15,1.44,.38,1.03,2.17,2.81)
                f.leg(s,l,2.37,1.41,.4,.82,.66,2.92)

def working(f,kind,part):
    miner=kind=='miner'
    builder=kind=='builder'
    fabric=37 if miner else 45 if builder else 33
    if part=='helmet':
        if miner or builder:
            m=10 if miner else 47
            f.head(m-1,0,-8.6,.22,9.03,2.98,8.98)
            f.head(m,0,-9.21,.22,6.37,1.42,7.94)
            f.head(m,0,-6.61,-.62,9.87,.74,11.15)
            f.head(m-1,0,-9.57,-.03,1.64,1.15,8.11)
            for s in (-1,1):
                f.head(28,s*4.33,-6,-.19,.67,2.81,2.39)
                f.head(30,s*4.55,-4.74,.01,.88,2.47,2.84)
                f.head(m,s*4.97,-4.19,.09,.43,1.47,1.81)
            if miner:
                f.head(28,0,-7.93,-4.19,9.29,1.33,.86)
                f.head(46,0,-8.6,-4.94,2.97,2.73,1.62)
                f.head(15,0,-8.16,-5.88,2.08,1.92,.59)
                f.head(59,0,-7.83,-6.19,1.16,1.11,.26)
            else:
                f.head(59,0,-8.37,-4.51,6.28,.6,.36)
                f.head(37,0,-7.6,-4.45,1.82,.73,.47)
        else:
            f.head(32,0,-8.76,.08,8.83,2.46,8.79)
            f.head(33,0,-9.44,.04,7.92,1.13,7.92)
            f.head(34,0,-7.38,.05,9.29,1.61,9.27)
            f.head(57,-2.13,-7.15,-4.74,1.67,1.17,.42)
            for s in (-1,1):f.head(32,s*4.11,-6.12,.08,.91,2.72,3.49)
    elif part=='chestplate':
        f.body(fabric,0,.17,.05,8.56,11.32,4.67)
        f.body(28,0,8.78,0,8.79,1.67,5.04)
        f.body(14,0,8.95,-2.62,1.85,1.26,.48)
        for s in (-1,1):
            f.arm(s,fabric,.11,-2.21,0,4.38,4.74,4.47)
            f.arm(s,30,.07,5.45,0,4.45,4.32,4.46)
            f.arm(s,3,.08,5.42,0,4.57,.79,4.61)
            f.arm(s,29,.02,8.84,-.09,4.39,1.26,4.47)
            f.body(30,s*2.71,-.06,-2.52,1.18,8.81,.62)
            f.body(14,s*2.71,3.18,-2.92,1.34,.77,.42)
            if builder or miner:
                f.arm(s,47,.09,1.81,0,4.67,.82,4.62)
                f.body(3,s*2.55,8.63,-2.74,2.7,2.63,1.48)
                f.body(30,s*2.55,8.59,-3.43,2.88,.85,.58)
                f.body(15,s*2.55,9.18,-3.84,.56,.69,.32)
        if builder:
            f.body(30,0,4.31,-2.7,5.84,4.57,.87)
            f.body(3,0,5,-3.21,4.45,2.62,.65)
            f.body(9,3.42,6.11,-2.77,.64,2.78,.66)
            f.body(11,3.42,6.13,-2.84,2.1,.75,.91)
        elif miner:
            f.body(30,0,1.54,3.19,6.33,7.88,2.7)
            f.body(3,0,1.41,4.09,6.71,2.71,1.45)
            f.body(14,0,3.65,4.97,1.44,1.55,.55)
            f.body(38,0,4.23,-2.48,4.37,2.88,.65)
            f.body(46,0,4.14,-2.85,3.67,.68,.38)
        else:
            f.body(40,0,-.28,0,8.88,1.62,5.84)
            for s in (-1,1):
                f.arm(s,32,.02,-.47,.07,4.52,1.15,4.83)
                f.body(32,1.23*s,1.49,-2.35,.7,6.91,.46)
                for i in (0,1):f.body(32,2.06*s,3.84+i*2.77,-2.34,4.05,.69,.49)
            for i in range(3): f.body(58,0,2.18+i*2.2,-2.69,.55,.58,.4)
    else:
        legs(f,kind,36 if miner else 44 if builder else 0,part=='boots')

# Dye families, trim and small profession motifs. Work clothes use a single leather base.
rural_suits={
    'fisher':(36,46,'string', ['Зюйдвестка рыбака','Куртка рыбака','Забродные штаны','Сапоги рыбака'],'Angler'),
    'shepherd':(56,42,'white_wool',['Меховая шапка пастуха','Полушубок пастуха','Штаны пастуха','Валенки пастуха'],'Shepherd'),
    'cowherd':(0,34,'wheat',['Шляпа скотника','Жилет скотника','Штаны скотника','Сапоги скотника'],'Cowherd'),
    'swineherd':(52,58,'carrot',['Кепка свиновода','Фартук свиновода','Штаны свиновода','Ботинки свиновода'],'Swineherd'),
    'poultry':(32,59,'egg',['Косынка птицевода','Рубаха птицевода','Штаны птицевода','Ботинки птицевода'],'Poultry keeper'),
    'rabbit_keeper':(24,43,'rabbit_hide',['Ушанка кроликовода','Безрукавка кроликовода','Штаны кроликовода','Сапоги кроликовода'],'Rabbit keeper'),
    'farmer':(40,47,'wheat_seeds',['Соломенная шляпа','Рубаха земледельца','Штаны земледельца','Сапоги земледельца'],'Farmer')
}

def rural_wear(f,k,part):
    cloth,trim,_,_,_=rural_suits[k]
    if part=='helmet':
        if k in ('farmer','fisher','cowherd'):
            base={'farmer':45,'fisher':36,'cowherd':0}[k]
            f.head(base+1,0,-8.78,.05,8.92,2.77,8.83)
            f.head(base+2,0,-9.6,.02,6.85,1.15,7.44)
            f.head(trim if k!='farmer' else 41,0,-7.64,.04,9.12,1.11,9.07)
            if k=='farmer':
                f.head(46,0,-6.59,.05,11.86,.51,12.27)
                f.head(47,0,-6.14,.12,12.53,.39,11.52)
                for s in (-1,1):
                    f.head(46,s*5.73,-6.07,.23,.7,.41,9.54)
                f.head(47,3.8,-9.28,-4.71,.56,2.54,.41,23)
                f.head(46,3.06,-8.87,-4.76,.85,1.16,.5,-18)
            if k=='cowherd':
                f.head(2,0,-6.55,.18,12.14,.61,10.69)
                for s in (-1,1):
                    f.head(1,s*5.76,-7.32,.19,1.08,1.27,8.84,21*s)
                    f.head(1,s*1.79,-9.87,.2,2.95,.49,6.71)
                f.head(14,0,-7.87,-4.61,1.52,1.39,.45,45)
            if k=='fisher':
                f.head(38,0,-6.61,-.04,10.01,.76,10.45)
                f.head(37,0,-6.41,4.35,9.39,3.29,1.5)
                for s in (-1,1):f.head(37,4.46*s,-6.19,2.02,.92,2.74,4.22)
                f.head(58,-2.62,-7.92,-4.64,.88,1.88,.47)
                f.head(34,-2.62,-7.58,-4.85,.99,.73,.38)
        elif k in ('shepherd','rabbit_keeper'):
            fur=59 if k=='shepherd' else 58
            f.head(cloth+1,0,-9,.15,9.15,2.8,9.1)
            f.head(cloth+2,0,-9.56,.03,7.88,.84,7.81)
            f.head(fur,0,-7.5,.04,9.61,1.86,9.55)
            for s in (-1,1):
                f.head(cloth+1,4.39*s,-6.6,.2,1.08,4.27,4.2)
                f.head(fur,4.65*s,-4.15,.15,1.11,2.11,4.49)
                if k=='rabbit_keeper':
                    f.head(26,4.02*s,-10.65,1.01,1.52,3.28,3.15,s*16)
                    f.head(54,4.13*s,-10.15,-.64,.78,2.29,.35,s*16)
            f.head(trim,0,-7.55,-4.95,1.32,1.4,.51,45)
        else:
            f.head(cloth+1,0,-8.8,.14,8.97,2.64,8.97)
            f.head(cloth+2,0,-9.21,.06,7.21,1.12,7.43)
            f.head(trim,0,-6.97,.05,9.21,.92,9.12)
            if k=='swineherd':
                f.head(53,0,-6.21,-4.73,8.75,.65,2.66)
                f.head(54,0,-6.23,-6.03,7.31,.61,.41)
                f.head(58,0,-7.99,-4.43,2.33,1.19,.47)
            else:
                f.head(32,-.35,-7.37,4.74,2.11,1.75,1.39,18)
                for s in (-1,1):
                    f.head(34,s*1.1,-6.01,4.89,1.25,2.39,.63,22*s)
                    f.head(33,s*4.29,-6.49,2.94,.83,3.14,3.54)
                f.head(59,-3.39,-9.44,-4.5,.68,2.72,.46,-23)
                f.head(58,-3.98,-8.86,-4.63,.69,1.66,.47,-23)
    elif part=='chestplate':
        f.body(cloth+1,0,.13,.04,8.48,11.46,4.59)
        f.body(29,0,8.89,0,8.8,1.56,5.04)
        f.body(14,0,9.12,-2.62,1.66,1.03,.53)
        for s in (-1,1):
            f.arm(s,cloth+1 if k not in ('rabbit_keeper','cowherd') else 58,.1,-2.18,0,4.42,5.31,4.57)
            f.arm(s,trim,.08,2.52,0,4.57,.79,4.75)
            f.arm(s,29,.07,6.17,0,4.47,3.55,4.55)
            f.arm(s,3,.06,6.21,0,4.6,.81,4.74)
            f.body(cloth+2,s*2.83,.21,-2.32,1.37,8.58,.49)
        if k in ('shepherd','rabbit_keeper'):
            f.body(59,0,-.17,.09,9.08,1.74,5.92)
            for s in (-1,1):
                f.body(58,s*1.35,1.03,-2.63,1.29,2.7,.74,29*s)
                f.body(59,s*3.48,8.42,-2.47,1.72,2.84,.85)
            for n in range(3): f.body(30,0,3.58+1.79*n,-2.52,2.55,.59,.56)
            f.body(trim,0,1.27,-3.04,1.38,1.38,.55,45)
            if k=='rabbit_keeper':
                f.body(30,-2.56,6.87,-2.96,2.05,2.45,.82)
                f.body(6,-2.45,5.89,-3.07,.75,1.47,.65,13)
                f.body(43,-2.38,5.28,-3.11,1.19,.84,.71)
        elif k in ('fisher','farmer','swineherd'):
            bib={'fisher':38,'farmer':42,'swineherd':58}[k]
            f.body(bib,0,3.02,-2.51,6.99,5.8,.73)
            for s in (-1,1):
                f.body(30,s*2.71,-.06,-2.54,1.1,4.33,.68)
                f.body(14,s*2.71,3.06,-2.98,1.34,.9,.42)
            f.body(cloth,0,5.05,-2.94,4.77,2.89,.5)
            f.body(trim,0,4.94,-3.22,5.01,.54,.39)
            if k=='fisher':
                for i in range(3):
                    f.body(59 if i==0 else 34 if i==1 else 14,-1.69+i*1.26,5.91,-3.34,.72,1.23,.52)
                f.body(2,0,4.45,3.05,6.21,5.69,2.96)
                for i in (0,1,2): f.body(3,0,4.24+i*2.18,3.19,6.61,.62,3.18)
            if k=='farmer':
                for i in range(3):f.body(47,2.58+.52*i,6.57,-3.05,.44,2.9,.51,12*i)
                f.body(2,2.57,8.18,-3.16,2.63,2.55,.92)
            if k=='swineherd':f.body(53,0,5.69,-3.32,2.02,1.36,.41)
        else:
            f.body(trim,0,-.19,-.02,8.87,1.48,5.53)
            f.body(trim,0,1.12,-2.77,2.49,2.49,.53,45)
            f.body(58,0,3.53,-2.29,1.27,5.06,.64)
            for i in range(3):f.body(14,0,3.9+1.84*i,-2.68,.64,.65,.38)
            for s in (-1,1):
                f.body(2 if k=='cowherd' else 46,2.62*s,8.29,-2.74,2.46,2.51,1.36)
                f.body(30,2.62*s,8.26,-3.36,2.63,.65,.43)
                if k=='poultry':f.body(59,2.62*s,7.36,-2.95,1.51,1.62,1.18)
    else:
        legs(f,k,cloth,part=='boots')
        for s in (-1,1):
            if part=='boots':
                f.leg(s,trim,.12,8.17,-2.48,1.63,.64,.48)
                if k=='fisher':f.leg(s,37,.12,6.78,0,4.57,.72,4.95)
            else:
                f.leg(s,trim,2.51,2.16,-.71,.89,1.11,.58)

materials=['leather','copper','iron','golden','diamond','netherite']
metalRu=['Кожа','Медь','Железо','Золото','Алмаз','Незерит']
armorNames={
    'heavy':(['Тяжёлый шлем','Латный нагрудник','Латные поножи','Латные сапоги'],'Heavy'),
    'light':(['Лёгкий шлем','Лёгкий нагрудник','Лёгкие поножи','Лёгкие сапоги'],'Light'),
    'archer':(['Капюшон стрелка','Куртка с колчаном','Поножи стрелка','Сапоги стрелка'],'Archer'),
    'miner':(['Каска проходчика','Куртка проходчика','Штаны проходчика','Ботинки проходчика'],'Miner'),
    'logger':(['Шапка лесоруба','Куртка лесоруба','Штаны лесоруба','Ботинки лесоруба'],'Forester'),
    'builder':(['Каска строителя','Фартук строителя','Штаны строителя','Ботинки строителя'],'Builder')
}
armorNames.update((k,(defn[3],defn[4])) for k,defn in rural_suits.items())
helmNames={'heavy':['Шлем дозора','Шлем центуриона','Стальной череп','Шлем алого рыцаря','Ледяной бастион','Рогатый череп'],
           'light':['Кожаный шишак','Шлем следопыта','Открытый салад','Венец сокола','Полумаска стража','Капюшон ночной стражи']}
parts=['helmet','chestplate','leggings','boots']
for kind,(namesru,en) in armorNames.items():
    working_set=kind in ('miner','logger','builder') or kind in rural_suits
    for material in (['leather'] if working_set else materials):
        m=materials.index(material)
        for i,part in enumerate(parts):
            path=kind+'_'+('' if working_set else material+'_')+part
            f=Form()
            if kind in rural_suits:rural_wear(f,kind,part)
            elif working_set:working(f,kind,part)
            elif i==0:helm(f,kind,4*m)
            elif i==1:tunic(f,kind,4*m)
            else:legs(f,kind,4*m,i==3)
            f.store(path)
            if i==0:
                plume=kind=='heavy' and m in (3,5)
                f.icon(path,-6.8 if plume else -4.5,.87 if plume else 1.06,rotation=(12,-28,0))
            elif i==1: f.icon(path,4.87 if kind=='archer' else 5.41,.74,rotation=(12,158,0))
            else: f.icon(path,15.77 if i==2 else 21.64,1.34 if i==2 else 1.48)
            item(path)
            ru=helmNames[kind][m] if i==0 and kind in helmNames else namesru[i]
            ru+=' · '+metalRu[m] if not working_set else ''
            ts=[['head_armor','chest_armor','leg_armor','foot_armor'][i]]
            if material=='golden':ts.append('piglin_safe_armor')
            register(path,ru,en+' '+(('' if working_set else material.title()+' '))+part.title(),ts)
            if kind in rural_suits:
                recipe(path,['PIP',' A '],P=rural_suits[kind][2],I='leather',A='leather_'+part)
                continue
            add={'light':'rabbit_hide','heavy':'iron_ingot','archer':'feather','miner':'torch','logger':'#logs','builder':'brick'}[kind]
            rows={'heavy':[' P ','IPI',' A '],'light':[' P ','IAP'],'archer':[' I ','PAP'],
                  'miner':['PIP',' A '],'logger':['PIP',' A '],'builder':['PIP',' A ']}[kind]
            recipe(path,rows,P=add,I='leather' if kind!='heavy' else 'iron_nugget',A=material+'_'+part)

# Citizen accessories use the same local skeletal coordinates.
for idx,hair in enumerate([1,45,28,29,46,28,30,29,30,29,30,45]):
    woman=idx%2
    mode=idx//2
    f=Form()
    f.head(hair,0,-8.51,.1,8.75,1,8.97)
    f.head(hair,0,-7.77,4.09,8.63,3.8,.98)
    if woman:
        for s in (-1,1):
            f.head(hair,s*4.09,-7.6,.4,.77,7.77,7.91)
            f.head(hair,s*3.79,-7.62,-3.96,1.26,4.55,.97,-s*4)
            f.head(28,2.77*s,-4.42,-4.07,1.2,.26,.18)
            f.head(14,3.96*s,-2.14,-3.89,.57,.72,.69)
        f.head(hair,-1.47,-8.08,-4.44,4.86,1.53,.81,-12)
        f.head(hair,1.48,-7.98,-4.39,3.54,1.37,.67,11)
        f.head(49,0,-1.56,-4.07,1.83,.41,.19)
        if mode in (0,3):
            f.head(hair,0,-6.12,4.66,6.65,7,1.5)
            for s in (-1,1):
                for i in range(4):
                    f.body(hair,s*(3.25-i*.21),-.2+1.53*i,-3.47,1.12+(3-i)*.24,1.8,1.02,s*9)
                f.body(43 if mode==0 else 55,s*2.65,4.77,-3.54,1.37,.69,1.28)
        elif mode in (1,4):
            f.head(hair,0,-10.51,4.19,4.23,4.18,3.64)
            f.head(14,0,-6.41,4.37,3.35,.72,2.32)
            f.head(hair,0,-7.12,4.45,7.59,6.44,1.34)
            f.head(34 if mode==4 else 38,0,-7.13,-4.78,8.56,.52,.62)
        else:
            f.head(hair,0,-7.69,4.2,8.04,7.54,1.23)
            f.head(15,0,-4.68,5.25,2.54,2.78,1.81)
            f.head(hair,0,-3.55,5.83,2.8,5.26,2,ax=11)
            f.head(hair,0,.62,6.62,2.34,2.7,1.74,ax=10)
    else:
        f.head(hair,0,-8.47,-3.39,7.42,1.49,2.23)
        f.head(hair,1.13,-8.93,-1.61,4.86,1.09,4.68,8 if mode%2==0 else -6)
        for s in (-1,1):
            f.head(hair,4.03*s,-7.49,.07,.87,3.77,7.85)
            f.head(hair,s*2.09,-4.82,-4.12,2.42,.51,.28,5*s)
        if mode in (0,2,4):
            for s in (-1,1):
                f.head(hair,s*3.5,-3.13,-4.11,1.09,3.32,.93)
                f.head(hair,2.75*s,-1.64,-4.28,1.46,2.02,.91)
            f.head(hair,0,-.95,-4.02,5.31,1.49,1.71)
            if mode==2:f.head(hair,0,-.32,-3.91,3.97,1.54,1.37)
        elif mode==3:
            for s in (-1,1):f.head(hair,s*1.16,-2.27,-4.07,2.52,.62,.57,s*8)
    f.store('face_'+str(idx))
    # Tailor a profession-neutral off-shift outfit, independent of the citizen's job.
    for season in range(2):
        f=Form()
        main=[37,53,41,33,45,37,29,41,53,45,33,37][(idx+6*season)%12]
        trim=main+2
        f.body(main,0,.1,.02,8.43,11.67,4.57)
        f.body(59,0,.21,-2.29,3.76,3.72,.45)
        for s in (-1,1):
            f.arm(s,main,.07,-2.16,0,4.31,5.44 if mode%2==0 else 8.86,4.34)
            f.arm(s,trim,.07,2.55 if mode%2==0 else 6.15,0,4.45,.83,4.49)
            f.body(main+1,1.42*s,.1,-2.56,1.31,4.67,.54,s*29)
            f.leg(s,29,.03,8.3,0,4.22,3.73,4.34)
            f.leg(s,30,.09,8.47,0,4.39,.58,4.51)
            f.leg(s,28,.04,11.63,-.17,4.33,.47,4.76)
        if woman:
            f.body(30,0,6.84,0,8.68,1.29,4.93)
            f.body(15,.76,6.94,-2.53,1.35,1,.41)
            f.body(main+1,0,8.12,.1,8.93,3.86,4.91)
            for s in (-1,1):
                f.leg(s,main,.19,.01,.04,4.43,3.1+(mode%3),4.56)
                f.leg(s,trim,.19,2.72+(mode%3),.04,4.55,.61,4.72)
            if mode%3==0:
                f.body(59,0,8,-2.63,6.23,3.97,.59)
                f.body(58,0,9.44,-3,3.85,1.92,.47)
            if mode%3==1:
                f.body(54,0,-.14,0,9.26,1.48,5.41)
                f.body(55,2.84,.93,-2.81,1.53,5.67,.83,-9)
            if mode%3==2:
                f.body(15,0,3.74,-2.82,.83,.88,.48,45)
                f.body(29,3.23,6.37,-2.43,2.02,2.68,1.57)
        else:
            f.body(29,0,9.84,0,8.69,1.5,4.73)
            f.body(14,0,10.06,-2.39,1.42,.99,.43)
            if mode%3==0:
                f.body(30,0,.26,-2.65,1.31,10.85,.56,36)
                f.body(2,-2.82,8.47,-2.36,2.87,3.54,1.55)
            elif mode%3==1:
                for s in (-1,1):
                    f.body(30,2.24*s,.02,-2.45,2.77,9.51,.79)
                    f.body(3,2.24*s,6.16,-2.96,1.91,.54,.32)
            else:
                f.body(trim,0,.09,0,8.84,2,5.18)
                f.body(main-1,.16,2.14,-2.47,1.24,7.63,.47)
                for i in range(3): f.body(14,0,3.33+i*2.45,-2.8,.48,.52,.39)
        f.store('off_'+str(idx)+'_'+str(season))
f=Form()
quiver(f,True)
f.store('quiver')
f=Form()
f.arm(1,59,2.58,2.08,.12,1.57,1.23,4.35)
f.store('insignia')
save(ROOT/'iron_dominion_uniforms.json',wear)

# Weapon coordinate frame: the grip is at the origin. Blades extend along Y.
class Gear:
    def __init__(self):self.mesh=[];self.faces=[]
    def facet(self,sw,a,b,c,d):
        points=tuple(tuple(round(v,5) for v in p) for p in (a,b,c,d))
        assert 0<=sw<64 and len(set(points))==4
        def triangle(p,q,r):
            u,v,w=[y-x for x,y in zip(p,q)]
            m,n,k=[y-x for x,y in zip(p,r)]
            return (v*k-w*n,w*m-u*k,u*n-v*m)
        one=triangle(*points[:3])
        two=triangle(points[2],points[3],points[0])
        assert sum(x*y for x,y in zip(one,two))>0,points
        self.faces.append([sw]+[x for p in points for x in p])
    def section(self,profile,swatches,rows,axis=lambda x,y,z:(x,y,z),edge=None):
        """One closed, connected mesh from cross-sections sharing identical boundary loops.
        Each row is (height, halfwidth, centre, thickness). Z is the blade normal."""
        assert len(profile)==len(swatches)+1 and len(rows)>1
        start=len(self.faces)
        rings=[[[axis(x*width+cx,y,z*depth*s) for x,z in profile] for s in (-1,1)]
                 for y,width,cx,depth in rows]
        for (ba,fa),(bb,fb) in zip(rings,rings[1:]):
            for j,sw in enumerate(swatches):
                self.facet(sw,fa[j],fa[j+1],fb[j+1],fb[j])
                self.facet(sw,ba[j+1],ba[j],bb[j],bb[j+1])
            self.facet(edge if edge!=None else swatches[0],ba[0],fa[0],fb[0],bb[0])
            self.facet(edge if edge!=None else swatches[-1],fa[-1],ba[-1],bb[-1],fb[-1])
        ba,fa=rings[0];bb,fb=rings[-1]
        for j,sw in enumerate(swatches):
            self.facet(sw,ba[j],ba[j+1],fa[j+1],fa[j])
            self.facet(sw,fb[j],fb[j+1],bb[j+1],bb[j])
        # Every edge must have a single reverse edge, including the thin tip.
        edges=set()
        for face in self.faces[start:]:
            points=[tuple(face[i:i+3]) for i in range(1,13,3)]
            for a,b in zip(points,points[1:]+points[:1]):
                assert (a,b) not in edges
                edges.add((a,b))
        assert all((b,a) in edges for a,b in edges)
    def b(self,sw,x,y,z,w,h,d,az=0,ax=0,ay=0):
        self.mesh.append(element(sw,x+8,y+8,z+8,w,h,d,ax,ay,az))
    def save(self,path,gui,carried=((64,0,0),(0,0,0),.9),first=((-4,15,-18),(0,1.3,-1.7),.76)):
        info=display(*gui)
        for hand in ('lefthand','righthand'):
            info['thirdperson_'+hand]=transform(carried[0],(0,-2,1.8),carried[2])
            info['firstperson_'+hand]=transform(*first)
        model(path,self.mesh,info,self.faces)
def grip(g,low,high,metal=14):
    g.b(29,0,(low+high)/2,0,1.32,high-low,1.32)
    g.b(metal,0,high+.07,0,1.79,.72,1.79)
    g.b(metal-1,0,low,0,1.96,.97,1.96)
    for i in range(int((high-low)/1.12)):
        g.b(30,0,low+.79+i*1.12,0,1.39,.47,1.43,7)
def blade(g,m,big):
    a,d,e,l=m,m+1,m+2,m+3
    grip(g,-3.84 if big else -2.91,2.52)
    g.b(14,0,2.94,0,8.48 if big else 6.46,.86,1.46)
    if big:
        # Double edge, recessed central fuller, two raised ribs and a single forged point.
        g.section([(-1,.067),(-.74,.44),(-.41,.56),(-.24,.39),(.24,.39),(.41,.56),(.74,.44),(1,.067)],
                  [l,e,d,a,d,e,l],[(3.06,1.98,0,1.03),(5.07,1.98,0,1.03),(15.1,1.69,0,.91),
                                   (16.88,1.31,0,.76),(19.64,.018,0,.045)])
        for s in (-1,1):
            g.b(13,s*4.4,3.45,0,2.32,1.16,1.63,s*29)
            g.b(15,s*5.25,4,0,.72,1.37,1.98,s*29)
        g.b(13,0,3.44,0,3.95,1.91,1.62)
        g.b(15,0,3.85,0,2.17,2.19,1.95,45)
        g.b(34,0,3.87,0,1.15,1.15,2.14,45)
        g.b(13,0,-4.71,0,1.46,.75,1.46)
    else:
        # A short, straight single edge with an asymmetric clip and no floating slivers.
        g.section([(-1,.21),(-.82,.38),(-.47,.45),(.45,.32),(1,.045)],[d,e,d,l],
            [(3.12,1.29,0,1.0),(10.88,1.25,0,.98),(12.47,1.2,.06,.91),
             (13.73,.79,.43,.76),(15.49,.018,.98,.06)])
        g.b(14,-2.62,2.26,0,2.02,.92,1.32,36)
        g.b(13,-3.22,.16,0,.73,3.44,1.1)
        g.b(14,-2.03,-2.11,0,3.33,.68,1.17,-32)
        g.b(14,2.88,3.46,0,2.11,.75,1.02,24)
        g.b(15,0,2.91,0,2.02,1.79,1.85)
        g.b(18,0,2.93,0,1.04,1.09,2.03,45)
    return ((8,-19,-41),(2.81 if big else 2.98,-3.23,0),.75 if big else .97)
def haft(g,m,shape):
    a,d,e,l=m,m+1,m+2,m+3
    if shape=='pike':
        g.b(2,0,1.72,0,1.04,30.73,1.04)
        g.b(1,-.38,1.38,0,.27,29.4,1.09)
        g.b(d,0,-13.79,0,1.21,2.14,1.22)
        grip(g,-10.51,2.2,14)
        g.b(29,0,13.73,0,1.33,2.91,1.39)
        g.b(14,0,15.31,0,2.13,.77,2.12)
        g.section([(-1,.051),(-.61,.39),(-.23,.56),(0,.66),(.23,.56),(.61,.39),(1,.051)],
                  [l,d,e,e,d,l],[(15.37,.68,0,1.05),(16.21,1.32,0,.96),(17.81,1.67,0,.87),
                                 (21.34,.83,0,.66),(23.81,.019,0,.05)])
        for s in (-1,1):
            g.b(14,s*1.41,15.59,0,1.94,.69,1.18,s*18)
        g.b(33,-1.75,13.05,0,3.65,1.16,.52,29)
        g.b(34,-3.53,12.19,0,1.64,.8,.41,14)
        return ((6,-16,-41),(1.21,-1.52,0),.497)
    g.b(2,0,4.76,0,1.27,19.37,1.33)
    grip(g,-4.67,1.57)
    g.b(29,0,10,0,1.42,4,1.45)
    g.b(14,0,8.22,0,1.86,.75,1.89)
    if shape=='battleaxe':
        g.b(d,0,12.56,0,2.42,4.67,2.09)
        g.b(e,0,15.24,0,1.91,1.09,1.65)
        g.b(l,0,16.3,0,.73,1.35,.93)
        # Continuous axe cheek widening into the edge. A short counter-spike behind the haft.
        g.section([(-1,.23),(-.88,.5),(-.48,.57),(.48,.57),(.88,.5),(1,.23)],[l,e,d,e,l],
            [(.83,1.14,.36,1.3),(2.34,1.38,.29,1.19),(4.08,2.4,.15,1.06),
             (5.67,3.98,-.21,.86),(6.37,4.27,-.23,.63),(7.22,4.46,-.32,.11)],
            axis=lambda x,y,z:(-y,12.76+x,z))
        g.section([(-1,.11),(0,.61),(1,.11)],[e,d],
            [(.82,1.02,0,1.18),(3.36,.86,.27,.87),(4.26,.59,.78,.72),(5.46,.06,2.04,.17)],
            axis=lambda x,y,z:(y,13.16-x,z))
    else:
        g.b(d,0,12.17,0,8.23,4.76,4.32)
        for s in (-1,1):
            g.b(a,s*3.18,12.19,0,1.03,5.13,4.59)
            g.b(e,s*4.96,12.16,0,2.29,5.93,5.49)
            g.b(l,s*6.3,12.16,0,.7,5.17,4.73)
            g.b(d,s*6.65,12.15,0,.33,3.84,3.72)
        g.b(14,0,14.74,0,2.81,.68,2.67)
        g.b(e,0,12.21,0,3.86,3.86,4.58,45)
    g.b(13,0,12.31,0,2.35,2.38,2.23 if shape=='battleaxe' else 4.77,45)
    g.b(15,0,12.31,0,1.28,1.29,2.52 if shape=='battleaxe' else 5.03,45)
    return ((11,-23,-39),(1.81,-2.18,0),.78)
for i,(mat,sw,ru,res) in enumerate(zip(['wooden','stone','copper','iron','diamond'],[0,24,4,8,16],
    ['Деревянн','Каменн','Медн','Железн','Алмазн'],['#planks','#stone_tool_materials','copper_ingot','iron_ingot','diamond'])):
    for kind,ending,en,rows,keywords in [
        ('sabre','ый клинок','Sabre',['  M',' M ','SL '],['swords']),
        ('broadsword','ый палаш','Broadsword',[' M ',' M ','MSM'],['swords']),
        ('pike','ая пика','Pike',['  M',' S ','SL '],['spears']),
        ('battleaxe','ая секира','Battleaxe',['MM ','MSM',' S '],['enchantable/sharp_weapon','enchantable/melee_weapon','enchantable/durability']),
        ('warhammer','ый боевой молот','War hammer',['MMM','MSM',' S '],['enchantable/melee_weapon','enchantable/durability'])]:
        path=mat+'_'+kind
        g=Gear()
        gui=blade(g,sw,kind=='broadsword') if kind in ('sabre','broadsword') else haft(g,sw,kind)
        g.save(path,gui,carried=(((12 if kind=='pike' else 14),0 if kind in ('pike','battleaxe','warhammer') else 27,0 if kind in ('pike','battleaxe','warhammer') else -13),(0,0,0),1.29 if kind=='pike' else 1.055 if kind in ('battleaxe','warhammer') else .99),
            first=((-4,40 if kind!='pike' else 8,-19),(0,-.8,-1.8),.76 if kind!='pike' else .69))
        register(path,ru+ending,mat.title()+' '+en,keywords)
        recipe(path,rows,**({'M':res,'S':'stick','L':'leather'} if kind in ('sabre','pike') else {'M':res,'S':'stick'}))
        item(path)
for big in [False,True]:
    path='kite_shield' if big else 'buckler'
    g=Gear()
    # Collared iron grip and two braces behind a stepped rim.
    g.b(29,0,0,.24,1.44,5.06,1.29)
    for s in (-1,1):g.b(10,0,s*2.18,-.9,1.54,1.01,2.64)
    if big:
        g.section([(-1,.68),(-.98,1.02),(-.86,1.08),(-.82,.9),(0,1.05),(.82,.9),(.86,1.08),(.98,1.02),(1,.68)],
            [9,10,14,36,36,14,10,9],[(-10.44,.14,0,.2),(-9.31,1.58,0,.72),
              (-6.89,4.14,0,.91),(-4.83,5.43,0,1.0),(-2.41,6.21,0,1.02),
              (7.94,6.21,0,1.02),(8.91,5.52,0,1.02)],
            axis=lambda x,y,z:(x,y,z-2.85))
        for s in (-1,1):
            for y in (7.36,3.07,-1.35):g.b(15,5.74*s,y,-3.94,.54,.56,.54)
            g.b(14,2.17*s,1.43,-3.9,4.6,.79,.64,s*24)
            g.b(14,1.79*s,-.69,-3.91,3.26,.62,.67,s*26)
        g.b(10,0,8.39,-3.54,11.31,1.16,.94)
        g.b(15,0,8.14,-4,10.96,.34,.61)
        g.b(14,0,.25,-3.88,1.03,12.32,1.05)
        g.b(15,0,3.97,-4.12,2.72,2.72,1.09,45)
        g.b(10,0,3.96,-4.7,1.26,1.25,.58,45)
    else:
        # Octagonal buckler. Rivets follow the continuous copper rim.
        g.section([(-1,.62),(-.94,.97),(-.79,.98),(-.73,.86),(0,1.14),(.73,.86),(.79,.98),(.94,.97),(1,.62)],
            [6,7,5,41,41,5,7,6],[(-5.41,2.38,0,1),(-2.32,5.48,0,1),(2.32,5.48,0,1),(5.41,2.38,0,1)],
            axis=lambda x,y,z:(x,y,z-2.48))
        for s in (-1,1):
            g.b(7,0,s*5.06,-3.23,5.01,.71,.98)
            for t in (-1,1):g.b(5,4.63*s,1.94*t,-3.58,.58,.58,.52,45)
        g.b(6,0,0,-3.69,4.86,4.86,.83,45)
        g.b(13,0,0,-4.21,3.71,3.71,1.09)
        g.b(15,0,0,-4.91,2.06,2.1,.73,45)
    for blocking in (False,True):
        g.save(path+('_block' if blocking else ''),((12,151,0),(0,.48,0),.75 if big else 1.14),
           carried=((15 if blocking else 48,0 if blocking else 31,0),(-.29,0,0),.94),
           first=((0,11 if blocking else 39,0),(2,-2.29 if blocking else -4.4,-1.8),.83))
    register(path,'Ростовой щит' if big else 'Круглый баклер','Kite shield' if big else 'Round buckler',['enchantable/durability'])
    if big:recipe(path,['IPI','PSP',' P '],P='#planks',I='iron_ingot',S='shield')
    else: recipe(path,[' C ','PLP',' P '],C='copper_ingot',P='#planks',L='leather')
    item(path,{'type':'minecraft:condition','property':'minecraft:using_item','on_true':ref(path+'_block'),'on_false':ref(path)})

from math import hypot, atan2, degrees
for cross in [False,True]:
    path='windlass' if cross else 'recurve'
    stages=9
    for i in range(-1,stages+1):
        p=max(0,i/stages)
        g=Gear()
        if not cross:
            # Bow rests in YZ, the nock is pulled back along +Z and the tips flex.
            def edge(color,y,z,Y,Z,width,depth):
                g.b(color,0,(y+Y)/2,(z+Z)/2,width,hypot(Y-y,Z-z)+.15,depth,ax=degrees(atan2(Z-z,Y-y)))
            grip(g,-2.16,2.21)
            for s in (-1,1):
                y=s*(11.23-p*1.38)
                z=2.53+p*2.46
                edge(2,s*2.5,0,s*5.06,-.53,.97,1.31)
                edge(30,s*5.06,-.53,s*8.46,1.56+p*1.24,.96,1.06)
                edge(3,s*8.46,1.56+p*1.24,y,z,.82,.97)
                edge(14,y,z,y+s*1.39,z-.87,.79,.69)
                g.b(14,0,s*5.28,-.48,1.34,.83,1.58)
                g.b(41,0,s*6.28,.21+p*.21,1.17,1.32,1.19,ax=s*(33+9*p))
                edge(59,y,z,0,2.55+p*5.45,.17,.19)
            if i>=0:
                g.b(2,-.54,0,p*5.45-4.52,.34,.36,14.18)
                g.b(11,-.54,0,p*5.45-11.98,.83,.88,1.19)
                g.b(34,-.54,0,p*5.45+1.93,.78,.85,1.51)
            gui=((12,-62,-46),(0,-.16,0),.66)
            carried=(((0,0,0) if i>=0 else (48,25,4)),(0,0,0),.91)
            first=((-4,33,1 if i>=0 else -15),(-1,1,-1.7),.74)
        else:
            g.b(30,0,0,-3.39,2.1,1.4,13.18)
            g.b(2,0,-.22,2.52,2.56,2.35,2.17)
            g.b(9,0,-.23,3.54,2.78,2.59,.78)
            g.b(9,0,.61,-3,1.79,.67,12.85)
            g.b(14,0,.89,-8.84,2.39,.86,1.57)
            g.b(14,0,-.02,2.87,2.64,2.1,.69)
            g.b(1,0,-1.06,.31,1.27,2.29,1.45,ax=-12)
            g.b(9,0,.07,-10.07,1.28,.73,1.88)
            g.b(10,0,.05,-11.04,3.8,.59,.56)
            z=-4.23+p*2.03
            target=-4.23+p*6.24
            for s in (-1,1):
                g.b(10,s*2.51,.49,-7.55,3.63,1.31,1.56,ay=-s*13)
                g.b(8,s*4.12,.42,-7.06,1.22,1.65,1.93,ay=-s*20)
                ang=degrees(atan2(z+7.13,3.84))
                g.b(10,s*6.22,.49,(-7.13+z)/2,hypot(3.84,z+7.13)+.18,.88,1.08,ay=-s*ang)
                g.b(14,s*8.14,.44,z,.93,1.19,1.62,ay=-s*ang)
                g.b(59,s*4.05,1.04,(z+target)/2,hypot(8.15,target-z),.23,.23,ay=s*degrees(atan2(target-z,8.15)))
                g.b(11,s*1.01,1.04,1.97,.49,1.35,.96)
            if i>=0:
                g.b(2,0,1.18,target-6.57,.41,.42,13.07)
                g.b(10,0,1.22,target-13.72,.88,.84,1.4)
                g.b(34,0,1.25,target-.81,.92,.79,1.44)
            gui=((32,24,0),(0,-.4,0),.79)
            carried=((5,0,0),(0,.44,1),.87)
            first=((1,7,0),(-2.39,1.7,-2.9),.77)
        g.save(path+('' if i<0 else '_'+str(i)),gui,carried,first)
    draw={'type':'minecraft:range_dispatch','property':'minecraft:crossbow/pull' if cross else 'minecraft:use_duration',
          'fallback':ref(path+'_0'),'entries':[{'threshold':round(i*(1 if cross else 17)/stages,3),'model':ref(path+'_'+str(i))} for i in range(1,stages+1)]}
    idle=ref(path)
    if cross:
        idle={'type':'minecraft:select','property':'minecraft:charge_type','cases':[{'when':['arrow','rocket'],'model':ref(path+'_9')}],'fallback':idle}
    item(path,{'type':'minecraft:condition','property':'minecraft:using_item','on_true':draw,'on_false':idle})
    if not cross:
        # Keep the NPC bowstring on the same animation frame as its support hand.
        item('npc_recurve',{'type':'minecraft:range_dispatch','property':'minecraft:custom_model_data',
             'fallback':ref(path+'_0'),'entries':[{'threshold':i,'model':ref(path+'_'+str(i))} for i in range(1,stages+1)]})
    register(path,'Воротный арбалет' if cross else 'Лук следопыта','Windlass crossbow' if cross else 'Ranger recurve',
             ['enchantable/crossbow' if cross else 'enchantable/bow','enchantable/durability'])
    if cross:recipe(path,['IFI',' C ',' P '],I='iron_ingot',F='flint',C='crossbow',P='#planks')
    else: recipe(path,[' S ','LBS',' S '],S='stick',L='leather',B='bow')

# Variant models inherit the geometry and third-person display.
# Use the same twelve-tick cycle as Iskra.onUseTick. Never scale the shaft like a bow.
carbine=R/'models/item/iskra.json'
body=json.loads(carbine.read_text('utf8'))
def view(pitch,yaw,x,y,z,scale):
    return {'firstperson_'+side+'hand':{'rotation':[pitch,yaw,0],'translation':[x,y,z],'scale':[scale]*3} for side in ['right','left']}
body['display'].update(view(-3,10,-3.15,.85,3.84,.81))
save(carbine,body)
for n in range(4):
    name='iskra_aim'+str(n)
    save(R/'models/item'/(name+'.json'),{'parent':A+'item/iskra','display':view(1.7+n*.74,5.9,-6.32,.90+.043*n,2.95+.19*n,.776)})
def aim(n):
    return ref('iskra_aim'+str(n))
kick={'type':'minecraft:range_dispatch','property':'minecraft:use_cycle','period':12,'fallback':aim(2),
      'entries':[{'threshold':at,'model':aim(degree)} for at,degree in [(1,0),(7,1),(9,2),(11,3)]]}
item('iskra',{'type':'minecraft:condition','property':'minecraft:using_item','on_true':kick,'on_false':ref('iskra')})

# New scrolls use an indigo field with raised profession seals for readability at GUI scale.
def rural_scroll(name, ru, en, glyph, accent):
    path='plan_'+name
    translate('item.iron_dominion.'+path,'Чертёж · '+ru,'Blueprint · '+en)
    gear=Gear()
    gear.b(37,0,0,0,12,14,.72)
    for s in (-1,1):
        gear.b(11,5.7*s,0,-.46,.34,12,.26)
        gear.b(58,0,6.65*s,0,13.85,1.42,1.72)
        gear.b(57,0,6.65*s,-.94,14,.42,.25)
        for t in (-1,1):
            gear.b(14,6.42*s,t*6.66,0,.98,1.72,2)
    for i,line in enumerate(glyph.split('/')):
        for j,ch in enumerate(line):
            if ch!='.':gear.b(11 if ch=='#' else accent,(j-4)*1.12,(3-i)*1.19,-.60,1.10,1.19,.41)
    gear.save(path,((6,160,0),(0,0,0),1),carried=((65,0,0),(0,0,0),.74))
    item(path)

rural_scroll('fishery','Хижина рыбака','Fishing hut','........./...###..#/.##ooo###/#o#ooooo#/.##ooo###/...###..#/.........',18)
rural_scroll('sheepfold','Овчарня','Sheepfold','..##.##../.#######./##ooooo##/.#o#o#o#./##ooooo##/.##ooo##./...###...',26)
rural_scroll('cowshed','Коровник','Cowshed','.#.....#./.#######./oo#o#o#oo/.#o###o#./.#######./..ooooo../..o#o#o..',51)
rural_scroll('pigsty','Свинарник','Pigsty','.oo...oo./.ooooooo./.o#ooo#o./.ooooooo./.o#####o./.o#o#o#o./..#####..',51)
rural_scroll('coop','Курятник','Henhouse','....oo.../...####../..##o###./..####ooo/..####.../..oo##.../..oo.....',34)
rural_scroll('rabbitry','Крольчатник','Rabbitry','..#...#../..#...#../..#o.o#../..#####../.##o#o##./.#######./..##o##..',51)
rural_scroll('archer_tower','Башня лучника','Archer tower','#..#.#..#/#########/..ooooo../..o.#.o../..ooooo../.oo...oo./.ooooooo.',14)

scoop=Gear()
grip(scoop,-5.2,2.0,13)
scoop.b(30,0,3.8,0,4.18,4.5,1.1)
for side in [-1,1]:
    scoop.b(2,2.31*side,4.1,-.77,.67,4.94,2.26)
    scoop.b(14,2.31*side,6.6,-.77,.75,.68,2.43)
scoop.b(2,0,2.2,-.95,4.08,.88,2.7)
scoop.b(13,0,6.45,0,4.29,.49,1.37)
scoop.save('feed_scoop',((18,146,-27),(0,0,0),1))
item('feed_scoop')
translate('item.iron_dominion.feed_scoop','Кормовой совок','Feed scoop')
recipe('feed_scoop',['P P',' P ',' S '],P='#planks',S='stick')

for k,v in tags.items():save(TAGS/(k+'.json'),{'replace':False,'values':v},True)
for lang,words in langs.items():save(R/'lang'/(lang+'.json'),words,True)
assert len(names)==113+4*len(rural_suits) and len(wear)==122+4*len(rural_suits)
for path in names:
    assert (R/'items'/(path+'.json')).exists()
    assert (R/'models/item'/(path+'.json')).exists()
    assert (DATA/'recipe'/(path+'.json')).exists()
print(len(names),'items',len(wear),'wearable forms',sum(map(len,wear.values())),'articulated cuboids')
