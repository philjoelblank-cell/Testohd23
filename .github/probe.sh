set +e
f=$(find . -name QuadParticleFeatureRenderer.java | head -1); sed -n 1,100p "$f"
echo "### oit on"; grep -rn 'isOitEnabled\|oitEnabled\|useOit\|OitStage' --include=*.java ./net/minecraft/client/renderer/LevelRenderer.java ./net/minecraft/client/Options.java 2>/dev/null | head -10
grep -rln 'boolean.*[oO]it[A-Z].*()' --include=*.java ./net/minecraft/client | head -5
