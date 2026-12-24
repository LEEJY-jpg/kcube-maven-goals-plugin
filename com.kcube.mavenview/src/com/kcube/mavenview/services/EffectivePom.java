package com.kcube.mavenview.services;

import java.io.File;
import java.util.List;

import org.apache.maven.project.MavenProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.m2e.core.MavenPlugin;

import com.kcube.mavenview.services.MavenPomParser.EffectivePlugin;
import com.kcube.mavenview.services.MavenPomParser.Execution;

/**
 * m2e로 Effective POM을 계산해 실제 빌드에 쓰이는 플러그인을 구한다. 부모 POM에서 물려받은 것과 packaging이 기본으로 묶는 것까지 포함한다.
 * 부모 POM을 원격 저장소에서 내려받을 수 있어 느리므로 UI 스레드에서 부르지 않는다.
 */
final class EffectivePom
{
	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private EffectivePom()
	{
	}

	static List<EffectivePlugin> plugins(File pom, IProgressMonitor monitor) throws CoreException
	{
		MavenProject project = MavenPlugin.getMaven().readProject(pom, monitor);
		return project.getBuildPlugins().stream()
			.map(p -> new EffectivePlugin(
				p.getGroupId(),
				p.getArtifactId(),
				p.getExecutions().stream().map(e -> new Execution(e.getId(), List.copyOf(e.getGoals()))).toList()))
			.toList();
	}
}
