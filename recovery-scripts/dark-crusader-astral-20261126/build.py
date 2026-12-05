import io,json,copy,zipfile,yaml
from pathlib import Path
from PIL import Image
r=Path('G:/CodexWork/dark-crusader-astral-20261126');ns='bms_dark_crusader'
parts=['sword','axe','pickaxe','shovel','hoe','spear','bow','shield','crossbow','mace'];files={};items={}
old=yaml.safe_load((r/'old-weapons.yml').read_bytes())['items'];cursed=yaml.safe_load((r/'cursed-items.yml').read_bytes())['items'];cursed.update(yaml.safe_load((r/'cursed-mace.yml').read_bytes())['items'])
models=set(parts)|{'bow_0','bow_1','bow_2','crossbow_0','crossbow_1','crossbow_2','crossbow_charged','shield_blocking'}
def js(d):return json.dumps(d,separators=(',',':'),ensure_ascii=False).encode()
def rewrite(node):
 if isinstance(node,str) and node.startswith('darkcrusader:'):return ns+':item/'+node.split(':',1)[1]
 if isinstance(node,dict):return {k:rewrite(v) for k,v in node.items()}
 if isinstance(node,list):return [rewrite(v) for v in node]
 return node
textures=set()
with zipfile.ZipFile(r'C:/Users/Kaiser-Fahim/Downloads/darkcrusader_Set.zip') as z:
 base='ItemAdder/data/resource_pack/darkcrusader/'
 for name in sorted(models):
  d=json.loads(z.read(base+'models/'+name+'.json'));d=rewrite(d)
  if name=='bow_1':d['textures']['missing']=d['textures']['3']
  for value in d.get('textures',{}).values():
   if not value.startswith('#'):assert value.startswith(ns+':item/');textures.add(value.split(':',1)[1])
  if isinstance(d.get('parent'),str) and not d['parent'].startswith('minecraft:'):raise AssertionError(d['parent'])
  files[f'resourcepack/assets/{ns}/models/item/{name}.json']=js(d)
 for name in textures:
  raw=z.read(base+'textures/'+name.removeprefix('item/')+'.png');im=Image.open(io.BytesIO(raw));b=io.BytesIO();im.save(b,format='PNG',optimize=True,compress_level=9);out=min(raw,b.getvalue(),key=len)
  assert Image.open(io.BytesIO(out)).convert('RGBA').tobytes()==im.convert('RGBA').tobytes()
  files[f'resourcepack/assets/{ns}/textures/{name}.png']=out
for part in parts:
 if part in ['sword','axe','pickaxe','shovel','hoe','spear']:spec=copy.deepcopy(old['star_metal_'+part])
 else:
  spec=copy.deepcopy(cursed['cursed_archivist_'+part]);spec['name']='<italic:false><bold><gradient:#F0EAD6:#C5C0B3>Hero '+part.title()+'</gradient></bold></italic>';spec.pop('enchants',None);spec.pop('auto_update',None)
 spec.pop('permission_suffix',None);spec['item_model']=ns+':'+part;spec['max_stack_size']=1;items[part]=spec
 if part in ['bow','crossbow','shield']:
  d=json.loads((r/(part+'-template.json')).read_bytes())
  def remap(x):
   if isinstance(x,str) and x.startswith('bms_imperial_drakegoat:'):
    model=x.split(':',1)[1];model='crossbow_charged' if model=='crossbow_firework' else model
    assert model in models;return ns+':item/'+model
   if isinstance(x,dict):return {k:remap(v) for k,v in x.items()}
   if isinstance(x,list):return [remap(v) for v in x]
   return x
  d=remap(d)
 else:d={'model':{'type':'minecraft:model','model':ns+':item/'+part}}
 files[f'resourcepack/assets/{ns}/items/{part}.json']=js(d)
files['configs/items.yml']=yaml.safe_dump({'info':{'namespace':ns},'items':items},sort_keys=False,allow_unicode=True).encode()
files['configs/categories.yml']=yaml.safe_dump({'info':{'namespace':ns},'categories':{'hero_arsenal':{'enabled':True,'name':'<aqua>Hero Weapons & Tools</aqua>','icon':ns+':sword','items':[ns+':'+x for x in parts]}}},sort_keys=False).encode()
for path,raw in files.items():
 f=r/'content'/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_bytes(raw)
with zipfile.ZipFile(r/'hero-tools-only.zip','w',zipfile.ZIP_DEFLATED,compresslevel=9) as z:
 for path,raw in files.items():z.writestr(ns+'/'+path,raw)
(r/'import.json').write_text(json.dumps({'namespace':ns,'items':parts,'models':len(models),'textures':len(textures),'files':len(files),'bytes':sum(map(len,files.values()))},indent=2))
print('Prepared exactly 10 Hero weapons/tools;',len(models),'required models;',len(textures),'lossless PNGs;',sum(map(len,files.values())),'bytes. No chest/book/staff/hammer/fishing rod imported.')
