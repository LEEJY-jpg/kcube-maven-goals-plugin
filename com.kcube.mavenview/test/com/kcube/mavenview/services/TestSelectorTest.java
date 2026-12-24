package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TestSelectorTest
{
	@Test
	void recognizesTestAnnotations()
	{
		assertTrue(TestSelector.isTestAnnotation("Test"));
		assertTrue(TestSelector.isTestAnnotation("org.junit.jupiter.params.ParameterizedTest"));
		assertFalse(TestSelector.isTestAnnotation("BeforeEach"));
		assertFalse(TestSelector.isTestAnnotation("TestInstance"));
	}

	@Test
	void selectsClassOrMethod()
	{
		assertEquals("test -Dtest=x.ATest", TestSelector.command("x.ATest", null));
		assertEquals(
			List.of("test", "-Dtest=x.ATest$Inner#works"),
			RunOptions.tokenize(TestSelector.command("x.ATest$Inner", "works")));
		assertTrue(TestSelector.rootCommand("x.ATest", "works").startsWith("test -Dtest=x.ATest#works -D"));
	}

	@Test
	void findsNearestPomAndModuleNode(@TempDir Path dir) throws Exception
	{
		Path root = Files.writeString(dir.resolve("pom.xml"),
			"<project><artifactId>r</artifactId><modules><module>a</module></modules></project>");
		Path source = Files.createDirectories(dir.resolve("a/src/test/java/x")).resolve("ATest.java");
		Path module = Files.writeString(dir.resolve("a/pom.xml"), "<project><artifactId>a</artifactId></project>");
		File pom = TestSelector.nearestPom(source.toFile());
		assertEquals(module.toFile(), pom);

		PomRegistry registry = new PomRegistry();
		// 모듈을 따로 등록했어도 루트에서 실행할 수 있는 모듈 노드를 찾는다.
		registry.register(module.toFile());
		registry.register(root.toFile());
		String entry = ModuleRun.entryFor(registry.projectOf(PomRegistry.key(pom)), "test");
		assertEquals(GoalHistory.entry(PomRegistry.key(root.toFile()), "test -pl a -am"), entry);
	}
}
