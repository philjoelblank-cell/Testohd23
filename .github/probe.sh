set +e
f(){ find . -name "$1.java" | head -1; }
echo "### LEVELRENDERER"; grep -n "SubmitNodeCollector\|private void submit\|void renderEntities\|void submitEntities\|extractVisibleEntities\|renderBlockEntities\|submitBlockEntities\|ParticlesRenderState\|particleEngine" $(f LevelRenderer) | head -40
echo "### SQP"; grep -n "class SingleQuadParticle\|protected void\|public void\|abstract\|FacingCameraMode\|Layer\|getLayer\|extract\|Quaternionf\|protected SingleQuadParticle(" $(f SingleQuadParticle) | head -50
echo "### LAYER"; sed -n '/record Layer\|class Layer/,/^\t}/p' $(f SingleQuadParticle) | head -30
echo "### PENGINE"; grep -n "public void add(\|public Particle createParticle\|void tick\|ParticleRenderType\|ParticleGroup\|createParticleGroup" $(f ParticleEngine) | head -20
echo "### QUADGROUP"; grep -rln "class QuadParticleGroup\|class QuadParticleRenderState" . | head; grep -n "public void add(\|Layer\|public.*(" $(f QuadParticleRenderState) | head -20
echo "### PARTRES"; grep -n "atlas\|ATLAS\|PARTICLES\|SpriteLoader" $(f ParticleResources) $(f ParticleEngine) | head -20
echo "### ATLASJSON"; find . -path "*atlases*" | head; unzip -l $(find ~/.gradle -name "*.jar" | grep -i "minecraft.*client" | head -1) 2>/dev/null | grep atlases | head
echo "### FABRICREND"; for j in $(find ~/.gradle -name "fabric-rendering-v1*.jar" | head -3); do echo $j; unzip -l $j | grep -o "net/fabricmc/fabric/api/client/rendering/v1/[A-Za-z/]*\.class" | grep -i "world\|level\|render" | head -20; done
echo "### TEXSHEET"; grep -n "public static final Identifier\|PARTICLES\|BLOCKS" $(f TextureAtlas) $(f AtlasIds) | head
echo "### SPRITEGET"; grep -n "getSprite\|getAtlas" $(f AtlasManager) $(f ModelManager) 2>/dev/null | head
