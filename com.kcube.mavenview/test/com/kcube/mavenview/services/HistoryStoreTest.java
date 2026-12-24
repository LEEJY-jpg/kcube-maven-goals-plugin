package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HistoryStoreTest
{
	@TempDir
	Path temp;

	@Test
	void savesAndLoadsPerFile() throws IOException
	{
		HistoryStore a = new HistoryStore(temp.resolve("a/history.properties"));
		HistoryStore b = new HistoryStore(temp.resolve("b/history.properties"));
		GoalHistory saved = new GoalHistory();
		saved.toggleFavorite(GoalHistory.entry("/한글 경로/pom.xml", "antrun:run@js"));
		saved.putFavorite(null, GoalHistory.entry("/p/pom.xml", "package"), "배포 빌드");
		saved.toggleFavorite(GoalHistory.entry("C:\\ws\\pom.xml", "install"));
		saved.addRecent(GoalHistory.entry("/p/pom.xml", "clean install -Da=b"));
		a.save(saved);
		a.save(saved);

		GoalHistory loaded = new GoalHistory();
		a.load(loaded);
		assertEquals(List.copyOf(saved.favorites()), List.copyOf(loaded.favorites()));
		assertEquals(saved.recents(), loaded.recents());
		assertEquals("배포 빌드", loaded.nameOf(GoalHistory.entry("/p/pom.xml", "package")));

		assertFalse(b.exists());
		b.load(loaded);
		assertTrue(loaded.favorites().isEmpty());
		assertTrue(loaded.recents().isEmpty());
	}

	@Test
	void detectsPomsOfOtherWorkspaces() throws IOException
	{
		Path current = temp.resolve("ws1");
		Path other = temp.resolve("ws2");
		Files.createDirectories(current.resolve(".metadata"));
		Files.createDirectories(other.resolve(".metadata"));

		assertFalse(HistoryStore.inOtherWorkspace(current.resolve("r6/pom.xml").toString(), current.toFile()));
		assertTrue(HistoryStore.inOtherWorkspace(other.resolve("r6/pom.xml").toString(), current.toFile()));
		assertFalse(HistoryStore.inOtherWorkspace(temp.resolve("git/r6/pom.xml").toString(), current.toFile()));
	}
}
