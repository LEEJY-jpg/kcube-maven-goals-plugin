package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MavenDebugTest
{
	@Test
	void addsAgentForForkedJvms()
	{
		assertEquals(
			"clean test -Dmaven.surefire.debug=AGENT -Dmaven.failsafe.debug=AGENT -Dspring-boot.run.jvmArguments=AGENT",
			MavenDebug.withForkArgs("clean test", "AGENT"));
	}

	@Test
	void keepsPropertiesTheUserAlreadySet()
	{
		assertEquals(
			"test -Dmaven.surefire.debug -Dspring-boot.run.jvmArguments=\"-Xmx1g -Da=b\" -Dmaven.failsafe.debug=AGENT",
			MavenDebug.withForkArgs(
				"test -Dmaven.surefire.debug -Dspring-boot.run.jvmArguments=\"-Xmx1g -Da=b\"",
				"AGENT"));
	}

	@Test
	void configurationNamesAreFileSafe()
	{
		assertEquals("Maven - a_b_c_d", MavenDebug.fileSafe("Maven - a:b/c@d"));
	}
}
