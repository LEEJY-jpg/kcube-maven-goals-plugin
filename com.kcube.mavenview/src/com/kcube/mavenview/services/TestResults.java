package com.kcube.mavenview.services;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jdt.junit.JUnitCore;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

import com.kcube.mavenview.Messages;

/** Maven이 실행한 테스트의 결과를 Eclipse JUnit 뷰로 연다. */
public final class TestResults
{
	private static final String JUNIT_VIEW = "org.eclipse.jdt.junit.ResultView";

	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private TestResults()
	{
	}

	/**
	 * 빌드가 만든 테스트 결과를 JUnit 뷰로 연다. 파일을 읽는 일은 백그라운드에서 한다.
	 *
	 * @param since 이 시각(epoch ms) 이후의 결과만 연다. 0이면 전부
	 * @param orAll since 이후의 결과가 없으면 남아 있는 결과를 모두 열지 여부
	 * @param none 결과가 하나도 없을 때 UI 스레드에서 부를 동작
	 */
	public static void open(File pom, long since, boolean orAll, Runnable none)
	{
		Job job = new Job(Messages.get("job.testResults"))
		{
			@Override
			protected IStatus run(IProgressMonitor monitor)
			{
				List<Path> reports = TestReports.find(pom, since);
				if (reports.isEmpty() && orAll)
					reports = TestReports.find(pom, 0);
				if (reports.isEmpty())
					onPage(page -> none.run());
				else
					show(pom, reports);
				return Status.OK_STATUS;
			}
		};
		job.schedule();
	}

	private static void show(File pom, List<Path> reports)
	{
		Path merged = null;
		try
		{
			merged = Files.createTempFile("maven-goals-tests", ".xml");
			if (TestReports.merge(reports, MavenPomParser.artifactIdOf(pom), projectOf(reports), merged) == 0)
				return;
			// 뷰가 먼저 열려 있어야 새로 읽은 결과를 바로 보여 준다.
			onPage(page -> {
				try
				{
					page.showView(JUNIT_VIEW, null, IWorkbenchPage.VIEW_VISIBLE);
				}
				catch (Exception e)
				{
					PluginLog.log(IStatus.WARNING, "Cannot open the JUnit view", e);
				}
			});
			JUnitCore.importTestRunSession(merged.toFile());
		}
		catch (Exception e)
		{
			PluginLog.log(IStatus.WARNING, "Cannot open the test results of " + pom, e);
		}
		finally
		{
			if (merged != null)
				merged.toFile().delete();
		}
	}

	/** 결과가 모두 한 모듈의 것이고 그 모듈이 workspace 프로젝트면 그 이름. JUnit 뷰는 실행 하나에 프로젝트를 하나만 연결할 수 있다. */
	private static String projectOf(List<Path> reports)
	{
		List<Path> modules = reports.stream().map(TestReports::moduleOf).distinct().toList();
		if (modules.size() != 1)
			return null;
		for (IContainer c : ResourcesPlugin.getWorkspace().getRoot().findContainersForLocationURI(modules.get(0).toUri()))
		{
			if (c.getType() == IResource.PROJECT && c.isAccessible())
				return c.getName();
		}
		return null;
	}

	/** 열려 있는 창의 페이지로 UI 스레드에서 action을 실행하고 끝날 때까지 기다린다. Eclipse가 종료 중이거나 창이 없으면 아무것도 하지 않는다. */
	private static void onPage(Consumer<IWorkbenchPage> action)
	{
		if (!PlatformUI.isWorkbenchRunning())
			return;
		Display display = PlatformUI.getWorkbench().getDisplay();
		if (display.isDisposed())
			return;
		display.syncExec(() -> {
			IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
			if (window == null && PlatformUI.getWorkbench().getWorkbenchWindowCount() > 0)
				window = PlatformUI.getWorkbench().getWorkbenchWindows()[0];
			if (window != null && window.getActivePage() != null)
				action.accept(window.getActivePage());
		});
	}
}
