set +e
f=$(find . -name ItemFeatureRenderer.java | head -1); echo "### $f"; cat "$f" | head -220
echo "### flags users"; grep -rn "\.flags()\|MaterialFlags\|isAnimated()" --include=*.java . | grep -v "^./com/mojang/blaze3d/platform" | head -30
echo "### foil"; grep -rn "hasFoil\|FoilType\|foilType\|getFoil" --include=*.java net/minecraft/client | head -40
