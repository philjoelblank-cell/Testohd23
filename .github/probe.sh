set +e
f(){ find . -name "$1.java" | head -1; }
echo "### OSNC"; awk '/submitModel\(/{p=1} p{print} /\);|\{/{if(p){p=0; print "---"}}' $(f OrderedSubmitNodeCollector) | head -90
echo "### CGR"; grep -n "interface CustomGeometryRenderer" -A4 $(f SubmitNodeCollector)
echo "### ETE"; grep -n "entityTranslucentEmissive\|entityTranslucent(\|public static RenderType entityGlint\|eyes(" $(f RenderTypes) | head
