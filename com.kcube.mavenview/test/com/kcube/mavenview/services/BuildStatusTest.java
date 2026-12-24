package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.kcube.mavenview.services.BuildStatus.State;

class BuildStatusTest
{
	@Test
	void tracksTheLatestRunOfAnEntry()
	{
		String entry = GoalHistory.entry("/status/a/pom.xml", "test");
		assertNull(BuildStatus.of(entry));
		long first = BuildStatus.start(entry);
		assertEquals(State.RUNNING, BuildStatus.of(entry).state());
		long second = BuildStatus.start(entry);
		BuildStatus.finish(first, State.FAILURE);
		assertEquals(State.RUNNING, BuildStatus.of(entry).state(), "다시 실행한 뒤 도착한 옛 결과는 버린다");
		BuildStatus.finish(second, State.SUCCESS);
		assertEquals(State.SUCCESS, BuildStatus.of(entry).state());
	}

	@Test
	void projectShowsRunningBuildFirstThenTheLastFinished()
	{
		String pom = "/status/b/pom.xml";
		assertNull(BuildStatus.ofProject(pom));
		long slow = BuildStatus.start(GoalHistory.entry(pom, "verify"));
		long quick = BuildStatus.start(GoalHistory.entry(pom, "clean"));
		BuildStatus.start(GoalHistory.entry("/status/other/pom.xml", "clean"));
		BuildStatus.finish(quick, State.SUCCESS);
		assertEquals(slow, BuildStatus.ofProject(pom).id());
		BuildStatus.finish(slow, State.FAILURE);
		// 같은 밀리초에 끝났으면 나중에 시작한 것이 대표다.
		BuildStatus.Run a = BuildStatus.of(GoalHistory.entry(pom, "verify"));
		BuildStatus.Run b = BuildStatus.of(GoalHistory.entry(pom, "clean"));
		long expected = a.startedAt() + a.elapsed() > b.startedAt() + b.elapsed() ? slow : quick;
		assertEquals(expected, BuildStatus.ofProject(pom).id());
	}

	@Test
	void notifiesListenersOnStartAndFinish()
	{
		AtomicInteger calls = new AtomicInteger();
		Runnable listener = calls::incrementAndGet;
		BuildStatus.addListener(listener);
		long id = BuildStatus.start(GoalHistory.entry("/status/c/pom.xml", "test"));
		BuildStatus.finish(id, State.CANCELLED);
		BuildStatus.removeListener(listener);
		BuildStatus.start(GoalHistory.entry("/status/c/pom.xml", "test"));
		assertEquals(2, calls.get());
	}

	@Test
	void terminatedEmbeddedBuildIsCancelledNotFailed()
	{
		assertEquals(State.SUCCESS, MavenExecutor.stateOfExit(0));
		assertEquals(State.FAILURE, MavenExecutor.stateOfExit(1));
		assertEquals(State.CANCELLED, MavenExecutor.stateOfExit(143));
	}
}
