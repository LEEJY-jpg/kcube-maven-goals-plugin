package com.kcube.mavenview.services;

import java.io.File;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.core.runtime.IStatus;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.kcube.mavenview.Messages;
import com.kcube.mavenview.model.MavenGoal;

/**
 * pom.xml 파일 하나를 읽어 {@link MavenGoal} 트리(PROJECT → Lifecycle/Plugins → 하위 goal)로 변환한다.
 * <p>
 * 트리의 부모-자식 관계는 각 {@link MavenGoal} 이 직접 들고 있으며, 뷰의 {@code ITreeContentProvider}는 {@link #children(MavenGoal)}으로 조회한다.
 */
public final class MavenPomParser
{
	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private MavenPomParser()
	{
	}

	/** Maven 표준 lifecycle의 phase를 실행 순서대로 나열한 목록. "Lifecycle" 노드의 자식으로 그대로 사용된다. */
	private static final String[] LIFECYCLE_PHASES = {
		"clean",
		"validate",
		"initialize",
		"generate-sources",
		"process-sources",
		"generate-resources",
		"process-resources",
		"compile",
		"process-classes",
		"generate-test-sources",
		"process-test-sources",
		"generate-test-resources",
		"process-test-resources",
		"test-compile",
		"test",
		"prepare-package",
		"package",
		"pre-integration-test",
		"integration-test",
		"post-integration-test",
		"verify",
		"install",
		"deploy"};

	/** pom.xml의 {@code <profiles><profile><id>}를 선언 순서대로 반환한다(이 pom에 직접 선언된 것만). 읽을 수 없으면 빈 목록. */
	public static List<String> profileIds(File pom)
	{
		try
		{
			return List.copyOf(profiles(newSecureDocumentBuilder().parse(pom).getDocumentElement()).keySet());
		}
		catch (Exception e)
		{
			PluginLog.log(IStatus.WARNING, "Cannot read profiles from " + pom, e);
			return List.of();
		}
	}

	/** project에 선언된 프로파일 id → 기본으로 켜지는지({@code <activeByDefault>}) 여부. 선언 순서를 지킨다. */
	private static java.util.Map<String, Boolean> profiles(Element project)
	{
		java.util.Map<String, Boolean> result = new java.util.LinkedHashMap<>();
		Element profiles = directChild(project, "profiles");
		if (profiles == null)
			return result;
		for (Element profile : directChildren(profiles, "profile"))
		{
			String id = text(profile, "id");
			Element activation = directChild(profile, "activation");
			if (id != null && !id.isBlank())
				result.putIfAbsent(id.trim(), activation != null && "true".equals(trimmed(text(activation, "activeByDefault"))));
		}
		return result;
	}

	private static String trimmed(String value)
	{
		return value == null ? null : value.trim();
	}

	/** pom.xml을 파싱해 Lifecycle/Plugins를 자식으로 가진 PROJECT 루트 노드를 만든다. */
	public static MavenGoal parseProject(File pom) throws Exception
	{
		return parseProject(pom, (PluginSource) null);
	}

	/** Effective POM에서 얻은 플러그인 하나. */
	record EffectivePlugin(String groupId, String artifactId, List<Execution> executions)
	{
	}

	/** 플러그인의 execution 하나. */
	record Execution(String id, List<String> goals)
	{
	}

	/** pom의 Effective POM에 있는 플러그인들을 구하는 방법. */
	@FunctionalInterface
	interface PluginSource
	{
		List<EffectivePlugin> pluginsOf(File pom) throws Exception;
	}

	/**
	 * pom.xml을 파싱하고, effective가 있으면 부모 POM 등에서 물려받은 플러그인까지 더한다. Effective POM을 구하지 못한 프로젝트는 pom.xml에 선언된
	 * 플러그인만 보여 주고, 그 사실을 "Plugins" 노드의 인자(실패 이유)로 남긴다.
	 *
	 * @param effective Effective POM을 구하는 방법. null이면 pom.xml에 선언된 것만 본다
	 */
	static MavenGoal parseProject(File pom, PluginSource effective) throws Exception
	{
		return parseProject(pom, effective, new java.util.HashMap<>());
	}

	/**
	 * {@link #parseProject(File, PluginSource)}와 같고, 읽은 pom들의 상태를 states에 담는다. 파싱하는 동안 저장된 변경을 놓치지 않도록 각 파일을
	 * 읽기 직전의 상태를 남긴다. 파싱이 실패해도 그때까지 읽은 것은 남는다.
	 *
	 * @param states pom 경로({@link File#getPath()}) → {@link PomWatcher#stateOf}
	 */
	static MavenGoal parseProject(File pom, PluginSource effective, java.util.Map<String, String> states) throws Exception
	{
		return parseProject(pom, null, new java.util.HashSet<>(), effective, states);
	}

	/**
	 * pom.xml을 파싱한다. {@code <modules>}가 있으면 하위 모듈 pom도 재귀적으로 파싱해 "Modules" 노드 아래에 PROJECT로 매단다.
	 *
	 * @param parent 상위 프로젝트 노드(최상위면 null)
	 * @param visited 이미 파싱한 pom의 정규 경로. 순환 참조로 무한 재귀하는 것을 막는다.
	 */
	/** 사용자에게 보여 줄 실패 이유. m2e의 예외 메시지는 "Could not read maven project"뿐이라 가장 안쪽 원인의 메시지를 쓴다. */
	private static String reason(Throwable e)
	{
		Throwable cause = e;
		while (cause.getCause() != null && cause.getCause() != cause)
			cause = cause.getCause();
		return cause.getMessage() == null ? cause.toString() : cause.getMessage();
	}

	private static MavenGoal parseProject(
		File pom,
		MavenGoal parent,
		java.util.Set<String> visited,
		PluginSource effective,
		java.util.Map<String, String> states) throws Exception
		{
		visited.add(pom.getCanonicalPath());
		states.put(pom.getPath(), PomWatcher.stateOf(pom));
		Document d = newSecureDocumentBuilder().parse(pom);
		Element project = d.getDocumentElement();

		PomProperties props = PomProperties.of(project, pom);
		String name = props.resolve(text(project, "name"));
		if (name == null || name.isBlank())
			name = props.resolve(text(project, "artifactId"));
		if (name == null || name.isBlank())
			name = pom.getParentFile().getName();

		MavenGoal projectRoot = parent == null ? new MavenGoal(name, pom) : new MavenGoal(name, pom, parent);

		MavenGoal lifecycle = new MavenGoal("Lifecycle", null, MavenGoal.Type.LIFECYCLE, projectRoot);
		addChild(projectRoot, lifecycle);
		for (String phase : LIFECYCLE_PHASES)
		{
			addChild(lifecycle, new MavenGoal(phase, phase, MavenGoal.Type.GOAL, lifecycle));
		}

		List<EffectivePlugin> inherited = List.of();
		String[] failure = {};
		if (effective != null)
		{
			try
			{
				inherited = effective.pluginsOf(pom);
			}
			catch (Exception e)
			{
				PluginLog.log(IStatus.WARNING, "Cannot compute the effective POM of " + pom, e);
				failure = new String[] {reason(e)};
			}
		}
		MavenGoal plugins = new MavenGoal("Plugins", null, MavenGoal.Type.PLUGIN, projectRoot, failure);
		addChild(projectRoot, plugins);
		parsePlugins(plugins, declaredPlugins(project), inherited, props, props.resolve(text(project, "packaging")));

		java.util.Map<String, Boolean> profiles = profiles(project);
		if (!profiles.isEmpty())
		{
			MavenGoal folder = new MavenGoal("Profiles", null, MavenGoal.Type.PROFILES, projectRoot);
			addChild(projectRoot, folder);
			profiles.forEach((id, byDefault) -> addChild(
				folder,
				new MavenGoal(id, null, MavenGoal.Type.PROFILE, folder, byDefault ? new String[] {"activeByDefault"} : null)));
		}

		parseModules(projectRoot, pom, project, visited, props, effective, states);

		return projectRoot;
	}

	/** pom 파일별 artifactId 캐시. 값은 (수정 시각, artifactId). */
	private static final java.util.Map<String, Object[]> ARTIFACT_IDS = new java.util.concurrent.ConcurrentHashMap<>();

	/**
	 * pom의 artifactId({@code ${...}} 속성은 풀어서). 읽을 수 없거나 없으면 pom이 있는 폴더 이름. 즐겨찾기 그룹 이름처럼 자주 그려지는
	 * 곳에서 쓰므로 파일 수정 시각이 같으면 캐시를 쓴다.
	 */
	public static String artifactIdOf(File pom)
	{
		String fallback = pom.getAbsoluteFile().getParentFile().getName();
		long modified = pom.lastModified();
		Object[] cached = ARTIFACT_IDS.get(pom.getPath());
		if (cached != null && (long) cached[0] == modified)
			return (String) cached[1];
		String id = null;
		try
		{
			Element project = newSecureDocumentBuilder().parse(pom).getDocumentElement();
			id = PomProperties.of(project, pom).resolve(text(project, "artifactId"));
		}
		catch (Exception e)
		{
			// 읽을 수 없는 pom은 폴더 이름으로 대신한다.
		}
		if (id == null || id.isBlank())
			id = fallback;
		ARTIFACT_IDS.put(pom.getPath(), new Object[] { modified, id });
		return id;
	}

	/** 프로젝트의 "groupId:artifactId". groupId는 없으면 부모에게서 물려받고, {@code ${...}} 속성은 푼다. */
	static String coordinates(Element project, PomProperties props)
	{
		Element parent = directChild(project, "parent");
		String group = text(project, "groupId");
		if (group == null && parent != null)
			group = text(parent, "groupId");
		return coordinates(props, group, text(project, "artifactId"));
	}

	static String coordinates(PomProperties props, String group, String artifact)
	{
		return (group == null ? "" : props.resolve(group.trim())) + ":"
			+ (artifact == null ? "" : props.resolve(artifact.trim()));
	}

	/** pom 파일의 "groupId:artifactId". 읽을 수 없으면 빈 문자열. */
	public static String coordinatesOf(File pom)
	{
		try
		{
			Element project = newSecureDocumentBuilder().parse(pom).getDocumentElement();
			return coordinates(project, PomProperties.of(project, pom));
		}
		catch (Exception e)
		{
			return "";
		}
	}

	/** {@code <modules><module>}에 선언된 하위 모듈 pom을 읽어 "Modules" 노드 아래에 추가한다. 없는 모듈은 건너뛰고, 깨져서 읽을 수 없는 모듈은 표시용 노드로 남긴다. */
	private static void parseModules(
		MavenGoal projectRoot,
		File pom,
		Element project,
		java.util.Set<String> visited,
		PomProperties props,
		PluginSource effective,
		java.util.Map<String, String> states)
	{
		Element modules = directChild(project, "modules");
		if (modules == null)
			return;
		MavenGoal folder = new MavenGoal("Modules", null, MavenGoal.Type.MODULES, projectRoot);
		for (Element m : directChildren(modules, "module"))
		{
			String path = m.getTextContent() == null ? "" : props.resolve(m.getTextContent().trim());
			if (path.isEmpty())
				continue;
			File modulePom = new File(pom.getParentFile(), path);
			if (modulePom.isDirectory())
				modulePom = new File(modulePom, "pom.xml");
			try
			{
				if (modulePom.isFile() && !visited.contains(modulePom.getCanonicalPath()))
					addChild(folder, parseProject(modulePom, folder, visited, effective, states));
			}
			catch (Exception e)
			{
				// 깨진 모듈 pom 하나 때문에 전체 트리를 포기하지 않는다. 대신 읽을 수 없다는 표시용 노드를 남기는데, 이 노드가 pom 파일을 들고 있어
				// 변경 감시 대상에 포함되므로 모듈 pom을 고쳐 저장하면 자동으로 다시 읽혀 정상 모듈로 바뀐다.
				PluginLog.log(IStatus.WARNING, "Unparsable module pom " + modulePom, e);
				File dir = modulePom.getParentFile();
				addChild(
					folder,
					new MavenGoal(Messages.get("module.unreadable", dir == null ? modulePom.getName() : dir.getName()), modulePom, folder));
			}
		}
		if (!children(folder).isEmpty())
			addChild(projectRoot, folder);
	}

	/** parent의 직접 자식 중 이름이 tag인 첫 엘리먼트를 반환한다. 없으면 null. */
	static Element directChild(Element parent, String tag)
	{
		List<Element> found = directChildren(parent, tag);
		return found.isEmpty() ? null : found.get(0);
	}

	/** parent의 직접 자식 중 이름이 tag인 엘리먼트들을 반환한다. */
	static List<Element> directChildren(Element parent, String tag)
	{
		List<Element> result = new java.util.ArrayList<>();
		for (org.w3c.dom.Node n = parent.getFirstChild(); n != null; n = n.getNextSibling())
		{
			if (n instanceof Element e && tag.equals(e.getTagName()))
				result.add(e);
		}
		return result;
	}

	/**
	 * 실제로 빌드에 바인딩되는 플러그인 선언만 모은다: {@code <build><plugins>}와 프로파일의 {@code <build><plugins>}.
	 * {@code <pluginManagement>}(버전/설정만 정하고 실행은 하지 않음)와 {@code <reporting>}은 제외한다. 이전에는 pom 전체에서
	 * {@code <plugin>}을 찾아 그런 것들까지 실행 가능한 것처럼 보였다.
	 */
	private static List<Element> declaredPlugins(Element project)
	{
		List<Element> result = new java.util.ArrayList<>(buildPlugins(project));
		Element profiles = directChild(project, "profiles");
		if (profiles != null)
		{
			for (Element profile : directChildren(profiles, "profile"))
				result.addAll(buildPlugins(profile));
		}
		return result;
	}

	/** parent(project 또는 profile) 바로 아래 {@code <build><plugins><plugin>}들. */
	private static List<Element> buildPlugins(Element parent)
	{
		Element build = directChild(parent, "build");
		Element plugins = build == null ? null : directChild(build, "plugins");
		return plugins == null ? List.of() : directChildren(plugins, "plugin");
	}

	/** groupId를 생략한 플러그인 선언이 속하는 Maven 기본 플러그인 그룹. */
	static final String DEFAULT_GROUP = "org.apache.maven.plugins";

	/** pom에 선언하지 않아도 packaging 때문에 빌드에 쓰이는 플러그인. 그 goal(예: war:exploded)을 보여 주려고 선언이 없으면 노드를 만든다. */
	private static final java.util.Map<String, String> PACKAGING_PLUGINS = java.util.Map.of(
		"war",
		"maven-war-plugin",
		"ear",
		"maven-ear-plugin");

	/**
	 * 플러그인 선언들을 읽어 "Plugins" 노드 아래에 플러그인별 하위 트리를 만든다. 같은 플러그인이 기본 빌드와 프로파일에 함께 선언돼 있으면
	 * 노드는 하나로 합치고 execution만 더한다. Effective POM의 플러그인(inherited)도 같은 방식으로 뒤에 합친다. 끝으로 잘 알려진 플러그인에는 {@link KnownGoals}의 대표 goal을 덧붙인다.
	 */
	private static void parsePlugins(
		MavenGoal plugins,
		List<Element> declarations,
		List<EffectivePlugin> inherited,
		PomProperties props,
		String packaging)
	{
		java.util.Map<String, MavenGoal> byId = new java.util.HashMap<>();
		for (Element p : declarations)
		{
			String artifact = props.resolve(text(p, "artifactId"));
			if (artifact == null)
				continue; // artifactId 없는(= 유효하지 않은) plugin 선언은 건너뜀
			String group = props.resolve(text(p, "groupId"));
			if (group == null)
				group = DEFAULT_GROUP; // groupId 생략 시 Maven 기본 플러그인으로 간주

			MavenGoal plugin = pluginNode(plugins, byId, group, artifact);

			// 플러그인에 바인딩된 execution들을 실행 가능한 goal 노드로 펼친다.
			NodeList executions = p.getElementsByTagName("execution");
			for (int j = 0; j < executions.getLength(); j++)
			{
				Element e = (Element) executions.item(j);
				String id = props.resolve(text(e, "id"));
				NodeList goals = e.getElementsByTagName("goal");
				for (int k = 0; k < goals.getLength(); k++)
				{
					String raw = goals.item(k).getTextContent();
					if (raw == null || raw.isBlank())
						continue;
					addGoal(plugin, group, artifact, props.resolve(raw.trim()), id);
				}
			}
		}

		for (EffectivePlugin p : inherited)
		{
			MavenGoal plugin = pluginNode(plugins, byId, p.groupId(), p.artifactId());
			for (Execution e : p.executions())
				e.goals().forEach(goal -> addGoal(plugin, p.groupId(), p.artifactId(), goal, e.id()));
		}

		String implicit = packaging == null ? null : PACKAGING_PLUGINS.get(packaging.trim());
		if (implicit != null)
			pluginNode(plugins, byId, DEFAULT_GROUP, implicit);

		// execution으로 바인딩된 goal 뒤에, execution 없이도 실행할 만한 대표 goal을 default-cli 실행으로 덧붙인다.
		for (MavenGoal plugin : plugins.getChildren())
		{
			String[] ga = plugin.getArguments();
			for (String g : KnownGoals.of(ga[1]))
				addGoal(plugin, ga[0], ga[1], g, null);
		}
	}

	/** group:artifact 플러그인 노드를 찾고, 없으면 만들어 "Plugins" 노드 아래에 추가한다. */
	private static MavenGoal pluginNode(MavenGoal plugins, java.util.Map<String, MavenGoal> byId, String group, String artifact)
	{
		return byId.computeIfAbsent(group + ":" + artifact, key -> {
			MavenGoal plugin = new MavenGoal(key, null, MavenGoal.Type.PLUGIN, plugins, group, artifact);
			addChild(plugins, plugin);
			return plugin;
		});
	}

	/** 플러그인 노드 아래에 실행 가능한 goal 노드를 추가한다. 같은 실행 문자열의 노드가 이미 있으면 건너뛴다. */
	private static void addGoal(MavenGoal plugin, String group, String artifact, String goal, String id)
	{
		// "plugin:goal@executionId"(Maven 3.3.1+)는 해당 execution 자신의
		// <configuration>으로 실행한다. 그냥 "plugin:goal"로 실행하면 플러그인의 default-cli
		// 실행이 돌아가 execution 블록은 완전히 무시된다.
		String suffix = id == null || id.isBlank() ? "" : "@" + id;
		String invocation = group + ":" + artifact + ":" + goal + suffix;
		for (MavenGoal existing : plugin.getChildren())
		{
			if (invocation.equals(existing.getGoal()))
				return;
		}
		addChild(plugin, new MavenGoal(pluginPrefix(artifact) + ":" + goal + suffix, invocation, MavenGoal.Type.EXECUTION, plugin));
	}

	/** artifactId에서 CLI용 플러그인 접두사를 구한다. maven-X-plugin, X-maven-plugin은 X, 그 외는 artifactId 그대로. */
	static String pluginPrefix(String artifactId)
	{
		if (artifactId.startsWith("maven-") && artifactId.endsWith("-plugin") && artifactId.length() > 13)
			return artifactId.substring(6, artifactId.length() - 7);
		if (artifactId.endsWith("-maven-plugin") && artifactId.length() > 13)
			return artifactId.substring(0, artifactId.length() - 13);
		return artifactId;
	}

	/** 주어진 엘리먼트 바로 아래의 {@code <tag>} 자식 텍스트를 읽는다. 없으면 null. (손자 이후의 같은 이름 태그는 무시한다.) */
	static String text(Element parent, String tag)
	{
		Element e = directChild(parent, tag);
		if (e == null)
			return null;
		String s = e.getTextContent();
		return s == null ? null : s.trim();
	}

	/** parent의 자식 목록에 child를 추가한다. */
	private static void addChild(MavenGoal parent, MavenGoal child)
	{
		parent.addChild(child);
	}

	/** 뷰의 ITreeContentProvider가 호출하는 조회용 메서드. 자식이 없으면 빈 리스트. */
	public static List<MavenGoal> children(MavenGoal goal)
	{
		return goal.getChildren();
	}

	/**
	 * XXE를 방지한 문서 빌더를 만든다. DOCTYPE 선언 자체를 금지하고, 지원되는 경우 외부 엔티티 로딩을 꺼낸다.
	 * 일부 파서에서 특정 feature가 unsupported이면 무시하고, 나머지 조치만 유지한다.
	 */
	public static javax.xml.parsers.DocumentBuilder newSecureDocumentBuilder() throws Exception
	{
		DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
		f.setNamespaceAware(false);
		setFeature(f, "http://apache.org/xml/features/disallow-doctype-decl", true);
		setFeature(f, "http://xml.org/sax/features/external-general-entities", false);
		setFeature(f, "http://xml.org/sax/features/external-parameter-entities", false);
		setFeature(f, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
		return f.newDocumentBuilder();
	}

	/** feature가 현재 파서에서 지원되면 설정하고, 안 되면 조용히 무시한다. */
	private static void setFeature(DocumentBuilderFactory f, String feature, boolean value)
	{
		try
		{
			f.setFeature(feature, value);
		}
		catch (Exception ignored)
		{
			// unsupported feature는 무시. disallow-doctype-decl이 핵심 차단이다.
		}
	}
}
