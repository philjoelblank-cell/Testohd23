# downloads the public mods and the public pack from Modrinth
import json,urllib.request,urllib.parse,sys,os
H={'User-Agent':'testo-styles-reload-test'}
def j(u): return json.load(urllib.request.urlopen(urllib.request.Request(u,headers=H)))
def f(u,p):
    open(p,'wb').write(urllib.request.urlopen(urllib.request.Request(u,headers=H)).read())
os.makedirs('mods',exist_ok=True); os.makedirs('packs',exist_ok=True)
want={'fabric-api':'0.141.7','sodium':'0.8.15','continuity':'3.0.1','modernfix':'5.26.3','modernfix-mvus':'5.26.3','rrls':'5.1.15','ferrite-core':'8.2.0','immediatelyfast':'1.14.3','lithium':'0.21.4','moreculling':'1.6.2','vmp-fabric':'228','dynamic-fps':'3.11.6','entityculling':'1.12.3','cloth-config':'21.11','forge-config-api-port':'21.11','yacl':'3.8.2','modmenu':'17.1.0'}
for s,v in want.items():
    try:
        L=j('https://api.modrinth.com/v2/project/%s/version?%s'%(s,urllib.parse.urlencode({'loaders':'["fabric"]','game_versions':'["1.21.11"]'})))
        c=[x for x in L if v in x['version_number']] or L[:1]
        a=c[0]['files'][0]; f(a['url'],'mods/'+a['filename']); print('ok',s,c[0]['version_number'])
    except Exception as e: print('NOT',s,e)
r=j('https://api.modrinth.com/v2/search?'+urllib.parse.urlencode({'query':'unique dark','facets':'[["project_type:resourcepack"]]'}))
print([(h['slug'],h['title']) for h in r['hits'][:8]])
for h in r['hits']:
    if h['title'].lower().startswith('unique dark'):
        for v in j('https://api.modrinth.com/v2/project/%s/version'%h['slug']):
            for a in v['files']:
                if 'Lite' in a['filename'] and not os.path.exists('packs/dark.zip'):
                    f(a['url'],'packs/dark.zip'); print('pack',a['filename'],a['size'])
f('https://cdn.hugosmp.net/ec8f28d006cc00acd2e32d2e0d1be72b95d2a630.zip','packs/s1.zip')
f('https://cdn.hugosmp.net/lumiere/fc188c77a30621ffaf4be4505effc9b4a5258cb6/be01b4d434719cea7a57459860f06bd1ba7ae185.zip','packs/s2.zip')
print({p:os.path.getsize('packs/'+p) for p in os.listdir('packs')})

for mc in ('26.2','26.3'):
    os.makedirs('mods-'+mc,exist_ok=True)
    L=j('https://api.modrinth.com/v2/project/fabric-api/version?%s'%urllib.parse.urlencode({'loaders':'["fabric"]','game_versions':'["%s"]'%mc}))
    L=[x for x in L if x['version_number'] in ('0.161.0+26.2','0.165.0+26.3')] or L
    a=L[0]['files'][0]; f(a['url'],'mods-%s/'%mc+a['filename']); print('ok',mc,L[0]['version_number'])
