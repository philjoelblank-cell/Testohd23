set +e
f(){ find . -name "$1.java" | head -1; }
m(){ echo "### $1 $2"; sed -n "/$2/,/^    }/p" $(f $1); }
m GameRenderer "public void render(DeltaTracker"
m GameRenderer "void processBlurEffect"
m GameRenderer "void updateCamera"
for c in FramerateLimitTracker GuiRenderState PictureInPictureRenderer GuiEntityRenderer GuiEntityRenderState GuiRenderer; do echo "### FILE $c"; cat $(f $c); done
m Minecraft "private void runTick"
echo "### CE"; grep -n "copyTextureToTexture" -A3 $(f CommandEncoder)
echo "### GD"; grep -n "createTexture\|createTextureView" -A3 $(f GpuDevice)
echo "### GT"; cat $(f GpuTexture)
echo "### DT"; cat $(f DynamicTexture)
echo "### RT"; cat $(f RenderTarget)
echo "### GG"; grep -n "submitEntityRenderState\|void blurBeforeThisStratum\|void blit(" -A14 $(f GuiGraphics) | head -150
