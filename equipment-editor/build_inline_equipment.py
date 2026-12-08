import pathlib,json
old=pathlib.Path('work/equipment-team-client.js').read_text(encoding='utf-8-sig');core=old[:old.index('function editorHTML(')];suffix=old[old.index('function itemExport('):]
core=core.replace('viewedVersions','renderedVersions').replace("($('detail').open?renderedVersions[id]:shared.versions[id])", "(renderedVersions[id]??shared.versions[id])")
core=core.replace("if(!$('detail').open)renderItems();", "syncVisibleInputs();renderComparison();")
core=core.replace('updateSaveStatus();renderChanges();}', 'updateSaveStatus();renderChanges();syncVisibleInputs();renderComparison();}')
core=core.replace('shared.versions[id]=result.version;', 'shared.versions[id]=result.version;acknowledgeVisibleVersion(id,result.version);')
core=core.replace("$('saveStatus').className=conflicts?'warning':n?'muted':'saved';", "$('saveStatus').className=conflicts?'warning':n?'muted':'saved';if($('compareSaveStatus')){$('compareSaveStatus').textContent=$('saveStatus').textContent;$('compareSaveStatus').className=$('saveStatus').className;}")
core=core.replace("($('editorActor')||actor).focus();", 'focusEquipmentActor();')
core=core.replace("actor.oninput=()=>localStorage.setItem('equipment-actor',actor.value);", "actor.oninput=()=>{localStorage.setItem('equipment-actor',actor.value);syncComparisonActor();};")
core=core.replace("if($('modalEditorError'))$('modalEditorError').textContent=text;", "if($('modalEditorError'))$('modalEditorError').textContent=text;if($('compareEditorError'))$('compareEditorError').textContent=text;")
# Refresh values without rebuilding the editing table; this preserves focus and unfinished typing.
client=core+'\n'+pathlib.Path('work/equipment-inline-client.js').read_text(encoding='utf-8-sig')+'\n'+suffix
h=pathlib.Path('work/equipment-inline-template.html').read_text(encoding='utf-8-sig');data=json.loads(pathlib.Path(r'G:\BMS-Claude\reports\equipment-balance\data.json').read_text(encoding='utf-8'))
h=h.replace('__DATA__',json.dumps(data,ensure_ascii=False,separators=(',',':')).replace('</','<\\/')).replace('__CLIENT__',client)
pathlib.Path('work/equipment-inline-candidate.html').write_text(h,encoding='utf-8')
print('Built inline candidate; live interface has not been replaced yet.')
