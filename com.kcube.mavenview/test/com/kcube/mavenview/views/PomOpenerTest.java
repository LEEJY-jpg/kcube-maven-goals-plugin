package com.kcube.mavenview.views;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.util.List;

import org.junit.jupiter.api.Test;

class PomOpenerTest
{
	@Test
	void picksTerminalPerOperatingSystem()
	{
		File dir = new File("dir");
		assertEquals(List.of("open", "-a", "Terminal", "dir"), PomOpener.terminalCommand("Mac OS X", dir));
		assertEquals("cmd.exe", PomOpener.terminalCommand("Windows 11", dir).get(0));
		assertEquals(List.of("x-terminal-emulator"), PomOpener.terminalCommand("Linux", dir));
	}
}
