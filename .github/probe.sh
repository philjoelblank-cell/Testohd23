set +e
f(){ find . -name "$1.java" | head -1; }
echo "### ITEMENTITYRENDERER"; sed -n '/public void submit\|public void render(/,/^\t}/p' $(f ItemEntityRenderer) | head -60
grep -n "static void submitMultipleFromCount\|public static void render\|renderMultipleFromCount\|submitMultiple" $(f ItemEntityRenderer)
echo "### IERS"; cat $(f ItemEntityRenderState) | grep -v "^import" | head -30
echo "### ICRS"; cat $(f ItemClusterRenderState) | grep -v "^import" | head -40
echo "### ACTIVATION"; grep -n "itemActivation\|ItemActivation" $(f GameRenderer) | head -20
sed -n '/private void renderItemActivation\|private void submitItemActivation\|void extractItemActivation/,/^\t}/p' $(f GameRenderer) | head -50
echo "### DROP"; grep -n "public boolean drop(\|boolean drop(" $(f LocalPlayer) $(f Player); sed -n '/public boolean drop(final boolean/,/^\t}/p' $(f LocalPlayer)
echo "### DROPKEY"; grep -n "keyDrop" $(f Minecraft) | head
echo "### THROW"; grep -n "ClickType.THROW" $(f AbstractContainerScreen) | head
grep -n "protected void slotClicked\|public void slotClicked" $(f AbstractContainerScreen) $(f CreativeModeInventoryScreen)
echo "### ENTITYEVENT"; grep -n "public void handleEntityEvent" $(f LivingEntity) $(f ClientPacketListener); sed -n '/public void handleEntityEvent(final ClientboundEntityEventPacket/,/^\t}/p' $(f ClientPacketListener) | head -30
echo "### PARTICLE"; grep -n "public DustParticleOptions(\|record DustParticleOptions\|class DustParticleOptions" -A3 $(f DustParticleOptions) | head
grep -n "public void addParticle(" $(f ClientLevel) $(f Level) | head
echo "### MACE"; grep -n "canSmashAttack\|SMASH\|fallDistance" $(f MaceItem) | head
echo "### WORLDRENDER"; find . -path "*fabric*" -name "WorldRenderEvents.java" | head -2
