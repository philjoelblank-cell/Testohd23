set +e
f(){ find . -name "$1.java" | head -1; }
echo "### SNC"; grep -n "void submit" $(f SubmitNodeCollector) $(f OrderedSubmitNodeCollector) | head -30
echo "### MODEL"; grep -n "public\|protected" $(f Model) | head -30
echo "### LAYERDEF"; grep -n "public static\|public " $(f LayerDefinition) | head
echo "### CUBELIST"; grep -n "public CubeListBuilder\|public static" $(f CubeListBuilder) | head -30
echo "### PARTPOSE"; grep -n "public static\|public PartPose" $(f PartPose) | head -20
echo "### PARTDEF"; grep -n "public " $(f PartDefinition) | head -12
echo "### MESHDEF"; grep -n "public " $(f MeshDefinition) | head
echo "### CUBEDEF"; grep -n "public " $(f CubeDeformation) | head -5
echo "### RT"; grep -n "public static RenderType \(eyes\|entityTranslucent\|entityCutout\|entityTranslucentEmissive\|entityCutoutNoCull\|breezeEyes\|energySwirl\)" $(f RenderTypes) | head
echo "### MP"; grep -n "public .*(\|public [a-z]* [a-zA-Z]*;" $(f ModelPart) | head -40
echo "### CAPE"; sed -n 1,60p $(f PlayerCapeModel) | grep -v "^import"
