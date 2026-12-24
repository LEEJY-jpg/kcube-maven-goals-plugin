package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FavoritesFileTest
{
	@TempDir
	Path dir;

	private String project(String path, String artifact) throws Exception
	{
		Path pom = Files.createDirectories(dir.resolve(path)).resolve("pom.xml");
		Files.writeString(pom, "<project><parent><groupId>g</groupId><artifactId>p</artifactId></parent><artifactId>"
			+ artifact + "</artifactId></project>");
		return PomRegistry.key(pom.toFile());
	}

	@Test
	void importsIntoProjectsAtOtherLocations() throws Exception
	{
		String oldApp = project("old/app", "app");
		String oldLib = project("old/lib", "lib");
		String oldGone = project("old/gone", "gone");
		GoalHistory from = new GoalHistory();
		from.putFavorite(null, GoalHistory.entry(oldApp, "clean install -Pdev"), "배포용");
		from.putFavorite(null, GoalHistory.entry(oldLib, "test"), null);
		from.putFavorite(null, GoalHistory.entry(oldGone, "verify"), null);
		String text = FavoritesFile.write(from);
		for (String old : List.of(oldApp, oldLib, oldGone))
			Files.delete(Path.of(old));

		String app = project("new/app", "app");
		String lib = project("new/lib", "lib");
		GoalHistory to = new GoalHistory();
		to.putFavorite(null, GoalHistory.entry(lib, "test"), "mine");
		FavoritesFile.Result result = FavoritesFile.merge(text, to, List.of(lib, app));

		assertEquals(new FavoritesFile.Result(1, 1, List.of("g:gone : verify")), result);
		assertEquals(
			List.of(GoalHistory.entry(lib, "test"), GoalHistory.entry(app, "clean install -Pdev")),
			List.copyOf(to.favorites()));
		assertEquals("배포용", to.nameOf(GoalHistory.entry(app, "clean install -Pdev")));
		assertEquals("mine", to.nameOf(GoalHistory.entry(lib, "test")));
	}

	@Test
	void prefersTheExactPath() throws Exception
	{
		String first = project("one/app", "app");
		String second = project("two/app", "app");
		GoalHistory from = new GoalHistory();
		from.toggleFavorite(GoalHistory.entry(second, "test"));
		GoalHistory to = new GoalHistory();
		FavoritesFile.merge(FavoritesFile.write(from), to, List.of(first, second));
		assertTrue(to.isFavorite(GoalHistory.entry(second, "test")));
	}

	@Test
	void rejectsOtherFilesWithoutChangingAnything() throws Exception
	{
		String app = project("app", "app");
		GoalHistory to = new GoalHistory();
		assertThrows(IOException.class, () -> FavoritesFile.merge("", to, List.of()));
		assertThrows(IOException.class, () -> FavoritesFile.merge("hello\nworld", to, List.of()));
		assertThrows(IOException.class, () -> FavoritesFile.merge(
			FavoritesFile.HEADER + "\ng:app\ttest\t\t" + app + "\nbroken", to, List.of(app)));
		assertTrue(to.favorites().isEmpty());
	}
}
