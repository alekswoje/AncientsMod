package com.aleks.ancientsmod.mixin.client;

import com.aleks.ancientsmod.client.ServerAllowlist;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps a held mouse button held across a screen, the world-change loading screen above all.
 *
 * <p><b>The vanilla bug.</b> Opening any screen calls {@code KeyBinding.unpressAll()}. When the
 * screen closes, {@code Mouse.lockCursor()} restores only keyboard keys
 * ({@code KeyBinding.updatePressedStates()} skips mouse-bound bindings). A player holding right
 * click with a wand through a teleport into another world (the Gatekeeper's Keyring auto-restart
 * puts them in a fresh arena) comes out with use un-pressed, so the client stops sending use-item
 * packets and the server's hold-to-fire stops until the button is let go and pressed again. Same
 * for a held attack button while mining.
 *
 * <p><b>The fix.</b> When the cursor locks again, read the real state of the mouse buttons bound
 * to use and attack from GLFW and set the bindings to match. Gated to the Ancients server.
 */
@Mixin(Mouse.class)
public abstract class MouseHeldButtonRestoreMixin {

    @Shadow @Final private MinecraftClient client;
    @Shadow private boolean cursorLocked;

    @Inject(method = "lockCursor", at = @At("HEAD"))
    private void ancientsmod$restoreHeldMouseButtons(CallbackInfo ci) {
        if (cursorLocked || !client.isWindowFocused() || client.options == null) return;
        if (!ServerAllowlist.isAllowed()) return;
        long handle = client.getWindow().getHandle();
        ancientsmod$restore(handle, client.options.useKey);
        ancientsmod$restore(handle, client.options.attackKey);
    }

    private static void ancientsmod$restore(long handle, KeyBinding binding) {
        InputUtil.Key key = KeyBindingHelper.getBoundKeyOf(binding);
        if (key.getCategory() != InputUtil.Type.MOUSE) return;
        if (GLFW.glfwGetMouseButton(handle, key.getCode()) == GLFW.GLFW_PRESS) binding.setPressed(true);
    }
}
