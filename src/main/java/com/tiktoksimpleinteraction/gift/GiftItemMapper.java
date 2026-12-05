package com.tiktoksimpleinteraction.gift;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Resolves a TikTok gift name to a Minecraft ItemStack.
 * Placeholder vanilla items are used for now so custom items can be plugged in easily later.
 */
public final class GiftItemMapper {
	private static final Map<String, Item> GIFT_ITEMS = new LinkedHashMap<>();

	static {
		// Placeholder mappings (replace with custom items later)
		GIFT_ITEMS.put("rose", Items.POPPY);
		GIFT_ITEMS.put("tiktok", Items.EMERALD);
		GIFT_ITEMS.put("finger heart", Items.GOLD_INGOT);
		GIFT_ITEMS.put("heart me", Items.AMETHYST_SHARD);
		GIFT_ITEMS.put("gg", Items.DIAMOND);
		GIFT_ITEMS.put("galaxy", Items.NETHER_STAR);
	}

	private GiftItemMapper() {
	}

	public static void registerGiftItem(String giftName, Item item) {
		if (giftName != null && item != null) {
			GIFT_ITEMS.put(giftName.trim().toLowerCase(Locale.ROOT), item);
		}
	}

	public static ItemStack resolveItemForGift(String giftName, int count) {
		int clampedCount = Math.max(1, Math.min(count, 64));
		if (giftName == null || giftName.isBlank()) {
			return new ItemStack(Items.EMERALD, clampedCount);
		}
		Item item = GIFT_ITEMS.getOrDefault(giftName.trim().toLowerCase(Locale.ROOT), Items.EMERALD);
		return new ItemStack(item, clampedCount);
	}
}
