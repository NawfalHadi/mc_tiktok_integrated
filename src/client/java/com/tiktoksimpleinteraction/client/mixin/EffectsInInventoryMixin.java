package com.tiktoksimpleinteraction.client.mixin;

import com.tiktoksimpleinteraction.client.ui.GiftVaultPanelRenderer;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.EffectsInInventory;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Shifts vanilla potion effect boxes to the right of our Coin Jar & 4x4 Gift Vault panel
 * on InventoryScreen so active potion buffs never overlap our custom HUD.
 */
@Mixin(EffectsInInventory.class)
public abstract class EffectsInInventoryMixin {
	@Shadow
	@Final
	private AbstractContainerScreen<?> screen;

	@ModifyVariable(method = "canSeeEffects", at = @At("STORE"), ordinal = 0)
	private int tiktok_shiftCanSeeEffectsX(int x0) {
		if (this.screen instanceof InventoryScreen) {
			return x0 + GiftVaultPanelRenderer.PANEL_WIDTH + 6;
		}
		return x0;
	}

	@ModifyVariable(method = "extractRenderState", at = @At("STORE"), ordinal = 2)
	private int tiktok_shiftRenderEffectsX(int x0) {
		if (this.screen instanceof InventoryScreen) {
			return x0 + GiftVaultPanelRenderer.PANEL_WIDTH + 6;
		}
		return x0;
	}
}
