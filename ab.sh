set -u
mkdir -p out rel; python3 get.py 2>&1 | tee out/get.txt
mkdir -p rel/fix-1.21.11 rel/fix-26.2 rel/fix-26.3
gh run download 51146423097 -R $GITHUB_REPOSITORY -n testohd-styles -D rel/fix-1.21.11; gh run download 51146440854 -R $GITHUB_REPOSITORY -n testohd-styles -D rel/fix-26.2; gh run download 51146459403 -R $GITHUB_REPOSITORY -n testohd-styles -D rel/fix-26.3
rm -f rel/fix*/*sources*; ls rel/fix*
MC=1.21.11; LD=0.20.1; M=mods; J=$JAVA_HOME_21_X64/bin/java
for v in v1.2.2; do gh release download $v -R $GITHUB_REPOSITORY -p '*.jar' -D rel/$v; ls rel/$v; done
Xvfb :99 -screen 0 1280x720x24 -nolisten tcp & sleep 3; export DISPLAY=:99
one(){ # name, mod version or -, packs
  n=$1; g=$PWD/g-$n; mkdir -p $g/mods $g/resourcepacks; cp $M/*.jar $g/mods/
  case $2 in -) ;; fix) cp rel/fix-$MC/*.jar $g/mods/;; *) if [ $MC = 1.21.11 ]; then cp $(ls rel/$2/*.jar | grep -v mc26) $g/mods/; else cp rel/$2/*mc$MC.jar $g/mods/; fi;; esac
  l='"vanilla"'; i=''; for p in $3; do [ -f packs/$p.zip ] && cp packs/$p.zip $g/resourcepacks/ && l="$l,\"file/$p.zip\"" && i="$i,\"file/$p.zip\""; done
  printf 'version:4671\nonboardAccessibility:false\nresourcePacks:[%s]\nincompatibleResourcePacks:[%s]\nmaxFps:30\nmipmapLevels:4\n' "$l" "${i#,}" > $g/options.txt
  timeout 150 portablemc --main-dir $PWD/mc start --mc-dir $g --jvm $J --jvm-arg=-Xmx4G "--jvm-arg=-XX:StartFlightRecording=filename=$PWD/out/$n.jfr" -u Tester fabric:$MC:$LD > out/$n.txt 2>&1 &
  w=$!; for k in $(seq 1 140); do sleep 1; grep -q "items.png-atlas" $g/logs/latest.log 2>/dev/null && break; kill -0 $w 2>/dev/null || break; done
  sleep 12;  pkill -TERM -x java ; sleep 6; pkill -9 -x java; cp $g/logs/latest.log out/$n.log 2>/dev/null
  [ -s out/$n.log ] || { echo "--- $n"; tr "\r" "\n" < out/$n.txt | grep -v "MB/s" | tail -25; ls $g; }
  grep -iE "missing font|Failed to load font|Unable to load font|ERROR.*testohd" out/$n.log | head -3
  echo "RESULT $n: $(grep -m1 'Reloading ResourceManager' out/$n.log | cut -c1-10) -> $(grep 'blocks.png-atlas' out/$n.log | head -1 | cut -c1-10)"
}
one warm - ""
[ -s out/warm.log ] || exit 1
for r in 1 2; do
one none$r - ""
one s-none$r - "s2 s1"
one 122-$r v1.2.2 ""
one s-122-$r v1.2.2 "s2 s1"
one fix-$r fix ""
one s-fix-$r fix "s2 s1"
done
J=$JAVA_HOME_25_X64/bin/java
for MC in 26.2 26.3; do M=mods-$MC; LD=0.20.1
one w-$MC - ""
one s-none-$MC - "s2 s1"
one s-122-$MC v1.2.2 "s2 s1"
one s-fix-$MC fix "s2 s1"
done
