package com.kcube.mavenview.services;

import org.eclipse.core.runtime.Platform;

/** 설정 페이지(Preferences > Maven > Maven Goals)에서 정하는 실행 설정. 값은 workspace preference에 저장된다. */
public final class MavenSettings
{
	/** preference 노드(번들 id). */
	public static final String NODE = "com.kcube.mavenview";
	/** 외부 mvn 실행 파일 경로. 비어 있으면 자동 탐색한다. */
	public static final String MAVEN_EXECUTABLE = "maven.executable";
	/** Maven을 실행할 JDK(외부 mvn의 JAVA_HOME, 내장 Maven의 JRE). 비어 있으면 Eclipse의 환경을 그대로 쓴다. */
	public static final String JAVA_HOME = "maven.javaHome";
	/** 프로젝트에 mvnw가 있으면 그것을 먼저 쓸지 여부. */
	public static final String USE_WRAPPER = "maven.useWrapper";
	/** 모든 실행(외부/내장)에 덧붙일 인자. */
	public static final String DEFAULT_ARGS = "maven.defaultArgs";

	/** 빌드가 오래 걸렸으면 끝났을 때 알림을 띄울지 여부. */
	public static final String NOTIFY = "maven.notifyWhenDone";

	/** 빌드가 끝나면 해당 프로젝트를 workspace에서 새로고침할지 여부. */
	public static final String REFRESH = "maven.refreshAfterBuild";

	/** 테스트를 실행한 빌드가 끝나면 결과를 JUnit 뷰로 열지 여부. */
	public static final String OPEN_TESTS = "maven.openTestResults";

	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private MavenSettings()
	{
	}

	static String mavenExecutable()
	{
		return get(MAVEN_EXECUTABLE);
	}

	static String javaHome()
	{
		return get(JAVA_HOME);
	}

	static boolean useWrapper()
	{
		return Platform.getPreferencesService().getBoolean(NODE, USE_WRAPPER, true, null);
	}

	static boolean notifyWhenDone()
	{
		return Platform.getPreferencesService().getBoolean(NODE, NOTIFY, true, null);
	}

	static boolean refreshAfterBuild()
	{
		return Platform.getPreferencesService().getBoolean(NODE, REFRESH, true, null);
	}

	static boolean openTestResults()
	{
		return Platform.getPreferencesService().getBoolean(NODE, OPEN_TESTS, false, null);
	}

	static String defaultArgs()
	{
		return get(DEFAULT_ARGS);
	}

	/** goal 명령행 뒤에 기본 인자를 붙인다. 기본 인자가 비어 있으면 그대로 반환한다. */
	static String withDefaultArgs(String goals, String defaultArgs)
	{
		return defaultArgs == null || defaultArgs.isBlank() ? goals : goals + " " + defaultArgs.trim();
	}

	private static String get(String key)
	{
		return Platform.getPreferencesService().getString(NODE, key, "", null).trim();
	}
}
