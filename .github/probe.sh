set +e
f(){ find . -name "$1.java" | head -1; }
echo "### PART"; grep -n "public boolean\|public float" $(f ModelPart) | head -20
