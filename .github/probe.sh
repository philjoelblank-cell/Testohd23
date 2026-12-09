set +e
f(){ find . -name "$1.java" | head -1; }
echo "### DMGPKT"; grep -n "record ClientboundDamageEventPacket\|public ClientboundDamageEventPacket(" -A2 $(f ClientboundDamageEventPacket) | head -8
echo "### HANDLER"; grep -n "public void handleDamageEvent" -A12 $(f ClientPacketListener) | head -16
echo "### MACE"; grep -n "MACE_SMASH" $(f DamageTypes) | head -3
