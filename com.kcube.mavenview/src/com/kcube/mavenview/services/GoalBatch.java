package com.kcube.mavenview.services;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 여러 실행 항목("pom경로\tgoal")을 pom별로 한 번의 Maven 실행으로 묶는다(UI 의존성 없음). */
public final class GoalBatch
{
	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private GoalBatch()
	{
	}

	/**
	 * 같은 pom의 goal들을 받은 순서대로 이어 붙여 pom마다 항목 하나로 만든다(예: clean, package → "clean package"). 같은 goal이 즐겨찾기와
	 * 트리에서 함께 선택된 경우처럼 똑같은 항목은 한 번만 넣는다.
	 */
	public static List<String> combine(Collection<String> entries)
	{
		Map<String, Set<String>> byPom = new LinkedHashMap<>();
		for (String entry : entries)
			byPom.computeIfAbsent(GoalHistory.pomOf(entry), k -> new LinkedHashSet<>()).add(GoalHistory.goalOf(entry));
		List<String> result = new ArrayList<>();
		byPom.forEach((pom, goals) -> result.add(GoalHistory.entry(pom, String.join(" ", goals))));
		return result;
	}
}
