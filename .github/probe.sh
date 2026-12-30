set +e
echo "### load ops"; grep -rn 'LOAD_OP_\|loadOp\|LoadOp' --include=*.java . | grep -v '^./org/lwjgl' | cut -c1-220 | head -30
echo "### scissor"; grep -rn 'enableScissor\|vkCmdSetScissor\|setScissor' --include=*.java . | grep -iv 'gui\|lwjgl' | cut -c1-200 | head -15
f=$(grep -rln 'vkCmdSetScissor' --include=*.java . | grep -v lwjgl | head -1); echo "FILE $f"; [ -n "$f" ] && grep -n -B12 -A4 'vkCmdSetScissor' "$f" | head -60
echo "### fragcoord / viewport"; grep -rn 'VkViewport\|viewport.*height\|negative' --include=*.java . | grep -v lwjgl | cut -c1-200 | head -10
