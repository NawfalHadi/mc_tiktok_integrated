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
 * - Bottom: Scrollable 4x4 grid of 16 visible slots + vertical scrollbar (mouse wheel + click/drag)
 */
public final class GiftVaultPanelRenderer {
	public static final int PANEL_WIDTH = 94;
	public static final int PANEL_HEIGHT = 166;
	private static final int PANEL_GAP = 4;

	private static final int GRID_COLS = 4;
	private static final int GRID_ROWS = 4;
	private static final int SLOT_SIZE = 18;
	private static final int GRID_OFFSET_X = 7;
	private static final int GRID_OFFSET_Y = 87;
	private static final int GRID_HEIGHT = GRID_ROWS * SLOT_SIZE; // 72

	private static final int SCROLLBAR_X = 81;
	private static final int SCROLLBAR_Y = GRID_OFFSET_Y;
	private static final int SCROLLBAR_W = 7;
	private static final int SCROLLBAR_H = GRID_HEIGHT;

	private static final int JAR_TEX_W = 32;
	private static final int JAR_TEX_H = 38;
	private static final int JAR_DRAW_W = 48;
	private static final int JAR_DRAW_H = 57;
	private static final int JAR_OFFSET_X = (PANEL_WIDTH - JAR_DRAW_W) / 2;
	private static final int JAR_OFFSET_Y = 8;

	private static final int BAR_X = 7;
	private static final int BAR_Y = 71;
	private static final int BAR_W = 80;
	private static final int BAR_H = 10;

	private static final Identifier COIN_JAR_EMPTY = TikTokSimpleInteraction.id("textures/gui/coin_jar_empty.png");
	private static final Identifier COIN_JAR_COINS = TikTokSimpleInteraction.id("textures/gui/coin_jar_coins.png");

	private static int scrollRow = 0;
	private static boolean draggingScrollbar = false;

	private GiftVaultPanelRenderer() {
	}

	public static void resetScroll() {
		scrollRow = 0;
		draggingScrollbar = false;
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

	public static boolean handleMouseScroll(double mouseX, double mouseY, double scrollY, int invLeftPos, int invTopPos, int invImageWidth) {
		if (!isMouseOverPanel(mouseX, mouseY, invLeftPos, invTopPos, invImageWidth)) {
			return false;
		}
		int maxScroll = getMaxScrollRow();
		if (maxScroll <= 0) {
			scrollRow = 0;
			return true;
		}
		if (scrollY > 0) {
			scrollRow = Math.max(0, scrollRow - 1);
		} else if (scrollY < 0) {
			scrollRow = Math.min(maxScroll, scrollRow + 1);
		}
		return true;
	}

	public static boolean handleMouseClick(double mouseX, double mouseY, int button, int invLeftPos, int invTopPos, int invImageWidth) {
		if (button != 0 || !isMouseOverPanel(mouseX, mouseY, invLeftPos, invTopPos, invImageWidth)) {
			return false;
		}
		int px = getPanelX(invLeftPos, invImageWidth);
		int py = getPanelY(invTopPos);
		int sbX = px + SCROLLBAR_X;
		int sbY = py + SCROLLBAR_Y;
		if (mouseX >= sbX && mouseX <= sbX + SCROLLBAR_W && mouseY >= sbY && mouseY <= sbY + SCROLLBAR_H) {
			if (getMaxScrollRow() > 0) {
				draggingScrollbar = true;
				updateScrollFromMouseY(mouseY, py);
			}
			return true;
		}
		return true;
	}

	public static boolean handleMouseDrag(double mouseY, int button, int invTopPos) {
		if (!draggingScrollbar || button != 0) {
			return false;
		}
		updateScrollFromMouseY(mouseY, getPanelY(invTopPos));
		return true;
	}

	public static void handleMouseRelease() {
		draggingScrollbar = false;
	}

	private static void updateScrollFromMouseY(double mouseY, int panelY) {
		int maxScroll = getMaxScrollRow();
		if (maxScroll <= 0) {
			scrollRow = 0;
			return;
		}
		int trackTop = panelY + SCROLLBAR_Y + 1;
		int trackInnerH = SCROLLBAR_H - 2;
		int thumbH = getThumbHeight(trackInnerH);
		int movable = Math.max(1, trackInnerH - thumbH);
		double ratio = (mouseY - trackTop - thumbH / 2.0) / movable;
		ratio = Math.max(0.0, Math.min(1.0, ratio));
		scrollRow = (int) Math.round(ratio * maxScroll);
	}

	private static int getTotalRows() {
		int size = ClientVaultState.getEntries().size();
		return Math.max(GRID_ROWS, (size + GRID_COLS - 1) / GRID_COLS);
	}

	private static int getMaxScrollRow() {
		return Math.max(0, getTotalRows() - GRID_ROWS);
	}

	private static int getThumbHeight(int trackInnerH) {
		int totalRows = getTotalRows();
		if (totalRows <= GRID_ROWS) {
			return trackInnerH;
		}
		return Math.max(12, (int) Math.round(trackInnerH * ((double) GRID_ROWS / totalRows)));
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

		// Clamp scrollRow in case entries were cleared/reset
		int maxScroll = getMaxScrollRow();
		if (scrollRow > maxScroll) {
			scrollRow = maxScroll;
		}
		if (scrollRow < 0) {
			scrollRow = 0;
		}

		// 1) Outer beveled Minecraft-style container frame
		drawMinecraftPanel(graphics, px, py, PANEL_WIDTH, PANEL_HEIGHT);

		// 2) Top inner recessed display area behind the Coin Jar
		drawBeveledInset(graphics, px + 5, py + 5, PANEL_WIDTH - 10, 62, 0xFFB8B8B8);

		// 3) Pixel-art Coin Jar filling dynamically from bottom to top
		double fillRatio = ClientVaultState.getFillRatio();
		int jarX = px + JAR_OFFSET_X;
		int jarY = py + JAR_OFFSET_Y;

		if (ClientVaultState.getTotalCoins() > 0) {
			double visualFill = Math.max(0.14, fillRatio);
			int interiorTopTexY = 13;
			int interiorBottomTexY = 35;
			int interiorHeightTex = interiorBottomTexY - interiorTopTexY;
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

		// 4) Green Coin Progress Bar
		int barX = px + BAR_X;
		int barY = py + BAR_Y;
		drawProgressBar(graphics, barX, barY, BAR_W, BAR_H, fillRatio);

		// 5) Scrollable 4x4 Gift Vault Slots
		List<GiftVaultEntry> entries = ClientVaultState.getEntries();
		int startIndex = scrollRow * GRID_COLS;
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

		// 6) Vertical Scrollbar right next to the 4x4 grid
		drawScrollbar(graphics, px + SCROLLBAR_X, py + SCROLLBAR_Y, mouseX, mouseY, maxScroll);

		// 7) Tooltips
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
					.append(Component.literal(String.valueOf(entries.size())).withStyle(ChatFormatting.AQUA)),
				Component.literal("Fill the jar for a Villager Parade & Gift Book!").withStyle(ChatFormatting.DARK_GRAY)
			);
			graphics.setComponentTooltipForNextFrame(font, jarTooltip, mouseX, mouseY);
		}
	}

	private static void drawScrollbar(GuiGraphicsExtractor g, int x, int y, int mouseX, int mouseY, int maxScroll) {
		// Sunken scrollbar track
		drawBeveledInset(g, x, y, SCROLLBAR_W, SCROLLBAR_H, 0xFF6E6E6E);

		int trackInnerX = x + 1;
		int trackInnerY = y + 1;
		int trackInnerW = SCROLLBAR_W - 2;
		int trackInnerH = SCROLLBAR_H - 2;

		int thumbH = getThumbHeight(trackInnerH);
		int thumbY = trackInnerY;
		if (maxScroll > 0) {
			int movable = Math.max(0, trackInnerH - thumbH);
			thumbY = trackInnerY + (int) Math.round(((double) scrollRow / maxScroll) * movable);
		}

		boolean canScroll = maxScroll > 0;
		boolean hovered = canScroll && mouseX >= x && mouseX <= x + SCROLLBAR_W && mouseY >= thumbY && mouseY <= thumbY + thumbH;
		int bodyColor = !canScroll ? 0xFF8C8C8C : (draggingScrollbar || hovered ? 0xFFE0E0E0 : 0xFFC6C6C6);
		int highlight = !canScroll ? 0xFFA0A0A0 : 0xFFFFFFFF;
		int shadow = 0xFF555555;

		g.fill(trackInnerX, thumbY, trackInnerX + trackInnerW, thumbY + thumbH, bodyColor);
		g.fill(trackInnerX, thumbY, trackInnerX + trackInnerW, thumbY + 1, highlight);
		g.fill(trackInnerX, thumbY, trackInnerX + 1, thumbY + thumbH, highlight);
		g.fill(trackInnerX, thumbY + thumbH - 1, trackInnerX + trackInnerW, thumbY + thumbH, shadow);
		g.fill(trackInnerX + trackInnerW - 1, thumbY, trackInnerX + trackInnerW, thumbY + thumbH, shadow);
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
		g.fill(x, y, x + w, y + h, 0xFF000000);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFFC6C6C6);
		g.fill(x + 1, y + 1, x + w - 2, y + 3, 0xFFFFFFFF);
		g.fill(x + 1, y + 1, x + 3, y + h - 2, 0xFFFFFFFF);
		g.fill(x + 2, y + h - 3, x + w - 1, y + h - 1, 0xFF555555);
		g.fill(x + w - 3, y + 2, x + w - 1, y + h - 1, 0xFF555555);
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
		g.fill(x, y, x + w, y + h, 0xFF1E1E1E);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF3E3E3E);

		int innerW = w - 2;
		int fillW = (int) Math.round(innerW * Math.max(0.0, Math.min(1.0, fillRatio)));
		if (fillW > 0) {
			g.fill(x + 1, y + 1, x + 1 + fillW, y + h - 1, 0xFF2EC724);
			g.fill(x + 1, y + 1, x + 1 + fillW, y + 3, 0xFF62EB4C);
			g.fill(x + 1, y + h - 3, x + 1 + fillW, y + h - 1, 0xFF1F9A18);
		}
	}

	private static void drawMinecraftSlot(GuiGraphicsExtractor g, int x, int y) {
		g.fill(x, y, x + SLOT_SIZE, y + SLOT_SIZE, 0xFF8B8B8B);
		g.fill(x, y, x + SLOT_SIZE - 1, y + 1, 0xFF373737);
		g.fill(x, y, x + 1, y + SLOT_SIZE - 1, 0xFF373737);
		g.fill(x + 1, y + SLOT_SIZE - 1, x + SLOT_SIZE, y + SLOT_SIZE, 0xFFFFFFFF);
		g.fill(x + SLOT_SIZE - 1, y + 1, x + SLOT_SIZE, y + SLOT_SIZE, 0xFFFFFFFF);
	}
}
