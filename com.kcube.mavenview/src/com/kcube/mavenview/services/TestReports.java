package com.kcube.mavenview.services;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

import org.eclipse.core.runtime.IStatus;
import org.w3c.dom.Element;

import com.kcube.mavenview.model.MavenGoal;

/**
 * Surefire/Failsafe가 남긴 테스트 결과 파일({@code target/surefire-reports/TEST-*.xml})을 찾아, Eclipse JUnit 뷰가 읽을 수 있는 파일 하나로 합친다(UI
 * 의존성 없음).
 */
final class TestReports
{
	private static final List<String> REPORT_DIRS = List.of("target/surefire-reports", "target/failsafe-reports");
	/** 파일 시스템에 따라 수정 시각이 초 단위로 잘리므로, 빌드 시작 직후에 쓴 파일을 놓치지 않게 두는 여유. */
	private static final long CLOCK_SLACK_MS = 2000;

	/** 유틸리티 클래스이므로 인스턴스를 만들 수 없다. */
	private TestReports()
	{
	}

	/** pom과 그 하위 모듈의 테스트 결과 파일 중 since(epoch ms) 이후에 쓰인 것들. since가 0이면 전부. */
	static List<Path> find(File pom, long since)
	{
		List<Path> result = new ArrayList<>();
		for (Path dir : moduleDirs(pom))
		{
			for (String reports : REPORT_DIRS)
			{
				Path folder = dir.resolve(reports);
				if (!Files.isDirectory(folder))
					continue;
				List<Path> found = new ArrayList<>();
				try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "TEST-*.xml"))
				{
					for (Path file : files)
					{
						if (Files.getLastModifiedTime(file).toMillis() >= since - CLOCK_SLACK_MS)
							found.add(file);
					}
				}
				catch (IOException e)
				{
					PluginLog.log(IStatus.WARNING, "Cannot read the test reports in " + folder, e);
				}
				found.sort(null);
				result.addAll(found);
			}
		}
		return result;
	}

	/** 결과 파일이 속한 모듈 폴더({@code target}의 부모). */
	static Path moduleOf(Path report)
	{
		return report.getParent().getParent().getParent();
	}

	private static List<Path> moduleDirs(File pom)
	{
		List<Path> dirs = new ArrayList<>();
		dirs.add(pom.getAbsoluteFile().getParentFile().toPath());
		try
		{
			collect(MavenPomParser.parseProject(pom), dirs);
		}
		catch (Exception e)
		{
			PluginLog.log(IStatus.WARNING, "Cannot read the modules of " + pom, e);
		}
		return dirs;
	}

	private static void collect(MavenGoal node, List<Path> dirs)
	{
		if (node.getType() == MavenGoal.Type.PROJECT)
		{
			Path dir = node.getPomFile().getAbsoluteFile().getParentFile().toPath().normalize();
			if (dirs.stream().noneMatch(d -> d.normalize().equals(dir)))
				dirs.add(dir);
		}
		node.getChildren().forEach(child -> collect(child, dirs));
	}

	/**
	 * 결과 파일들을 JUnit 뷰 형식의 파일 하나로 합친다. JUnit 뷰는 모르는 요소({@code <flakyFailure>} 등)를 만나면 파일 전체를 거부하므로 필요한 것만 옮긴다.
	 * 아직 쓰는 중이거나 깨진 파일은 건너뛴다.
	 *
	 * @param name JUnit 뷰에 표시할 이름
	 * @param project 테스트를 더블클릭했을 때 소스를 찾을 workspace 프로젝트. 없으면 null
	 * @return 합친 테스트 클래스 수
	 */
	static int merge(List<Path> reports, String name, String project, Path target) throws IOException, XMLStreamException
	{
		int suites = 0;
		try (OutputStream out = Files.newOutputStream(target))
		{
			XMLStreamWriter xml = XMLOutputFactory.newInstance().createXMLStreamWriter(out, "UTF-8");
			xml.writeStartDocument("UTF-8", "1.0");
			xml.writeStartElement("testrun");
			attribute(xml, "name", name);
			if (project != null)
				attribute(xml, "project", project);
			for (Path report : reports)
			{
				Element suite;
				try
				{
					suite = MavenPomParser.newSecureDocumentBuilder().parse(report.toFile()).getDocumentElement();
				}
				catch (Exception e)
				{
					PluginLog.log(IStatus.WARNING, "Cannot read the test report " + report, e);
					continue;
				}
				writeSuite(xml, suite);
				suites++;
			}
			xml.writeEndElement();
			xml.writeEndDocument();
			xml.close();
		}
		return suites;
	}

	private static void writeSuite(XMLStreamWriter xml, Element suite) throws XMLStreamException
	{
		xml.writeStartElement("testsuite");
		copy(xml, suite, "name");
		copy(xml, suite, "time");
		for (Element test : MavenPomParser.directChildren(suite, "testcase"))
		{
			xml.writeStartElement("testcase");
			copy(xml, test, "name");
			attribute(xml, "classname", test.hasAttribute("classname") ? test.getAttribute("classname") : suite.getAttribute("name"));
			copy(xml, test, "time");
			for (String kind : List.of("failure", "error"))
			{
				Element problem = MavenPomParser.directChild(test, kind);
				if (problem == null)
					continue;
				xml.writeStartElement(kind);
				String trace = problem.getTextContent().strip();
				xml.writeCharacters(clean(trace.isEmpty() ? problem.getAttribute("message") : trace));
				xml.writeEndElement();
			}
			if (MavenPomParser.directChild(test, "skipped") != null)
				xml.writeEmptyElement("skipped");
			xml.writeEndElement();
		}
		xml.writeEndElement();
	}

	private static void copy(XMLStreamWriter xml, Element from, String name) throws XMLStreamException
	{
		if (from.hasAttribute(name))
			attribute(xml, name, from.getAttribute(name));
	}

	private static void attribute(XMLStreamWriter xml, String name, String value) throws XMLStreamException
	{
		xml.writeAttribute(name, clean(value));
	}

	/** XML에 쓸 수 없는 제어 문자({@code &#0;} 등)를 바꾼다. */
	private static String clean(String text)
	{
		return text.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\uFFFE\\uFFFF]", "?");
	}
}
