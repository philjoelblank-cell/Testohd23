set +e
f(){ find . -name "$1.java" | head -1; }
echo "### BF"; grep -n "public static final BlendFunction" $(f BlendFunction) | head -12
echo "### PIPES"; grep -n "BlendFunction\.\(ADDITIVE\|LIGHTNING\|GLINT\)\|BlendFunction.ENTITY_OUTLINE_BLIT" $(f RenderPipelines) | head -20
echo "### EYESPIPE"; grep -n "EYES = " -A8 $(f RenderPipelines) | head -10
echo "### ENERGY"; grep -n "ENERGY_SWIRL = \|LIGHTNING = \|DRAGON_RAYS = \|BEACON_BEAM_TRANSLUCENT = " -A7 $(f RenderPipelines) | grep -n "Blend\|=" | head -20
echo "### RTUSE"; grep -n "RenderPipelines.ENERGY_SWIRL\|RenderPipelines.LIGHTNING\|RenderPipelines.DRAGON_RAYS\b" $(f RenderTypes) | head
