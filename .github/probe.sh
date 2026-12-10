set +e
f(){ find . -name "$1.java" | head -1; }
echo "### PKT"; sed -n 1,80p $(f ClientboundDamageEventPacket) | grep -v "^import"
