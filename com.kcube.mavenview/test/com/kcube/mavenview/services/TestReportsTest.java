package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Element;

class TestReportsTest
{
	@TempDir
	Path dir;

	private Path write(String path, String text) throws Exception
	{
		Path file = dir.resolve(path);
		Files.createDirectories(file.getParent());
		return Files.writeString(file, text);
	}

	@Test
	void findsReportsOfAllModulesWrittenSinceTheBuildStarted() throws Exception
	{
		File pom = write("pom.xml", "<project><artifactId>r</artifactId><modules><module>a</module></modules></project>").toFile();
		write("a/pom.xml", "<project><artifactId>a</artifactId></project>");
		Path old = write("target/surefire-reports/TEST-Old.xml", "<testsuite/>");
		Files.setLastModifiedTime(old, FileTime.fromMillis(1_000_000));
		Path unit = write("a/target/surefire-reports/TEST-A.xml", "<testsuite/>");
		Path it = write("a/target/failsafe-reports/TEST-AIT.xml", "<testsuite/>");
		write("a/target/surefire-reports/A.txt", "ignored");

		assertEquals(List.of(old, unit, it), TestReports.find(pom, 0));
		assertEquals(List.of(unit, it), TestReports.find(pom, 10_000_000));
		assertEquals(dir.resolve("a"), TestReports.moduleOf(it));
	}

	@Test
	void mergesOnlyWhatTheJUnitViewUnderstands() throws Exception
	{
		Path a = write("TEST-A.xml", "<testsuite name='x.A' time='1.5'><properties><property name='p' value='v'/></properties>"
			+ "<testcase name='ok' classname='x.A' time='0.1'><system-out>noise</system-out></testcase>"
			+ "<testcase name='flaky' classname='x.A'><flakyFailure message='m'>t</flakyFailure></testcase>"
			+ "<testcase name='bad' classname='x.A'><failure message='m' type='T'>stack &lt;1&gt;</failure></testcase>"
			+ "<testcase name='noTrace'><error message='only message'/></testcase>"
			+ "<testcase name='skip' classname='x.A'><skipped/></testcase></testsuite>");
		Path broken = write("TEST-B.xml", "<testsuite name='x.B'><testcase");
		Path out = dir.resolve("out.xml");

		assertEquals(1, TestReports.merge(List.of(a, broken), "root", "proj", out));

		String text = Files.readString(out);
		assertFalse(text.contains("flakyFailure") || text.contains("system-out") || text.contains("propert"), text);
		Element run = MavenPomParser.newSecureDocumentBuilder().parse(out.toFile()).getDocumentElement();
		assertEquals("testrun", run.getTagName());
		assertEquals("proj", run.getAttribute("project"));
		List<Element> tests = MavenPomParser.directChildren(MavenPomParser.directChild(run, "testsuite"), "testcase");
		assertEquals(5, tests.size());
		assertNull(MavenPomParser.directChild(tests.get(1), "failure"));
		assertEquals("stack <1>", MavenPomParser.directChild(tests.get(2), "failure").getTextContent());
		assertEquals("only message", MavenPomParser.directChild(tests.get(3), "error").getTextContent());
		assertEquals("x.A", tests.get(3).getAttribute("classname"));
		assertTrue(MavenPomParser.directChild(tests.get(4), "skipped") != null);
	}
}
