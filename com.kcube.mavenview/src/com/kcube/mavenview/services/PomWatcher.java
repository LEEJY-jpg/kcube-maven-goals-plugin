package com.kcube.mavenview.services;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.kcube.mavenview.model.MavenGoal;

/**
 * 등록된 프로젝트(하위 모듈 pom 포함)의 pom.xml 수정 여부를 파일 수정 시각/크기로 감지한다.
 * <p>
 * 파싱된 시점의 지문을 {@link #remember}로 기록해 두고, {@link #changed}가 현재 파일 상태와 다른 프로젝트 키를 돌려준다.
 */
public final class PomWatcher
{
	/** UI 스레드(remember/forget)와 백그라운드 점검(changed)이 함께 쓰므로 동시성 맵을 쓴다. */
	private final Map<String, String> fingerprints = new ConcurrentHashMap<>();

	/** 프로젝트 트리에 속한 모든 pom.xml(루트 + 모듈)의 현재 상태를 지문으로 기록한다. */
	public void remember(String key, MavenGoal root)
	{
		remember(key, root, Map.of());
	}

	/**
	 * 프로젝트 트리에 속한 모든 pom.xml의 상태를 지문으로 기록한다. 현재 상태가 아니라 파싱할 때 읽은 상태(states)를 써서, 그 뒤에 저장된 변경을
	 * {@link #changed}가 찾아내게 한다. states에 없는 pom은 현재 상태를 쓴다.
	 */
	void remember(String key, MavenGoal root, Map<String, String> states)
	{
		fingerprints.put(key, fingerprint(root, states));
	}

	/** 파일이 바뀌었는지 비교할 상태(수정 시각과 크기). */
	static String stateOf(File file)
	{
		return file.lastModified() + "|" + file.length();
	}

	/** 더 이상 감시하지 않는다. */
	public void forget(String key)
	{
		fingerprints.remove(key);
	}

	/** 기록된 지문과 현재 pom 파일 상태가 달라진 프로젝트 키 목록. 기록이 없는 프로젝트는 포함하지 않는다. */
	public List<String> changed(Map<String, MavenGoal> projects)
	{
		List<String> result = new ArrayList<>();
		for (Map.Entry<String, MavenGoal> e : projects.entrySet())
		{
			String old = fingerprints.get(e.getKey());
			if (old != null && !old.equals(fingerprint(e.getValue(), Map.of())))
				result.add(e.getKey());
		}
		return result;
	}

	private static String fingerprint(MavenGoal root, Map<String, String> states)
	{
		StringBuilder sb = new StringBuilder();
		append(root, states, sb);
		return sb.toString();
	}

	private static void append(MavenGoal node, Map<String, String> states, StringBuilder sb)
	{
		if (node.getType() == MavenGoal.Type.PROJECT && node.getPomFile() != null)
		{
			File f = node.getPomFile();
			String state = states.get(f.getPath());
			sb.append(f.getPath()).append('|').append(state != null ? state : stateOf(f)).append(';');
		}
		for (MavenGoal child : MavenPomParser.children(node))
		{
			// PROJECT와 그 아래 폴더(Modules)만 따라가면 충분하다(goal/execution 노드에는 pom이 없다).
			if (child.getType() == MavenGoal.Type.PROJECT || child.getType() == MavenGoal.Type.MODULES)
				append(child, states, sb);
		}
	}
}
