package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.kcube.mavenview.services.EffectivePomCache.Loaded;
import com.kcube.mavenview.services.EffectivePomCache.Loader;
import com.kcube.mavenview.services.MavenPomParser.EffectivePlugin;

class EffectivePomCacheTest
{
	private static final String CHILD = "<project><parent><artifactId>p</artifactId>%s</parent><artifactId>c</artifactId></project>";

	@TempDir
	Path tmp;

	private final EffectivePomCache cache = new EffectivePomCache();
	/** 실제로 계산한 pom의 폴더 이름들. */
	private final List<String> loads = new ArrayList<>();
	private final Loader loader = pom -> loaded(pom, List.of(pom), true);
	private File root;
	private File a;
	private File b;

	@BeforeEach
	void setUp() throws Exception
	{
		root = write("root/pom.xml", "<project><artifactId>p</artifactId></project>");
		a = write("root/a/pom.xml", CHILD.formatted(""));
		b = write("root/b/pom.xml", CHILD.formatted(""));
	}

	@Test
	void changingOneModuleRecomputesOnlyThatModule() throws Exception
	{
		assertEquals(List.of("root", "a", "b"), loadAll());
		assertEquals(List.of(), loadAll());
		touch(a);
		assertEquals(List.of("a"), loadAll());
	}

	@Test
	void changingTheParentRecomputesItsChildren() throws Exception
	{
		loadAll();
		touch(root);
		assertEquals(List.of("root", "a", "b"), loadAll());
	}

	@Test
	void followsRelativePathThroughSeveralParents() throws Exception
	{
		File top = write("top/pom.xml", "<project><artifactId>t</artifactId></project>");
		write("mid/pom.xml", CHILD.formatted("<relativePath>../top/pom.xml</relativePath>"));
		// 폴더를 가리키면 그 안의 pom.xml이다.
		a = write("root/a/pom.xml", CHILD.formatted("<relativePath>../../mid</relativePath>"));
		loadAll();
		touch(top);
		assertEquals(List.of("a"), loadAll());
	}

	@Test
	void parentAppearingLaterIsNoticed() throws Exception
	{
		a = write("root/a/pom.xml", CHILD.formatted("<relativePath>../late/pom.xml</relativePath>"));
		loadAll();
		write("root/late/pom.xml", "<project><artifactId>p</artifactId></project>");
		assertEquals(List.of("a"), loadAll());
	}

	@Test
	void settingsAndMvnFolderAffectEveryPom() throws Exception
	{
		loadAll();
		write("settings.xml", "<settings/>");
		assertEquals(List.of("root", "a", "b"), loadAll());
		write("root/.mvn/maven.config", "-Drevision=1");
		assertEquals(List.of("root", "a", "b"), loadAll());
		assertEquals(List.of(), loadAll());
	}

	@Test
	void resultsThatCannotBeCheckedAreNotKept() throws Exception
	{
		File elsewhere = write("workspace/pom.xml", "<project/>");
		for (Loader l : List.<Loader>of(p -> loaded(p, List.of(p), false), p -> loaded(p, List.of(p, elsewhere), true)))
		{
			loads.clear();
			cache.pluginsOf(a, List.of(), l);
			cache.pluginsOf(a, List.of(), l);
			assertEquals(List.of("a", "a"), loads);
		}
	}

	@Test
	void failuresAreRetried() throws Exception
	{
		assertThrows(IOException.class, () -> cache.pluginsOf(a, List.of(), p -> {
			throw new IOException("offline");
		}));
		assertEquals("a", cache.pluginsOf(a, List.of(), loader).get(0).artifactId());
	}

	@Test
	void changeDuringComputationIsNotMissed() throws Exception
	{
		cache.pluginsOf(a, List.of(), p -> {
			touch(root);
			return loaded(p, List.of(p), true);
		});
		cache.pluginsOf(a, List.of(), loader);
		assertEquals(List.of("a", "a"), loads);
	}

	@Test
	void clearForgetsEverythingAndParentCyclesEnd() throws Exception
	{
		root = write("root/pom.xml", CHILD.formatted("<relativePath>a/pom.xml</relativePath>"));
		loadAll();
		cache.clear();
		assertEquals(List.of("root", "a", "b"), loadAll());
	}

	private List<String> loadAll() throws Exception
	{
		loads.clear();
		for (File pom : List.of(root, a, b))
			assertEquals(pom.getParentFile().getName(), cache.pluginsOf(pom, List.of(tmp.resolve("settings.xml").toFile()), loader).get(0).artifactId());
		return List.copyOf(loads);
	}

	private Loaded loaded(File pom, List<File> poms, boolean cacheable)
	{
		String name = pom.getParentFile().getName();
		loads.add(name);
		return new Loaded(List.of(new EffectivePlugin("g", name, List.of())), poms, cacheable);
	}

	private File write(String path, String content) throws IOException
	{
		Path file = tmp.resolve(path);
		Files.createDirectories(file.getParent());
		return Files.writeString(file, content).toFile();
	}

	private static void touch(File file)
	{
		file.setLastModified(file.lastModified() + 5000);
	}
}
