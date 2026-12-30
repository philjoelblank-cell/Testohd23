set +e


cd ..
echo "### jars"
for j in $(find ~/.gradle .gradle -name '*.jar' 2>/dev/null | grep -i 'minecraft' | grep -v sources); do
  if unzip -l "$j" 2>/dev/null | grep -q 'assets/minecraft/textures/block/respawn_anchor_top.png'; then echo "JAR $j"; mkdir -p va && cd va && unzip -o -q "$j" 'assets/minecraft/textures/block/respawn_anchor*' 'assets/minecraft/models/block/respawn_anchor*' 'assets/minecraft/blockstates/respawn_anchor.json' 'assets/minecraft/textures/block/obsidian.png' 'assets/minecraft/textures/block/glowstone.png' 'assets/minecraft/textures/block/crying_obsidian.png'; cd ..; break; fi
done
pip install -q pillow 2>/dev/null; python3 .github/alpha.py va
