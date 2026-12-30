set +e
f=$(find . -path '*decoration*' -name 'ItemFrame.java' | head -1); echo "### $f"; grep -n '"Facing"\|"facing"\|"Item"\|"Fixed"\|"Invisible"\|TAG_\|readAdditional\|addAdditional\|getByteOr\|putByte\|Direction.from3D\|valueOf' "$f" | head -30
f=$(find . -name 'HangingEntity.java' | head -1); echo "### $f"; grep -n '"Facing"\|"facing"\|"block_pos"\|"Tile' "$f" | head
f=$(find . -name 'DataComponents.java' | head -1); echo "### $f"; grep -n 'ENCHANTMENT_GLINT_OVERRIDE' "$f" | head -3
f=$(find . -name 'PlaceCommand.java' | head -1); echo "### $f"; grep -n 'literal("' "$f" | head
