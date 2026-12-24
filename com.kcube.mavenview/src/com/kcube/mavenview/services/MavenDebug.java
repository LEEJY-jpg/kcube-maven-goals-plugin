package com.kcube.mavenview.services;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.debug.core.DebugPlugin;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.ILaunchConfigurationType;
import org.eclipse.debug.core.ILaunchConfigurationWorkingCopy;
import org.eclipse.debug.core.ILaunchManager;
import org.eclipse.debug.core.sourcelookup.ISourceContainer;
import org.eclipse.debug.core.sourcelookup.ISourceLookupDirector;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.launching.IJavaLaunchConfigurationConstants;
import org.eclipse.jdt.launching.sourcelookup.containers.JavaProjectSourceContainer;

/**
 * Maven 빌드와 그 빌드가 띄우는 JVM을 Eclipse 디버거에 연결한다.
 * <p>
 * Eclipse가 포트를 열고 기다리면(Remote Java Application의 "Socket Listen") 디버그 대상 JVM들이 시작할 때 스스로 접속해 온다. JVM마다 포트를
 * 정하고 뜨기를 기다릴 필요가 없어, 테스트(surefire/failsafe)나 spring-boot:run처럼 별도로 뜨는 JVM이 몇 개든 한 세션에서 잡힌다.
 */
final class MavenDebug
{
	/** 별도 JVM을 띄우는 플러그인들이 디버그 인자를 받는 사용자 속성. */
	private static final String[] FORK_PROPERTIES = {
		"maven.surefire.debug",
		"maven.failsafe.debug",
		"spring-boot.run.jvmArguments"};

	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private MavenDebug()
	{
	}

	/** 시작할 때 주어진 포트의 디버거로 접속하고, 디버거가 중단점을 설치할 때까지 기다리게 하는 JVM 인자. */
	static String agent(int port)
	{
		return "-agentlib:jdwp=transport=dt_socket,server=n,suspend=y,address=localhost:" + port;
	}

	/** 빌드가 따로 띄우는 JVM도 디버거에 접속하도록 인자를 덧붙인다. 사용자가 이미 지정한 속성은 건드리지 않는다. */
	static String withForkArgs(String goals, String agent)
	{
		List<String> tokens = RunOptions.tokenize(goals);
		StringBuilder sb = new StringBuilder(goals);
		for (String property : FORK_PROPERTIES)
		{
			String option = "-D" + property;
			if (tokens.stream().noneMatch(t -> t.equals(option) || t.startsWith(option + "=")))
				sb.append(' ').append(option).append('=').append(agent);
		}
		return sb.toString();
	}

	/** 비어 있는 로컬 포트를 하나 고른다. */
	static int freePort() throws IOException
	{
		try (ServerSocket socket = new ServerSocket(0))
		{
			return socket.getLocalPort();
		}
	}

	/** 포트를 열고 JVM들의 접속을 기다리는 디버그 세션을 시작한다. 빌드가 끝나면 {@link #close}로 닫아야 한다. */
	static ILaunch listen(int port, String label, IProgressMonitor monitor) throws CoreException
	{
		ILaunchManager manager = DebugPlugin.getDefault().getLaunchManager();
		ILaunchConfigurationType type = manager.getLaunchConfigurationType(
			IJavaLaunchConfigurationConstants.ID_REMOTE_JAVA_APPLICATION);
		ILaunchConfigurationWorkingCopy wc = type.newInstance(null, manager.generateLaunchConfigurationName(fileSafe(label)));
		wc.setAttribute(
			IJavaLaunchConfigurationConstants.ATTR_VM_CONNECTOR,
			IJavaLaunchConfigurationConstants.ID_SOCKET_LISTEN_VM_CONNECTOR);
		Map<String, String> connect = new HashMap<>();
		connect.put("port", String.valueOf(port));
		connect.put("connectionLimit", "0"); // 무제한: Maven 자신과 테스트/앱 JVM이 모두 접속한다.
		wc.setAttribute(IJavaLaunchConfigurationConstants.ATTR_CONNECT_MAP, connect);
		wc.setAttribute(IJavaLaunchConfigurationConstants.ATTR_ALLOW_TERMINATE, true);
		ILaunch launch = wc.launch(ILaunchManager.DEBUG_MODE, monitor);
		addWorkspaceSources(launch);
		return launch;
	}

	/** 중단점에서 멈췄을 때 소스를 찾도록 워크스페이스의 모든 Java 프로젝트를 소스 위치에 더한다(멀티 모듈이면 여러 프로젝트에 걸친다). */
	private static void addWorkspaceSources(ILaunch launch)
	{
		if (!(launch.getSourceLocator() instanceof ISourceLookupDirector director))
			return;
		List<ISourceContainer> containers = new ArrayList<>();
		for (IProject project : ResourcesPlugin.getWorkspace().getRoot().getProjects())
		{
			try
			{
				if (project.isOpen() && project.hasNature(JavaCore.NATURE_ID))
					containers.add(new JavaProjectSourceContainer(JavaCore.create(project)));
			}
			catch (CoreException e)
			{
				PluginLog.log(IStatus.WARNING, "Cannot use sources of " + project.getName(), e);
			}
		}
		containers.addAll(Arrays.asList(director.getSourceContainers()));
		director.setSourceContainers(containers.toArray(new ISourceContainer[0]));
	}

	/** 접속 대기를 끝내고 세션을 Debug 뷰에서 치운다. null이면 아무것도 하지 않는다. */
	static void close(ILaunch launch)
	{
		if (launch == null)
			return;
		try
		{
			if (!launch.isTerminated())
				launch.terminate();
			DebugPlugin.getDefault().getLaunchManager().removeLaunch(launch);
		}
		catch (CoreException e)
		{
			PluginLog.log(IStatus.WARNING, "Failed to close the debug session", e);
		}
	}

	/** 런치 설정 이름에 쓸 수 없는 문자를 바꾼다. */
	static String fileSafe(String name)
	{
		return name.replaceAll("[\\\\/:*?\"<>|&@]", "_");
	}
}
