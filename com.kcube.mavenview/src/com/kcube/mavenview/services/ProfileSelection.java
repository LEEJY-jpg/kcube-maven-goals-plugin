package com.kcube.mavenview.services;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;

import com.kcube.mavenview.model.MavenGoal;

/**
 * 트리의 Profiles 노드에서 체크한 프로파일을 pom별로 기억하고, 실행할 명령에 {@code -P}로 붙인다(UI 의존성 없음).
 * <p>
 * 체크한 프로파일은 그 프로젝트와 트리에서 그 아래에 있는 모듈의 실행에 적용된다. pom에서 사라진 프로파일은 체크가 남아 있어도 적용하지 않는다.
 */
public final class ProfileSelection
{
	/** pom 경로 → 체크한 프로파일 id. */
	private final Map<String, Set<String>> checked = new TreeMap<>();

	/** PROFILE 노드가 체크돼 있는지 여부. */
	public boolean isChecked(MavenGoal profile)
	{
		return checked.getOrDefault(pomOf(profile), Set.of()).contains(profile.getName());
	}

	/** PROFILE 노드의 체크를 바꾼다. */
	public void setChecked(MavenGoal profile, boolean on)
	{
		String pom = pomOf(profile);
		Set<String> ids = checked.computeIfAbsent(pom, k -> new LinkedHashSet<>());
		if (on)
			ids.add(profile.getName());
		else
			ids.remove(profile.getName());
		if (ids.isEmpty())
			checked.remove(pom);
	}

	/** PROJECT 노드를 실행할 때 적용할 프로파일: 트리의 상위 프로젝트에서 체크한 것부터 차례로. */
	public List<String> activeFor(MavenGoal project)
	{
		Set<String> ids = new LinkedHashSet<>();
		collectActive(project, ids);
		return List.copyOf(ids);
	}

	/** pom을 실행할 때 적용할 프로파일. 같은 pom이 트리의 여러 곳(직접 등록, 다른 프로젝트의 모듈)에 있으면 모두 합친다. */
	public List<String> activeFor(Collection<MavenGoal> roots, String pomPath)
	{
		Set<String> ids = new LinkedHashSet<>();
		roots.forEach(root -> collectActive(root, pomPath, ids));
		return List.copyOf(ids);
	}

	private void collectActive(MavenGoal node, String pomPath, Set<String> ids)
	{
		if (node.getType() == MavenGoal.Type.PROJECT && pomOf(node).equals(pomPath))
			collectActive(node, ids);
		for (MavenGoal child : node.getChildren())
		{
			if (child.getType() == MavenGoal.Type.PROJECT || child.getType() == MavenGoal.Type.MODULES)
				collectActive(child, pomPath, ids);
		}
	}

	private void collectActive(MavenGoal node, Set<String> ids)
	{
		if (node.getParent() != null)
			collectActive(node.getParent(), ids);
		if (node.getType() != MavenGoal.Type.PROJECT)
			return;
		for (MavenGoal folder : node.getChildren())
		{
			if (folder.getType() == MavenGoal.Type.PROFILES)
				folder.getChildren().stream().filter(this::isChecked).map(MavenGoal::getName).forEach(ids::add);
		}
	}

	private static String pomOf(MavenGoal node)
	{
		return PomRegistry.key(node.resolvePomFile());
	}

	/** 명령에 프로파일을 직접 적었는지({@code -P...}, {@code --activate-profiles}) 여부. */
	public static boolean hasProfiles(String commandLine)
	{
		return RunOptions.tokenize(commandLine).stream()
			.anyMatch(t -> t.startsWith("-P") || t.startsWith("--activate-profiles"));
	}

	/** 명령에 프로파일을 붙인다. 명령에 이미 적혀 있으면(예: "-Pdev"를 넣어 저장한 즐겨찾기) 그쪽을 따르고 붙이지 않는다. */
	public static String withProfiles(String commandLine, List<String> ids)
	{
		if (ids.isEmpty() || hasProfiles(commandLine))
			return commandLine;
		String arg = "-P" + String.join(",", ids);
		return commandLine + " " + (arg.contains(" ") ? '"' + arg + '"' : arg);
	}

	/** 저장된 체크 상태를 읽는다. 파일이 없으면 빈 상태가 된다. */
	void load(Path file) throws IOException
	{
		checked.clear();
		if (!Files.isRegularFile(file))
			return;
		Properties props = new Properties();
		try (InputStream in = Files.newInputStream(file))
		{
			props.load(in);
		}
		for (String pom : props.stringPropertyNames())
		{
			Set<String> ids = new LinkedHashSet<>(List.of(props.getProperty(pom).split(",")));
			ids.remove("");
			if (!ids.isEmpty())
				checked.put(pom, ids);
		}
	}

	/** 체크 상태를 저장한다. 쓰다가 중단돼도 기존 파일이 깨지지 않게 임시 파일에 쓴 뒤 바꿔치기한다. */
	void save(Path file) throws IOException
	{
		Properties props = new Properties();
		checked.forEach((pom, ids) -> props.setProperty(pom, String.join(",", ids)));
		Files.createDirectories(file.getParent());
		Path temp = file.resolveSibling(file.getFileName() + ".tmp");
		try (OutputStream out = Files.newOutputStream(temp))
		{
			props.store(out, null);
		}
		Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
	}
}
