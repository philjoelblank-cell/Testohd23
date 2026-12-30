set +e
cd ..
for j in $(find ~/.gradle .gradle -name '*.jar' 2>/dev/null | grep -i 'minecraft' | grep -v sources); do
  if unzip -l "$j" 2>/dev/null | grep -q 'assets/minecraft/textures/entity/end_crystal/end_crystal.png'; then echo "JAR $j"; mkdir -p va && cd va && unzip -o -q "$j" 'assets/minecraft/textures/entity/end_crystal/*' 'assets/minecraft/textures/item/end_crystal.png'; cd ..; break; fi
done
for f in va/assets/minecraft/textures/entity/end_crystal/end_crystal.png va/assets/minecraft/textures/item/end_crystal.png; do echo "B64 $f $(base64 -w0 $f)"; done
f=$(find s -name EndCrystalModel.java | head -1); echo "### $f"; grep -n 'texOffs\|addBox\|CubeListBuilder' "$f" | head -20
