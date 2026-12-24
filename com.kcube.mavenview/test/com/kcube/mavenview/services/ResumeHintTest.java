package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.Test;

class ResumeHintTest
{
	private static String moduleOf(String... chunks)
	{
		ResumeHint hint = new ResumeHint("install");
		for (String chunk : chunks)
			hint.accept(chunk);
		return hint.module();
	}

	@Test
	void findsTheModuleMavenSuggests()
	{
		assertEquals(":b", moduleOf("[ERROR] After correcting the problems, ...\n[ERROR]   mvn <args> -rf :b\n"));
		assertEquals("com.x:web-app", moduleOf("[ERROR]   mvn <goals> -rf com.x:web-app\r\n"));
	}

	@Test
	void readsSplitChunksAndColoredOutput()
	{
		assertEquals(":b", moduleOf("[ERR", "OR]   mvn <args> -r", "f :b", "\n"));
		assertEquals(":b", moduleOf("[\u001B[1;31mERROR\u001B[m]   \u001B[1mmvn <args> -rf :b\u001B[m\n"));
	}

	@Test
	void resumedBuildThatFailsInItsFirstModuleStaysResumable()
	{
		assertEquals(":b", new ResumeHint("install -rf :b -o").module());
		assertEquals(":b", new ResumeHint("install --resume-from=:b").module());
		ResumeHint later = new ResumeHint("install -rf :b");
		later.line("[ERROR]   mvn <args> -rf :c");
		assertEquals(":c", later.module());
	}

	@Test
	void ignoresOtherLines()
	{
		assertNull(moduleOf("[INFO] mvn <args> -rf :b\n", "rm -rf /tmp/x\n", "[ERROR] rm -rf target\n"));
	}

	@Test
	void appendsOrReplacesTheStartModule()
	{
		assertEquals("clean install -Pdev -rf :b", ResumeHint.resumeCommand("clean install -Pdev", ":b"));
		assertEquals("install -rf :c", ResumeHint.resumeCommand("install -rf :b", ":c"));
		assertEquals("install -o -rf :c", ResumeHint.resumeCommand("install --resume-from :b -o", ":c"));
		assertEquals("install -rf :c", ResumeHint.resumeCommand("install --resume-from=:b", ":c"));
	}

	@Test
	void keepsQuotedArguments()
	{
		assertEquals(
			List.of("test", "-pl", "api,web app", "-Dx=\"y\" z", "-rf", ":b"),
			RunOptions.tokenize(ResumeHint.resumeCommand("test -pl \"api,web app\" '-Dx=\"y\" z'", ":b")));
	}
}
