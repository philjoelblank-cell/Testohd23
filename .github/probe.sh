set +e
f(){ find . -name "$1.java" | head -1; }
echo "### RENDERER"; grep -v "^import" $(f EndCrystalRenderer) | head -120
echo "### MODEL"; grep -v "^import" $(f EndCrystalModel) | head -80
echo "### STATE"; grep -v "^import" $(f EndCrystalRenderState) | head -30
echo "### GLINT"; grep -n "glint\|Glint" $(f RenderTypes) | head -20
