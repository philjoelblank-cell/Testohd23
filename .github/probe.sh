set +e
f(){ find . -name "$1.java" | head -1; }
echo "### CLICK"; grep -n "public void handleInventoryMouseClick\|public void handleContainerInput\|void handle.*Click" $(f MultiPlayerGameMode) | head
grep -rln "QUICK_MOVE" net/minecraft/world/inventory/*.java | head -5
