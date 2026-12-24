package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import com.kcube.mavenview.services.BuildLog.Kind;
import com.kcube.mavenview.services.BuildLog.Location;

class BuildLogTest
{
	@Test
	void classifiesLines()
	{
		assertEquals(Kind.ERROR, BuildLog.kindOf("[ERROR] Failed to execute goal"));
		assertEquals(Kind.ERROR, BuildLog.kindOf("[INFO] BUILD FAILURE"));
		assertEquals(Kind.WARNING, BuildLog.kindOf("[WARNING] deprecated"));
		assertEquals(Kind.SUCCESS, BuildLog.kindOf("[INFO] BUILD SUCCESS"));
		assertEquals(Kind.NORMAL, BuildLog.kindOf("[INFO] Errors: 0"));
	}

	@Test
	void findsCompilerLocations()
	{
		assertEquals(
			new Location("/a b/src/Foo.java", 12),
			BuildLog.locationOf("[ERROR] /a b/src/Foo.java:[12,5] cannot find symbol"));
		assertEquals(new Location("C:/a/Foo.java", 3), BuildLog.locationOf("[ERROR] /C:/a/Foo.java:[3,1] x"));
		assertEquals(new Location("C:\\a\\Foo.java", 3), BuildLog.locationOf("[ERROR] C:\\a\\Foo.java:[3,1] x"));
		assertNull(BuildLog.locationOf("[ERROR] Foo.java:[3,1]"));
		assertNull(BuildLog.locationOf("[INFO] /a/Foo.java"));
	}

	@Test
	void formatsDuration()
	{
		assertEquals("3.2s", BuildLog.duration(3_250));
		assertEquals("2m 05s", BuildLog.duration(125_900));
		assertEquals("1h 02m 05s", BuildLog.duration(3_725_000));
	}
}
