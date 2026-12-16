set +e
f(){ find . -name "$1.java" | head -1; }
echo "### END"; sed -n '/public static final RenderPipeline END_SKY = /,/);/p' $(f RenderPipelines)
echo "### DTF"; grep -n "_DEPTH_TEST\|enum DepthTestFunction" $(f DepthTestFunction) | head
echo "### BLD"; grep -n "public RenderPipeline.Builder withDepthTestFunction\|public RenderPipeline.Builder withDepthWrite\|private Optional<DepthTestFunction>\|depthTestFunction = " $(f RenderPipeline) | head
echo "### FAR"; grep -n "getDepthFar\|depthFar" $(f GameRenderer) | head -4
echo "### SKY263"; grep -n "createRenderPass\|renderSunMoonAndStars\|depth" $(f SkyRenderer) | head -20
echo "### LR263"; sed -n '/private void addSkyPass/,/private void addMainPass/p' $(f LevelRenderer) | grep -n "createRenderPass\|depth\|Depth\|renderSunMoon\|RenderPass" | head
