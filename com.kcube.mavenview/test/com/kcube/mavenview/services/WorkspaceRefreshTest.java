package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.NullProgressMonitor;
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

	/** 새로고침 호출을 calls에 "폴더 이름:깊이"로 남기는 가짜 폴더. 처음 members()에는 known만, 새로고침한 뒤에는 all이 보인다. */
	private IContainer folder(String dir, List<String> calls, List<IContainer> known, List<IContainer> all) throws IOException
	{
		Path path = Files.createDirectories(temp.resolve(dir));
		boolean[] refreshed = {false};
		return (IContainer) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {IFolder.class}, (self, m, args) -> {
			switch (m.getName())
			{
				case "getLocation":
					return IPath.fromFile(path.toFile());
				case "members":
					return (refreshed[0] ? all : known).toArray(new IResource[0]);
				case "refreshLocal":
					refreshed[0] = true;
					calls.add(path.getFileName() + ":" + ((int) args[0] == IResource.DEPTH_INFINITE ? "all" : "one"));
					return null;
				case "equals":
					return self == args[0];
				case "hashCode":
					return System.identityHashCode(self);
				default:
					throw new UnsupportedOperationException(m.getName());
			}
		});
	}

	private Set<Path> projects(String... dirs) throws IOException
	{
		Set<Path> result = new HashSet<>();
		for (String dir : dirs)
			result.add(temp.toRealPath().resolve(dir));
		return result;
	}

	@Test
	void skipsFoldersOfOtherProjects() throws Exception
	{
		List<String> calls = new ArrayList<>();
		IContainer api = folder("root/group/api", calls, List.of(), List.of());
		IContainer docs = folder("root/group/docs", calls, List.of(), List.of());
		IContainer group = folder("root/group", calls, List.of(api, docs), List.of(api, docs));
		IContainer target = folder("root/target", calls, List.of(), List.of());
		IContainer root = folder("root", calls, List.of(group), List.of(group, target));
		WorkspaceRefresh.refresh(root, projects("root", "root/group/api"), new NullProgressMonitor());
		assertEquals(List.of("root:one", "group:one", "docs:all", "target:all"), calls);
	}

	@Test
	void readsModuleFoldersTheParentDidNotKnow() throws Exception
	{
		List<String> calls = new ArrayList<>();
		IContainer api = folder("root/api", calls, List.of(), List.of());
		IContainer root = folder("root", calls, List.of(), List.of(api));
		WorkspaceRefresh.refresh(root, projects("root", "root/api"), new NullProgressMonitor());
		assertEquals(List.of("root:one", "api:all"), calls);
	}

	@Test
	void refreshesAtOnceWithoutNestedProjects() throws Exception
	{
		List<String> calls = new ArrayList<>();
		WorkspaceRefresh.refresh(folder("api", calls, List.of(), List.of()), projects("api", "web"), new NullProgressMonitor());
		assertEquals(List.of("api:all"), calls);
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
