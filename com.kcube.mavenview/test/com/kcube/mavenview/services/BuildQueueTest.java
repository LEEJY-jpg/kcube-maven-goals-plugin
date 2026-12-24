package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import com.kcube.mavenview.services.BuildStatus.State;

class BuildQueueTest
{
	private final List<String> started = new ArrayList<>();
	private final List<Integer> failed = new ArrayList<>();
	private Consumer<State> running;

	private void start()
	{
		List<BuildQueue.Item> items = List.of("a", "b", "c").stream()
			.map(g -> new BuildQueue.Item(new File("pom.xml"), g, g)).toList();
		BuildQueue.start(items, (item, done) -> {
			started.add(item.goal());
			running = done;
		}, failed::add);
	}

	@Test
	void startsTheNextBuildOnlyAfterSuccess()
	{
		start();
		assertEquals(List.of("a"), started);
		running.accept(State.SUCCESS);
		running.accept(State.SUCCESS);
		running.accept(State.FAILURE);
		assertEquals(List.of("a", "b", "c"), started);
		// 마지막 빌드가 실패한 것은 건너뛴 빌드가 없으므로 따로 알리지 않는다.
		assertEquals(List.of(), failed);
	}

	@Test
	void stopsAtTheFirstFailure()
	{
		start();
		running.accept(State.SUCCESS);
		running.accept(State.FAILURE);
		assertEquals(List.of("a", "b"), started);
		assertEquals(List.of(1), failed);
	}

	@Test
	void stopCancelsTheRemainingBuilds()
	{
		start();
		BuildQueue.cancelAll();
		// Stop을 누른 순간 현재 빌드가 막 성공했더라도 다음 빌드를 시작하지 않는다.
		running.accept(State.SUCCESS);
		assertEquals(List.of("a"), started);
		assertEquals(List.of(), failed);
	}
}
