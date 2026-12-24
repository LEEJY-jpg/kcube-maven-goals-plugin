package com.kcube.mavenview.services;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.kcube.mavenview.model.MavenGoal;

/**
 * 멀티 모듈 프로젝트의 모듈을 루트 pom 기준으로 실행하는 명령({@code <goals> -pl <모듈> -am})을 만든다(UI 의존성 없음).
 * <p>
 * 모듈 pom을 직접 실행하면 의존하는 형제 모듈을 로컬 저장소에서 찾으므로 먼저 install 해 두지 않으면 실패한다. 루트에서 {@code -am}으로
 * 실행하면 필요한 모듈을 함께 빌드한다.
 */
public final class ModuleRun
{
	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private ModuleRun()
	{
	}

	/** 모듈 프로젝트에 대해 루트에서 실행할 항목("루트 pom\t명령")을 만든다. 모듈이 아니면(최상위 프로젝트면) null. */
	public static String entryFor(MavenGoal module, String goals)
	{
		MavenGoal root = rootOf(module);
		return root == null || root == module ? null : entry(root, List.of(module), goals);
	}

	/**
	 * 선택한 lifecycle phase들을 루트에서 한 번에 실행하는 항목을 만든다. 모두 같은 루트에 속한 모듈의 phase이고, 모듈이 여럿이면 모듈마다
	 * 같은 phase들을 골랐을 때만 하나의 명령으로 나타낼 수 있다. 그렇지 않으면 null.
	 * <p>
	 * 플러그인 goal은 대상이 아니다. {@code -am}으로 딸려 오는 모듈에서도 그 goal이 실행돼(예: spring-boot:run) 실패하기 때문이다.
	 */
	public static String entryFor(List<?> selection)
	{
		MavenGoal root = null;
		Map<MavenGoal, List<String>> phases = new LinkedHashMap<>();
		for (Object o : selection)
		{
			if (!(o instanceof MavenGoal g) || g.getType() != MavenGoal.Type.GOAL)
				return null;
			MavenGoal module = projectOf(g);
			MavenGoal moduleRoot = rootOf(module);
			if (moduleRoot == null || moduleRoot == module || root != null && root != moduleRoot)
				return null;
			root = moduleRoot;
			phases.computeIfAbsent(module, k -> new ArrayList<>()).add(g.getGoal());
		}
		if (root == null || new HashSet<>(phases.values()).size() != 1)
			return null;
		return entry(root, List.copyOf(phases.keySet()), String.join(" ", phases.values().iterator().next()));
	}

	/** 항목의 명령에서 {@code -pl} 이후만 잘라 메뉴에 보여 줄 문자열로 만든다. */
	public static String selector(String entry)
	{
		String goals = GoalHistory.goalOf(entry);
		return goals.substring(goals.indexOf(" -pl ") + 1);
	}

	private static String entry(MavenGoal root, List<MavenGoal> modules, String goals)
	{
		List<String> paths = new ArrayList<>();
		for (MavenGoal module : modules)
			collectPaths(root, module, paths);
		String list = String.join(",", paths);
		if (list.contains(" "))
			list = '"' + list + '"';
		return GoalHistory.entry(PomRegistry.key(root.getPomFile()), goals + " -pl " + list + " -am");
	}

	/** 모듈의 경로를 모은다. {@code -pl}은 고른 모듈만 빌드하므로, 하위 모듈을 가진 모듈이면 그 하위 모듈들도 함께 넣는다. */
	private static void collectPaths(MavenGoal root, MavenGoal module, List<String> paths)
	{
		String path = relativePath(root.getPomFile(), module.getPomFile());
		if (!paths.contains(path))
			paths.add(path);
		for (MavenGoal child : module.getChildren())
		{
			if (child.getType() == MavenGoal.Type.MODULES)
				child.getChildren().forEach(m -> collectPaths(root, m, paths));
		}
	}

	/** 루트 폴더에서 모듈 폴더까지의 상대 경로. pom 파일 이름이 pom.xml이 아니면 폴더만으로는 찾을 수 없어 파일까지 적는다. */
	private static String relativePath(File rootPom, File modulePom)
	{
		Path from = rootPom.getAbsoluteFile().toPath().normalize().getParent();
		Path to = modulePom.getAbsoluteFile().toPath().normalize();
		if (to.getFileName().toString().equals("pom.xml"))
			to = to.getParent();
		return from.relativize(to).toString().replace('\\', '/');
	}

	/** 노드가 속한 가장 가까운 프로젝트. */
	private static MavenGoal projectOf(MavenGoal node)
	{
		MavenGoal n = node;
		while (n != null && n.getType() != MavenGoal.Type.PROJECT)
			n = n.getParent();
		return n;
	}

	/** 트리의 최상위 프로젝트. */
	private static MavenGoal rootOf(MavenGoal node)
	{
		MavenGoal n = node;
		while (n != null && n.getParent() != null)
			n = n.getParent();
		return n;
	}
}
