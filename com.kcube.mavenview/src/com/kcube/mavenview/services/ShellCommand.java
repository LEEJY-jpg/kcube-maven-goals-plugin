package com.kcube.mavenview.services;

import java.io.File;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 뷰에서 실행하는 것과 같은 빌드를 터미널에 붙여 넣어 실행할 수 있는 명령으로 만든다(UI 의존성 없음). */
public final class ShellCommand
{
	/** sh/zsh에서 따옴표 없이 써도 되는 글자. */
	private static final Pattern POSIX_SAFE = Pattern.compile("[A-Za-z0-9_@%+=:,./-]+");
	/** cmd와 PowerShell 양쪽에서 따옴표 없이 써도 되는 글자. PowerShell은 {@code -Da.b=c}와 {@code -Pa,b}를 나누어 읽으므로 점과 쉼표를 뺀다. */
	private static final Pattern WINDOWS_SAFE = Pattern.compile("[A-Za-z0-9_+:/\\\\-]+");

	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private ShellCommand()
	{
	}

	/** 현재 운영체제의 셸에서 쓸 명령. 설정의 기본 인자도 붙인다. */
	public static String of(File pom, String command)
	{
		boolean windows = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
		return of(pom, MavenSettings.withDefaultArgs(command, MavenSettings.defaultArgs()), windows);
	}

	static String of(File pom, String command, boolean windows)
	{
		List<String> args = RunOptions.tokenize(command);
		return "mvn -f " + quote(pom.getPath(), windows)
			+ args.stream().map(a -> " " + quote(a, windows)).collect(Collectors.joining());
	}

	private static String quote(String arg, boolean windows)
	{
		if ((windows ? WINDOWS_SAFE : POSIX_SAFE).matcher(arg).matches())
			return arg;
		return windows ? '"' + arg.replace("\"", "\\\"") + '"' : "'" + arg.replace("'", "'\\''") + "'";
	}
}
