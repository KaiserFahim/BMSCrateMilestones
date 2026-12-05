import sys,json,yaml
from pathlib import Path
sys.path.insert(0,'work');import rpg_panel as p
r=Path('G:/CodexWork/dark-crusader-astral-20261126');cid='bms_imperial_drakegoat'
print('State:',p.call('GET','/resources').json()['attributes']['current_state'],flush=True)
lines=p.read('/logs/latest.log').decode(errors='replace').splitlines();(r/'startup-check.log').write_text('\n'.join(lines),encoding='utf-8')
for line in lines:
 if any(s in line for s in ['BMSCrateMilestones','dark_crusader','Done (','ExcellentCrates]','Invalid reward','Unknown item']):print(line)

