set +e
f=$(find . -path "*client/gui/Gui.java" | head -1); echo "### FILE $f"; grep -n -i "crosshair" $f; sed -n '/void renderCrosshair(/,/^	}/p' $f
f=$(find . -name Minecraft.java | grep client/Minecraft | head -1); echo "### MC"; grep -n "hitResult\|crosshairPickEntity" $f | head -30
f=$(find . -name GuiGraphics.java | head -1); echo "### G"; grep -n "void blitSprite(" -A12 $f
f=$(find . -name GameRenderer.java | head -1); echo "### PICK"; sed -n '/void pick(/,/^	}/p' $f
f=$(find . -name LocalPlayer.java | head -1); echo "### LP"; grep -n "HitResult pick\|raycastHitResult" -A25 $f | head -80
