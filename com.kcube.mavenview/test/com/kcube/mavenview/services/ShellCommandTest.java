package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;

import org.junit.jupiter.api.Test;

class ShellCommandTest
{
	@Test
	void quotesOnlyWhatThePosixShellWouldChange()
	{
		assertEquals("mvn -f /w/app/pom.xml clean install -Pdev,local -Da.b=c",
			ShellCommand.of(new File("/w/app/pom.xml"), "clean install -Pdev,local -Da.b=c", false));
		assertEquals("mvn -f '/my w/it'\\''s/pom.xml' test '-Dtest=x.A$B#m' '-Dq=a b'",
			ShellCommand.of(new File("/my w/it's/pom.xml"), "test -Dtest=x.A$B#m \"-Dq=a b\"", false));
	}

	@Test
	void quotesForCmdAndPowerShell()
	{
		assertEquals("mvn -f \"/my w/pom.xml\" clean \"-Pdev,local\" \"-Da.b=c\" -X",
			ShellCommand.of(new File("/my w/pom.xml"), "clean -Pdev,local -Da.b=c -X", true).replace('\\', '/'));
	}
}
