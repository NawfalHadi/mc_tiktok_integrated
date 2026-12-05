package com.tiktoksimpleinteraction.client.mixin;

import com.tiktoksimpleinteraction.client.ui.GiftVaultPanelRenderer;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps clicks inside the right-hand TikTok Gift Vault panel from dropping items,
 * and forwards mouse wheel scrolling + scrollbar click/drag/release events.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin {
	@Shadow
	protected int leftPos;

	@Shadow
	protected int topPos;

	@Shadow
	@Final
	protected int imageWidth;

	@Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
	private void tiktok_keepClicksInsideVaultPanel(double mouseX, double mouseY, int leftPos, int topPos, CallbackInfoReturnable<Boolean> cir) {
		if (!((Object) this instanceof InventoryScreen)) {
			return;
		}
		if (GiftVaultPanelRenderer.isMouseOverPanel(mouseX, mouseY, leftPos, topPos, this.imageWidth)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void tiktok_handleVaultPanelClick(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
		if (!((Object) this instanceof InventoryScreen)) {
			return;
		}
		if (GiftVaultPanelRenderer.handleMouseClick(event.x(), event.y(), event.button(), this.leftPos, this.topPos, this.imageWidth)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
	private void tiktok_handleVaultPanelScroll(double mouseX, double mouseY, double scrollX, double scrollY, CallbackInfoReturnable<Boolean> cir) {
		if (!((Object) this instanceof InventoryScreen)) {
			return;
		}
		if (GiftVaultPanelRenderer.handleMouseScroll(mouseX, mouseY, scrollY, this.leftPos, this.topPos, this.imageWidth)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "mouseDragged", at = @At("HEAD"), cancellable = true)
	private void tiktok_handleVaultPanelDrag(MouseButtonEvent event, double dragX, double dragY, CallbackInfoReturnable<Boolean> cir) {
		if (!((Object) this instanceof InventoryScreen)) {
			return;
		}
		if (GiftVaultPanelRenderer.handleMouseDrag(event.y(), event.button(), this.topPos)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "mouseReleased", at = @At("HEAD"))
	private void tiktok_handleVaultPanelRelease(MouseButtonEvent event, CallbackInfoReturnable<Boolean> cir) {
		if ((Object) this instanceof InventoryScreen) {
			GiftVaultPanelRenderer.handleMouseRelease();
		}
	}
}
