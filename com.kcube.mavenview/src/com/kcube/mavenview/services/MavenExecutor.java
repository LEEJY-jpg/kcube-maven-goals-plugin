package com.kcube.mavenview.services;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.IJobChangeEvent;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.runtime.jobs.JobChangeAdapter;
import org.eclipse.debug.core.DebugException;
import org.eclipse.debug.core.DebugPlugin;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.ILaunchConfigurationType;
import org.eclipse.debug.core.ILaunchConfigurationWorkingCopy;
import org.eclipse.debug.core.ILaunchManager;
import org.eclipse.debug.core.ILaunchesListener2;
import org.eclipse.debug.core.model.IProcess;
import org.eclipse.debug.core.model.IStreamMonitor;
import org.eclipse.debug.core.model.IStreamsProxy;
import org.eclipse.jdt.launching.IJavaLaunchConfigurationConstants;
import org.eclipse.m2e.actions.MavenLaunchConstants;
import org.eclipse.ui.console.ConsolePlugin;
import org.eclipse.ui.console.IConsole;
import org.eclipse.ui.console.IConsoleManager;
import org.eclipse.ui.console.MessageConsole;

import com.kcube.mavenview.Messages;
import com.kcube.mavenview.model.MavenGoal;
import com.kcube.mavenview.services.BuildLog.Kind;
import com.kcube.mavenview.services.BuildStatus.State;

/**
 * 트리에서 더블클릭한 goal을 실제로 실행하는 서비스.
 * <p>
 * 두 가지 실행 방식을 지원한다: 외부 {@code mvn} 프로세스를 띄우는 방식({@link #runExternal})과 Eclipse에 내장된 m2e Maven 런타임을 쓰는
 * 방식({@link #runEmbedded}). 어떤 방식을 쓸지는 뷰 툴바의 체크박스 상태({@code useExternalMvn})로 결정된다.
 */
public final class MavenExecutor
{
	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private MavenExecutor()
	{
	}

	/** 노드에서 Maven에 전달할 실행 문자열을 꺼낸다. EXECUTION은 goal 필드, 그 외(phase 등)는 노드 이름이다. */
	public static String goalString(MavenGoal goal)
	{
		return goal.getType() == MavenGoal.Type.EXECUTION ? goal.getGoal() : goal.getName();
	}

	/**
	 * Maven을 실행한다.
	 *
	 * @param goalString 트리 노드나 즐겨찾기의 실행 문자열(예: "clean install"). 빌드 상태를 이 항목에 표시한다
	 * @param command 실제로 실행할 명령. 체크한 프로파일 등이 붙어 goalString과 다를 수 있다
	 * @param debug true면 Maven과, 빌드가 따로 띄우는 테스트/Spring Boot JVM을 Eclipse 디버거에 연결한다
	 */
	public static void run(File pom, String goalString, String command, boolean useExternalMvn, boolean debug)
	{
		run(pom, goalString, command, useExternalMvn, debug, state -> {
		});
	}

	/** 위와 같고, 빌드가 끝나면 결과를 whenDone에 한 번 알린다(빌드 스레드에서 부른다). */
	static void run(
		File pom,
		String goalString,
		String command,
		boolean useExternalMvn,
		boolean debug,
		Consumer<State> whenDone)
	{
		String statusEntry = GoalHistory.entry(PomRegistry.key(pom), goalString);
		if (useExternalMvn)
		{
			runExternal(pom, statusEntry, command, debug, whenDone);
		}
		else
		{
			runEmbedded(pom, statusEntry, command, debug, whenDone);
		}
	}

	// m2e 자체 런치 설정으로 실행한다("Run As > Maven Build"와 동일한 경로).
	// 따라서 Eclipse에 내장된 Maven 런타임이 쓰이고, Console도 Eclipse가 직접 관리한다.
	// launch()는 동기 호출이고 launch 전 빌드 등으로 오래 걸릴 수 있어 UI 스레드가 아니라 Job에서 부른다.
	// 런치 진행 상황은 Eclipse가 자체 UI로 보여주므로 이 Job은 system Job으로 숨긴다.
	private static void runEmbedded(
		File pom,
		String statusEntry,
		String goalString,
		boolean debug,
		Consumer<State> whenDone)
	{
		EmbeddedMvnJob job = new EmbeddedMvnJob(pom, statusEntry, goalString, debug, whenDone);
		EMBEDDED.add(job);
		job.schedule();
	}

	/** 시작하는 중이거나 실행 중인 내장 Maven 빌드. Stop에 쓰인다. */
	private static final Set<EmbeddedMvnJob> EMBEDDED = ConcurrentHashMap.newKeySet();

	/** 내장 Maven 런치를 시작하는 Job. Job은 런치를 시작하면 끝나지만, 빌드가 끝날 때까지 {@link #EMBEDDED}에 남아 결과를 추적한다. */
	private static final class EmbeddedMvnJob extends Job
	{
		/** m2e는 런치 준비 상태를 공유 객체에 담으므로 동시에 시작하면 실패한다. 시작만 하나씩 하고, 빌드는 함께 돌아간다. */
		private static final Object LAUNCH_LOCK = new Object();

		private final File pom;
		private final String goalString;
		private final boolean debug;
		private final long statusId;
		private final ResumeHint resume;
		private final Consumer<State> whenDone;
		private volatile ILaunch build;
		private volatile boolean cancelled;

		EmbeddedMvnJob(File pom, String statusEntry, String goalString, boolean debug, Consumer<State> whenDone)
		{
			super("Maven - " + goalString);
			this.whenDone = whenDone;
			this.pom = pom;
			this.goalString = goalString;
			this.resume = new ResumeHint(goalString);
			this.debug = debug;
			this.statusId = BuildStatus.start(statusEntry, goalString);
			setSystem(true);
			// 런치를 시작하지 못했거나 시작 전에 취소되면 종료 이벤트가 오지 않으므로 여기서 끝낸다.
			addJobChangeListener(new JobChangeAdapter()
			{
				@Override
				public void done(IJobChangeEvent event)
				{
					if (build == null)
						ended(cancelled ? State.CANCELLED : State.FAILURE);
				}
			});
		}

		@Override
		protected IStatus run(IProgressMonitor monitor)
		{
			ILaunch forks = null;
			try
			{
				String goals = MavenSettings.withDefaultArgs(goalString, MavenSettings.defaultArgs());
				if (debug)
				{
					// Maven 자신은 아래의 debug 모드 런치가 연결한다. 이 세션은 빌드가 따로 띄우는 JVM용이다.
					int port = MavenDebug.freePort();
					forks = MavenDebug.listen(port, "Maven Debug - " + goalString, monitor);
					goals = MavenDebug.withForkArgs(goals, MavenDebug.agent(port));
				}
				ILaunchManager launchManager = DebugPlugin.getDefault().getLaunchManager();
				ILaunchConfigurationType type = launchManager.getLaunchConfigurationType(
					MavenLaunchConstants.LAUNCH_CONFIGURATION_TYPE_ID);
				String name = launchManager.generateLaunchConfigurationName(
					MavenDebug.fileSafe("Maven - " + goalString));
				ILaunchConfigurationWorkingCopy wc = type.newInstance(null, name);
				wc.setAttribute(MavenLaunchConstants.ATTR_POM_DIR, pom.getParentFile().getAbsolutePath());
				wc.setAttribute(MavenLaunchConstants.ATTR_GOALS, goals);
				String javaHome = MavenSettings.javaHome();
				if (!javaHome.isEmpty())
					wc.setAttribute(
						IJavaLaunchConfigurationConstants.ATTR_JRE_CONTAINER_PATH, EmbeddedJre.containerPath(javaHome));
				ILaunch started;
				synchronized (LAUNCH_LOCK)
				{
					started = wc.launch(debug ? ILaunchManager.DEBUG_MODE : ILaunchManager.RUN_MODE, monitor);
				}
				build = started;
				watchOutput(started);
				ILaunch forkSession = forks;
				whenTerminated(started, () -> {
					MavenDebug.close(forkSession);
					ended(stateOf(started));
					WorkspaceRefresh.schedule(pom);
				});
				// 런치를 시작하는 동안 Stop을 눌렀으면 이제 중단한다.
				if (cancelled)
					terminate(started);
			}
			catch (Exception e)
			{
				MavenDebug.close(forks);
				if (!cancelled)
					PluginLog.log(IStatus.ERROR, "Failed to launch embedded Maven goal " + goalString, e);
			}
			return Status.OK_STATUS;
		}

		/** 이어서 실행 안내를 찾으려고 출력을 함께 읽는다. 안내는 빌드 맨 끝에 나오므로 시작 직후의 출력은 조금 놓쳐도 된다. */
		private void watchOutput(ILaunch launch)
		{
			for (IProcess process : launch.getProcesses())
			{
				IStreamsProxy streams = process.getStreamsProxy();
				IStreamMonitor out = streams == null ? null : streams.getOutputStreamMonitor();
				if (out != null)
					out.addListener((text, monitor) -> resume.accept(text));
			}
		}

		/** 빌드를 중단한다. 런치 종료는 몇 초 걸릴 수 있어 UI 스레드 밖에서 한다. */
		void stop()
		{
			cancelled = true;
			cancel();
			ILaunch started = build;
			if (started != null)
				java.util.concurrent.CompletableFuture.runAsync(() -> terminate(started));
		}

		private static void terminate(ILaunch launch)
		{
			try
			{
				launch.terminate();
			}
			catch (DebugException e)
			{
				PluginLog.log(IStatus.WARNING, "Failed to stop the embedded Maven build", e);
			}
		}

		private State stateOf(ILaunch launch)
		{
			IProcess[] processes = launch.getProcesses();
			// 프로세스가 없으면 런치 준비 중에 취소된 것이다.
			if (cancelled || processes.length == 0)
				return State.CANCELLED;
			try
			{
				return stateOfExit(processes[0].getExitValue());
			}
			catch (DebugException e)
			{
				return State.CANCELLED;
			}
		}

		/** 결과를 한 번만 기록하고, 오래 걸린 빌드면 알린다. */
		private void ended(State state)
		{
			if (!EMBEDDED.remove(this))
				return;
			long elapsed = BuildStatus.finish(statusId, state, resume.module());
			if (state != State.CANCELLED)
				afterBuild(pom, goalString, state == State.SUCCESS, elapsed);
			whenDone.accept(state);
		}
	}

	/** 내장 Maven의 종료 코드를 상태로 바꾼다. 콘솔의 Terminate 버튼은 SIGTERM(143)으로 끝내므로 실패가 아니라 취소로 본다. */
	static State stateOfExit(int exit)
	{
		if (exit == 0)
			return State.SUCCESS;
		return exit == 130 || exit == 143 ? State.CANCELLED : State.FAILURE;
	}

	/** 취소되지 않고 끝난 빌드의 뒤처리: 알림과, 설정했으면 테스트 결과 열기. */
	private static void afterBuild(File pom, String goalString, boolean success, long elapsed)
	{
		notifyDone(pom, goalString, success, elapsed);
		if (MavenSettings.openTestResults())
			TestResults.open(pom, System.currentTimeMillis() - elapsed, false, () -> {
			});
	}

	/** 오래 걸린 빌드면 다른 일을 하던 사용자가 알 수 있게 알림을 띄운다. */
	private static void notifyDone(File pom, String goalString, boolean success, long elapsed)
	{
		if (elapsed >= NOTIFY_AFTER_MS && MavenSettings.notifyWhenDone())
		{
			BuildConsole.notify(
				Messages.get(success ? "notify.success" : "notify.failure"),
				MavenPomParser.artifactIdOf(pom) + " : " + GoalLabels.shorten(goalString) + "\n"
					+ BuildLog.duration(elapsed));
		}
	}

	/** build 런치가 끝나면 action을 한 번 실행한다. 이미 끝났으면 바로 실행한다. */
	private static void whenTerminated(ILaunch build, Runnable action)
	{
		AtomicBoolean done = new AtomicBoolean();
		ILaunchManager manager = DebugPlugin.getDefault().getLaunchManager();
		ILaunchesListener2 listener = new ILaunchesListener2()
		{
			@Override
			public void launchesTerminated(ILaunch[] launches)
			{
				finishIfDone(launches);
			}

			@Override
			public void launchesRemoved(ILaunch[] launches)
			{
				finishIfDone(launches);
			}

			private void finishIfDone(ILaunch[] launches)
			{
				if (List.of(launches).contains(build))
				{
					manager.removeLaunchListener(this);
					if (done.compareAndSet(false, true))
						action.run();
				}
			}

			@Override
			public void launchesAdded(ILaunch[] launches)
			{
			}

			@Override
			public void launchesChanged(ILaunch[] launches)
			{
			}
		};
		manager.addLaunchListener(listener);
		// 리스너를 달기 전에 이미 끝났거나, 시작 전에 취소돼 프로세스가 없으면 종료 이벤트가 오지 않는다.
		if (build.isTerminated() || !build.hasChildren())
		{
			manager.removeLaunchListener(listener);
			if (done.compareAndSet(false, true))
				action.run();
		}
	}

	/**
	 * 실행 중이거나 시작 대기 중인 외부 mvn Job. 키는 "pom경로\tgoal"이다. 시작하기 전에 {@code putIfAbsent}로 자리를 먼저 잡아
	 * 같은 실행이 거의 동시에 두 번 시작되는 것을 막고, Job이 끝나면(취소 포함) 제거한다. Stop에도 쓰인다.
	 */
	private static final Map<String, ExternalMvnJob> RUNNING = new ConcurrentHashMap<>();

	/** 종료 신호(destroy) 후 mvn이 스스로 끝나길 기다리는 시간. 이 안에 안 끝나면 강제 종료(destroyForcibly)한다. */
	private static final int STOP_GRACE_SECONDS = 5;
	/** 종료 훅(Eclipse 종료 중)에서 기다리는 시간. 종료를 오래 붙잡지 않도록 짧게 잡는다. */
	private static final int SHUTDOWN_GRACE_SECONDS = 2;

	private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase().contains("win");

	static
	{
		// Eclipse가 실제로 종료될 때 fork된 mvn이 자식으로 남아있지 않도록 회수한다(단, 뷰를 닫는 것은 포함 안 함).
		try
		{
			Runtime.getRuntime().addShutdownHook(new Thread(MavenExecutor::killAllOnShutdown, "kcube-maven-shutdown"));
		}
		catch (IllegalStateException ignored)
		{
			// JVM이 이미 종료 중이면 추가할 수 없다.
		}
	}

	/**
	 * 실행 중인 외부 mvn(자식 프로세스 포함)과 내장 Maven 빌드를 모두 중단한다. 외부 mvn은 먼저 정상 종료를 요청하고, {@value #STOP_GRACE_SECONDS}초 안에 끝나지 않으면
	 * 강제 종료한다. 중단을 요청한 개수를 돌려준다.
	 */
	public static int stopAll()
	{
		BuildQueue.cancelAll();
		int count = 0;
		for (ExternalMvnJob job : RUNNING.values())
		{
			job.cancel();
			count++;
		}
		for (EmbeddedMvnJob job : EMBEDDED)
		{
			job.stop();
			count++;
		}
		return count;
	}

	/** Eclipse 종료 시 호출한다. Job 시스템이 이미 내려갔을 수 있으므로 Job을 거치지 않고 프로세스를 직접, 짧게 기다리며 종료한다. */
	private static void killAllOnShutdown()
	{
		for (ExternalMvnJob job : RUNNING.values())
		{
			Process p = job.process;
			if (p != null)
				terminate(p, SHUTDOWN_GRACE_SECONDS, true);
		}
	}

	/**
	 * 프로세스와 그 자식들을 2단계로 종료한다: 먼저 {@code destroy()}로 정상 종료를 요청하고, grace 시간 안에 모두 끝나지 않으면
	 * {@code destroyForcibly()}로 강제 종료한다. 종료 신호를 무시하는 mvn이 좀비로 남는 것을 막는다.
	 *
	 * @param block true면 호출 스레드에서 기다린다(종료 훅용). false면 기다림과 강제 종료를 백그라운드에서 한다(UI 스레드용).
	 */
	static void terminate(Process p, int graceSeconds, boolean block)
	{
		// 종료 신호를 보내기 전에 자식 목록을 먼저 잡는다(부모가 죽으면 자식의 부모 관계가 바뀌어 찾을 수 없다).
		List<ProcessHandle> all = new ArrayList<>();
		p.descendants().forEach(all::add);
		all.add(p.toHandle());
		all.forEach(ProcessHandle::destroy);
		java.util.concurrent.CompletableFuture<?> exited = java.util.concurrent.CompletableFuture.allOf(
			all.stream().map(ProcessHandle::onExit).toArray(java.util.concurrent.CompletableFuture[]::new));
		Runnable force = () -> all.stream().filter(ProcessHandle::isAlive).forEach(ProcessHandle::destroyForcibly);
		if (block)
		{
			try
			{
				exited.get(graceSeconds, TimeUnit.SECONDS);
			}
			catch (Exception e)
			{
				force.run();
			}
		}
		else
		{
			exited.orTimeout(graceSeconds, TimeUnit.SECONDS).whenComplete((v, t) -> {
				if (t != null)
					force.run();
			});
		}
	}

	/**
	 * pom 위치에서 부모 디렉터리로 거슬러 올라가며 Maven Wrapper(mvnw / Windows는 mvnw.cmd)를 찾는다. 멀티 모듈에서는 wrapper가 루트에만 있으므로
	 * 상위까지 탐색한다. 없으면 null. git 체크아웃 직후처럼 실행 권한이 없는 mvnw도 찾아 주며, 그 경우 {@link #needsShell}로 sh를 통해 실행한다.
	 */
	static File findWrapper(File pomDir)
	{
		String name = WINDOWS ? "mvnw.cmd" : "mvnw";
		for (File dir = pomDir; dir != null; dir = dir.getParentFile())
		{
			File candidate = new File(dir, name);
			if (candidate.isFile())
				return candidate;
		}
		return null;
	}

	/** Unix에서 wrapper에 실행 권한이 없으면 직접 실행할 수 없으므로 {@code sh}로 넘겨 실행해야 한다. */
	static boolean needsShell(File wrapper)
	{
		return !WINDOWS && !wrapper.canExecute();
	}

	// 외부 Maven(설정에서 끄지 않았으면 프로젝트의 mvnw 우선, 없으면 preference/PATH의 mvn)을 호출해 실행한다.
	private static void runExternal(
		File pom,
		String statusEntry,
		String goalString,
		boolean debug,
		Consumer<State> whenDone)
	{
		String runKey = pom.getAbsolutePath() + "\t" + goalString;
		// 실행마다 콘솔을 보여준다. 같은 pom의 같은 goal이면 콘솔을 비우고 재사용해 콘솔이 무한정 늘지 않게 한다.
		// goal만 같고 pom이 다른 빌드는 동시에 돌 수 있으므로 콘솔을 나눠야 로그가 섞이거나 지워지지 않는다.
		String title = "Maven - " + MavenPomParser.artifactIdOf(pom) + " : " + goalString;
		MessageConsole console = consoleFor(runKey, title);
		ConsolePlugin.getDefault().getConsoleManager().showConsoleView(console);
		ExternalMvnJob job = new ExternalMvnJob(title, console, pom, goalString, runKey, debug, whenDone);
		// 검사와 등록을 한 번에 해서(원자적) 거의 동시에 두 번 눌러도 하나만 시작한다.
		if (RUNNING.putIfAbsent(runKey, job) != null)
		{
			console.newMessageStream().println(Messages.get("console.already.running"));
			whenDone.accept(State.FAILURE);
			return;
		}
		console.clearConsole();
		job.statusId = BuildStatus.start(statusEntry, goalString);

		// mvn 프로세스는 오래 걸릴 수 있으므로 UI 스레드를 막지 않도록 Job으로 실행한다(Progress 뷰에 표시되고 취소할 수 있다).
		job.schedule();
	}

	/** 외부 mvn 프로세스를 실행하고 출력을 콘솔로 중계하는 Job. 취소하면 mvn과 그 자식 프로세스를 중단한다. */
	private static final class ExternalMvnJob extends Job
	{
		private final MessageConsole console;
		private final File pom;
		private final String goalString;
		private final boolean debug;
		private volatile Process process;
		private volatile boolean cancelled;
		/** {@link BuildStatus} 번호. 예약(schedule)하기 전에 정한다. */
		private volatile long statusId;
		private volatile State result = State.FAILURE;
		private final ResumeHint resume;

		ExternalMvnJob(
			String title,
			MessageConsole console,
			File pom,
			String goalString,
			String runKey,
			boolean debug,
			Consumer<State> whenDone)
		{
			super(title);
			this.console = console;
			this.pom = pom;
			this.goalString = goalString;
			this.resume = new ResumeHint(goalString);
			this.debug = debug;
			// 정상 종료, 오류, 시작 전 취소 어느 경우든 Job이 끝나면 자리를 비운다.
			addJobChangeListener(new JobChangeAdapter()
			{
				@Override
				public void done(IJobChangeEvent event)
				{
					MavenExecutor.RUNNING.remove(runKey, ExternalMvnJob.this);
					// 시작 전에 취소되면 run()도 canceling()도 불리지 않고 결과만 CANCEL이다.
					boolean stopped = cancelled || event.getResult().getSeverity() == IStatus.CANCEL;
					State state = stopped ? State.CANCELLED : result;
					BuildStatus.finish(statusId, state, resume.module());
					whenDone.accept(state);
				}
			});
		}

		@Override
		protected IStatus run(IProgressMonitor monitor)
		{
			long startedAt = System.nanoTime();
			ILaunch debugSession = null;
			try (BuildConsole out = new BuildConsole(console))
			{
				String loginShellPath = loginShellPath();

				List<String> command = new ArrayList<>();
				File wrapper = MavenSettings.useWrapper() ? findWrapper(pom.getParentFile()) : null;
				if (wrapper != null)
				{
					if (needsShell(wrapper))
					{
						out.println(Messages.get("console.wrapper.shell", wrapper.getAbsolutePath()));
						command.add("/bin/sh");
					}
					command.add(wrapper.getAbsolutePath());
				}
				else
				{
					command.add(findMaven(loginShellPath));
				}
				command.add("-f");
				command.add(pom.getAbsolutePath());
				// goalString은 "clean install -DskipTests"처럼 옵션이 섞인 명령행일 수 있어 인자별로 나눠 전달한다.
				String goals = MavenSettings.withDefaultArgs(goalString, MavenSettings.defaultArgs());
				String agent = null;
				if (debug)
				{
					int port = MavenDebug.freePort();
					debugSession = MavenDebug.listen(port, getName(), monitor);
					agent = MavenDebug.agent(port);
					goals = MavenDebug.withForkArgs(goals, agent);
				}
				command.addAll(RunOptions.tokenize(goals));

				ProcessBuilder pb = new ProcessBuilder(command);
				pb.directory(pom.getParentFile());
				pb.redirectErrorStream(true);
				if (loginShellPath != null && !loginShellPath.isBlank())
				{
					pb.environment().put("PATH", loginShellPath);
				}
				String javaHome = MavenSettings.javaHome();
				if (!javaHome.isEmpty())
					pb.environment().put("JAVA_HOME", javaHome);
				if (agent != null)
					pb.environment().merge("MAVEN_OPTS", agent, (opts, a) -> opts + " " + a);
				Process started = pb.start();
				process = started;
				if (cancelled)
					stop(started);
				// 프로세스 출력을 한 줄씩 그대로 콘솔에 중계한다.
				try (BufferedReader r = new BufferedReader(
					new InputStreamReader(started.getInputStream(), StandardCharsets.UTF_8)))
				{
					String line;
					while ((line = r.readLine()) != null)
					{
						resume.line(line);
						out.println(line);
					}
				}
				int exit = started.waitFor();
				long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
				if (cancelled)
					out.println(Kind.WARNING, Messages.get("console.cancelled"));
				else
					finished(out, exit, elapsed);
				return cancelled ? Status.CANCEL_STATUS : Status.OK_STATUS;
			}
			catch (Exception e)
			{
				try (BuildConsole err = new BuildConsole(console))
				{
					err.println(Kind.ERROR, Messages.get("console.error", e.getMessage()));
				}
				catch (Exception ignored)
				{
					// 콘솔마저 쓸 수 없으면 아래 로그로만 남긴다.
				}
				PluginLog.log(IStatus.WARNING, "Failed to run external Maven goal " + goalString, e);
				return Status.OK_STATUS;
			}
			finally
			{
				MavenDebug.close(debugSession);
				// 실패하거나 취소된 빌드도 파일을 바꿨을 수 있다(예: clean 후 컴파일 실패).
				if (process != null)
					WorkspaceRefresh.schedule(pom);
			}
		}

		/** 결과를 콘솔에 남기고, 오래 걸린 빌드면 알린다. */
		private void finished(BuildConsole out, int exit, long elapsed)
		{
			result = exit == 0 ? State.SUCCESS : State.FAILURE;
			out.println(
				exit == 0 ? Kind.SUCCESS : Kind.ERROR,
				Messages.get("console.finished", exit, BuildLog.duration(elapsed)));
			afterBuild(pom, goalString, exit == 0, elapsed);
		}

		/** Progress 뷰에서 취소하면 실행 중인 mvn 프로세스 트리를 중단한다. */
		@Override
		protected void canceling()
		{
			cancelled = true;
			Process p = process;
			if (p != null)
				stop(p);
		}

		private static void stop(Process p)
		{
			terminate(p, STOP_GRACE_SECONDS, false);
		}
	}

	/** 이 시간 이상 걸린 빌드만 완료 알림을 띄운다. 짧은 빌드는 결과를 보고 있을 때가 많아 방해만 된다. */
	private static final long NOTIFY_AFTER_MS = 10_000;

	/** 이 플러그인이 만든 콘솔의 최대 개수. Run with Options의 자유 입력으로 goal 문자열이 계속 달라져도 콘솔이 무한히 늘지 않게 한다. */
	private static final int MAX_CONSOLES = 10;

	/**
	 * 콘솔 하나가 담는 글자 수의 상한. 상한을 넘으면 오래된 출력부터 지워 하한까지 줄인다. 끝없이 출력하는 빌드(spring-boot:run, -X)가 메모리를
	 * 계속 차지하지 않게 한다. 지울 때마다 문서를 고쳐 쓰므로 하한과 간격을 넉넉히 둔다.
	 */
	private static final int CONSOLE_HIGH_WATER_MARK = 5_000_000;
	private static final int CONSOLE_LOW_WATER_MARK = 4_000_000;

	/** 이 플러그인이 만든 콘솔("pom경로\tgoal" → 콘솔), 최근 사용 순. UI 스레드({@link #runExternal})에서만 접근한다. */
	private static final LinkedHashMap<String, MessageConsole> OWN_CONSOLES = new LinkedHashMap<>(16, 0.75f, true);

	/**
	 * 키(pom과 goal)가 같은 기존 콘솔을 찾아 돌려주고, 없으면 새로 만들어 등록한다. 새로 만들 때 개수가 {@value #MAX_CONSOLES}를 넘으면 가장 오래 쓰지 않은
	 * 콘솔부터 닫는다(실행 중인 빌드의 콘솔은 닫지 않는다).
	 */
	private static MessageConsole consoleFor(String key, String name)
	{
		IConsoleManager manager = ConsolePlugin.getDefault().getConsoleManager();
		List<IConsole> open = List.of(manager.getConsoles());
		// 사용자가 직접 닫은 콘솔은 추적 대상에서 뺀다.
		OWN_CONSOLES.values().removeIf(c -> !open.contains(c));
		MessageConsole existing = OWN_CONSOLES.get(key); // 접근 순서 갱신
		if (existing != null)
			return existing;
		MessageConsole console = new MessageConsole(name, null);
		console.setWaterMarks(CONSOLE_LOW_WATER_MARK, CONSOLE_HIGH_WATER_MARK);
		BuildConsole.linkSources(console);
		manager.addConsoles(new IConsole[] {console});
		OWN_CONSOLES.put(key, console);
		Set<MessageConsole> busy = new HashSet<>();
		RUNNING.values().forEach(job -> busy.add(job.console));
		List<MessageConsole> evicted = evictOldest(OWN_CONSOLES, MAX_CONSOLES, busy::contains);
		if (!evicted.isEmpty())
			manager.removeConsoles(evicted.toArray(new IConsole[0]));
		return console;
	}

	/**
	 * 맵(최근 사용 순)이 max개를 넘으면 가장 오래된 항목부터 제거해 돌려준다. busy인 항목은 건너뛰므로, 모두 busy면 max를 넘은 채로 남을 수 있다.
	 */
	static <T> List<T> evictOldest(LinkedHashMap<String, T> map, int max, Predicate<T> busy)
	{
		List<T> evicted = new ArrayList<>();
		for (Iterator<T> it = map.values().iterator(); it.hasNext() && map.size() > max;)
		{
			T candidate = it.next();
			if (!busy.test(candidate))
			{
				it.remove();
				evicted.add(candidate);
			}
		}
		return evicted;
	}

	// GUI로 띄운 앱의 PATH에는 항상 들어 있지는 않은 mvn의 일반적인 설치 위치들.
	// preference에도, 로그인 셸의 PATH에도 mvn이 없을 때 마지막 수단으로 확인한다.
	private static final String[] FALLBACK_MVN_LOCATIONS = {
		"/opt/homebrew/bin/mvn",
		"/usr/local/bin/mvn",
		System.getProperty("user.home") + "/.sdkman/candidates/maven/current/bin/mvn",};

	/**
	 * mvn 실행 파일 경로를 우선순위대로 찾는다: 1) 사용자가 명시적으로 설정한 preference, 2) 로그인 셸 PATH 안에서 실제로 존재/실행 가능한 mvn, 3) 흔히 쓰이는
	 * Homebrew/SDKMAN 설치 경로. 모두 실패하면 경고를 남기고 bare "mvn"으로 폴백한다.
	 */
	private static String findMaven(String loginShellPath)
	{
		String configured = MavenSettings.mavenExecutable();
		if (!configured.isEmpty())
			return configured;

		if (loginShellPath != null)
		{
			for (String dir : loginShellPath.split(File.pathSeparator))
			{
				File candidate = new File(dir, WINDOWS ? "mvn.cmd" : "mvn");
				if (candidate.isFile() && candidate.canExecute())
					return candidate.getAbsolutePath();
			}
		}
		for (String candidate : FALLBACK_MVN_LOCATIONS)
		{
			if (new File(candidate).canExecute())
				return candidate;
		}

		PluginLog.log(
			IStatus.WARNING,
			"Could not locate an mvn executable via PATH, login shell PATH, "
				+ "or common install locations; falling back to bare \"mvn\" (will likely fail)",
			null);
		return "mvn";
	}

	private static final int LOGIN_SHELL_TIMEOUT_SECONDS = 5;

	private static volatile String cachedLoginShellPath;

	/** 로그인 셸이 PATH를 알려 주지 못하면 이 시간 동안은 다시 묻지 않는다. */
	private static final long LOGIN_SHELL_RETRY_NANOS = TimeUnit.MINUTES.toNanos(5);

	/** 마지막 조회가 실패했는지와 그 시각(System.nanoTime). {@link #loginShellPath}의 잠금 안에서만 접근한다. */
	private static boolean loginShellFailed;
	private static long loginShellFailedAt;

	/**
	 * Finder/`open`으로 띄운 Eclipse는 launchd의 최소 PATH만 상속받고, 로그인 셸이 구성하는 PATH는 받지 못한다
	 * (Homebrew, sdkman, nvm 등). 그래서 터미널에서는 "mvn"이 찾아져도 여기서는 실패하는 경우가 많다. 사용자의 로그인
	 * 셸에 PATH를 한 번만 물어봐 캐시해 두고, 이후 모든 외부 Maven 실행에 재사용한다. 조회에 실패하면(시간 초과 등) 그것도 잠시 기억해,
	 * 셸이 느린 환경에서 빌드마다 시간 제한만큼 기다리지 않게 한다. 그동안은 null을 돌려주고 {@link #findMaven}의 기본 경로 탐색에 맡긴다.
	 */
	private static synchronized String loginShellPath()
	{
		return loginShellPath(true);
	}

	/**
	 * 첫 외부 mvn 실행이 로그인 셸을 기다리지 않도록 PATH를 백그라운드에서 미리 읽어 둔다. 이미 읽었으면 아무 일도 하지 않는다. 읽는 도중에 빌드를
	 * 시작하면 빌드는 이 조회가 끝나기를 기다렸다가 그 결과를 쓴다.
	 */
	public static void prefetchLoginShellPath()
	{
		if (WINDOWS || cachedLoginShellPath != null)
			return;
		Job job = new Job("Read login shell PATH")
		{
			@Override
			protected IStatus run(IProgressMonitor monitor)
			{
				// Eclipse가 시작하는 중에는 바빠서 시간을 넘길 수 있다. 그 실패를 기억하면 첫 빌드가 PATH 없이 실행되므로 기억하지 않는다.
				loginShellPath(false);
				return Status.OK_STATUS;
			}
		};
		job.setSystem(true);
		job.schedule();
	}

	/** @param rememberFailure 조회에 실패하면 한동안 다시 시도하지 않을지 여부 */
	private static synchronized String loginShellPath(boolean rememberFailure)
	{
		if (cachedLoginShellPath != null)
			return cachedLoginShellPath;
		if (WINDOWS)
			return null; // Windows는 GUI 앱도 시스템 PATH를 그대로 상속받는다.
		if (loginShellFailed && System.nanoTime() - loginShellFailedAt < LOGIN_SHELL_RETRY_NANOS)
			return null;
		String marker = "__KCUBE_PATH__:";
		Process p = null;
				// 공통 ForkJoinPool을 오염시키지 않도록 전용 스레드로 읽어, 타임아웃시 그 스레드만 정리한다.
		java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newSingleThreadExecutor();
		try
				{
			String shell = System.getenv().getOrDefault("SHELL", "/bin/zsh");
			p = new ProcessBuilder(shell, "-ilc", "echo " + marker + "$PATH").redirectErrorStream(true).start();
			final Process proc = p; // lambda 캡처용 불변 참조
					// 셸 초기화 파일이 입력을 기다리며 멈출 수 있으므로 시간 제한을 둔다.
			byte[] bytes = pool.submit(() -> proc.getInputStream().readAllBytes())
					.get(LOGIN_SHELL_TIMEOUT_SECONDS, TimeUnit.SECONDS);
			String out = new String(bytes, StandardCharsets.UTF_8);
			int idx = out.lastIndexOf(marker);
			if (idx >= 0)
				{
				String rest = out.substring(idx + marker.length());
				int nl = rest.indexOf('\n');
				cachedLoginShellPath = (nl >= 0 ? rest.substring(0, nl) : rest).trim();
				}
			}
		catch (TimeoutException e)
			{
			PluginLog.log(IStatus.WARNING, "Login shell did not report PATH within " + LOGIN_SHELL_TIMEOUT_SECONDS + "s", null);
			}
		catch (Exception e)
			{
			PluginLog.log(IStatus.WARNING, "Failed to read PATH from login shell", e);
			}
		finally
			{
			if (p != null)
				p.destroyForcibly();
			pool.shutdownNow();
			loginShellFailed = rememberFailure && cachedLoginShellPath == null;
			loginShellFailedAt = System.nanoTime();
			}
		return cachedLoginShellPath;
	}
}
