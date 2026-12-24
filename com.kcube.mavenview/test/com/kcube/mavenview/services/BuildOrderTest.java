package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildOrderTest
{
	@TempDir
	Path dir;

	private String project(String name, String body) throws Exception
	{
		Path pom = Files.createDirectories(dir.resolve(name)).resolve("pom.xml");
		Files.writeString(pom, "<project>" + body + "</project>");
		return GoalHistory.entry(pom.toString(), "install");
	}

	private static String uses(String group, String artifact)
	{
		return "<dependencies><dependency><groupId>" + group + "</groupId><artifactId>" + artifact
			+ "</artifactId></dependency></dependencies>";
	}

	@Test
	void buildsUsedProjectsFirst() throws Exception
	{
		String app = project("app", "<groupId>g</groupId><artifactId>app</artifactId>" + uses("g", "core"));
		// 하위 모듈이 만드는 것도, 부모에게서 물려받은 groupId도 알아본다.
		String libs = project("libs", "<groupId>g</groupId><artifactId>libs</artifactId><modules><module>core</module></modules>");
		project("libs/core", "<parent><groupId>g</groupId><artifactId>libs</artifactId></parent><artifactId>core</artifactId>"
			+ uses("${project.groupId}", "base"));
		String base = project("base", "<groupId>g</groupId><artifactId>base</artifactId>");
		String other = project("other", "<groupId>g</groupId><artifactId>other</artifactId>" + uses("elsewhere", "app"));
		assertEquals(List.of(base, libs, app, other), BuildOrder.sort(List.of(app, libs, base, other)));
	}

	@Test
	void keepsTheGivenOrderForCyclesAndUnreadablePoms() throws Exception
	{
		String a = project("a", "<groupId>g</groupId><artifactId>a</artifactId>" + uses("g", "b"));
		String b = project("b", "<groupId>g</groupId><artifactId>b</artifactId>" + uses("g", "a"));
		String broken = project("broken", "<oops>");
		assertEquals(List.of(broken, a, b), BuildOrder.sort(List.of(a, b, broken)));
	}
}
