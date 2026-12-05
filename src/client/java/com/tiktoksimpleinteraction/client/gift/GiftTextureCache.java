package com.tiktoksimpleinteraction.client.gift;

import com.mojang.blaze3d.platform.NativeImage;
import com.tiktoksimpleinteraction.TikTokSimpleInteraction;
import com.tiktoksimpleinteraction.gift.GiftLocalStorage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side GPU texture cache for TikTok gift icons.
 *
 * Always checks local disk storage (config/tiktok_simple_interaction/gifts/<giftId>.png)
 * before downloading. Once uploaded to Minecraft's TextureManager, subsequent renders
 * reuse the registered DynamicTexture directly.
 */
public final class GiftTextureCache {
	public static final Identifier FALLBACK_ICON = TikTokSimpleInteraction.id("textures/item/tiktok_gift.png");

	private static final Map<String, Identifier> LOADED_TEXTURES = new ConcurrentHashMap<>();
	private static final Set<String> LOADING_IDS = ConcurrentHashMap.newKeySet();

	private GiftTextureCache() {
	}

	public static void prefetch(String giftId, String giftName, int coins, @Nullable String imageUrl) {
		getTextureForGift(giftId, giftName, coins, imageUrl);
	}

	/**
	 * Returns the Identifier of the cached DynamicTexture if ready, otherwise triggers
	 * local load / async download and returns the fallback gift box texture until ready.
	 */
	public static Identifier getTextureForGift(
		String rawGiftId,
		String giftName,
		int coins,
		@Nullable String imageUrl
	) {
		String safeId = GiftLocalStorage.sanitizeGiftId(rawGiftId, giftName);

		Identifier alreadyLoaded = LOADED_TEXTURES.get(safeId);
		if (alreadyLoaded != null) {
			return alreadyLoaded;
		}

		if (LOADING_IDS.add(safeId)) {
			// Ensure local storage cache exists (reuses disk PNG immediately if already downloaded!)
			GiftLocalStorage.ensureCachedAsync(safeId, giftName, coins, imageUrl)
				.thenAccept(pngPath -> {
					if (pngPath != null && Files.isRegularFile(pngPath)) {
						Minecraft.getInstance().execute(() -> uploadFromLocalPng(safeId, pngPath));
					} else {
						LOADING_IDS.remove(safeId);
					}
				})
				.exceptionally(ex -> {
					TikTokSimpleInteraction.LOGGER.warn("Failed loading texture for giftId={}: {}", safeId, ex.getMessage());
					LOADING_IDS.remove(safeId);
					return null;
				});
		}

		return FALLBACK_ICON;
	}

	private static void uploadFromLocalPng(String safeId, Path pngPath) {
		try (InputStream in = Files.newInputStream(pngPath)) {
			NativeImage nativeImage = NativeImage.read(in);
			Identifier texId = TikTokSimpleInteraction.id("gift_tex/" + safeId);
			DynamicTexture dynamicTexture = new DynamicTexture(() -> "tiktok_gift_" + safeId, nativeImage);
			Minecraft.getInstance().getTextureManager().register(texId, dynamicTexture);
			LOADED_TEXTURES.put(safeId, texId);
		} catch (Exception e) {
			TikTokSimpleInteraction.LOGGER.warn("Failed to upload DynamicTexture for giftId={} from {}", safeId, pngPath, e);
		} finally {
			LOADING_IDS.remove(safeId);
		}
	}
}
