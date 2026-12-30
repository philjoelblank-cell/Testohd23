set +e
f=$(find . -name SingleQuadParticle.java | head -1); sed -n 170,215p "$f"
echo "### state"
f=$(find . -name QuadParticleRenderState.java | head -1); grep -n 'oit\|Oit\|pipeline()' "$f" | head -20
echo "### oit users"; grep -rln 'oitPipelineSet()' --include=*.java . | head
f=$(grep -rln 'oitPipelineSet()' --include=*.java . | head -1); [ -n "$f" ] && grep -n -B3 -A8 'oitPipelineSet()' "$f" | head -60
