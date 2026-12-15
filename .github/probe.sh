set +e
f(){ find . -name "$1.java" | head -1; }
echo "### BUILDER"; grep -n "public RenderPipeline.Builder with\|public Builder with\|public RenderPipeline build" $(f RenderPipeline) | head -30
echo "### SNIPPET"; grep -n "public static final RenderPipeline.Snippet GLOBALS_SNIPPET\|static final RenderPipeline.Snippet GLOBALS_SNIPPET\|Snippet GLOBALS_SNIPPET" $(f RenderPipelines)
echo "### BGL"; grep -n "MATRICES_PROJECTION\|SAMPLER0 " $(f BindGroupLayouts) | head -4
echo "### FAR"; grep -n "getDepthFar\|depthFar" $(f GameRenderer) | head -5
echo "### CO"; grep -n "GREATER\|LESS\|ALWAYS" $(f CompareOp) | head
echo "### REG"; grep -n "static RenderPipeline register\|private static RenderPipeline register" $(f RenderPipelines)
