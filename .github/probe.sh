set +e
f(){ find . -name "$1.java" | head -1; }
echo "### RT"; grep -n "public static RenderType eyes\|public static RenderType entityTranslucentEmissive\|public static RenderType energySwirl\|public static RenderType beaconBeam\|public static RenderType breezeWind" $(f RenderTypes) | head
echo "### EYES"; grep -n "\"eyes\"" -A8 $(f RenderTypes) | head -14
