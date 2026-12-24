package com.kcube.mavenview.services;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 외부 mvn이 출력한 로그를 해석하는 순수 로직(UI 의존성 없음): 줄의 종류와 컴파일 오류 위치. */
public final class BuildLog
{
	/** 콘솔에서 색으로 구분할 줄의 종류. */
	enum Kind
	{
		NORMAL, WARNING, ERROR, SUCCESS
	}

	/**
	 * 컴파일러가 출력하는 소스 위치({@code /a/B.java:[12,5]}, Windows는 {@code /C:/a/B.java:[12,5]}). 그룹 1=경로, 2=줄, 3=열.
	 * 경로에 공백이 있을 수 있어, 콜론이나 제어문자가 나오기 전까지를 경로로 본다.
	 */
	public static final String LOCATION_REGEX =
		"((?:/?[A-Za-z]:[\\\\/]|/)[^:\\r\\n]*\\.(?:java|kt|groovy|scala|aj)):\\[(\\d+),(\\d+)\\]";
	private static final Pattern LOCATION = Pattern.compile(LOCATION_REGEX);

	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private BuildLog()
	{
	}

	static Kind kindOf(String line)
	{
		if (line.startsWith("[ERROR]") || line.startsWith("[FATAL]") || line.contains("BUILD FAILURE"))
			return Kind.ERROR;
		if (line.startsWith("[WARNING]"))
			return Kind.WARNING;
		return line.contains("BUILD SUCCESS") ? Kind.SUCCESS : Kind.NORMAL;
	}

	/** 소스 파일의 한 줄. */
	public record Location(String path, int line)
	{
	}

	/** 콘솔에서 {@link #LOCATION_REGEX}로 찾은 글자를 위치로 바꾼다. 형식이 다르면 null. */
	public static Location locationOf(String text)
	{
		Matcher m = LOCATION.matcher(text);
		if (!m.find())
			return null;
		String path = m.group(1);
		// javac는 Windows 경로 앞에도 '/'를 붙인다(/C:/a/B.java).
		if (path.matches("/[A-Za-z]:.*"))
			path = path.substring(1);
		try
		{
			return new Location(path, Integer.parseInt(m.group(2)));
		}
		catch (NumberFormatException e)
		{
			return null;
		}
	}

	/** 걸린 시간을 짧게 표시한다: 60초 미만은 "3.2s", 그 이상은 "2m 05s", 1시간 이상은 "1h 02m 05s". */
	public static String duration(long millis)
	{
		long s = millis / 1000;
		if (s < 60)
			return String.format(java.util.Locale.ROOT, "%d.%ds", s, millis % 1000 / 100);
		if (s < 3600)
			return String.format("%dm %02ds", s / 60, s % 60);
		return String.format("%dh %02dm %02ds", s / 3600, s / 60 % 60, s % 60);
	}
}
