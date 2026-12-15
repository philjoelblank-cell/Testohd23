set +e
for c in RenderPipeline ColorTargetState BlendFunction DepthStencilState CompareOp BindGroupLayouts PrimitiveTopology; do p=$(find . -name "$c.java" | head -1); echo "$c -> $p"; done
