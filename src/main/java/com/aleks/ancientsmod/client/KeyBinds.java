package com.aleks.ancientsmod.client;

import com.aleks.ancientsmod.AncientsMod;
import com.aleks.ancientsmod.client.screen.MufflerScreen;
import com.aleks.ancientsmod.client.screen.SettingsScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/**
 * Client key bindings for AncientsMod A/B testing.
 *
 * <p>Default bindings are chosen to not collide with common vanilla actions;
 * users can rebind via Options → Controls → "AncientsMod".
 */
public final class KeyBinds {

    /** Send a gang ping at feet (tap) or at the cursor target (hold). Default: middle mouse button. */
    public static final KeyBinding GANG_PING = new KeyBinding(
            "key.ancientsmod.gangPing",
            InputUtil.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_MIDDLE,
            KeyBinding.Category.MULTIPLAYER
    );

    /** Open the AncientsMod settings screen. */
    public static final KeyBinding OPEN_SETTINGS = new KeyBinding(
            "key.ancientsmod.openSettings",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_F9,
            KeyBinding.Category.MISC
    );

    /** Open the Sound & Particle Muffler screen. Unbound by default — also
     *  reachable from F9 → Audio & Particles and {@code /muffler}. */
    public static final KeyBinding OPEN_MUFFLER = new KeyBinding(
            "key.ancientsmod.openMuffler",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_UNKNOWN,
            KeyBinding.Category.MISC
    );

    /**
     * Toggle item lock on the slot currently hovered in any inventory screen.
     * Default Z (unbound in vanilla 1.21). Consumed by the screen-key mixin,
     * not a tick handler — vanilla key bindings don't fire while a Screen is
     * open, so the mixin reads {@link #matchesKey(int, int)} directly.
     */
    public static final KeyBinding TOGGLE_ITEM_LOCK = new KeyBinding(
            "key.ancientsmod.toggleItemLock",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_Z,
            KeyBinding.Category.INVENTORY
    );

    /**
     * Hold to zoom (OptiFine-style). Level-triggered — the FOV mixin reads
     * {@code ZOOM.isPressed()} every frame rather than polling wasPressed(),
     * so zoom holds exactly as long as the key does. Default C.
     */
    public static final KeyBinding ZOOM = new KeyBinding(
            "key.ancientsmod.zoom",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_C,
            KeyBinding.Category.MISC
    );

    /** Show or hide the Expedition minimap (the same switch as Settings → HUDs). Default M. */
    public static final KeyBinding TOGGLE_EXPEDITION_MAP = new KeyBinding(
            "key.ancientsmod.toggleExpeditionMap",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_M,
            KeyBinding.Category.MISC
    );

    /** Open the full-screen world map. Default J. */
    public static final KeyBinding OPEN_WORLD_MAP = new KeyBinding(
            "key.ancientsmod.openWorldMap",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_J,
            KeyBinding.Category.MISC
    );

    /** Send /bugreport: the mod screenshots the world and the server opens the report
     *  dialog with the screenshot toggle. Unbound by default. */
    public static final KeyBinding REPORT_BUG = new KeyBinding(
            "key.ancientsmod.reportBug",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_UNKNOWN,
            KeyBinding.Category.MISC
    );

    /** Returns true if the given keyboard event matches the lock keybind's currently-bound key. Used by the screen mixin. */
    public static boolean matchesItemLockKey(KeyInput input) {
        return TOGGLE_ITEM_LOCK.matchesKey(input);
    }

    public static void register() {
        KeyBindingHelper.registerKeyBinding(GANG_PING);
        KeyBindingHelper.registerKeyBinding(OPEN_SETTINGS);
        KeyBindingHelper.registerKeyBinding(OPEN_MUFFLER);
        KeyBindingHelper.registerKeyBinding(TOGGLE_ITEM_LOCK);
        KeyBindingHelper.registerKeyBinding(ZOOM);
        KeyBindingHelper.registerKeyBinding(TOGGLE_EXPEDITION_MAP);
        KeyBindingHelper.registerKeyBinding(REPORT_BUG);
        KeyBindingHelper.registerKeyBinding(OPEN_WORLD_MAP);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (OPEN_SETTINGS.wasPressed()) {
                if (client.currentScreen == null) {
                    client.setScreen(new SettingsScreen(null));
                }
            }
            while (TOGGLE_EXPEDITION_MAP.wasPressed()) {
                if (!ServerAllowlist.isAllowed() || client.player == null) continue;
                // M shows or hides whichever minimap is up: the Expedition map in a run, the world map elsewhere
                if (com.aleks.ancientsmod.client.hud.ExpeditionMapState.layout() != null) {
                    boolean on = !FeatureToggles.isExpeditionMinimapEnabled();
                    FeatureToggles.setExpeditionMinimap(on);
                    client.player.sendMessage(net.minecraft.text.Text.literal("Expedition map " + (on ? "shown" : "hidden")), true);
                } else {
                    boolean on = !FeatureToggles.isWorldMinimapEnabled();
                    FeatureToggles.setWorldMinimap(on);
                    client.player.sendMessage(net.minecraft.text.Text.literal("Minimap " + (on ? "shown" : "hidden")), true);
                }
            }
            while (OPEN_WORLD_MAP.wasPressed()) {
                if (client.currentScreen == null && ServerAllowlist.isAllowed() && client.player != null) {
                    client.setScreen(new com.aleks.ancientsmod.client.map.WorldMapScreen());
                }
            }
            while (REPORT_BUG.wasPressed()) {
                // Same path as typing it: BugReportShot arms on the outgoing command.
                if (client.currentScreen == null && ServerAllowlist.isAllowed() && client.getNetworkHandler() != null) {
                    client.getNetworkHandler().sendChatCommand("bugreport");
                }
            }
            while (OPEN_MUFFLER.wasPressed()) {
                if (client.currentScreen == null) {
                    client.setScreen(new MufflerScreen(null));
                }
            }
        });

        AncientsMod.LOGGER.info("AncientsMod keybinds registered");
    }

    private KeyBinds() {}
}
