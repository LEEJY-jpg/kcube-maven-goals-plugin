package com.kcube.mavenview.services;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import org.apache.maven.artifact.ArtifactUtils;
import org.apache.maven.project.MavenProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.m2e.core.MavenPlugin;
import org.eclipse.m2e.core.embedder.IMavenConfiguration;

import com.kcube.mavenview.services.EffectivePomCache.Loaded;
import com.kcube.mavenview.services.MavenPomParser.EffectivePlugin;
import com.kcube.mavenview.services.MavenPomParser.Execution;

/**
 * m2e로 Effective POM을 계산해 실제 빌드에 쓰이는 플러그인을 구한다. 부모 POM에서 물려받은 것과 packaging이 기본으로 묶는 것까지 포함한다.
 * 부모 POM을 원격 저장소에서 내려받을 수 있어 느리므로 UI 스레드에서 부르지 않는다. 관련 파일이 그대로인 pom은 {@link EffectivePomCache}의 결과를 쓴다.
 */
final class EffectivePom
{
	private static final EffectivePomCache CACHE = new EffectivePomCache();

	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private EffectivePom()
	{
	}

	static List<EffectivePlugin> plugins(File pom, IProgressMonitor monitor) throws Exception
	{
		return CACHE.pluginsOf(pom, settingsFiles(), p -> load(p, monitor));
	}

	/** 다음에는 모든 pom을 다시 계산하게 한다. */
	static void clearCache()
	{
		CACHE.clear();
	}

	private static List<File> settingsFiles()
	{
		IMavenConfiguration config = MavenPlugin.getMavenConfiguration();
		List<File> files = new ArrayList<>();
		files.add(new File(System.getProperty("user.home"), ".m2/settings.xml"));
		for (String path : new String[] {config.getUserSettingsFile(), config.getGlobalSettingsFile()})
		{
			if (path != null && !path.isBlank())
				files.add(new File(path));
		}
		return files;
	}

	private static Loaded load(File pom, IProgressMonitor monitor) throws CoreException
	{
		MavenProject project = MavenPlugin.getMaven().readProject(pom, monitor);
		List<EffectivePlugin> plugins = project.getBuildPlugins().stream()
			.map(p -> new EffectivePlugin(
				p.getGroupId(),
				p.getArtifactId(),
				p.getExecutions().stream().map(e -> new Execution(e.getId(), List.copyOf(e.getGoals()))).toList()))
			.toList();
		List<File> poms = new ArrayList<>();
		boolean cacheable = MavenPlugin.getMaven().getSettings().getProfiles().stream()
			.noneMatch(p -> p.getActivation() != null && p.getActivation().getFile() != null);
		for (MavenProject p = project; p != null; p = p.getParent())
		{
			if (p.getFile() != null)
				poms.add(p.getFile());
			else if (ArtifactUtils.isSnapshot(p.getVersion()))
				cacheable = false; // 저장소의 SNAPSHOT 부모는 언제든 바뀔 수 있다.
			// 파일이 있는지에 따라 켜지는 프로파일은 pom이 그대로여도 결과가 달라진다.
			if (p.getOriginalModel().getProfiles().stream().anyMatch(x -> x.getActivation() != null && x.getActivation().getFile() != null))
				cacheable = false;
			if (p.getParent() == null && p.getOriginalModel().getParent() != null)
				cacheable = false; // 부모를 끝까지 확인하지 못했다.
		}
		return new Loaded(plugins, poms, cacheable);
	}
}
