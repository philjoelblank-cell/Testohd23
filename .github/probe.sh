set +e
f(){ find . -name "$1.java" | head -1; }
echo "### SCREEN keyPressed"; grep -n "keyPressed\|isEscape\|shouldCloseOnEsc" -A6 $(f Screen) | head -40
echo "### KEYEVENT"; grep -v "^import" $(f KeyEvent) | head -40
echo "### MBE"; grep -v "^import" $(f MouseButtonEvent) | head -30
echo "### MBI"; grep -v "^import" $(f MouseButtonInfo) | head -30
echo "### ABSTRACTWIDGET mouseClicked"; grep -n "mouseClicked\|isValidClickButton\|onClick\|mouseReleased" -A8 $(f AbstractWidget) | head -60
echo "### AbstractButton"; grep -n "mouseClicked\|onClick\|onPress\|isValidClickButton" -A6 $(f AbstractButton) | head -40
echo "### CEH mouseClicked"; grep -n "mouseClicked\|mouseReleased" -A14 $(f ContainerEventHandler) | head -60
