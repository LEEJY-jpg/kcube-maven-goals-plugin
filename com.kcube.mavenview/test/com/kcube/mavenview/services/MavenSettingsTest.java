package com.kcube.mavenview.services;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MavenSettingsTest
{
	@Test
	void appendsDefaultArgsOnlyWhenSet()
	{
		assertEquals("clean install", MavenSettings.withDefaultArgs("clean install", ""));
		assertEquals("clean install", MavenSettings.withDefaultArgs("clean install", null));
		assertEquals("clean -ntp -T 4", MavenSettings.withDefaultArgs("clean", "  -ntp -T 4 "));
	}
}
