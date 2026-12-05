package com.tiktoksimpleinteraction.item;

import com.tiktoksimpleinteraction.TikTokSimpleInteraction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

public final class ModItems {
	public static final Identifier TIKTOK_GIFT_ID = TikTokSimpleInteraction.id("tiktok_gift");
	public static final ResourceKey<Item> TIKTOK_GIFT_KEY = ResourceKey.create(Registries.ITEM, TIKTOK_GIFT_ID);

	public static final Item TIKTOK_GIFT = Registry.register(
		BuiltInRegistries.ITEM,
		TIKTOK_GIFT_KEY,
		new TikTokGiftItem(new Item.Properties().setId(TIKTOK_GIFT_KEY).stacksTo(64))
	);

	private ModItems() {
	}

	public static void initialize() {
		// Triggers static registration during mod initialization
	}
}
