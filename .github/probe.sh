set +e
cd ..
for j in $(find ~/.gradle .gradle -name '*.jar' 2>/dev/null | grep -i 'minecraft' | grep -v sources); do
  if unzip -l "$j" 2>/dev/null | grep -q 'assets/minecraft/textures/item/ender_pearl.png'; then echo "JAR $j"; mkdir -p va && cd va && unzip -o -q "$j" 'assets/minecraft/textures/item/*' 'assets/minecraft/textures/block/respawn_anchor*' 'assets/minecraft/textures/block/obsidian.png' 'assets/minecraft/textures/block/glowstone.png' 'assets/minecraft/textures/entity/equipment/wings/elytra.png' 'assets/minecraft/textures/gui/sprites/hud/heart/full.png' 'assets/minecraft/textures/gui/sprites/hud/hotbar.png'; cd ..; break; fi
done
cd va && tar czf ../va.tgz assets && cd .. && ls -la va.tgz && base64 -w 8000 va.tgz | sed "s/^/TGZ /"
