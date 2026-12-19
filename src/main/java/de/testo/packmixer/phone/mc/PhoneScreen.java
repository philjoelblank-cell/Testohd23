package de.testo.packmixer.phone.mc;

import de.testo.packmixer.phone.ui.PhoneUI;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * "Using the phone": only open after pressing the phone key, so the cursor is never freed by
 * accident during PvP. The world keeps running and stays visible (no blur, no pause).
 *
 * <ul>
 *   <li>click next to the phone → back to gameplay, phone stays in the hand</li>
 *   <li>phone key or Esc → put the phone away completely</li>
 * </ul>
 */
public final class PhoneScreen extends Screen {
    private final PhoneUI ui;
    private final PhoneHolder holder;
    private final PhoneRenderer renderer;

    public PhoneScreen(PhoneUI ui, PhoneHolder holder, PhoneRenderer renderer) {
        super(Component.literal("Testo Handy"));
        this.ui = ui;
        this.holder = holder;
        this.renderer = renderer;
        holder.takeOut();
        holder.setFocused(true);
        ui.showCallIfAny();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // Keep the world visible, like a real phone in front of the camera.
        if (minecraft != null && minecraft.level == null) super.extractBackground(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        renderer.render(graphics, ui, holder, width, height, mouseX, mouseY, true);
        if (!holder.isOut()) minecraft.gui.setScreen(null); // put-away animation finished
    }

    private boolean ready() { return holder.progress(System.currentTimeMillis()) >= 1f && !holder.isPuttingAway(); }

    /** Back to gameplay, phone stays visible in the left hand. */
    private void releaseMouse() {
        ui.blur();
        holder.setFocused(false);
        minecraft.gui.setScreen(null);
    }

    /** Put the phone away completely. */
    private void putAway() {
        ui.blur();
        holder.setFocused(false);
        holder.putAway();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!ready()) return true;
        if (!renderer.contains(event.x(), event.y())) {
            if (ui.walkCamera()) return true;
            releaseMouse(); // clicked on the game: mouse goes back to the camera
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            ui.click(renderer.localX(event.x()), renderer.localY(event.y()), renderer.logicalW, renderer.logicalH);
        } else if (event.button() == InputConstants.MOUSE_BUTTON_4) { // mouse "back" side button
            ui.key(PhoneUI.Key.LEFT, false);
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event,double dx,double dy){
        if(ui.snapVisible() && event.button()==InputConstants.MOUSE_BUTTON_LEFT){
            ui.snapDrag(renderer.localX(event.x()),renderer.localY(event.y()));
            return true;
        }
        return super.mouseDragged(event,dx,dy);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (renderer.contains(mouseX, mouseY)) ui.scroll(renderer.localX(mouseX), renderer.localY(mouseY), scrollY);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        boolean ctrl = event.hasControlDown();
        if (event.isEscape()) { putAway(); return true; }

        if (ui.isTyping()) {
            if (event.isPaste()) { ui.paste(minecraft.keyboardHandler.getClipboard()); return true; }
            PhoneUI.Key edit = null;
            if (key == InputConstants.KEY_BACKSPACE) edit = PhoneUI.Key.BACKSPACE;
            else if (key == InputConstants.KEY_DELETE) edit = PhoneUI.Key.DELETE;
            else if (event.isLeft()) edit = PhoneUI.Key.LEFT;
            else if (event.isRight()) edit = PhoneUI.Key.RIGHT;
            else if (key == InputConstants.KEY_HOME) edit = PhoneUI.Key.HOME;
            else if (key == InputConstants.KEY_END) edit = PhoneUI.Key.END;
            else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) edit = PhoneUI.Key.ENTER;
            else if (key == InputConstants.KEY_TAB) edit = PhoneUI.Key.TAB;
            else if (event.isUp()) edit = PhoneUI.Key.UP;
            else if (event.isDown()) edit = PhoneUI.Key.DOWN;
            if (edit != null) ui.key(edit, ctrl);
            return true; // all other keys become text via charTyped (so "H" can be typed)
        }

        // Transfer the triggering key too. Minecraft received this press in a GUI,
        // so it will otherwise only see its release after the screen closes.
        if (ui.snapVisible()) {
            var o = minecraft.options;
            for (var move : java.util.List.of(o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump)) {
                if (move.matches(event) && ui.walkCamera()) {
                    minecraft.gui.setScreen(null);
                    holder.reset();
                    if (minecraft.gui.screen() == null) move.setDown(true);
                    return true;
                }
            }
        }
        PhoneKeys k = PhoneKeys.INSTANCE;
        if (k.open.matches(event) || k.close.matches(event)) { putAway(); return true; }
        if (k.up.matches(event)) ui.key(PhoneUI.Key.UP, ctrl);
        else if (k.down.matches(event)) ui.key(PhoneUI.Key.DOWN, ctrl);
        else if (k.back.matches(event)) ui.key(PhoneUI.Key.LEFT, ctrl);
        else if (k.next.matches(event)) ui.key(PhoneUI.Key.RIGHT, ctrl);
        else if (k.select.matches(event)) ui.key(PhoneUI.Key.ENTER, ctrl);
        else if (key == InputConstants.KEY_TAB) ui.key(PhoneUI.Key.TAB, ctrl);
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (ui.isTyping()) ui.typed(Character.toString(event.codepoint()));
        return true;
    }

    @Override
    public void onClose() { putAway(); }

    @Override
    public boolean shouldCloseOnEsc() { return false; }

    @Override
    public void removed() {
        // Screen replaced by something else (death screen, server kick…): leave the phone in hand.
        if(ui.walking()==null)ui.blur();
        holder.setFocused(false);
    }
}
