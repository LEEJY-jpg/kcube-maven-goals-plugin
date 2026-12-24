package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.kcube.mavenview.model.MavenGoal;

class PomLocatorTest
{
	private static final String POM = String.join("\n",
		"<project>", // 1
		"  <artifactId>app</artifactId><packaging>war</packaging>",
		"  <properties><js.id>js</js.id></properties>",
		"  <build>",
		"    <pluginManagement><plugins>",
		"      <plugin><artifactId>maven-antrun-plugin</artifactId></plugin>", // 6
		"    </plugins></pluginManagement>",
		"    <plugins>",
		"      <plugin>", // 9
		"        <artifactId>maven-antrun-plugin</artifactId>",
		"        <dependencies><dependency><groupId>x</groupId><artifactId>y</artifactId></dependency></dependencies>",
		"        <executions>",
		"          <execution><id>css</id><goals><goal>run</goal></goals></execution>", // 13
		"          <execution>", // 14
		"            <id>${js.id}</id><goals><goal>run</goal></goals>",
		"          </execution>",
		"        </executions>",
		"      </plugin>",
		"    </plugins>",
		"  </build>",
		"  <profiles><profile><id>p</id><build><plugins>",
		"    <plugin><artifactId>maven-antrun-plugin</artifactId><executions>", // 22
		"      <execution><id>prof</id><goals><goal>run</goal></goals></execution>", // 23
		"    </executions></plugin>",
		"  </plugins></build></profile></profiles>",
		"</project>");

	@TempDir
	Path tmp;

	@Test
	void findsPluginAndExecutionLines() throws Exception
	{
		File pom = Files.writeString(tmp.resolve("pom.xml"), POM).toFile();
		MavenGoal root = MavenPomParser.parseProject(pom);
		MavenGoal plugins = child(root, "Plugins");
		MavenGoal antrun = child(plugins, "org.apache.maven.plugins:maven-antrun-plugin");
		assertEquals(9, PomLocator.lineOf(antrun), "pluginManagement의 선언은 건너뛴다");
		assertEquals(13, PomLocator.lineOf(child(antrun, "antrun:run@css")));
		assertEquals(14, PomLocator.lineOf(child(antrun, "antrun:run@js")), "속성으로 적은 id도 찾는다");
		assertEquals(23, PomLocator.lineOf(child(antrun, "antrun:run@prof")), "프로파일에만 있는 execution");
	}

	@Test
	void returnsZeroWhenThereIsNoDeclaration() throws Exception
	{
		File pom = Files.writeString(tmp.resolve("pom.xml"), POM).toFile();
		MavenGoal root = MavenPomParser.parseProject(pom);
		assertEquals(0, PomLocator.lineOf(root));
		assertEquals(0, PomLocator.lineOf(child(root, "Plugins")));
		assertEquals(0, PomLocator.lineOf(child(root, "Lifecycle").getChildren().get(0)));
		assertEquals(0, PomLocator.lineOf(child(child(root, "Plugins"), "org.apache.maven.plugins:maven-war-plugin")));
	}

	private static MavenGoal child(MavenGoal parent, String name)
	{
		return parent.getChildren().stream().filter(c -> c.getName().equals(name)).findFirst().orElseThrow();
	}
}
