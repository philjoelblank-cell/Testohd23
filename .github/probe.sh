set +e
f=$(find . -path '*client/renderer/LevelRenderer.java' | head -1); sed -n 560,640p "$f"
echo "### oit flag"; grep -rn 'oit\b\|Oit()\|isOit\|useOit\|OIT' --include=*.java ./net/minecraft/client/Options.java ./net/minecraft/client/GraphicsPreset.java ./net/minecraft/client/renderer/GameRenderer.java 2>/dev/null | head -20
grep -rn 'OitPipelineSet' --include=*.java . | grep -v '^./net/minecraft/client/renderer/RenderPipelines.java' | cut -c1-200 | head -20
