package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;

import org.junit.jupiter.api.Test;

class EmbeddedJreTest
{
	@Test
	void namesTheJreAfterItsFolder()
	{
		assertEquals("temurin-21.jdk", EmbeddedJre.folderName(new File("/L/JavaVirtualMachines/temurin-21.jdk/Contents/Home")));
		assertEquals("jdk-17", EmbeddedJre.folderName(new File("/opt/jdk-17")));
		assertEquals("Home", EmbeddedJre.folderName(new File("/Home")));
	}
}
