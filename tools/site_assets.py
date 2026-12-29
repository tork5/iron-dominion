from pathlib import Path
import json
r=Path(__file__).resolve().parents[1]/'src/main/resources/assets/iron_dominion'
def save(folder,name,o):
 p=r/folder/(name+'.json');p.parent.mkdir(parents=True,exist_ok=True)
 p.write_text(json.dumps(o,separators=(',',':'),ensure_ascii=False)+'\n','utf8')
def cube(a,b,mat):
 return {'from':a,'to':b,'faces':{f:{'texture':'#'+mat} for f in ('up','down','north','south','east','west')}}
board={}
for top in (False,True):
 half="upper" if top else "lower"
 name='site_board_'+half
 elements=[]
 if not top:
  for x in (2,12):
   elements.append(cube([x,0,7],[x+2,8,9],'beam'))
   elements.append(cube([x-.25,0,6.75],[x+2.25,1.5,9.25],'boot'))
 bottom,high=(0,14) if top else (7,16)
 elements.append(cube([.75,bottom,7],[15.25,high,9.1],'writing'))
 for x in (0,15):elements.append(cube([x,bottom,6.6],[x+1,high,9.4],'rim'))
 y=14 if top else 6
 elements.append(cube([0,y,6.5],[16,y+1,9.55],'rim'))
 for x in (.25,14.75):elements.append(cube([x,y+.12,9.55],[x+1,y+.87,9.76],'gold'))
 if top:
  elements.append(cube([.35,15,6.15],[15.65,15.75,9.85],'beam'))
  elements.append(cube([6,14.75,9.54],[10,15.5,9.9],'gold'))
 else:elements.append(cube([1.5,5.75,6.5],[14.5,6,9.5],'beam'))
 save('models/block',name,{'parent':'minecraft:block/block','textures':{'particle':'minecraft:block/spruce_planks','rim':'minecraft:block/stripped_spruce_log','beam':'minecraft:block/dark_oak_planks','writing':'minecraft:block/cyan_terracotta','boot':'minecraft:block/polished_deepslate','gold':'minecraft:block/gold_block'},'elements':elements})
 for i,f in enumerate(['south','west','north','east']):board[f'facing={f},half={half}']={'model':'iron_dominion:block/'+name,'y':90*i}
save('blockstates','site_board',{'variants':board})

# Hall food chest. Brass brackets, a heavy lid and a loaf plaque visible from both aisles.
elements=[cube([.45,.25,.45],[15.55,13,15.55],'body'),
          cube([0,0,0],[16,1,16],'beam'),cube([0,12,0],[16,13,16],'beam'),
          cube([0,13,0],[16,15.7,16],'lid'),cube([.8,15.7,.8],[15.2,16,15.2],'body')]
for a in (0,14.4):
 for b in (0,14.4):
  elements.append(cube([a,.7,b],[a+1.6,13,b+1.6],'beam'))
  for y in (1,10,13):elements.append(cube([a-.02,y,b-.02],[a+1.62,y+1.7,b+1.62],'brass'))
for flip in (False,True):
 def badge(x,y,width,height,mat,depth):
  z=15.56+depth if flip else .44-depth
  elements.append(cube([x,y,z-.1],[x+width,y+height,z+.1],mat))
 badge(2.4,2.4,11.2,8.5,'plaque',0)
 badge(3.2,4.4,9.6,2.8,'bread',.1)
 badge(4.5,7.2,7,1.3,'bread',.1)
 for x in (5,8,11):badge(x,6.4,1,1.6,'grain',.21)
 badge(6.6,10,2.8,4,'brass',.13)
 badge(7.5,11,1,1.5,'beam',.25)
save('models/block','provision_crate',{'parent':'minecraft:block/block','textures':{'particle':'minecraft:block/spruce_planks','body':'minecraft:block/spruce_planks','beam':'minecraft:block/dark_oak_planks','brass':'minecraft:block/gold_block','lid':'minecraft:block/stripped_spruce_log','plaque':'minecraft:block/cyan_terracotta','bread':'minecraft:block/yellow_terracotta','grain':'minecraft:block/sandstone'},'elements':elements})
save('blockstates','provision_crate',{'variants':{'facing='+f:{'model':'iron_dominion:block/provision_crate','y':90*i} for i,f in enumerate(['south','west','north','east'])}})
