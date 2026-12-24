package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.File;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.kcube.mavenview.model.MavenGoal;

class ModuleRunTest
{
	private final MavenGoal root = new MavenGoal("root", new File("/w/root/pom.xml"));
	private final MavenGoal modules = folder(root);
	private final MavenGoal api = module(modules, "/w/root/api/pom.xml");
	private final MavenGoal web = module(modules, "/w/root/web app/pom.xml");
	private final MavenGoal group = module(modules, "/w/root/../group/pom.xml");
	private final MavenGoal nested = module(folder(group), "/w/root/../group/one/custom.xml");

	private static MavenGoal folder(MavenGoal parent)
	{
		MavenGoal folder = new MavenGoal("Modules", null, MavenGoal.Type.MODULES, parent);
		parent.addChild(folder);
		return folder;
	}

	private static MavenGoal module(MavenGoal folder, String pom)
	{
		MavenGoal module = new MavenGoal(pom, new File(pom), folder);
		folder.addChild(module);
		return module;
	}

	private static MavenGoal phase(MavenGoal project, String phase)
	{
		return new MavenGoal(phase, phase, MavenGoal.Type.GOAL, project);
	}

	private static String goals(String entry)
	{
		assertEquals(PomRegistry.key(new File("/w/root/pom.xml")), GoalHistory.pomOf(entry));
		return GoalHistory.goalOf(entry);
	}

	@Test
	void runsModulePhasesFromTheRoot()
	{
		String entry = ModuleRun.entryFor(List.of(phase(api, "clean"), phase(api, "package")));
		assertEquals("clean package -pl api -am", goals(entry));
		assertEquals("-pl api -am", ModuleRun.selector(entry));
	}

	@Test
	void combinesModulesWithTheSamePhases()
	{
		assertEquals(
			"test -pl \"api,web app\" -am",
			goals(ModuleRun.entryFor(List.of(phase(api, "test"), phase(web, "test")))));
		assertNull(ModuleRun.entryFor(List.of(phase(api, "test"), phase(web, "package"))));
	}

	@Test
	void includesNestedModulesAndCustomPomNames()
	{
		assertEquals("clean install -pl ../group,../group/one/custom.xml -am", goals(ModuleRun.entryFor(group, "clean install")));
		assertEquals("test -pl ../group/one/custom.xml -am", goals(ModuleRun.entryFor(List.of(phase(nested, "test")))));
	}

	@Test
	void doesNotApplyToRootsPluginGoalsOrOtherNodes()
	{
		assertNull(ModuleRun.entryFor(root, "clean"));
		assertNull(ModuleRun.entryFor(List.of(phase(root, "test"))));
		assertNull(ModuleRun.entryFor(List.of(phase(root, "test"), phase(api, "test"))));
		assertNull(ModuleRun.entryFor(List.of(new MavenGoal("a:b", "g:a:b", MavenGoal.Type.EXECUTION, api))));
		assertNull(ModuleRun.entryFor(List.of(api)));
		assertNull(ModuleRun.entryFor(List.of("favorite")));
	}
}
