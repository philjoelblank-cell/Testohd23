set +e
f(){ find . -name "$1.java" | head -1; }
echo "### SER"; grep -n "itemActivation\|ItemActivation\|public void render\|public void submit\|private void render\|private void submit\|public void extract" $(f ScreenEffectRenderer) | head -30
sed -n '/private void renderItemActivation\|private void submitItemActivation\|private void extractItemActivation/,/^\t}/p' $(f ScreenEffectRenderer) | head -60
echo "### DROP263"; grep -n "drop(" $(f LocalPlayer) | head; sed -n '/keyDrop.consumeClick/,+6p' $(f Minecraft)
echo "### CPL"; sed -n '/public void handleEntityEvent(/,/^\t}/p' $(f ClientPacketListener) | head -30
echo "### CAMSTATE"; grep -v "^import" $(f CameraRenderState) | head -30
echo "### TRAIL"; grep -n "record TrailParticleOption\|public TrailParticleOption" $(f TrailParticleOption)
echo "### PT"; grep -n "TRAIL\b\|TRAIL =" $(f ParticleTypes) | head -3
echo "### CLICKTYPE"; ls $(dirname $(f AbstractContainerMenu)) | grep -i "ClickType\|ContainerInput"
echo "### EXISTINGMIXINS"; grep -n "PICKUP\|-999\|clickSlotOutside\|hasClickedOutside" $(f AbstractContainerScreen) | head -8
