package com.tiktoksimpleinteraction.client.mixin;

import com.tiktoksimpleinteraction.client.ui.GiftVaultPanelRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Renders the custom TikTok Coin Jar & 4x4 Gift Vault panel right next to the player's Inventory.
 */
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin extends AbstractRecipeBookScreen<InventoryMenu> {
	protected InventoryScreenMixin(
		InventoryMenu menu,
		RecipeBookComponent<?> recipeBookComponent,
		Inventory playerInventory,
		Component title
	) {
		super(menu, recipeBookComponent, playerInventory, title);
	}

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void tiktok_renderGiftVaultPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		GiftVaultPanelRenderer.render(graphics, this.leftPos, this.topPos, this.imageWidth, mouseX, mouseY);
	}
}
