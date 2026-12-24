package com.kcube.mavenview.services;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.core.runtime.IStatus;

/**
 * 이번 Eclipse 세션에서 실행한 빌드의 상태(실행 중/성공/실패/취소)를 실행 항목("pom경로\tgoal")별로 기억한다(UI 의존성 없음).
 * <p>
 * 외부 mvn과 내장 Maven이 모두 여기에 시작과 끝을 알리고, 뷰는 이것을 읽어 트리에 표시한다. 항목마다 마지막에 시작한 빌드만 남긴다.
 */
public final class BuildStatus
{
	/** 빌드의 상태. */
	public enum State
	{
		RUNNING, SUCCESS, FAILURE, CANCELLED
	}

	/**
	 * 빌드 한 번.
	 *
	 * @param id 시작한 순서대로 커지는 번호
	 * @param entry 실행 항목("pom경로\tgoal")
	 * @param command 실제로 실행한 명령. 체크한 프로파일이 붙어 entry의 goal과 다를 수 있다
	 * @param startedAt 시작 시각(epoch ms)
	 * @param elapsed 걸린 시간(ms). 실행 중이면 0
	 * @param resumeFrom 실패한 멀티 모듈 빌드를 이어서 실행할 모듈(예: ":api"). 이어서 실행할 수 없으면 null
	 */
	public record Run(long id, String entry, String command, State state, long startedAt, long elapsed,
		String resumeFrom)
	{
	}

	private static final Map<String, Run> RUNS = new HashMap<>();
	private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
	private static long lastId;

	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private BuildStatus()
	{
	}

	/** 빌드가 시작됐음을 기록한다. 끝나면 돌려받은 번호로 {@link #finish}를 부른다. */
	static long start(String entry, String command)
	{
		long id;
		synchronized (RUNS)
		{
			id = ++lastId;
			RUNS.put(entry, new Run(id, entry, command, State.RUNNING, System.currentTimeMillis(), 0, null));
		}
		changed();
		return id;
	}

	/** 빌드가 끝났음을 기록한다. 그사이 같은 항목을 다시 실행했으면 옛 빌드의 결과는 버린다. 걸린 시간(ms)을 돌려준다(버렸으면 0). resumeFrom은 실패했을 때만 남긴다. */
	static long finish(long id, State state, String resumeFrom)
	{
		long elapsed;
		synchronized (RUNS)
		{
			Run run = RUNS.values().stream().filter(r -> r.id() == id).findFirst().orElse(null);
			if (run == null)
				return 0;
			elapsed = Math.max(0, System.currentTimeMillis() - run.startedAt());
			RUNS.put(run.entry(), new Run(
				id,
				run.entry(),
				run.command(),
				state,
				run.startedAt(),
				elapsed,
				state == State.FAILURE ? resumeFrom : null));
		}
		changed();
		return elapsed;
	}

	/** 항목을 마지막으로 실행한 빌드. 실행한 적이 없으면 null. */
	public static Run of(String entry)
	{
		synchronized (RUNS)
		{
			return RUNS.get(entry);
		}
	}

	/** pom의 대표 빌드: 실행 중인 것이 있으면 그중 마지막에 시작한 것, 없으면 가장 나중에 끝난 것. 실행한 적이 없으면 null. */
	public static Run ofProject(String pomPath)
	{
		synchronized (RUNS)
		{
			Run best = null;
			for (Run run : RUNS.values())
			{
				if (GoalHistory.pomOf(run.entry()).equals(pomPath) && (best == null || isAfter(run, best)))
					best = run;
			}
			return best;
		}
	}

	private static boolean isAfter(Run a, Run b)
	{
		boolean running = a.state() == State.RUNNING;
		if (running != (b.state() == State.RUNNING))
			return running;
		long endA = a.startedAt() + a.elapsed();
		long endB = b.startedAt() + b.elapsed();
		return running || endA == endB ? a.id() > b.id() : endA > endB;
	}

	/** 상태가 바뀔 때마다 부를 동작을 등록한다. 빌드 스레드에서 불리므로 화면은 asyncExec으로 갱신해야 한다. */
	public static void addListener(Runnable listener)
	{
		LISTENERS.add(listener);
	}

	public static void removeListener(Runnable listener)
	{
		LISTENERS.remove(listener);
	}

	private static void changed()
	{
		for (Runnable listener : LISTENERS)
		{
			try
			{
				listener.run();
			}
			catch (RuntimeException e)
			{
				// 표시 문제 때문에 빌드 처리가 중단되면 안 된다.
				PluginLog.log(IStatus.WARNING, "Failed to show the build status", e);
			}
		}
	}
}
