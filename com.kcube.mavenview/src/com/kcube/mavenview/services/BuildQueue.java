package com.kcube.mavenview.services;

import java.io.File;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import org.eclipse.swt.widgets.Display;

import com.kcube.mavenview.Messages;
import com.kcube.mavenview.services.BuildStatus.State;

/** 여러 빌드를 하나씩 차례로 실행한다. 하나가 실패하거나 중단되면 나머지는 실행하지 않는다. */
public final class BuildQueue
{
	/**
	 * 실행할 빌드 하나.
	 *
	 * @param goal 상태를 표시할 항목의 실행 문자열
	 * @param command 실제로 실행할 명령
	 */
	public record Item(File pom, String goal, String command)
	{
	}

	/** 끝나지 않은 대기열들. Stop을 누르면 다음 빌드를 시작하지 않게 한다. */
	private static final Set<BuildQueue> ACTIVE = ConcurrentHashMap.newKeySet();

	private final List<Item> items;
	/** 빌드를 시작한다. 끝나면 받은 함수에 결과를 알린다. */
	private final BiConsumer<Item, Consumer<State>> starter;
	/** 실패로 멈췄을 때 실패한 빌드의 번호(0부터)를 받는다. */
	private final Consumer<Integer> failed;
	private volatile boolean cancelled;

	private BuildQueue(List<Item> items, BiConsumer<Item, Consumer<State>> starter, Consumer<Integer> failed)
	{
		this.items = List.copyOf(items);
		this.starter = starter;
		this.failed = failed;
	}

	/** 빌드들을 차례로 실행한다. UI 스레드에서 부른다. */
	public static void run(List<Item> items, boolean useExternalMvn, boolean debug)
	{
		Display display = Display.getDefault();
		start(items, (item, done) -> {
			// 앞 빌드의 종료는 빌드 스레드가 알리지만, 콘솔은 UI 스레드에서 열어야 한다.
			if (!display.isDisposed())
				display.asyncExec(() -> MavenExecutor.run(
					item.pom(), item.goal(), item.command(), useExternalMvn, debug, done));
		}, index -> notifyStopped(items, index));
	}

	static BuildQueue start(List<Item> items, BiConsumer<Item, Consumer<State>> starter, Consumer<Integer> failed)
	{
		BuildQueue queue = new BuildQueue(items, starter, failed);
		ACTIVE.add(queue);
		queue.next(0);
		return queue;
	}

	/** 아직 시작하지 않은 빌드를 모두 취소한다. 실행 중인 빌드는 {@link MavenExecutor#stopAll}이 중단한다. */
	static void cancelAll()
	{
		for (BuildQueue queue : ACTIVE)
		{
			queue.cancelled = true;
			ACTIVE.remove(queue);
		}
	}

	private void next(int index)
	{
		if (cancelled || index == items.size())
		{
			ACTIVE.remove(this);
			return;
		}
		starter.accept(items.get(index), state -> {
			if (state == State.SUCCESS)
			{
				next(index + 1);
				return;
			}
			ACTIVE.remove(this);
			if (state == State.FAILURE && index + 1 < items.size())
				failed.accept(index);
		});
	}

	/** 나머지가 실행되지 않았다는 것은 트리만 봐서는 알기 어려우므로, 완료 알림 설정과 상관없이 알린다. */
	private static void notifyStopped(List<Item> items, int index)
	{
		BuildConsole.notify(
			Messages.get("queue.stopped.title"),
			Messages.get(
				"queue.stopped.message",
				MavenPomParser.artifactIdOf(items.get(index).pom()),
				items.size() - index - 1));
	}
}
