set +e
f(){ find . -name "$1.java" | head -1; }
echo "### PIPE"; sed -n '/public static final RenderPipeline SKY = /,/public static final RenderPipeline STARS/p' $(f RenderPipelines)
echo "### SNIP"; grep -n "SKY_SNIPPET\|POSITION_TEX_COLOR_SNIPPET\|MATRICES_PROJECTION_SNIPPET\|MATRICES_FOG_SNIPPET" $(f RenderPipelines) | head -8
echo "### DSS"; grep -n "public static final\|public DepthStencilState\|record DepthStencilState" $(f DepthStencilState) | head -10
echo "### SKYPASS"; sed -n '/private void addSkyPass/,/private void addMainPass/p' $(f LevelRenderer) | head -45
