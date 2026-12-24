package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class GoalHistoryTest
{
	private static String e(String pom, String goal)
	{
		return GoalHistory.entry(pom, goal);
	}

	@Test
	void entryRoundTrip()
	{
		String entry = e("/a/b/pom.xml", "clean install -DskipTests");
		assertEquals("/a/b/pom.xml", GoalHistory.pomOf(entry));
		assertEquals("clean install -DskipTests", GoalHistory.goalOf(entry));
	}

	@Test
	void recentsKeepOnlyTenNewestFirst()
	{
		GoalHistory h = new GoalHistory();
		for (int i = 1; i <= 15; i++)
			h.addRecent(e("/p/pom.xml", "goal" + i));
		assertEquals(10, h.recents().size());
		assertEquals(e("/p/pom.xml", "goal15"), h.recents().get(0));
		assertEquals(e("/p/pom.xml", "goal6"), h.recents().get(9));
	}

	@Test
	void recentDuplicateMovesToFront()
	{
		GoalHistory h = new GoalHistory();
		h.addRecent(e("/p/pom.xml", "a"));
		h.addRecent(e("/p/pom.xml", "b"));
		h.addRecent(e("/p/pom.xml", "a"));
		assertEquals(List.of(e("/p/pom.xml", "a"), e("/p/pom.xml", "b")), h.recents());
	}

	@Test
	void loadTruncatesOldOversizedRecentList()
	{
		StringBuilder sb = new StringBuilder();
		for (int i = 1; i <= 25; i++)
			sb.append(e("/p/pom.xml", "g" + i)).append(GoalHistory.LIST_SEP);
		GoalHistory h = new GoalHistory();
		h.load("", sb.toString());
		assertEquals(10, h.recents().size());
		assertEquals(e("/p/pom.xml", "g1"), h.recents().get(0), "저장된 순서(최근이 앞)를 유지하고 뒤쪽을 버린다");
	}

	@Test
	void loadIgnoresMalformedLinesAndDuplicates()
	{
		GoalHistory h = new GoalHistory();
		h.load("garbage\n" + e("/p/pom.xml", "x") + "\n\n\tnopath", e("/p/pom.xml", "y") + "\n" + e("/p/pom.xml", "y"));
		assertEquals(Set.of(e("/p/pom.xml", "x")), h.favorites());
		assertEquals(List.of(e("/p/pom.xml", "y")), h.recents());
	}

	@Test
	void serializeAndLoadRoundTrip()
	{
		GoalHistory a = new GoalHistory();
		a.toggleFavorite(e("/a/pom.xml", "compile"));
		a.toggleFavorite(e("/b/pom.xml", "test"));
		a.addRecent(e("/a/pom.xml", "package"));
		a.addRecent(e("/b/pom.xml", "verify"));
		GoalHistory b = new GoalHistory();
		b.load(a.serializeFavorites(), a.serializeRecents());
		assertEquals(List.copyOf(a.favorites()), List.copyOf(b.favorites()));
		assertEquals(a.recents(), b.recents());
	}

	@Test
	void toggleFavorite()
	{
		GoalHistory h = new GoalHistory();
		String entry = e("/a/pom.xml", "compile");
		assertTrue(h.toggleFavorite(entry));
		assertTrue(h.isFavorite(entry));
		assertFalse(h.toggleFavorite(entry));
		assertFalse(h.isFavorite(entry));
	}

	@Test
	void pruneRemovesEntriesOfDeletedPomFromBothLists()
	{
		GoalHistory h = new GoalHistory();
		h.toggleFavorite(e("/gone/pom.xml", "compile"));
		h.toggleFavorite(e("/keep/pom.xml", "compile"));
		h.addRecent(e("/gone/pom.xml", "package"));
		h.addRecent(e("/keep/pom.xml", "package"));
		assertTrue(h.prune(path -> path.startsWith("/keep")));
		assertEquals(Set.of(e("/keep/pom.xml", "compile")), h.favorites());
		assertEquals(List.of(e("/keep/pom.xml", "package")), h.recents());
		assertFalse(h.prune(path -> path.startsWith("/keep")), "더 지울 것이 없으면 false");
	}

	@Test
	void rekeyMapsPomPathsMergesDuplicatesAndKeepsOrder()
	{
		GoalHistory h = new GoalHistory();
		h.toggleFavorite(GoalHistory.entry("/link/pom.xml", "install"));
		h.toggleFavorite(GoalHistory.entry("/real/pom.xml", "install"));
		h.addRecent(GoalHistory.entry("/real/pom.xml", "test"));
		h.addRecent(GoalHistory.entry("/link/pom.xml", "test"));
		h.addRecent(GoalHistory.entry("/other/pom.xml", "clean"));

		assertTrue(h.rekey(p -> p.replace("/link/", "/real/")));
		assertEquals(java.util.List.of(GoalHistory.entry("/real/pom.xml", "install")), new java.util.ArrayList<>(h.favorites()));
		assertEquals(
			java.util.List.of(GoalHistory.entry("/other/pom.xml", "clean"), GoalHistory.entry("/real/pom.xml", "test")),
			h.recents());
		assertFalse(h.rekey(p -> p), "바뀐 게 없으면 false");
	}

	@Test
	void editingFavoriteKeepsPositionAndName()
	{
		GoalHistory h = new GoalHistory();
		h.toggleFavorite(e("/p", "clean"));
		h.toggleFavorite(e("/p", "test"));
		h.putFavorite(e("/p", "clean"), e("/p", "clean install -Pdev"), "  dev\tbuild ");
		assertEquals(List.of(e("/p", "clean install -Pdev"), e("/p", "test")), List.copyOf(h.favorites()));
		assertEquals("dev build", h.nameOf(e("/p", "clean install -Pdev")));

		h.putFavorite(e("/p", "clean install -Pdev"), e("/p", "clean install -Pdev"), "");
		assertEquals(null, h.nameOf(e("/p", "clean install -Pdev")));
	}

	@Test
	void editingFavoriteIntoAnotherOneMergesThem()
	{
		GoalHistory h = new GoalHistory();
		h.toggleFavorite(e("/p", "a"));
		h.toggleFavorite(e("/p", "b"));
		h.toggleFavorite(e("/p", "c"));
		h.putFavorite(e("/p", "c"), e("/p", "a"), "x");
		assertEquals(List.of(e("/p", "b"), e("/p", "a")), List.copyOf(h.favorites()));
		assertEquals("x", h.nameOf(e("/p", "a")));
	}

	@Test
	void favoriteNamesSurviveSaveRekeyAndAreDroppedWithTheFavorite()
	{
		GoalHistory h = new GoalHistory();
		h.putFavorite(null, e("/p", "clean"), "one");
		h.putFavorite(null, e("/q", "test"), "two");
		GoalHistory loaded = new GoalHistory();
		loaded.load(h.serializeFavorites(), h.serializeRecents());
		loaded.loadNames(h.serializeNames());
		assertEquals("one", loaded.nameOf(e("/p", "clean")));

		loaded.rekey(p -> "/real" + p);
		assertEquals("one", loaded.nameOf(e("/real/p", "clean")));
		loaded.prune(p -> p.equals("/real/p"));
		assertEquals(e("/real/p", "clean") + "\tone", loaded.serializeNames());
		loaded.toggleFavorite(e("/real/p", "clean"));
		assertEquals("", loaded.serializeNames());
	}

	@Test
	void numbersAndMovesFavorites()
	{
		GoalHistory history = new GoalHistory();
		List.of("p\ta", "p\tb", "p\tc").forEach(history::toggleFavorite);
		history.putFavorite("p\tc", "p\tc", "name");
		assertEquals("p\tb", history.favorite(2));
		assertEquals(null, history.favorite(0));
		assertEquals(null, history.favorite(4));
		assertEquals(0, history.numberOf("p\tx"));

		history.moveFavorite("p\tc", 1);
		history.moveFavorite("p\tx", 1);
		assertEquals(List.of("p\tc", "p\ta", "p\tb"), List.copyOf(history.favorites()));
		assertEquals("name", history.nameOf("p\tc"));
		history.moveFavorite("p\tc", 9);
		assertEquals(3, history.numberOf("p\tc"));
	}
}
