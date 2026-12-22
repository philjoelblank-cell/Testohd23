set -u
mkdir -p out rel; python3 get.py 2>&1 | tee out/get.txt
for v in v1.2.2 v1.1.1; do gh release download $v -R $GITHUB_REPOSITORY -p '*.jar' -D rel/$v; ls rel/$v; done
Xvfb :99 -screen 0 1280x720x24 -nolisten tcp & sleep 3; export DISPLAY=:99
one(){ # name, mod version or -, packs
  n=$1; g=$PWD/g-$n; mkdir -p $g/mods $g/resourcepacks; cp mods/*.jar $g/mods/
  [ "$2" != - ] && cp $(ls rel/$2/*.jar | grep -v 'mc26') $g/mods/
  l='"vanilla"'; i=''; for p in $3; do [ -f packs/$p.zip ] && cp packs/$p.zip $g/resourcepacks/ && l="$l,\"file/$p.zip\"" && i="$i,\"file/$p.zip\""; done
  printf 'version:4671\nonboardAccessibility:false\nresourcePacks:[%s]\nincompatibleResourcePacks:[%s]\nmaxFps:30\nmipmapLevels:4\n' "$l" "${i#,}" > $g/options.txt
  timeout 150 portablemc --main-dir $PWD/mc start --mc-dir $g --jvm $(which java) --jvm-arg=-Xmx4G "--jvm-arg=-XX:StartFlightRecording=filename=$PWD/out/$n.jfr" -u Tester fabric:1.21.11:0.20.1 > out/$n.txt 2>&1 &
  w=$!; for k in $(seq 1 140); do sleep 1; grep -q "items.png-atlas" $g/logs/latest.log 2>/dev/null && break; kill -0 $w 2>/dev/null || break; done
  sleep 12;  pkill -TERM -x java ; sleep 6; pkill -9 -x java; cp $g/logs/latest.log out/$n.log 2>/dev/null
  [ -s out/$n.log ] || { echo "--- $n"; tr "\r" "\n" < out/$n.txt | grep -v "MB/s" | tail -25; ls $g; }
  echo "RESULT $n: $(grep -m1 'Reloading ResourceManager' out/$n.log | cut -c1-10) -> $(grep 'blocks.png-atlas' out/$n.log | head -1 | cut -c1-10)"
}
one warm - ""
[ -s out/warm.log ] || exit 1
one none - ""
one dark - "dark"
one server - "s2 s1"
one darkserver - "dark s2 s1"
one new v1.2.2 ""
one newserver v1.2.2 "s2 s1"
one newdark v1.2.2 "dark"
one newall v1.2.2 "dark s2 s1"
one oldall v1.1.1 "dark s2 s1"
for n in newall darkserver newserver; do jfr print --events jdk.ExecutionSample --stack-depth 25 out/$n.jfr > /tmp/$n.s 2>/dev/null
python3 - $n <<'P'
import re,sys,collections
t=open('/tmp/%s.s'%sys.argv[1]).read().split('jdk.ExecutionSample')
top=collections.Counter();inc=collections.Counter();k=0
for b in t:
    if 'ResourceReload' not in b and 'Worker-Main' not in b: continue
    k+=1
    fr=[x.strip().split(' line')[0] for x in b.split('stackTrace = [')[-1].split('\n') if '(' in x]
    if fr: top[fr[0]]+=1
    for x in set(fr): inc[x]+=1
print('PROFILE',sys.argv[1],'samples',k)
for c,n in ((top,12),(inc,40)):
    for a,b in c.most_common(n): print('  ',b,a[:170])
    print('   --')
P
done
