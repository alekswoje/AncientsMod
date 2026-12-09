package com.aleks.ancientsmod.mixin.client;

import com.aleks.ancientsmod.client.ServerAllowlist;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Locale;

/**
 * Keeps the hovered slot's tooltip up while the cursor carries an item you drag onto another
 * one (an orb, a Truing Stone, Hecatomb Knucklebones, an enchant book), so you can read the
 * jewel or pickaxe you are about to use it on.
 *
 * <p>Vanilla hides the slot tooltip whenever the cursor holds anything, unless that slot's
 * item is "sticky" (a bundle). {@code drawMouseoverTooltip} asks {@code isItemTooltipSticky}
 * only in that case, so answering true here shows the normal tooltip and changes nothing else.
 * Drag items are recognised by their lore ("Drag onto a jewel", "drop it onto"), which every
 * one of them carries, so a new one needs no change here.
 */
@Mixin(HandledScreen.class)
public abstract class HandledScreenDragTargetTooltipMixin {

    @Inject(method = "isItemTooltipSticky", at = @At("HEAD"), cancellable = true)
    private void ancientsmod$showUnderDragItem(ItemStack hovered, CallbackInfoReturnable<Boolean> cir) {
        if (!ServerAllowlist.isAllowed()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) return;
        ItemStack cursor = client.player.currentScreenHandler.getCursorStack();
        if (isDragOntoItem(cursor)) cir.setReturnValue(true);
    }

    private static boolean isDragOntoItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        LoreComponent lore = stack.get(DataComponentTypes.LORE);
        if (lore == null) return false;
        for (Text line : lore.lines()) {
            String s = line.getString().toLowerCase(Locale.ROOT);
            if (s.contains("onto") && (s.contains("drag") || s.contains("drop"))) return true;
        }
        return false;
    }
}
