"""Build the approved local edit set. No live save is written or imported implicitly."""
from pathlib import Path
import json
import gzip,struct,io
def nbt(file):
 f=io.BytesIO(gzip.decompress(Path(file).read_bytes()))
 def num(fmt):return struct.unpack(">"+fmt,f.read(struct.calcsize(">"+fmt)))[0]
 def string():return f.read(num("H")).decode("utf8","replace")
 def parse(k):
  if 0<k<=6:return num("bhiqfd"[k-1])
  if k in [7,11,12]:return [num({7:"b",11:"i",12:"q"}[k]) for i in range(num("i"))]
  if k==8:return string()
  if k==9:
   subtype=num("b")
   return [parse(subtype) for i in range(num("i"))]
  if k==10:
   d={}
   while (child:=num("b")):
    key=string();d[key]=parse(child)
   return d
  raise ValueError(k)
 assert num('B')==10
 name=string()
 return parse(10)
def cells(data):
 return {(b['pos'][0]-data['size'][0]//2,b['pos'][1],b['pos'][2]-data['size'][2]//2):data['palette'][b['state']] for b in data['blocks']}

def normalize(v):
 if v is None:return None
 state=dict(v)
 props=dict(state.get("properties",{}))
 for key in ["open","occupied","powered"]:
  if key in props:props[key]="false"
 if props:state["properties"]=props
 return state

def export(base,out):
 patches={}
 for tier in range(1,5):
  name=f"MEADOW_1_HALL_{tier}.nbt"
  before,after=[cells(nbt(base/k/name)) for k in ("original","edited")]
  assert len(before)>200 and len(after)>200
  assert sum(v["id"].endswith("_bed") for v in after.values())==12
  assert sum(v["id"]=="minecraft:barrel" for v in after.values())==1
  changed=[]
  for pos in sorted(before.keys() | after.keys()):
   x,y,z=pos
   v=normalize(after.get(pos))
   if v==normalize(before.get(pos)):continue
   assert abs(x)<=5 and abs(z)<=5 and 0<=y<=20,pos
   if v:
    assert v["id"].startswith("minecraft:")
   changed.append([x,y,z,v])
  patches[str(tier)]=changed
  print(tier,len(before),len(after),len(changed))
 out.write_text(json.dumps(patches,ensure_ascii=False,separators=(',',':'))+'\n','utf8')

if __name__=="__main__":
 import argparse
 parser=argparse.ArgumentParser(description="Export changes to plains town halls I-IV")
 parser.add_argument("snapshot",type=Path,help="Folder containing original/ and edited/ NBT files")
 parser.add_argument("output",type=Path,help="Where to save the patch JSON")
 args=parser.parse_args()
 export(args.snapshot,args.output)
