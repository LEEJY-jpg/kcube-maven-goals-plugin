package com.kcube.mavenview.services;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 멀티 모듈 빌드가 실패했을 때 Maven이 출력하는 이어서 실행 안내({@code mvn <args> -rf :module})를 로그에서 찾는다(UI 의존성 없음).
 */
public final class ResumeHint
{
	private static final Pattern HINT = Pattern.compile("^\\[ERROR\\]\\s+mvn\\s.*-rf\\s+(\\S+)\\s*$");
	/** 색을 켠 Maven이 출력하는 ANSI 제어 문자. */
	private static final Pattern ANSI = Pattern.compile("\\u001B\\[[;\\d]*m");
	/** 줄바꿈 없이 계속되는 출력을 이 길이까지만 모은다. 안내 줄은 이보다 훨씬 짧다. */
	private static final int MAX_LINE = 10_000;

	private final StringBuilder pending = new StringBuilder();
	private String module;

	/**
	 * @param command 실행하는 명령. 빌드의 첫 모듈에서 실패하면 Maven이 안내를 출력하지 않으므로, 이미 {@code -rf}로 이어서 실행한 명령이면 그
	 *            모듈을 기본값으로 삼는다(고치지 못한 채 다시 실패해도 또 이어서 실행할 수 있다)
	 */
	ResumeHint(String command)
	{
		List<String> tokens = RunOptions.tokenize(command);
		for (int i = 0; i < tokens.size(); i++)
		{
			String token = tokens.get(i);
			if (token.startsWith("--resume-from="))
				module = token.substring("--resume-from=".length());
			else if ((token.equals("-rf") || token.equals("--resume-from")) && i + 1 < tokens.size())
				module = tokens.get(i + 1);
		}
	}

	/** 출력 조각을 받는다. 줄 중간에서 잘려 들어와도 된다. */
	synchronized void accept(String chunk)
	{
		for (int i = 0; i < chunk.length(); i++)
		{
			char c = chunk.charAt(i);
			if (c == '\n' || c == '\r')
			{
				line(pending.toString());
				pending.setLength(0);
			}
			else if (pending.length() < MAX_LINE)
			{
				pending.append(c);
			}
		}
	}

	/** 출력 한 줄을 받는다. */
	synchronized void line(String line)
	{
		if (!line.contains("-rf"))
			return;
		Matcher m = HINT.matcher(ANSI.matcher(line).replaceAll(""));
		if (m.matches())
			module = m.group(1);
	}

	/** 이어서 실행할 모듈(예: ":api"). 안내가 없었으면 null. */
	synchronized String module()
	{
		return module;
	}

	/** 실패한 명령을 module부터 이어서 실행하는 명령으로 바꾼다. 이미 이어서 실행한 명령이면 시작 모듈만 바꾼다. */
	public static String resumeCommand(String command, String module)
	{
		StringBuilder sb = new StringBuilder();
		boolean skipNext = false;
		for (String token : RunOptions.tokenize(command))
		{
			boolean value = skipNext;
			skipNext = token.equals("-rf") || token.equals("--resume-from");
			if (!value && !skipNext && !token.startsWith("--resume-from="))
				sb.append(quote(token)).append(' ');
		}
		return sb.append("-rf ").append(module).toString();
	}

	/** {@link RunOptions#tokenize}가 다시 같은 인자로 읽도록 따옴표를 붙인다. */
	private static String quote(String token)
	{
		if (token.indexOf('"') >= 0)
			return '\'' + token + '\'';
		return token.isEmpty() || token.indexOf('\'') >= 0 || token.chars().anyMatch(Character::isWhitespace)
			? '"' + token + '"' : token;
	}
}
