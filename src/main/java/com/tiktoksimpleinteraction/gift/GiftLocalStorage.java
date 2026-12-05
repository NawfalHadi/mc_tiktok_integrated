package com.tiktoksimpleinteraction.gift;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.tiktoksimpleinteraction.TikTokSimpleInteraction;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Local storage cache for TikTok gift definitions and images, keyed by giftId.
 *
 * Stored under:
 *   config/tiktok_simple_interaction/gifts/<giftId>.png
 *   config/tiktok_simple_interaction/gifts/catalog.json
 *
 * When a giftId is already cached locally, it is reused directly from local storage
 * without downloading or recreating the asset again.
 */
public final class GiftLocalStorage {
	private static final int ICON_SIZE = 64;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Type CATALOG_TYPE = new TypeToken<Map<String, CachedGiftMeta>>() {}.getType();

	private static final Path ROOT_DIR = FabricLoader.getInstance()
		.getConfigDir()
		.resolve(TikTokSimpleInteraction.MOD_ID);
	private static final Path GIFTS_DIR = ROOT_DIR.resolve("gifts");
	private static final Path CATALOG_FILE = GIFTS_DIR.resolve("catalog.json");

	private static final HttpClient HTTP = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(10))
		.followRedirects(HttpClient.Redirect.NORMAL)
		.build();

	private static final ExecutorService DOWNLOAD_EXECUTOR = Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "tiktok-gift-image-cache");
		t.setDaemon(true);
		return t;
	});

	private static final Map<String, CachedGiftMeta> CATALOG = new ConcurrentHashMap<>();
	private static final Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();

	private static volatile boolean initialized = false;

	private GiftLocalStorage() {
	}

	public static Path getRootDir() {
		return ROOT_DIR;
	}

	public static Path getGiftsDir() {
		return GIFTS_DIR;
	}

	public static synchronized void init() {
		if (initialized) {
			return;
		}
		try {
			Files.createDirectories(GIFTS_DIR);
			// Ensure TwelveMonkeys WebP ImageIO plugin is discovered
			ImageIO.scanForPlugins();
			loadCatalog();
		} catch (Exception e) {
			TikTokSimpleInteraction.LOGGER.warn("Failed to initialize GiftLocalStorage", e);
		}
		initialized = true;
	}

	public static String sanitizeGiftId(String rawGiftId, String fallbackName) {
		String candidate = (rawGiftId != null && !rawGiftId.isBlank()) ? rawGiftId : fallbackName;
		if (candidate == null || candidate.isBlank()) {
			candidate = "default_gift";
		}
		String clean = candidate.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_");
		return clean.isEmpty() ? "default_gift" : clean;
	}

	public static Path getImagePath(String giftId) {
		String safeId = sanitizeGiftId(giftId, giftId);
		return GIFTS_DIR.resolve(safeId + ".png");
	}

	public static boolean hasCachedImage(String giftId) {
		init();
		return Files.isRegularFile(getImagePath(giftId));
	}

	public static @Nullable CachedGiftMeta getCachedMeta(String giftId) {
		init();
		return CATALOG.get(sanitizeGiftId(giftId, giftId));
	}

	public static int getCachedGiftCount() {
		init();
		return CATALOG.size();
	}

	/**
	 * Ensures a giftId exists in local storage.
	 * - If the image PNG already exists on disk, returns immediately without re-downloading.
	 * - Otherwise downloads from imageUrl asynchronously, decodes WebP/PNG/JPG, saves as 64x64 PNG,
	 *   and persists catalog.json.
	 */
	public static CompletableFuture<@Nullable Path> ensureCachedAsync(
		String rawGiftId,
		String giftName,
		int coinValue,
		@Nullable String imageUrl
	) {
		init();
		String safeId = sanitizeGiftId(rawGiftId, giftName);
		Path pngPath = getImagePath(safeId);

		// Update or record catalog metadata if not already stored
		CachedGiftMeta existing = CATALOG.get(safeId);
		if (existing == null) {
			CachedGiftMeta meta = new CachedGiftMeta(
				safeId,
				(giftName == null || giftName.isBlank()) ? safeId : giftName,
				Math.max(1, coinValue),
				imageUrl == null ? "" : imageUrl.trim(),
				pngPath.getFileName().toString()
			);
			CATALOG.put(safeId, meta);
			saveCatalogAsync();
		}

		// Local storage hit: do NOT download or recreate again!
		if (Files.isRegularFile(pngPath)) {
			return CompletableFuture.completedFuture(pngPath);
		}

		String effectiveUrl = (imageUrl != null && !imageUrl.isBlank())
			? imageUrl.trim()
			: (existing != null ? existing.imageUrl() : "");

		if (effectiveUrl == null || effectiveUrl.isBlank()) {
			return CompletableFuture.completedFuture(null);
		}

		if (!IN_FLIGHT.add(safeId)) {
			return CompletableFuture.completedFuture(null);
		}

		return CompletableFuture.supplyAsync(() -> {
			try {
				byte[] bytes = downloadBytes(effectiveUrl);
				BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(bytes));
				if (decoded == null) {
					TikTokSimpleInteraction.LOGGER.warn("Could not decode gift image for giftId={} from {}", safeId, effectiveUrl);
					return null;
				}
				BufferedImage normalized = resizeToSquarePng(decoded, ICON_SIZE);
				Files.createDirectories(GIFTS_DIR);
				ImageIO.write(normalized, "PNG", pngPath.toFile());

				CATALOG.put(safeId, new CachedGiftMeta(
					safeId,
					(giftName == null || giftName.isBlank()) ? safeId : giftName,
					Math.max(1, coinValue),
					effectiveUrl,
					pngPath.getFileName().toString()
				));
				saveCatalog();

				TikTokSimpleInteraction.LOGGER.info("Cached TikTok gift image locally: giftId={} -> {}", safeId, pngPath.getFileName());
				return pngPath;
			} catch (Exception e) {
				TikTokSimpleInteraction.LOGGER.warn("Failed to cache gift image for giftId={} ({}): {}", safeId, effectiveUrl, e.getMessage());
				return null;
			} finally {
				IN_FLIGHT.remove(safeId);
			}
		}, DOWNLOAD_EXECUTOR);
	}

	private static byte[] downloadBytes(String url) throws IOException, InterruptedException {
		HttpRequest request = HttpRequest.newBuilder()
			.uri(URI.create(url))
			.timeout(Duration.ofSeconds(15))
			.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
			.header("Accept", "image/webp,image/png,image/*,*/*;q=0.8")
			.GET()
			.build();

		HttpResponse<byte[]> response = HTTP.send(request, HttpResponse.BodyHandlers.ofByteArray());
		if (response.statusCode() < 200 || response.statusCode() >= 300) {
			throw new IOException("HTTP " + response.statusCode() + " fetching " + url);
		}
		return response.body();
	}

	private static BufferedImage resizeToSquarePng(BufferedImage source, int size) {
		BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g2d = out.createGraphics();
		try {
			g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
			g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

			int sw = source.getWidth();
			int sh = source.getHeight();
			double scale = Math.min((double) size / sw, (double) size / sh);
			int dw = Math.max(1, (int) Math.round(sw * scale));
			int dh = Math.max(1, (int) Math.round(sh * scale));
			int dx = (size - dw) / 2;
			int dy = (size - dh) / 2;
			g2d.drawImage(source, dx, dy, dw, dh, null);
		} finally {
			g2d.dispose();
		}
		return out;
	}

	private static void loadCatalog() {
		if (!Files.isRegularFile(CATALOG_FILE)) {
			return;
		}
		try {
			String json = Files.readString(CATALOG_FILE, StandardCharsets.UTF_8);
			Map<String, CachedGiftMeta> loaded = GSON.fromJson(json, CATALOG_TYPE);
			if (loaded != null) {
				CATALOG.putAll(loaded);
			}
		} catch (Exception e) {
			TikTokSimpleInteraction.LOGGER.warn("Failed to read gift catalog.json", e);
		}
	}

	private static void saveCatalogAsync() {
		DOWNLOAD_EXECUTOR.submit(GiftLocalStorage::saveCatalog);
	}

	private static synchronized void saveCatalog() {
		try {
			Files.createDirectories(GIFTS_DIR);
			Files.writeString(CATALOG_FILE, GSON.toJson(CATALOG), StandardCharsets.UTF_8);
		} catch (Exception e) {
			TikTokSimpleInteraction.LOGGER.warn("Failed to write gift catalog.json", e);
		}
	}

	public record CachedGiftMeta(
		String giftId,
		String giftName,
		int defaultCoins,
		String imageUrl,
		String localPngFile
	) {
	}
}
