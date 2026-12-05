package com.tiktoksimpleinteraction.client.ui;

import com.tiktoksimpleinteraction.TikTokSimpleInteraction;
import com.tiktoksimpleinteraction.client.gift.GiftTextureCache;
import com.tiktoksimpleinteraction.client.vault.ClientVaultState;
import com.tiktoksimpleinteraction.vault.GiftVaultEntry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Renders the custom TikTok Gift Vault side panel directly to the right of the player's
 * Inventory screen:
 * - Top: Pixel-art glass Coin Jar filling dynamically with gold coins
 * - Middle: Green progress bar showing progress toward the coin goal
 * - Bottom: 4x4 grid of 16 Minecraft slots holding piled-up "@username gifts" with cached gift icons
 */
public final class GiftVaultPanelRenderer {
	public static final int PANEL_WIDTH = 86;
	public static final int PANEL_HEIGHT = 166;
	private static final int PANEL_GAP = 4;

	private static final int GRID_COLS = 4;
	private static final int GRID_ROWS = 4;
	private static final int SLOTS_PER_PAGE = GRID_COLS * GRID_ROWS;
	private static final int SLOT_SIZE = 18;
	private static final int GRID_OFFSET_X = 7;
	private static final int GRID_OFFSET_Y = 87;

	private static final int JAR_TEX_W = 32;
	private static final int JAR_TEX_H = 38;
	private static final int JAR_DRAW_W = 48;
	private static final int JAR_DRAW_H = 57;
	private static final int JAR_OFFSET_X = (PANEL_WIDTH - JAR_DRAW_W) / 2;
	private static final int JAR_OFFSET_Y = 8;

	private static final int BAR_X = 7;
	private static final int BAR_Y = 71;
	private static final int BAR_W = 72;
	private static final int BAR_H = 10;

	private static final Identifier COIN_JAR_EMPTY = TikTokSimpleInteraction.id("textures/gui/coin_jar_empty.png");
	private static final Identifier COIN_JAR_COINS = TikTokSimpleInteraction.id("textures/gui/coin_jar_coins.png");

	private static int currentPage = 0;

	private GiftVaultPanelRenderer() {
	}

	public static int getPanelX(int invLeftPos, int invImageWidth) {
		return invLeftPos + invImageWidth + PANEL_GAP;
	}

	public static int getPanelY(int invTopPos) {
		return invTopPos;
	}

	public static boolean isMouseOverPanel(double mouseX, double mouseY, int invLeftPos, int invTopPos, int invImageWidth) {
		int px = getPanelX(invLeftPos, invImageWidth);
		int py = getPanelY(invTopPos);
		return mouseX >= px && mouseX <= px + PANEL_WIDTH && mouseY >= py && mouseY <= py + PANEL_HEIGHT;
	}

	public static boolean handleMouseClick(double mouseX, double mouseY, int button, int invLeftPos, int invTopPos, int invImageWidth) {
		if (button != 0 || !isMouseOverPanel(mouseX, mouseY, invLeftPos, invTopPos, invImageWidth)) {
			return false;
		}
		int totalPages = getTotalPages();
		if (totalPages > 1) {
			int px = getPanelX(invLeftPos, invImageWidth);
			int py = getPanelY(invTopPos);
			// Previous page button (<) top-left of jar area
			if (mouseX >= px + 5 && mouseX <= px + 17 && mouseY >= py + 5 && mouseY <= py + 17) {
				currentPage = Math.max(0, currentPage - 1);
				return true;
			}
			// Next page button (>) top-right of jar area
			if (mouseX >= px + PANEL_WIDTH - 17 && mouseX <= px + PANEL_WIDTH - 5 && mouseY >= py + 5 && mouseY <= py + 17) {
				currentPage = Math.min(totalPages - 1, currentPage + 1);
				return true;
			}
		}
		return true;
	}

	public static void render(
		GuiGraphicsExtractor graphics,
		int invLeftPos,
		int invTopPos,
		int invImageWidth,
		int mouseX,
		int mouseY
	) {
		int px = getPanelX(invLeftPos, invImageWidth);
		int py = getPanelY(invTopPos);
		Font font = Minecraft.getInstance().font;

		// 1) Outer beveled Minecraft-style container frame
		drawMinecraftPanel(graphics, px, py, PANEL_WIDTH, PANEL_HEIGHT);

		// 2) Top inner recessed display area behind the Coin Jar
		drawBeveledInset(graphics, px + 5, py + 5, PANEL_WIDTH - 10, 62, 0xFFB8B8B8);

		// 3) Pixel-art Coin Jar filling dynamically from bottom to top
		double fillRatio = ClientVaultState.getFillRatio();
		int jarX = px + JAR_OFFSET_X;
		int jarY = py + JAR_OFFSET_Y;

		// Draw coins layer clipped from bottom up inside the glass jar interior (texture rows y=13..35)
		if (ClientVaultState.getTotalCoins() > 0) {
			// Always show at least a tiny base layer of coins once >= 1 coin is in the jar
			double visualFill = Math.max(0.14, fillRatio);
			int interiorTopTexY = 13;
			int interiorBottomTexY = 35;
			int interiorHeightTex = interiorBottomTexY - interiorTopTexY; // 22 texels
			int visibleTexRows = Math.max(1, (int) Math.round(interiorHeightTex * visualFill));
			int srcStartY = interiorBottomTexY - visibleTexRows;

			int drawOffsetY = Math.round(srcStartY * ((float) JAR_DRAW_H / JAR_TEX_H));
			int drawHeight = Math.round(visibleTexRows * ((float) JAR_DRAW_H / JAR_TEX_H));

			graphics.blit(
				RenderPipelines.GUI_TEXTURED,
				COIN_JAR_COINS,
				jarX,
				jarY + drawOffsetY,
				0.0F,
				(float) srcStartY,
				JAR_DRAW_W,
				drawHeight,
				JAR_TEX_W,
				visibleTexRows,
				JAR_TEX_W,
				JAR_TEX_H
			);
		}

		// Overlay glass jar shell & highlights on top of coins
		graphics.blit(
			RenderPipelines.GUI_TEXTURED,
			COIN_JAR_EMPTY,
			jarX,
			jarY,
			0.0F,
			0.0F,
			JAR_DRAW_W,
			JAR_DRAW_H,
			JAR_TEX_W,
			JAR_TEX_H,
			JAR_TEX_W,
			JAR_TEX_H
		);

		// 4) Green Coin Progress Bar (right below the Coin Jar)
		int barX = px + BAR_X;
		int barY = py + BAR_Y;
		drawProgressBar(graphics, barX, barY, BAR_W, BAR_H, fillRatio);

		// 5) Optional page arrows if >16 unique gift stacks exist
		List<GiftVaultEntry> entries = ClientVaultState.getEntries();
		int totalPages = getTotalPages();
		if (currentPage >= totalPages) {
			currentPage = Math.max(0, totalPages - 1);
		}
		if (totalPages > 1) {
			drawMiniPageButton(graphics, font, px + 6, py + 6, "<", currentPage > 0, mouseX, mouseY);
			drawMiniPageButton(graphics, font, px + PANEL_WIDTH - 16, py + 6, ">", currentPage < totalPages - 1, mouseX, mouseY);
		}

		// 6) 4x4 Gift Vault Slots (16 classic sunken slots)
		int startIndex = currentPage * SLOTS_PER_PAGE;
		GiftVaultEntry hoveredEntry = null;

		for (int row = 0; row < GRID_ROWS; row++) {
			for (int col = 0; col < GRID_COLS; col++) {
				int slotX = px + GRID_OFFSET_X + col * SLOT_SIZE;
				int slotY = py + GRID_OFFSET_Y + row * SLOT_SIZE;
				drawMinecraftSlot(graphics, slotX, slotY);

				int entryIdx = startIndex + row * GRID_COLS + col;
				GiftVaultEntry entry = (entryIdx < entries.size()) ? entries.get(entryIdx) : null;

				if (entry != null) {
					Identifier iconTex = GiftTextureCache.getTextureForGift(
						entry.getGiftId(),
						entry.getGiftName(),
						entry.getCoinsEach(),
						entry.getImageUrl()
					);
					// Render the cached TikTok gift image cleanly inside the 16x16 slot interior
					graphics.blit(
						RenderPipelines.GUI_TEXTURED,
						iconTex,
						slotX + 1,
						slotY + 1,
						0.0F,
						0.0F,
						16,
						16,
						16,
						16
					);

					// Draw piled-up amount in bottom-right of slot (like vanilla stack counts)
					if (entry.getAmount() > 1) {
						String countText = formatCompactAmount(entry.getAmount());
						int textWidth = font.width(countText);
						graphics.text(
							font,
							countText,
							slotX + 17 - textWidth,
							slotY + 9,
							0xFFFFFFFF,
							true
						);
					}
				}

				boolean hovered = mouseX >= slotX + 1 && mouseX < slotX + 17
					&& mouseY >= slotY + 1 && mouseY < slotY + 17;
				if (hovered) {
					graphics.fill(slotX + 1, slotY + 1, slotX + 17, slotY + 17, 0x80FFFFFF);
					if (entry != null) {
						hoveredEntry = entry;
					}
				}
			}
		}

		// 7) Tooltips (slot tooltip takes priority, otherwise Coin Jar / Progress Bar tooltip)
		if (hoveredEntry != null) {
			List<Component> tooltip = List.of(
				Component.literal(hoveredEntry.getDisplayItemName()).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD),
				Component.literal("Gift: ").withStyle(ChatFormatting.GRAY)
					.append(Component.literal(hoveredEntry.getGiftName()).withStyle(ChatFormatting.WHITE)),
				Component.literal("Amount: ").withStyle(ChatFormatting.GRAY)
					.append(Component.literal(String.valueOf(hoveredEntry.getAmount())).withStyle(ChatFormatting.YELLOW)),
				Component.literal("Coins: ").withStyle(ChatFormatting.GRAY)
					.append(Component.literal(hoveredEntry.getTotalCoins() + " (" + hoveredEntry.getCoinsEach() + " each)")
						.withStyle(ChatFormatting.GOLD)),
				Component.literal("Gift ID: " + hoveredEntry.getGiftId()).withStyle(ChatFormatting.DARK_GRAY)
			);
			graphics.setComponentTooltipForNextFrame(font, tooltip, mouseX, mouseY);
		} else if (mouseX >= px + 5 && mouseX <= px + PANEL_WIDTH - 5 && mouseY >= py + 5 && mouseY <= barY + BAR_H) {
			long coins = ClientVaultState.getTotalCoins();
			long goal = ClientVaultState.getCoinGoal();
			int pct = (int) Math.round(fillRatio * 100.0);
			List<Component> jarTooltip = List.of(
				Component.literal("TikTok Coin Jar").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
				Component.literal("Coins: ").withStyle(ChatFormatting.GRAY)
					.append(Component.literal(coins + " / " + goal + " (" + pct + "%)").withStyle(ChatFormatting.GREEN)),
				Component.literal("Stored Gift Stacks: ").withStyle(ChatFormatting.GRAY)
					.append(Component.literal(String.valueOf(entries.size())).withStyle(ChatFormatting.AQUA))
			);
			graphics.setComponentTooltipForNextFrame(font, jarTooltip, mouseX, mouseY);
		}
	}

	private static int getTotalPages() {
		int size = ClientVaultState.getEntries().size();
		return Math.max(1, (size + SLOTS_PER_PAGE - 1) / SLOTS_PER_PAGE);
	}

	private static String formatCompactAmount(int amount) {
		if (amount >= 1_000_000) {
			return (amount / 1_000_000) + "M";
		}
		if (amount >= 10_000) {
			return (amount / 1_000) + "k";
		}
		return String.valueOf(amount);
	}

	private static void drawMinecraftPanel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		// Outer black border
		g.fill(x, y, x + w, y + h, 0xFF000000);
		// Main gray body
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFFC6C6C6);
		// Top & left bright bevel highlight
		g.fill(x + 1, y + 1, x + w - 2, y + 3, 0xFFFFFFFF);
		g.fill(x + 1, y + 1, x + 3, y + h - 2, 0xFFFFFFFF);
		// Bottom & right dark bevel shadow
		g.fill(x + 2, y + h - 3, x + w - 1, y + h - 1, 0xFF555555);
		g.fill(x + w - 3, y + 2, x + w - 1, y + h - 1, 0xFF555555);
		// Corner transition pixels
		g.fill(x + w - 3, y + 1, x + w - 1, y + 3, 0xFFC6C6C6);
		g.fill(x + 1, y + h - 3, x + 3, y + h - 1, 0xFFC6C6C6);
	}

	private static void drawBeveledInset(GuiGraphicsExtractor g, int x, int y, int w, int h, int fillColor) {
		g.fill(x, y, x + w, y + h, fillColor);
		g.fill(x, y, x + w - 1, y + 1, 0xFF555555);
		g.fill(x, y, x + 1, y + h - 1, 0xFF555555);
		g.fill(x + 1, y + h - 1, x + w, y + h, 0xFFFFFFFF);
		g.fill(x + w - 1, y + 1, x + w, y + h, 0xFFFFFFFF);
	}

	private static void drawProgressBar(GuiGraphicsExtractor g, int x, int y, int w, int h, double fillRatio) {
		// Outer crisp dark border (matching the reference image's green coin bar)
		g.fill(x, y, x + w, y + h, 0xFF1E1E1E);
		// Inner dark track
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF3E3E3E);

		int innerW = w - 2;
		int fillW = (int) Math.round(innerW * Math.max(0.0, Math.min(1.0, fillRatio)));
		if (fillW > 0) {
			// Main vivid green bar
			g.fill(x + 1, y + 1, x + 1 + fillW, y + h - 1, 0xFF2EC724);
			// Top bright highlight stripe
			g.fill(x + 1, y + 1, x + 1 + fillW, y + 3, 0xFF62EB4C);
			// Bottom subtle shade stripe
			g.fill(x + 1, y + h - 3, x + 1 + fillW, y + h - 1, 0xFF1F9A18);
		}
	}

	private static void drawMinecraftSlot(GuiGraphicsExtractor g, int x, int y) {
		// Classic Minecraft sunken 18x18 inventory slot
		g.fill(x, y, x + SLOT_SIZE, y + SLOT_SIZE, 0xFF8B8B8B);
		// Dark top & left inner border
		g.fill(x, y, x + SLOT_SIZE - 1, y + 1, 0xFF373737);
		g.fill(x, y, x + 1, y + SLOT_SIZE - 1, 0xFF373737);
		// White bottom & right outer highlight
		g.fill(x + 1, y + SLOT_SIZE - 1, x + SLOT_SIZE, y + SLOT_SIZE, 0xFFFFFFFF);
		g.fill(x + SLOT_SIZE - 1, y + 1, x + SLOT_SIZE, y + SLOT_SIZE, 0xFFFFFFFF);
	}

	private static void drawMiniPageButton(
		GuiGraphicsExtractor g,
		Font font,
		int x,
		int y,
		String label,
		boolean enabled,
		int mouseX,
		int mouseY
	) {
		boolean hovered = enabled && mouseX >= x && mouseX < x + 10 && mouseY >= y && mouseY < y + 11;
		int bg = !enabled ? 0xFF8A8A8A : (hovered ? 0xFFD8D8D8 : 0xFFAFAFAF);
		g.fill(x, y, x + 10, y + 11, 0xFF373737);
		g.fill(x + 1, y + 1, x + 9, y + 10, bg);
		int color = enabled ? 0xFF202020 : 0xFF606060;
		g.text(font, label, x + 3, y + 2, color, false);
	}
}
