"""Small 3D stackable town items. Uses the mod's existing ordnance atlas."""
import json
from pathlib import Path

assets = Path(__file__).resolve().parents[1] / "src/main/resources/assets/iron_dominion"
elements = []
langs = {key: json.loads((assets/f"lang/{key}.json").read_text("utf8")) for key in ["ru_ru", "en_us"]}


def box(c, x,y,z, w,h,d, angle=0):
    u,v = c % 4 * 4 + .25, c // 4 + .09
    p = [x+8,y+8,z+8]
    element = {"from":[a-b/2 for a,b in zip(p,[w,h,d])],
               "to":[a+b/2 for a,b in zip(p,[w,h,d])],
               "faces":{side:{"texture":"#metal","uv":[u,v,u+2,v+.72]}
                        for side in ["down","up","north","east","south","west"]}}
    if angle:
        element["rotation"]={"axis":"z","origin":p,"angle":angle}
    elements.append(element)


def transform(angles,scale,y=0):
    return {"rotation":angles,"translation":[0,y,0],"scale":[scale]*3}


def save(key,ru,en,rot,scale):
    model={"textures":{"metal":"iron_dominion:item/ordnance","particle":"#metal"},
           "gui_light":"front","display":{
               "gui":transform(rot,scale), "ground":transform([0,18,0],.53,3),
               "fixed":transform([0,180,0],.88),
               **{f"thirdperson_{hand}hand":transform([0,0,0],.53,1.8) for hand in ("right","left")},
               **{f"firstperson_{hand}hand":transform([0,-34,5],.67,1) for hand in ("right","left")}},
           "elements":elements}
    definition = {"model":{"type":"minecraft:model","model":"iron_dominion:item/"+key}}
    for folder,data in [("models/item",model),("items",definition)]:
        (assets/f"{folder}/{key}.json").write_text(json.dumps(data,ensure_ascii=False,indent=2)+"\n","utf8")
    for lang,label in [("ru_ru",ru),("en_us",en)]:
        langs[lang]["item.iron_dominion."+key]=label
    elements.clear()


def disk(c,z,r,d):
    box(c,0,0,z,r*2,r*.83,d)
    for sign in (-1,1):
        for size,t,h in [(1.74,.56,.29),(1.36,.79,.17),(.84,.94,.13)]:
            box(c,0,sign*t*r,z,r*size,h*r,d)


disk(13,0,6.6,2.1)
for sign in (-1,1):
    disk(14,sign*1.14,6.2,.36)
    disk(13,sign*1.36,5.25,.25)
    disk(14,sign*1.55,4.7,.22)
    # Embossed crown and inset stone.
    box(12,0,-1.7,sign*1.73,6.0,1.1,.24)
    box(15,0,-1.2,sign*1.88,5.7,.75,.22)
    for col in [-1,0,1]:
        box(15,col*2.08,.64,sign*1.8,1.22,3.8 if col==0 else 2.85,.33,-col*17)
    box(17,0,.2,sign*2.04,1.66,1.66,.25,45)
    box(15,-2.62,5.28,sign*1.41,2.4,.8,.36,20)
    box(15,-5.18,2.78,sign*1.4,.78,1.85,.38,-25)
save("coin","Монета","Coin",[9,-21,0],1.035)

box(8,0,-1.6,0,12,2.15,5.3)
box(9,0,-.22,0,11.4,1.4,4.8)
box(10,0,.9,0,10.6,1.07,4.1)
box(11,0,1.64,0,9.28,.6,3.57)
for sign in (-1,1):
    box(37,0,-.9,sign*2.64,2.35,1.72,.24)
    box(10,0,-.9,sign*2.82,1.,1.,.24,45)
save("steel_ingot","Стальной слиток","Steel ingot",[28,-37,0],1.09)

box(40,0,-.99,0,10.34,10.33,4.12)
box(41,0,-.64,0,9.82,10.58,4.32)
box(42,0,-5.69,0,10.4,.89,4.55)
for s in (-1,1):
    box(42,0,-.46,s*2.24,1.22,9,.36,45)
    box(42,0,-.46,s*2.25,1.22,9,.37,-45)
    box(14,0,-.49,s*2.52,2.55,2.55,.32,45)
for x in (-1.39,3.95):
    box(41,x,5,0,1.35,3.1,2.2)
box(42,1.25,6.49,0,6.65,1.25,2.2)
box(8,-3.45,4.73,0,2.58,1.39,2.9)
box(34,-3.45,5.56,0,2.82,.94,3.08)
save("fuel_can","Канистра топлива","Fuel can",[12,-30,0],1.01)

for x,y in [(-2.39,.7),(2.39,-.66)]:
    box(13,x,y-1.6,0,3.52,7.66,3.4)
    box(14,x,y-1.33,0,3.22,6.71,3.62)
    box(15,x-.8,y-1.32,1.84,.62,6.71,.19)
    box(14,x,y-5.38,0,3.82,.75,3.72)
    box(6,x,y+3.1,0,2.28,2.65,2.18)
    box(5,x,y+4.57,0,1.38,.95,1.35)
save("cartridge","Патрон","Cartridge",[9,13,-24],1.025)
for key,data in langs.items():
    (assets/f"lang/{key}.json").write_text(json.dumps(data,ensure_ascii=False,indent=2)+"\n","utf8")
