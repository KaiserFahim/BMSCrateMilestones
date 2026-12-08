import pathlib,json,yaml,shutil,re,os
root=pathlib.Path(r'G:\BMS-Claude\reports\equipment-balance');out=pathlib.Path(pathlib.Path('work/crate-lore-hud-output.txt').read_text());repo=pathlib.Path('work/BMSCrateMilestones-repo')
for name in ['data.json','index.html']:shutil.copy2(root/name,out/('editor.before.'+name))
data=json.loads((root/'data.json').read_text(encoding='utf-8'));cfg=yaml.safe_load((repo/'src/main/resources/abilities.yml').read_bytes())
text=(repo/'src/main/java/bms/crates/CrateAbilities.java').read_text(encoding='utf-8')
# Use the production lore expressions, evaluated against the approved settings.
def describe(setid,piece):
 lines=[];code=text[text.index('List<String> description('):text.index('void refreshLater(')]
 sections=code.split('if(part.equals("sword"))')
 symbol={'dragonslayer':'DRAGON','dark_lord':'DARK','hero':'HERO','cursed_archivist':'CURSED','imperial_drakegoat':'IMPERIAL'}[setid]
 if piece in ['helmet','chestplate','leggings','boots']:
  segment=sections[0].split('case '+symbol+' -> ')[1].split('\n')[0]
 elif piece=='sword' and symbol!='DARK':segment=sections[1].split('case '+symbol+' -> ')[1].split('\n')[0]
 elif piece=='bow' and symbol=='DARK':segment=code.split('if(s.equals(DARK)&&part.equals("bow"))')[1].split('\n')[0]
 elif piece=='shield' and symbol=='IMPERIAL':segment=code.split('if(s.equals(IMPERIAL)&&part.equals("shield"))')[1].split('\n')[0]
 else:return []
 for ability,name,expr in re.findall(r'line\(l,s,"([^"]+)","([^"]+)",(.*?)\);',segment):
  def num(m):
   typ,a,k=m.groups();v=cfg['sets'][setid][a][k];return json.dumps(f'{v*100:g}%' if typ=='pct' else f'{v:g}'+('s' if typ=='sec' else ''))
  expr=re.sub(r'(pct|sec)\(s,"([^"]+)","([^"]+)"\)',num,expr)
  expr=re.sub(r'f\(n\(s,"([^"]+)","([^"]+)"\)\)',lambda m:json.dumps(str(cfg['sets'][setid][m[1]][m[2]])),expr)
  value=''.join(json.loads(t) for t in re.findall(r'"(?:[^"\\]|\\.)*"',expr));lines.append(dict(id=ability,name=name,description=value,parameters=cfg['sets'][setid][ability]))
 if 'curseLore(l)' in segment:lines.append(dict(id='sovereigns-curse',name="Sovereign's Curse",description='Either save locks normal Totems for 600s. The two saves have independent 300s cooldowns.',parameters=cfg['sets'][setid]['sovereigns-curse']))
 return lines
updated=0
for row in data['items']:
 profiles=[(c['template'],cfg['profiles'][c['template']]) for c in row.get('crate_sources',[]) if c['template'] in cfg['profiles']]
 if not profiles:continue
 key,p=profiles[0];s,piece=p['set'],p['piece'];abilities=describe(s,piece)
 row['crate_abilities']=abilities;row['crate_ability_parameters']={f'sets.{s}.{a["id"]}.{k}':v for a in abilities for k,v in a['parameters'].items() if isinstance(v,(int,float)) and not isinstance(v,bool)}
 row['crate_ability_settings_file']='/plugins/BMSCrateMilestones/abilities.yml';row['crate_admin_command']=f'/bmscrateadmin give <player> {s} {piece}'
 row['notes'].insert(0,'Crate-only abilities: '+(' | '.join(a['name']+': '+a['description'] for a in abilities) or 'No standalone ability for this equipment type.'))
 updated+=1
data['crate_ability_settings']=cfg;data['crate_ability_version']='1.3.1-compact-lore-hud'
data['notes'].insert(0,'Crate abilities are live. Comparison ability settings are shared proposals, not live edits. Fraction values use 0.20 = 20%. Reload live settings with /bmscrateadmin reload; each ability has an enabled switch in abilities.yml. Existing team edits are preserved.')
tmp=root/'data.json.tmp';tmp.write_text(json.dumps(data,ensure_ascii=False,indent=2),encoding='utf-8');os.replace(tmp,root/'data.json')
print(f'Updated ability metadata for {updated} equipment rows; team database untouched.')
