set +e
f(){ find . -name "$1.java" | head -1; }
echo "### OSNC"; grep -n "void submit" -A3 $(f OrderedSubmitNodeCollector) | head -80
echo "### CAMSTATE"; grep -v "^import" $(f CameraRenderState) | head -30
echo "### VC"; grep -n "addVertex\|setColor\|setUv\|setOverlay\|setLight\|setNormal" $(f VertexConsumer) | head -20
