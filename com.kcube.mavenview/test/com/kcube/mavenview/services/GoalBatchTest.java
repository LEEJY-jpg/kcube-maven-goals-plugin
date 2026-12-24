package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

class GoalBatchTest
{
	@Test
	void joinsGoalsOfSamePomInOrder()
	{
		assertEquals(
			List.of("/a/pom.xml\tclean g:a:run@js package"),
			GoalBatch.combine(List.of("/a/pom.xml\tclean", "/a/pom.xml\tg:a:run@js", "/a/pom.xml\tpackage")));
	}

	@Test
	void keepsPomsSeparateAndDropsDuplicates()
	{
		assertEquals(
			List.of("/a/pom.xml\tclean install", "/b/pom.xml\ttest"),
			GoalBatch.combine(
				List.of("/a/pom.xml\tclean", "/b/pom.xml\ttest", "/a/pom.xml\tinstall", "/a/pom.xml\tclean")));
		assertEquals(List.of(), GoalBatch.combine(List.of()));
	}
}
