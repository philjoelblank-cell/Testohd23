set +e
f(){ find . -name "$1.java" | head -1; }
echo "### SCREEN"; grep -n "keyPressed\|onClose\|shouldCloseOnEsc\|mouseClicked\|isEscape\|public void tick\|void added\|setScreen" $(f Screen) | head -40
echo "### KEYEVENT"; sed -n 1,60p $(f KeyEvent) | grep -v "^import"
echo "### CEH"; grep -n "mouseClicked" -A20 $(f ContainerEventHandler) | head -40
echo "### MBE"; sed -n 1,40p $(f MouseButtonEvent) | grep -v "^import"
echo "### GUISET"; grep -rn "public void setScreen" --include=*.java . | head -5
