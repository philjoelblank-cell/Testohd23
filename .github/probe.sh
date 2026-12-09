set +e
f(){ find . -name "$1.java" | head -1; }
echo "### DECOR"; grep -n "renderItemDecorations\|itemDecorations\|void renderItemCount\|ItemDecorator\|public void item(" $(f GuiGraphics) $(f GuiGraphicsExtractor) 2>/dev/null | head -12
echo "### FABRICOVERLAY"; for j in $(find ~/.gradle -name "fabric-rendering-v1*.jar" | head -2); do echo $j; unzip -l $j | grep -i "overlay\|Decor" ; done
for j in $(find ~/.gradle -name "fabric-rendering-v1*sources*.jar" | head -1); do unzip -p $j net/fabricmc/fabric/api/client/rendering/v1/DrawItemStackOverlayCallback.java 2>/dev/null | grep -v "^ \*\|^/\*\|^import" | head -30; done
echo "### CAMERA"; grep -n "public Quaternionf rotation\|public float getXRot\|public float xRot\|public Vector3fc forward\|getLookVector\|forwards()" $(f Camera) | head
