package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.kcube.mavenview.model.MavenGoal;

class ProfileSelectionTest
{
	@TempDir
	Path dir;
	private MavenGoal root;
	private MavenGoal module;

	@BeforeEach
	void parse() throws Exception
	{
		Files.createDirectories(dir.resolve("api"));
		Files.writeString(dir.resolve("pom.xml"), """
			<project><artifactId>root</artifactId><modules><module>api</module></modules><profiles>
			<profile><id>dev</id></profile>
			<profile><id>local</id><activation><activeByDefault>true</activeByDefault></activation></profile>
			<profile><id>dev</id></profile><profile/></profiles></project>""");
		Files.writeString(dir.resolve("api/pom.xml"),
			"<project><artifactId>api</artifactId><profiles><profile><id>fast</id></profile></profiles></project>");
		root = MavenPomParser.parseProject(dir.resolve("pom.xml").toFile());
		module = folder(root, MavenGoal.Type.MODULES).getChildren().get(0);
	}

	private static MavenGoal folder(MavenGoal project, MavenGoal.Type type)
	{
		return project.getChildren().stream().filter(c -> c.getType() == type).findFirst().orElseThrow();
	}

	private static MavenGoal profile(MavenGoal project, String id)
	{
		return folder(project, MavenGoal.Type.PROFILES).getChildren().stream()
			.filter(p -> p.getName().equals(id)).findFirst().orElseThrow();
	}

	private static String key(MavenGoal project)
	{
		return PomRegistry.key(project.getPomFile());
	}

	@Test
	void treeListsDeclaredProfilesOnce()
	{
		List<MavenGoal> nodes = folder(root, MavenGoal.Type.PROFILES).getChildren();
		assertEquals(List.of("dev", "local"), nodes.stream().map(MavenGoal::getName).toList());
		assertEquals(0, nodes.get(0).getArguments().length);
		assertEquals(1, nodes.get(1).getArguments().length, "기본으로 켜지는 프로파일");
	}

	@Test
	void checkedProfilesApplyToTheProjectAndItsModules()
	{
		ProfileSelection selection = new ProfileSelection();
		selection.setChecked(profile(module, "fast"), true);
		selection.setChecked(profile(root, "dev"), true);
		assertEquals(List.of("dev"), selection.activeFor(root));
		assertEquals(List.of("dev", "fast"), selection.activeFor(module));
		assertEquals(List.of("dev", "fast"), selection.activeFor(List.of(root), key(module)));
		assertEquals(List.of(), selection.activeFor(List.of(root), "/not/registered/pom.xml"));
		selection.setChecked(profile(root, "dev"), false);
		assertEquals(List.of(), selection.activeFor(root));
	}

	@Test
	void ignoresProfilesRemovedFromThePom() throws Exception
	{
		ProfileSelection selection = new ProfileSelection();
		selection.setChecked(profile(root, "dev"), true);
		File pom = dir.resolve("pom.xml").toFile();
		Files.writeString(pom.toPath(), "<project><artifactId>root</artifactId></project>");
		assertEquals(List.of(), selection.activeFor(List.of(MavenPomParser.parseProject(pom)), key(root)));
	}

	@Test
	void explicitProfilesInTheCommandWin()
	{
		assertEquals("clean install -Pdev,local", ProfileSelection.withProfiles("clean install", List.of("dev", "local")));
		assertEquals("clean -Pprod", ProfileSelection.withProfiles("clean -Pprod", List.of("dev")));
		assertEquals("clean -P prod", ProfileSelection.withProfiles("clean -P prod", List.of("dev")));
		assertEquals("clean", ProfileSelection.withProfiles("clean", List.of()));
		assertEquals(
			List.of("clean", "-Pmy dev"),
			RunOptions.tokenize(ProfileSelection.withProfiles("clean", List.of("my dev"))));
		assertFalse(ProfileSelection.hasProfiles("test -pl api -Dx=-P"));
	}

	@Test
	void survivesSaveAndLoad() throws Exception
	{
		Path file = dir.resolve("state/profiles.properties");
		ProfileSelection saved = new ProfileSelection();
		saved.setChecked(profile(root, "dev"), true);
		saved.setChecked(profile(root, "local"), true);
		saved.save(file);
		ProfileSelection loaded = new ProfileSelection();
		loaded.load(file);
		assertTrue(loaded.isChecked(profile(root, "dev")));
		assertEquals(List.of("dev", "local"), loaded.activeFor(root));
		loaded.load(dir.resolve("missing.properties"));
		assertEquals(List.of(), loaded.activeFor(root));
	}
}
