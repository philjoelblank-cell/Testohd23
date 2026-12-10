set +e
f(){ find . -name "$1.java" | head -1; }
echo "### GG sprite"; grep -n "TextureAtlasSprite" $(f GuiGraphics) $(f GuiGraphicsExtractor) | head -20
echo "### INV"; grep -n "renderEntityInInventoryFollowsMouse\|extractEntityInInventoryFollowsMouse" -A40 $(f InventoryScreen) | head -90
