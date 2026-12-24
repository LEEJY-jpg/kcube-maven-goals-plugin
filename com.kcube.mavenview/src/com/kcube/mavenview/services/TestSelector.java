package com.kcube.mavenview.services;

import java.io.File;
import java.util.Set;

/** 테스트 클래스나 메서드 하나만 실행하는 Maven 명령을 만든다(UI 의존성 없음). */
public final class TestSelector
{
	/** JUnit 4/5와 TestNG에서 테스트 메서드를 뜻하는 애너테이션의 짧은 이름. */
	private static final Set<String> TEST_ANNOTATIONS =
		Set.of("Test", "ParameterizedTest", "RepeatedTest", "TestFactory", "TestTemplate");

	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private TestSelector()
	{
	}

	/** 소스에 적힌 애너테이션 이름(짧은 이름이나 전체 이름)이 테스트 메서드를 뜻하는지 여부. */
	public static boolean isTestAnnotation(String name)
	{
		return TEST_ANNOTATIONS.contains(name.substring(name.lastIndexOf('.') + 1));
	}

	/**
	 * 모듈 자신에서 실행하는 명령.
	 *
	 * @param className 전체 클래스 이름. 중첩 클래스는 {@code Outer$Inner}
	 * @param method 메서드 이름. 클래스 전체면 null
	 */
	public static String command(String className, String method)
	{
		return "test -Dtest=" + className + (method == null ? "" : "#" + method);
	}

	/**
	 * 의존 모듈과 함께 루트에서 실행하는 명령({@code -pl ... -am}은 {@link ModuleRun}이 붙인다). 그 테스트가 없는 다른 모듈 때문에 실패하지 않게 한다. 두
	 * 번째 속성은 Surefire 3 이전 버전용이다.
	 */
	public static String rootCommand(String className, String method)
	{
		return command(className, method) + " -Dsurefire.failIfNoSpecifiedTests=false -DfailIfNoTests=false";
	}

	/** 파일이 속한 모듈의 pom.xml(가장 가까운 상위 폴더). 없으면 null. */
	public static File nearestPom(File file)
	{
		for (File dir = file.getAbsoluteFile().getParentFile(); dir != null; dir = dir.getParentFile())
		{
			File pom = new File(dir, "pom.xml");
			if (pom.isFile())
				return pom;
		}
		return null;
	}
}
