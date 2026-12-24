package com.kcube.mavenview.handlers;

import java.util.Map;
import java.util.TreeMap;

import org.eclipse.core.commands.IParameterValues;

/** "즐겨찾기 실행" 커맨드의 번호 매개변수가 가질 수 있는 값. 단축키 설정 화면(Keys)에 번호마다 한 줄씩 나온다. */
public final class FavoriteNumbers implements IParameterValues
{
	/** 단축키로 실행할 수 있는 즐겨찾기 개수. */
	public static final int MAX = 9;

	@Override
	public Map<String, String> getParameterValues()
	{
		Map<String, String> values = new TreeMap<>();
		for (int i = 1; i <= MAX; i++)
			values.put(String.valueOf(i), String.valueOf(i));
		return values;
	}
}
