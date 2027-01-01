package net.azib.ipscan.gui.actions;

import net.azib.ipscan.gui.ResultTable;
import net.azib.ipscan.gui.SWTTestCase;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class CommandsMenuActionsCopyIPTest extends SWTTestCase {
	private final ResultTable resultTable = mock(ResultTable.class);
	private Clipboard clipboard;

	@Before
	public void initClipboard() {
		clipboard = new Clipboard(display);
		clipboard.setContents(new Object[] {"previous"}, new Transfer[] {TextTransfer.getInstance()});
	}

	@After
	public void disposeClipboard() {
		clipboard.dispose();
	}

	@Test
	public void copiesAllSelectedIPs() {
		select("10.0.0.1", "10.0.0.3");
		copyIP(SWT.Selection, 0, 0);
		assertClipboard("10.0.0.1" + System.lineSeparator() + "10.0.0.3");
	}

	@Test
	public void copiesSingleIPWithKeyboard() {
		select("10.0.0.1");
		copyIP(SWT.KeyDown, 'c', SWT.MOD1);
		assertClipboard("10.0.0.1");
	}

	@Test
	public void otherKeysDoNotChangeClipboard() {
		select("10.0.0.1");
		copyIP(SWT.KeyDown, 'c', 0);
		copyIP(SWT.KeyDown, 'a', SWT.MOD1);
		assertClipboard("previous");
	}

	private void select(String... ips) {
		var table = new Table(shell, SWT.MULTI);
		for (var ip : ips) new TableItem(table, SWT.NONE).setText(ip);
		when(resultTable.getItemCount()).thenReturn(ips.length);
		when(resultTable.getSelectionIndex()).thenReturn(0);
		when(resultTable.getItem(0)).thenReturn(table.getItem(0));
		when(resultTable.getSelection()).thenReturn(table.getItems());
	}

	private void copyIP(int type, int keyCode, int stateMask) {
		var event = new Event();
		event.display = display;
		event.type = type;
		event.keyCode = keyCode;
		event.stateMask = stateMask;
		new CommandsMenuActions.CopyIP(resultTable).handleEvent(event);
	}

	private void assertClipboard(String expected) {
		assertEquals(expected, clipboard.getContents(TextTransfer.getInstance()));
	}
}
