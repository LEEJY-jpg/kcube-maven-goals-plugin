package com.kcube.mavenview.services;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.runtime.IStatus;
import org.w3c.dom.Element;

/** 여러 프로젝트를 차례로 빌드할 순서를 정한다(UI 의존성 없음). 다른 프로젝트가 쓰는 프로젝트를 먼저 빌드한다. */
public final class BuildOrder
{
	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private BuildOrder()
	{
	}

	/** 프로젝트(하위 모듈 포함)가 만드는 것과 쓰는 것. 값은 "groupId:artifactId". */
	private record Project(Set<String> produces, Set<String> uses)
	{
	}

	/** 실행 항목("pom경로\tgoal")들을 의존 순서로 정렬한다. 서로 관계가 없으면 받은 순서를 지키고, 순환하면 받은 순서대로 둔다. */
	public static List<String> sort(List<String> entries)
	{
		Map<String, Project> waiting = new LinkedHashMap<>();
		for (String entry : entries)
		{
			Project project = new Project(new HashSet<>(), new HashSet<>());
			scan(new File(GoalHistory.pomOf(entry)), project, new HashSet<>());
			waiting.put(entry, project);
		}
		List<String> sorted = new ArrayList<>();
		while (!waiting.isEmpty())
		{
			String next = waiting.keySet().stream()
				.filter(e -> waiting.entrySet().stream().noneMatch(other ->
					!other.getKey().equals(e) && uses(waiting.get(e), other.getValue())))
				.findFirst()
				.orElseGet(() -> waiting.keySet().iterator().next());
			waiting.remove(next);
			sorted.add(next);
		}
		return sorted;
	}

	private static boolean uses(Project a, Project b)
	{
		return a.uses().stream().anyMatch(b.produces()::contains);
	}

	private static void scan(File pom, Project result, Set<String> visited)
	{
		if (!visited.add(PomRegistry.key(pom)))
			return;
		try
		{
			Element project = MavenPomParser.newSecureDocumentBuilder().parse(pom).getDocumentElement();
			PomProperties props = PomProperties.of(project, pom);
			Element parent = MavenPomParser.directChild(project, "parent");
			String group = MavenPomParser.text(project, "groupId");
			if (group == null && parent != null)
				group = MavenPomParser.text(parent, "groupId");
			result.produces().add(id(props, group, MavenPomParser.text(project, "artifactId")));
			if (parent != null)
				addId(result.uses(), props, parent);
			Element dependencies = MavenPomParser.directChild(project, "dependencies");
			if (dependencies != null)
				MavenPomParser.directChildren(dependencies, "dependency").forEach(d -> addId(result.uses(), props, d));
			Element modules = MavenPomParser.directChild(project, "modules");
			if (modules == null)
				return;
			for (Element module : MavenPomParser.directChildren(modules, "module"))
			{
				File file = new File(pom.getAbsoluteFile().getParentFile(), props.resolve(module.getTextContent().trim()));
				if (file.isDirectory())
					file = new File(file, "pom.xml");
				if (file.isFile())
					scan(file, result, visited);
			}
		}
		catch (Exception e)
		{
			// 읽을 수 없는 pom은 순서를 정할 때만 빼고, 실행하면 Maven이 오류를 알려 준다.
			PluginLog.log(IStatus.WARNING, "Cannot read the dependencies of " + pom, e);
		}
	}

	private static void addId(Set<String> ids, PomProperties props, Element element)
	{
		ids.add(id(props, MavenPomParser.text(element, "groupId"), MavenPomParser.text(element, "artifactId")));
	}

	private static String id(PomProperties props, String group, String artifact)
	{
		return resolve(props, group) + ":" + resolve(props, artifact);
	}

	private static String resolve(PomProperties props, String value)
	{
		return value == null ? "" : props.resolve(value.trim());
	}
}
