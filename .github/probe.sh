set +e
f(){ find . -name "$1.java" | head -1; }
echo "### PARTICLE"; grep -n "protected\|public" $(f Particle) | head -60
echo "### SQPFIELDS"; grep -n "protected float\|protected TextureAtlasSprite\|public float getQuadSize\|getU0\|protected float getU" $(f SingleQuadParticle) | head -20
echo "### PIPE"; grep -n "TRANSLUCENT_PARTICLE\b" -A8 $(f RenderPipelines) | head -14; grep -n "PARTICLE_SNIPPET = " -A8 $(f RenderPipelines) | head -10
echo "### ATLASMGR"; grep -n "public.*(" $(f AtlasManager) | head -20
grep -n "getAtlasManager\|atlasManager" $(f Minecraft) | head
echo "### ATLASIDS"; grep -n "ITEMS\|PARTICLES" $(f AtlasIds) | head
echo "### ITEMSJSON"; j=$(find ~/.gradle -name "*.jar" | grep -E "minecraft-(client|merged).*\.jar" | grep -v sources | head -1); echo $j; unzip -p $j assets/minecraft/atlases/items.json 2>/dev/null | head -40; unzip -p $j assets/minecraft/atlases/particles.json 2>/dev/null | head -20
echo "### FABRICATLAS"; for j in $(find ~/.gradle -name "fabric-rendering-v1*.jar" | head -1); do unzip -l $j | grep -i atlas; done
echo "### TEXATLAS"; grep -n "LOCATION_ITEMS\|LOCATION_PARTICLES\|public TextureAtlasSprite getSprite" $(f TextureAtlas) | head
