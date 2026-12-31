f=$(find . -name TextureTransform.java | head -1); echo "FILE $f"; cat "$f"
grep -rn "GLINT_TEXTURING\|setupGlintTexturing" --include=*.java . | head -30
echo ENDPROBE
