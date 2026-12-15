set +e
f(){ find . -name "$1.java" | head -1; }
echo "### END"; sed -n '/public static final RenderPipeline END_SKY = /,/);/p' $(f RenderPipelines)
echo "### RP"; grep -n "public .*Snippet\|public .*Builder\|public static .*builder\|toBuilder\|asSnippet" $(f RenderPipeline) | head -12
echo "### DEPTHFAR"; grep -rn "depthFar = \|float depthFar" --include=*.java . | head -4
echo "### DSS"; grep -n "public static final\|public DepthStencilState(" $(f DepthStencilState)
