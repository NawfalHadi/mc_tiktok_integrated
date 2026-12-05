package com.tiktoksimpleinteraction.gift;

import com.tiktoksimpleinteraction.vault.GiftVaultEntry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Generates an auto-signed Written Book titled with the stream date containing
 * the formatted list of gifts collected during the Coin Jar cycle:
 *
 *   12 July 2026 stream
 *   - @username gifting Rose 5x
 *   - @username gifting Galaxy 1x
 *   - @username_2 gifting Galaxy 4x
 */
public final class StreamGiftBookBuilder {
	private static final DateTimeFormatter TITLE_DATE_FORMAT =
		DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
	private static final int MAX_BOOK_TITLE_LEN = 32;
	private static final int MAX_LINES_PER_PAGE = 12;
	private static final int APPROX_CHARS_PER_LINE = 18;

	private StreamGiftBookBuilder() {
	}

	public static ItemStack createSignedStreamBook(
		List<GiftVaultEntry> entries,
		long totalCoins,
		@Nullable String streamerName
	) {
		LocalDate today = LocalDate.now();
		String dateText = today.format(TITLE_DATE_FORMAT);
		String title = dateText.length() <= MAX_BOOK_TITLE_LEN
			? dateText
			: dateText.substring(0, MAX_BOOK_TITLE_LEN);

		String author = (streamerName != null && !streamerName.isBlank())
			? "@" + streamerName
			: "TikTok Live";

		List<Filterable<Component>> pages = buildPages(dateText, entries, totalCoins);

		ItemStack book = new ItemStack(Items.WRITTEN_BOOK, 1);
		WrittenBookContent content = new WrittenBookContent(
			Filterable.passThrough(title),
			author,
			0,
			pages,
			true
		);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, content);
		return book;
	}

	/**
	 * Creates an auto-signed Written Book for a pinned comment or viewer Q&A question.
	 */
	public static ItemStack createSignedNoteBook(
		String bookTitle,
		String headerLabel,
		String senderHandle,
		String bodyText
	) {
		String safeTitle = (bookTitle == null || bookTitle.isBlank()) ? "Pinned Note" : bookTitle.trim();
		if (safeTitle.length() > MAX_BOOK_TITLE_LEN) {
			safeTitle = safeTitle.substring(0, MAX_BOOK_TITLE_LEN);
		}
		String cleanSender = (senderHandle == null || senderHandle.isBlank()) ? "viewer" : senderHandle.trim();
		if (cleanSender.startsWith("@")) {
			cleanSender = cleanSender.substring(1);
		}
		String safeBody = (bodyText == null || bodyText.isBlank()) ? "(empty message)" : bodyText.trim();

		LocalDate today = LocalDate.now();
		String dateText = today.format(TITLE_DATE_FORMAT);

		List<Filterable<Component>> pages = new ArrayList<>();
		// Paginate long messages cleanly (~160 chars per page after page 1 header)
		int firstPageBudget = 130;
		int nextPageBudget = 190;

		List<String> chunks = splitIntoPageChunks(safeBody, firstPageBudget, nextPageBudget);
		for (int i = 0; i < chunks.size(); i++) {
			MutableComponent page = Component.empty();
			if (i == 0) {
				page.append(Component.literal(headerLabel + "\n").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD))
					.append(Component.literal("From: @" + cleanSender + "\n").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.BOLD))
					.append(Component.literal(dateText + "\n\n").withStyle(ChatFormatting.DARK_GRAY));
			}
			page.append(Component.literal(chunks.get(i)).withStyle(ChatFormatting.BLACK));
			pages.add(Filterable.passThrough(page));
		}

		ItemStack book = new ItemStack(Items.WRITTEN_BOOK, 1);
		WrittenBookContent content = new WrittenBookContent(
			Filterable.passThrough(safeTitle),
			"@" + cleanSender,
			0,
			pages,
			true
		);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, content);
		return book;
	}

	private static List<String> splitIntoPageChunks(String text, int firstBudget, int nextBudget) {
		List<String> chunks = new ArrayList<>();
		int pos = 0;
		int budget = firstBudget;
		while (pos < text.length()) {
			int remaining = text.length() - pos;
			if (remaining <= budget) {
				chunks.add(text.substring(pos).trim());
				break;
			}
			int cut = pos + budget;
			int lastSpace = text.lastIndexOf(' ', cut);
			if (lastSpace > pos + budget / 2) {
				cut = lastSpace;
			}
			chunks.add(text.substring(pos, cut).trim());
			pos = cut;
			while (pos < text.length() && text.charAt(pos) == ' ') {
				pos++;
			}
			budget = nextBudget;
		}
		if (chunks.isEmpty()) {
			chunks.add("");
		}
		return chunks;
	}

	private static List<Filterable<Component>> buildPages(
		String dateText,
		List<GiftVaultEntry> entries,
		long totalCoins
	) {
		List<Filterable<Component>> pages = new ArrayList<>();
		MutableComponent currentPage = Component.empty();
		int linesUsed = 0;

		// Header on page 1: "<date> stream"
		String headerLine = dateText + " stream";
		currentPage.append(Component.literal(headerLine + "\n\n").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD));
		linesUsed += estimateLines(headerLine) + 1;

		if (entries.isEmpty()) {
			currentPage.append(Component.literal("No gifts recorded in this jar cycle.\n").withStyle(ChatFormatting.DARK_GRAY));
			linesUsed += 2;
		} else {
			for (GiftVaultEntry entry : entries) {
				String bulletText = "- @" + entry.getSenderHandle()
					+ " gifting " + entry.getGiftName()
					+ " " + entry.getAmount() + "x";
				int neededLines = estimateLines(bulletText);

				if (linesUsed + neededLines > MAX_LINES_PER_PAGE && linesUsed > 0) {
					pages.add(Filterable.passThrough(currentPage));
					currentPage = Component.empty();
					linesUsed = 0;
				}

				currentPage.append(Component.literal("- ").withStyle(ChatFormatting.DARK_GRAY))
					.append(Component.literal("@" + entry.getSenderHandle()).withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.BOLD))
					.append(Component.literal(" gifting ").withStyle(ChatFormatting.BLACK))
					.append(Component.literal(entry.getGiftName() + " " + entry.getAmount() + "x\n").withStyle(ChatFormatting.DARK_GREEN));
				linesUsed += neededLines;
			}
		}

		// Summary footer on last page
		String totalLine = "Total: " + totalCoins + " coins";
		if (linesUsed + 2 > MAX_LINES_PER_PAGE && linesUsed > 0) {
			pages.add(Filterable.passThrough(currentPage));
			currentPage = Component.empty();
		} else {
			currentPage.append(Component.literal("\n"));
		}
		currentPage.append(Component.literal(totalLine).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
		pages.add(Filterable.passThrough(currentPage));

		return pages;
	}

	private static int estimateLines(String text) {
		if (text == null || text.isEmpty()) {
			return 1;
		}
		return Math.max(1, (int) Math.ceil((double) text.length() / APPROX_CHARS_PER_LINE));
	}
}
