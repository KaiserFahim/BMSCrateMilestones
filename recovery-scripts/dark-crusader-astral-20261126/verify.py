import sys,json,yaml
from pathlib import Path
sys.path.insert(0,'work');import rpg_panel as p
r=Path('G:/CodexWork/dark-crusader-astral-20261126');cid='bms_imperial_drakegoat';root='/plugins/ExcellentCrates/objects/reward/'+cid
for path,local in [('/plugins/BMSCrateMilestones/config.yml',r/'ready/pity-full.yml'),('/plugins/BMSCrateMilestones-1.0.0.jar',r/'BMSCrateMilestones-1.0.0.jar'),('/plugins/ExcellentCrates/objects/crate/'+cid+'.yml',r/'ready/crate.yml')]:assert p.read(path)==local.read_bytes(),path
for folder in ['rewards-before','ready/rewards']:
 for f in (r/folder).glob('*.yml'):
  if folder=='rewards-before' and (r/'ready/rewards'/f.name).exists():continue
  assert p.read(root+'/'+f.name)==f.read_bytes(),f.name
if json.loads((r/'ledger-before.json').read_text())['present']:
 old=yaml.safe_load((r/'progress-before.yml').read_bytes()) or {};new=yaml.safe_load(p.read('/plugins/BMSCrateMilestones/progress.yml')) or {}
 for uuid,crates in old.get('players',{}).items():
  for id,v in crates.items():
   current=new['players'][uuid][id];assert current['opened']>=v['opened'];assert set(v.get('claimed',[]))<=set(current.get('claimed',[]))
print('Live jar, 15-step PT config, all 27 reward files, unchanged armor/cape/bonus rewards and previous player progress verified.',flush=True)
p.command('bmscrateadmin audit')
