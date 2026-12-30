import glob, os, sys
from PIL import Image
root=sys.argv[1]
for p in sorted(glob.glob(root+'/assets/minecraft/textures/block/*.png')):
    im=Image.open(p); mode=im.mode; im=im.convert('RGBA'); al=list(im.getchannel('A').getdata())
    print('ALPHA',os.path.basename(p),im.size,mode,'transparent',sum(1 for a in al if a==0),'partial',sum(1 for a in al if 0<a<255),'of',len(al))
for p in sorted(glob.glob(root+'/assets/minecraft/models/block/respawn_anchor*.json'))+glob.glob(root+'/assets/minecraft/blockstates/*.json'):
    print('###',p); print(open(p).read()[:600])
for p in glob.glob(root+'/assets/minecraft/textures/block/*.mcmeta'): print('###',p,open(p).read()[:200])
