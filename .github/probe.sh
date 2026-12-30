set +e
f=./com/mojang/blaze3d/vulkan/VulkanCommandEncoder.java; sed -n 225,310p "$f"
echo "### barriers"; grep -n 'Barrier\|barrier\|transition' "$f" | head -30
