set +e
for c in PictureInPictureRenderer GuiEntityRenderer GuiEntityRenderState PictureInPictureRenderState DynamicTexture GuiRenderState; do for f in $(find . -name "$c.java"); do echo "### FILE $f"; cat $f; done; done
