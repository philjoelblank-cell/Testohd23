set +e
grep -rn "enchanted_glint\|enchanted_item_glint" --include=*.java . | head -20
cd ..
for j in $(find ~/.gradle .gradle -name '*.jar' 2>/dev/null | grep -i 'minecraft' | grep -v sources); do
  if unzip -l "$j" 2>/dev/null | grep -q 'assets/minecraft/textures/misc/'; then echo "JAR $j"; unzip -l "$j" | grep 'textures/misc/' ; mkdir -p va && cd va && unzip -o -q "$j" 'assets/minecraft/textures/misc/enchanted*'; cd ..; break; fi
done
cd va && tar czf ../va.tgz assets && cd .. && base64 -w 8000 va.tgz | sed "s/^/TGZ /"
