package com.kcube.mavenview.services;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.SubMonitor;
import org.eclipse.core.runtime.jobs.Job;

import com.kcube.mavenview.Messages;
import com.kcube.mavenview.model.MavenGoal;

/** Maven 빌드가 바꾼 파일(target, 생성된 소스 등)을 Eclipse가 알도록, 빌드가 끝난 프로젝트를 workspace에서 새로고침한다. */
final class WorkspaceRefresh
{
	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private WorkspaceRefresh()
	{
	}

	/** 설정이 켜져 있으면 pom과 그 하위 모듈에 해당하는 workspace 리소스를 백그라운드에서 새로고침한다. 어느 스레드에서 불러도 된다. */
	static void schedule(File pom)
	{
		if (!MavenSettings.refreshAfterBuild())
			return;
		Job job = new Job(Messages.get("job.refreshWorkspace"))
		{
			@Override
			protected IStatus run(IProgressMonitor monitor)
			{
				List<IContainer> targets = targets(pom);
				Set<Path> projects = projectDirs(targets);
				SubMonitor progress = SubMonitor.convert(monitor, targets.size());
				for (IContainer target : targets)
				{
					try
					{
						refresh(target, projects, progress.split(1));
					}
					catch (CoreException e)
					{
						// 하나를 새로고침하지 못해도(그사이 프로젝트가 닫힌 경우 등) 나머지는 계속한다.
						PluginLog.log(IStatus.WARNING, "Failed to refresh " + target.getFullPath(), e);
					}
				}
				return Status.OK_STATUS;
			}
		};
		job.schedule();
	}

	/** targets 중 프로젝트들의 폴더. */
	private static Set<Path> projectDirs(List<IContainer> targets)
	{
		Set<Path> dirs = new HashSet<>();
		for (IContainer target : targets)
		{
			IPath location = target.getLocation();
			if (target.getType() == IResource.PROJECT && location != null)
				dirs.add(canonical(location.toFile()));
		}
		return dirs;
	}

	/**
	 * container를 끝까지 새로고침하되, 안에 있는 다른 프로젝트(projects)의 폴더는 건너뛴다. 멀티 모듈에서 같은 폴더를 부모와 모듈이 거듭 읽지 않게
	 * 한다. 건너뛴 폴더는 그 프로젝트를 새로고침할 때 Eclipse가 같은 위치의 리소스(alias)에도 변경을 반영한다. 다만 변경만 반영하므로, 부모가 이번에
	 * 처음 알게 된 폴더는 건너뛰지 않고 전부 읽는다.
	 */
	static void refresh(IContainer container, Set<Path> projects, IProgressMonitor monitor) throws CoreException
	{
		IPath location = container.getLocation();
		Path here = location == null ? null : canonical(location.toFile());
		if (here == null || projects.stream().noneMatch(p -> !p.equals(here) && p.startsWith(here)))
		{
			container.refreshLocal(IResource.DEPTH_INFINITE, monitor);
			return;
		}
		Set<IResource> known = Set.of(container.members());
		SubMonitor progress = SubMonitor.convert(monitor, 100);
		container.refreshLocal(IResource.DEPTH_ONE, progress.split(5));
		IResource[] members = container.members();
		progress.setWorkRemaining(members.length);
		for (IResource member : members)
		{
			SubMonitor step = progress.split(1);
			if (!(member instanceof IContainer folder))
				continue;
			IPath at = folder.getLocation();
			if (at == null || !known.contains(folder) || !projects.contains(canonical(at.toFile())))
				refresh(folder, projects, step);
		}
	}

	/**
	 * 새로고침할 리소스: 빌드한 폴더 안에 있는 열린 프로젝트 전체와, 그 폴더가 다른 프로젝트의 일부이면 그 하위 폴더. workspace에 없는 pom이면 빈
	 * 목록이다.
	 */
	private static List<IContainer> targets(File pom)
	{
		IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
		Set<IContainer> result = new LinkedHashSet<>();
		List<Path> dirs = buildDirs(pom);
		for (IProject project : root.getProjects())
		{
			IPath location = project.getLocation();
			if (project.isOpen() && location != null && isInside(canonical(location.toFile()), dirs))
				result.add(project);
		}
		for (Path dir : dirs)
		{
			for (IContainer c : root.findContainersForLocationURI(dir.toUri()))
			{
				if (c.getType() == IResource.FOLDER && c.isAccessible() && !result.contains(c.getProject()))
					result.add(c);
			}
		}
		return List.copyOf(result);
	}

	/**
	 * 빌드가 바꿀 수 있는 폴더들: pom이 있는 폴더와, 그 밖에 있는 모듈({@code <module>../api</module>})의 폴더. pom을 읽을 수 없으면 pom이 있는
	 * 폴더만 돌려준다.
	 */
	static List<Path> buildDirs(File pom)
	{
		List<Path> dirs = new ArrayList<>();
		dirs.add(canonical(pom.getAbsoluteFile().getParentFile()));
		try
		{
			collect(MavenPomParser.parseProject(pom), dirs);
		}
		catch (Exception e)
		{
			PluginLog.log(IStatus.WARNING, "Cannot read the modules of " + pom, e);
		}
		return dirs;
	}

	private static void collect(MavenGoal node, List<Path> dirs)
	{
		if (node.getType() == MavenGoal.Type.PROJECT)
		{
			Path dir = canonical(node.getPomFile().getAbsoluteFile().getParentFile());
			if (!isInside(dir, dirs))
				dirs.add(dir);
		}
		node.getChildren().forEach(child -> collect(child, dirs));
	}

	/** path가 dirs 중 하나이거나 그 아래에 있는지 여부. */
	static boolean isInside(Path path, List<Path> dirs)
	{
		return dirs.stream().anyMatch(path::startsWith);
	}

	/** 심볼릭 링크 등으로 같은 폴더가 다르게 적혀 있어도 비교할 수 있게 정규 경로로 바꾼다. */
	private static Path canonical(File file)
	{
		return Path.of(PomRegistry.key(file));
	}
}
