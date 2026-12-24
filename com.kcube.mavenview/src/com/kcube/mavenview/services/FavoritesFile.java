package com.kcube.mavenview.services;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * 즐겨찾기를 다른 workspace나 동료와 주고받는 파일의 형식(UI 의존성 없음).
 * <p>
 * 첫 줄은 {@link #HEADER}, 그다음은 즐겨찾기마다 한 줄이고 "groupId:artifactId, goal 명령행, 이름, pom 경로"를 TAB으로 구분한다. 폴더 위치는 PC마다
 * 다르므로 가져올 때 경로가 맞지 않으면 좌표로 프로젝트를 찾는다.
 */
public final class FavoritesFile
{
	static final String HEADER = "# Maven Goals favorites v1";
	private static final String SEP = "\t";

	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private FavoritesFile()
	{
	}

	/**
	 * 가져온 결과.
	 *
	 * @param added 새로 추가한 개수
	 * @param existing 이미 있어서 그대로 둔 개수
	 * @param unmatched 프로젝트를 찾지 못한 즐겨찾기("groupId:artifactId : goal")
	 */
	public record Result(int added, int existing, List<String> unmatched)
	{
	}

	/** 즐겨찾기 전체를 파일 내용으로 만든다. */
	public static String write(GoalHistory history)
	{
		StringBuilder text = new StringBuilder(HEADER).append('\n');
		for (String entry : history.favorites())
		{
			String pom = GoalHistory.pomOf(entry);
			String name = history.nameOf(entry);
			text.append(String.join(
				SEP,
				MavenPomParser.coordinatesOf(new File(pom)),
				GoalHistory.goalOf(entry),
				name == null ? "" : name,
				pom)).append('\n');
		}
		return text.toString();
	}

	/**
	 * 파일 내용을 즐겨찾기에 더한다. 이미 있는 즐겨찾기는 이름까지 그대로 둔다.
	 *
	 * @param projectKeys 등록된 프로젝트(하위 모듈 포함)의 pom 키들
	 * @throws IOException 즐겨찾기 파일이 아니거나 내용이 잘못됐을 때. 이때는 아무것도 더하지 않는다
	 */
	public static Result merge(String text, GoalHistory history, List<String> projectKeys) throws IOException
	{
		List<String> lines = text.lines().toList();
		if (lines.isEmpty() || !lines.get(0).strip().equals(HEADER))
			throw new IOException("Not a Maven Goals favorites file");
		List<String[]> rows = new ArrayList<>();
		for (String line : lines.subList(1, lines.size()))
		{
			if (line.isBlank())
				continue;
			String[] row = line.split(SEP, -1);
			if (row.length != 4 || row[1].isBlank())
				throw new IOException("Invalid line: " + line);
			rows.add(row);
		}
		List<String> coordinates = projectKeys.stream().map(k -> MavenPomParser.coordinatesOf(new File(k))).toList();
		UnaryOperator<String> byCoordinates = c -> {
			int i = c.isEmpty() ? -1 : coordinates.indexOf(c);
			return i < 0 ? null : projectKeys.get(i);
		};
		int added = 0;
		int existing = 0;
		List<String> unmatched = new ArrayList<>();
		for (String[] row : rows)
		{
			File file = new File(row[3]);
			String key = file.isAbsolute() && file.isFile() ? PomRegistry.key(file) : byCoordinates.apply(row[0]);
			if (key == null)
			{
				unmatched.add(row[0] + " : " + row[1]);
				continue;
			}
			String entry = GoalHistory.entry(key, row[1]);
			if (history.isFavorite(entry))
			{
				existing++;
				continue;
			}
			history.putFavorite(null, entry, row[2]);
			added++;
		}
		return new Result(added, existing, unmatched);
	}
}
