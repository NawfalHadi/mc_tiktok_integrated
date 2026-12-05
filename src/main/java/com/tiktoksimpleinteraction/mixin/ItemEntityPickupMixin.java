package com.tiktoksimpleinteraction.mixin;

import com.tiktoksimpleinteraction.TikTokSimpleInteraction;
import com.tiktoksimpleinteraction.item.TikTokGiftItem;
import com.tiktoksimpleinteraction.vault.GiftVaultEntry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts pickup of dropped TikTokGiftItem entities:
 * - Adds the gift's coins into the Coin Jar
 * - Piles the gift stack into the custom Inventory Gift Vault ("@username gifts")
 * - Also gives the player feedback sound + action bar notice
 */
@Mixin(ItemEntity.class)
public abstract class ItemEntityPickupMixin {
	@Shadow
	public abstract ItemStack getItem();

	@Shadow
	public abstract boolean hasPickUpDelay();

	@Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
	private void tiktok_onPlayerTouchGift(Player player, CallbackInfo ci) {
		if (!(player instanceof ServerPlayer serverPlayer)) {
			return;
		}
		if (this.hasPickUpDelay()) {
			return;
		}

		ItemStack stack = this.getItem();
		if (!TikTokGiftItem.isTikTokGift(stack)) {
			return;
		}

		TikTokGiftItem.GiftStackData data = TikTokGiftItem.readData(stack);
		if (data == null) {
			return;
		}

		int count = stack.getCount();
		long earnedCoins = (long) count * data.coinValueEach();
		MinecraftServer server = serverPlayer.level().getServer();

		GiftVaultEntry entry = TikTokSimpleInteraction.getGiftVaultManager().recordCollectedGift(
			server,
			serverPlayer,
			data.giftId(),
			data.giftName(),
			data.senderName(),
			data.imageUrl(),
			count,
			data.coinValueEach()
		);

		serverPlayer.level().playSound(
			null,
			serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
			SoundEvents.EXPERIENCE_ORB_PICKUP,
			SoundSource.PLAYERS,
			0.85F,
			1.25F
		);

		Component toast = Component.empty()
			.append(Component.literal("+" + earnedCoins + " coins -> Jar! ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
			.append(Component.literal("| ").withStyle(ChatFormatting.DARK_GRAY))
			.append(Component.literal(entry.getDisplayItemName()).withStyle(ChatFormatting.AQUA))
			.append(Component.literal(" (" + data.giftName() + " x" + entry.getAmount() + ")").withStyle(ChatFormatting.WHITE));
		serverPlayer.sendSystemMessage(toast, true);

		((ItemEntity) (Object) this).discard();
		ci.cancel();
	}
}
