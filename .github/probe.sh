set +e
f(){ find . -name "$1.java" | head -1; }
echo "### ERS"; grep -n "public " $(f EntityRenderState) | head -40
echo "### DISP"; grep -n "getRenderer\|renderers.get" $(f EntityRenderDispatcher) | head -12
echo "### GUIENT"; grep -n "submit\|getRenderer\|dispatcher" $(f GuiEntityRenderer) | head -15
echo "### ECR"; grep -n "createRenderState\|extractRenderState\|ageInTicks\|time" $(f EndCrystalRenderer) | head
echo "### GG"; grep -n "submitEntityRenderState\|public void entity(" $(f GuiGraphics) $(f GuiGraphicsExtractor) | head
