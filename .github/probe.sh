set +e
for c in Hud; do f=$(find . -path "*client/gui*" -name "$c.java" | head -1); echo "### FILE $f"; grep -n -i "crosshair" $f; sed -n '/void extractCrosshair(/,/^	}/p' $f; done
f=$(find . -name Minecraft.java | grep client/Minecraft | head -1); echo "### MC"; grep -n "hitResult\|crosshairPickEntity" $f | head -30; sed -n '/void pick(/,/^	}/p' $f
f=$(find . -name GuiGraphicsExtractor.java | head -1); echo "### G"; grep -n "void blitSprite(" -A12 $f
f=$(find . -name LocalPlayer.java | head -1); echo "### LP"; grep -n "HitResult pick\|raycastHitResult" -A25 $f | head -80
