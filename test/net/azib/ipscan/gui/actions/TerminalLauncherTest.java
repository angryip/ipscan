package net.azib.ipscan.gui.actions;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class TerminalLauncherTest {
	@Test
	public void escapeForAppleScript() {
		assertEquals("ssh '\\\" & evil'\\\\''", TerminalLauncher.escapeForAppleScript("ssh '\" & evil'\\''"));
	}
}
