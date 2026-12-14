set +e
f(){ find . -name "$1.java" | head -1; }
echo "### AT"; grep -n "public .*(" $(f AbstractTexture) | head -12
echo "### TM"; grep -n "public AbstractTexture getTexture\|public void reload\|reloadTexture" $(f TextureManager) | head
echo "### DT"; grep -n "public DynamicTexture(" $(f DynamicTexture)
