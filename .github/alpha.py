import struct, zlib, glob, os, sys
def png(path):
    d=open(path,'rb').read(); pos=8; w=h=0; ct=0; idat=b''; trns=None
    while pos<len(d):
        n=struct.unpack('>I',d[pos:pos+4])[0]; t=d[pos+4:pos+8]; c=d[pos+8:pos+8+n]; pos+=12+n
        if t==b'IHDR': w,h,bd,ct=struct.unpack('>IIBB',c[:10])
        elif t==b'IDAT': idat+=c
        elif t==b'tRNS': trns=c
    raw=zlib.decompress(idat); bpp={6:4,2:3,0:1,4:2,3:1}[ct]; stride=w*bpp; out=[]; prev=bytearray(stride); i=0
    for y in range(h):
        f=raw[i]; i+=1; line=bytearray(raw[i:i+stride]); i+=stride
        for x in range(stride):
            a=line[x-bpp] if x>=bpp else 0; b=prev[x]; cc=prev[x-bpp] if x>=bpp else 0
            if f==1: line[x]=(line[x]+a)&255
            elif f==2: line[x]=(line[x]+b)&255
            elif f==3: line[x]=(line[x]+(a+b)//2)&255
            elif f==4:
                p=a+b-cc; pa,pb,pc=abs(p-a),abs(p-b),abs(p-cc); pr=a if pa<=pb and pa<=pc else (b if pb<=pc else cc); line[x]=(line[x]+pr)&255
        out.append(bytes(line)); prev=line
    al=[]
    for line in out:
        for x in range(w):
            if ct==6: al.append(line[x*4+3])
            elif ct==4: al.append(line[x*2+1])
            elif ct==3: idx=line[x]; al.append(trns[idx] if trns and idx<len(trns) else 255)
            else: al.append(255)
    return w,h,ct,al
root=sys.argv[1]
for p in sorted(glob.glob(root+'/assets/minecraft/textures/block/*.png')):
    w,h,ct,al=png(p)
    print('ALPHA',os.path.basename(p),w,h,'ct',ct,'transparent',sum(1 for a in al if a==0),'partial',sum(1 for a in al if 0<a<255),'of',len(al))
for p in sorted(glob.glob(root+'/assets/minecraft/models/block/respawn_anchor*.json'))+glob.glob(root+'/assets/minecraft/blockstates/*.json'):
    print('###',p); print(open(p).read()[:600])
for p in glob.glob(root+'/assets/minecraft/textures/block/*.mcmeta'): print('###',p,open(p).read()[:200])
