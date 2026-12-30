set +e
f=$(find . -name ItemBlockRenderTypes.java | head -1); echo "### IBRT $f"; [ -n "$f" ] && grep -n "RESPAWN_ANCHOR\|getChunkRenderType\|static\|Transparency\|transparency" "$f" | head -40
echo "### transparency users"; grep -rln "Transparency" --include=*.java . | grep -i 'client\|renderer\|model' | head -30
echo "### chunk layer by transparency"; grep -rn "ChunkSectionLayer.by\|byTransparency\|fromTransparency\|ChunkSectionLayer\.\(SOLID\|CUTOUT\|TRANSLUCENT\)" --include=*.java . | head -40
f=$(find . -name 'Transparency.java' | head -3); echo "### TR $f"; for x in $f; do cat $x | head -60; done
f=$(find . -name SpriteContents.java | head -1); echo "### SC $f"; grep -n -i "transparen\|translucen" "$f" | head -20
f=$(find . -name RespawnAnchorBlock.java | head -1); echo "### RAB $f"; grep -n "Properties\|noOcclusion\|occlu" "$f" | head
