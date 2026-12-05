package com.tiktoksimpleinteraction.item;

import com.tiktoksimpleinteraction.gift.GiftLocalStorage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Custom TikTok Gift item dropped by the Wandering Trader.
 * Carries gift metadata (giftId, giftName, sender, coins, imageUrl) in CUSTOM_DATA
 * and displays as "@username gifts".
 */
public class TikTokGiftItem extends Item {
	public static final String TAG_GIFT_ID = "tiktok_gift_id";
	public static final String TAG_GIFT_NAME = "tiktok_gift_name";
	public static final String TAG_SENDER_NAME = "tiktok_sender_name";
	public static final String TAG_IMAGE_URL = "tiktok_image_url";
	public static final String TAG_COIN_VALUE = "tiktok_coin_value";

	public TikTokGiftItem(Properties properties) {
		super(properties);
	}

	public static ItemStack createStack(
		String giftId,
		String giftName,
		String senderName,
		int count,
		int coinValueEach,
		@Nullable String imageUrl
	) {
		String safeId = GiftLocalStorage.sanitizeGiftId(giftId, giftName);
		String cleanSender = normalizeHandle(senderName);
		String safeGiftName = (giftName == null || giftName.isBlank()) ? safeId : giftName.trim();
		String safeUrl = (imageUrl == null) ? "" : imageUrl.trim();
		int safeCoins = Math.max(1, coinValueEach);
		int safeCount = Math.max(1, Math.min(count, 64));

		// If this giftId is already cached locally, reuse its stored URL/name if none was passed
		GiftLocalStorage.CachedGiftMeta cached = GiftLocalStorage.getCachedMeta(safeId);
		if (cached != null && safeUrl.isEmpty()) {
			safeUrl = cached.imageUrl();
		}

		ItemStack stack = new ItemStack(ModItems.TIKTOK_GIFT, safeCount);

		CompoundTag tag = new CompoundTag();
		tag.putString(TAG_GIFT_ID, safeId);
		tag.putString(TAG_GIFT_NAME, safeGiftName);
		tag.putString(TAG_SENDER_NAME, cleanSender);
		tag.putString(TAG_IMAGE_URL, safeUrl);
		tag.putInt(TAG_COIN_VALUE, safeCoins);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));

		stack.set(
			DataComponents.CUSTOM_NAME,
			Component.literal("@" + cleanSender + " gifts").withStyle(ChatFormatting.AQUA)
		);
		stack.set(
			DataComponents.LORE,
			new ItemLore(List.of(
				Component.literal("Gift: " + safeGiftName).withStyle(ChatFormatting.WHITE),
				Component.literal("Coins: " + safeCoins + " each").withStyle(ChatFormatting.GOLD),
				Component.literal("ID: " + safeId).withStyle(ChatFormatting.DARK_GRAY)
			))
		);

		return stack;
	}

	public static boolean isTikTokGift(ItemStack stack) {
		return stack != null && !stack.isEmpty() && stack.is(ModItems.TIKTOK_GIFT);
	}

	public static @Nullable GiftStackData readData(ItemStack stack) {
		if (!isTikTokGift(stack)) {
			return null;
		}
		CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
		if (customData == null) {
			return new GiftStackData("default_gift", "TikTok Gift", "viewer", "", 1);
		}
		CompoundTag tag = customData.copyTag();
		String giftId = tag.getStringOr(TAG_GIFT_ID, "default_gift");
		String giftName = tag.getStringOr(TAG_GIFT_NAME, giftId);
		String senderName = tag.getStringOr(TAG_SENDER_NAME, "viewer");
		String imageUrl = tag.getStringOr(TAG_IMAGE_URL, "");
		int coinValue = Math.max(1, tag.getIntOr(TAG_COIN_VALUE, 1));
		return new GiftStackData(giftId, giftName, senderName, imageUrl, coinValue);
	}

	public static String normalizeHandle(String rawSender) {
		if (rawSender == null || rawSender.isBlank()) {
			return "viewer";
		}
		String trimmed = rawSender.trim();
		return trimmed.startsWith("@") ? trimmed.substring(1) : trimmed;
	}

	public record GiftStackData(
		String giftId,
		String giftName,
		String senderName,
		String imageUrl,
		int coinValueEach
	) {
	}
}
