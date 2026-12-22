set +e
f(){ find . -name "$1.java" | head -1; }
echo "### FILE GameRenderer"; sed -n '/class GameRenderer/,$p' $(f GameRenderer)
echo "### FILE GuiRenderer"; sed -n '/class GuiRenderer/,$p' $(f GuiRenderer) | grep -n "blur\|Blur\|public void render\|void draw" -B3 -A12
echo "### FILE Gui"; grep -n "void extract\|void render" -A25 $(f Gui) | head -220
echo "### FILE FLT"; cat $(f FramerateLimitTracker)
echo "### Screen"; grep -n "Background" -A12 $(f Screen)
echo "### MC"; grep -n "gameRenderer\.\|getMainRenderTarget\|mainRenderTarget\|clearColor\|framerateLimit\|void renderFrame\|void runTick" -B2 -A6 $(f Minecraft)
echo "### BLUR"; grep -rn "blurBeforeThisStratum\|processBlurEffect\|MenuBackgroundBlurriness" --include=*.java . 
echo "### CE"; grep -n "copyTextureToTexture\|clearColor" -A4 $(f CommandEncoder)
echo "### GD"; grep -n "createTexture(" -A3 $(f GpuDevice)
echo "### RT"; sed -n '/class RenderTarget/,$p' $(f RenderTarget)
echo "### TF"; for c in GpuTexture TextureFormat GpuFormat; do find . -name "$c.java"; done; sed -n '/class GpuTexture/,/public GpuTexture/p' $(f GpuTexture)
