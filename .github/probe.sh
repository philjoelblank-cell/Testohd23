set +e
echo "### RenderPipelines particle"
f=$(find . -path '*client/renderer/RenderPipelines.java' | head -1)
grep -n 'PARTICLE' "$f" | head -20
for n in PARTICLE_SNIPPET TRANSLUCENT_PARTICLE; do
  l=$(grep -n "$n = " "$f" | head -1 | cut -d: -f1); [ -n "$l" ] && sed -n "${l},$((l+16))p" "$f"
done
echo "### Layer"
f=$(find . -name SingleQuadParticle.java | head -1); grep -n 'record Layer\|Layer(' "$f" | head -8
echo "### render state"
f=$(find . -name QuadParticleRenderState.java | head -1); grep -n 'pipeline\|getTexture\|Sampler\|setPipeline\|bindSampler\|textureAtlasLocation' "$f" | head -20
echo "### DepthStencilState"
f=$(find . -name DepthStencilState.java | head -1); [ -n "$f" ] && sed -n 1,40p "$f" | grep -n 'record\|public static\|DEFAULT' 
cd ..
for j in $(find ~/.gradle .gradle -name '*.jar' 2>/dev/null | grep -i 'minecraft' | grep -v sources); do
  if unzip -l "$j" 2>/dev/null | grep -q 'shaders/core/particle.fsh'; then echo "JAR $j"; for s in particle.fsh particle.vsh; do echo "### $s"; unzip -p "$j" assets/minecraft/shaders/core/$s; done; break; fi
done
