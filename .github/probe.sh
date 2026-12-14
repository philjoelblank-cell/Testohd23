set +e
f(){ find . -name "$1.java" | head -1; }
echo "### OSNC"; awk '/submitModel\(/{p=1} p{print} /\);|\{/{if(p){p=0; print "---"}}' $(f OrderedSubmitNodeCollector) | head -40
echo "### GLINT"; grep -n "public static RenderType .*[Gg]lint" $(f RenderTypes) | head
echo "### PART"; grep -n "public boolean\|public float" $(f ModelPart) | head -20
echo "### RENDERER"; grep -n "submitModel\|RENDER_TYPE" $(f EndCrystalRenderer)
