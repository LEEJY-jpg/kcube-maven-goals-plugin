package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkspaceRefreshTest
{
	@TempDir
	Path temp;

	private File pom(String dir, String body) throws IOException
	{
		Path folder = Files.createDirectories(temp.resolve(dir));
		return Files.writeString(folder.resolve("pom.xml"),
			"<project><artifactId>a</artifactId>" + body + "</project>").toFile();
	}

	@Test
	void modulesInsideTheBuiltFolderAreCoveredByIt() throws IOException
	{
		pom("root/api", "");
		File root = pom("root", "<modules><module>api</module></modules>");
		assertEquals(List.of(temp.toRealPath().resolve("root")), WorkspaceRefresh.buildDirs(root));
	}

	@Test
	void siblingModulesAreIncluded() throws IOException
	{
		pom("api", "");
		File root = pom("root", "<modules><module>../api</module></modules>");
		Path real = temp.toRealPath();
		assertEquals(List.of(real.resolve("root"), real.resolve("api")), WorkspaceRefresh.buildDirs(root));
	}

	@Test
	void comparesWholeFolderNames()
	{
		List<Path> dirs = List.of(Path.of("/w/app"));
		assertTrue(WorkspaceRefresh.isInside(Path.of("/w/app"), dirs));
		assertTrue(WorkspaceRefresh.isInside(Path.of("/w/app/web"), dirs));
		assertFalse(WorkspaceRefresh.isInside(Path.of("/w/app-old"), dirs));
		assertFalse(WorkspaceRefresh.isInside(Path.of("/w"), dirs));
	}
}
