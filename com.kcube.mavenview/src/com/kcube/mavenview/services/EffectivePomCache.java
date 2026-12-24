package com.kcube.mavenview.services;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

import org.w3c.dom.Element;

import com.kcube.mavenview.services.MavenPomParser.EffectivePlugin;

/**
 * pom별 Effective POM 플러그인 캐시. pom 하나만 고쳐도 프로젝트 전체를 다시 파싱하므로, 영향을 받지 않는 모듈은 앞서 계산한 결과를 쓴다.
 * <p>
 * 결과를 좌우하는 파일들(pom 자신, 상위 폴더로 이어지는 부모 pom들, settings.xml, {@code .mvn})의 수정 시각과 크기가 그대로일 때만 캐시를 쓴다.
 * 없는 파일도 "없음"으로 기억해, 나중에 생기면 다시 계산한다. m2e에 의존하지 않아 단위 테스트에서 그대로 쓸 수 있다.
 */
final class EffectivePomCache
{
	/**
	 * 새로 계산한 결과.
	 *
	 * @param poms 계산에 쓰인 로컬 pom들(자신과 부모). 미리 살펴본 파일 밖의 pom이 있으면 변경을 알 수 없으므로 캐시하지 않는다
	 * @param cacheable 파일만 봐서는 바뀌었는지 알 수 없는 것(원격 SNAPSHOT 부모 등)이 섞여 있으면 false
	 */
	record Loaded(List<EffectivePlugin> plugins, Collection<File> poms, boolean cacheable)
	{
	}

	/** Effective POM을 실제로 계산하는 방법. */
	@FunctionalInterface
	interface Loader
	{
		Loaded load(File pom) throws Exception;
	}

	private record Entry(Map<String, String> inputs, List<EffectivePlugin> plugins)
	{
	}

	private final Map<String, Entry> entries = new ConcurrentHashMap<>();

	/**
	 * pom의 플러그인. 관련 파일이 그대로면 캐시에서, 아니면 loader로 계산해 돌려준다. 계산에 실패하면 예외를 그대로 던지고 아무것도 기억하지 않는다.
	 *
	 * @param settings 모든 pom에 영향을 주는 파일들(settings.xml 등). 없는 파일이어도 된다
	 */
	List<EffectivePlugin> pluginsOf(File pom, Collection<File> settings, Loader loader) throws Exception
	{
		String key = pom.getCanonicalPath();
		// 계산하기 전에 읽어 둔다. 계산하는 동안 파일이 바뀌면 다음에 비교할 때 달라서 다시 계산한다.
		Map<String, String> inputs = inputs(pom, settings);
		Entry cached = entries.get(key);
		if (cached != null && cached.inputs().equals(inputs))
			return cached.plugins();
		entries.remove(key);
		Loaded loaded = loader.load(pom);
		if (loaded.cacheable() && containsAll(inputs.keySet(), loaded.poms()))
			entries.put(key, new Entry(inputs, loaded.plugins()));
		return loaded.plugins();
	}

	void clear()
	{
		entries.clear();
	}

	private static boolean containsAll(Set<String> paths, Collection<File> files) throws IOException
	{
		for (File f : files)
		{
			if (!paths.contains(f.getCanonicalPath()))
				return false;
		}
		return true;
	}

	/** 결과를 좌우하는 파일들의 정규 경로 → 현재 상태. */
	private static Map<String, String> inputs(File pom, Collection<File> settings) throws IOException
	{
		Map<String, String> result = new TreeMap<>();
		for (File f : settings)
			add(result, f);
		for (File dir = pom.getCanonicalFile().getParentFile(); dir != null; dir = dir.getParentFile())
		{
			add(result, new File(dir, ".mvn/maven.config"));
			add(result, new File(dir, ".mvn/extensions.xml"));
		}
		// 순환 참조면 이미 넣은 pom에서 멈춘다.
		for (File p = pom; p != null && add(result, p);)
			p = parentOf(p);
		return result;
	}

	/** 처음 넣는 파일이면 true. */
	private static boolean add(Map<String, String> inputs, File file) throws IOException
	{
		return inputs.put(file.getCanonicalPath(), file.lastModified() + "|" + file.length()) == null;
	}

	/**
	 * Maven이 부모 pom을 찾아볼 로컬 위치({@code <relativePath>}, 기본값 ../pom.xml). 파일이 없어도 돌려준다. 부모가 없거나, relativePath를 비워 두어
	 * 저장소에서만 찾거나, 읽을 수 없는 pom이면 null.
	 */
	private static File parentOf(File pom)
	{
		if (!pom.isFile())
			return null;
		try
		{
			Element project = MavenPomParser.newSecureDocumentBuilder().parse(pom).getDocumentElement();
			Element parent = MavenPomParser.directChild(project, "parent");
			if (parent == null)
				return null;
			String path = MavenPomParser.text(parent, "relativePath");
			if (path == null)
				path = "../pom.xml";
			if (path.isEmpty())
				return null;
			File file = new File(pom.getCanonicalFile().getParentFile(), path);
			return file.isDirectory() ? new File(file, "pom.xml") : file;
		}
		catch (Exception e)
		{
			return null; // 깨진 pom은 계산도 실패하므로 캐시되지 않는다.
		}
	}
}
