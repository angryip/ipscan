package net.azib.ipscan.feeders;

import net.azib.ipscan.config.LabelsTest;
import org.junit.Test;

import java.io.File;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import static net.azib.ipscan.feeders.FeederTestUtils.assertFeederException;
import static org.junit.Assert.*;

/**
 * Test of FileFeeder
 *
 * @author Anton Keks
 */
public class FileFeederTest {

	@Test
	public void simpleIPs() throws FeederException {
		var reader = new StringReader("10.11.12.13 10.11.12.14 10.11.12.15");
		var fileFeeder = new FileFeeder(reader);
		assertTrue(fileFeeder.hasNext());
		assertEquals("10.11.12.13", fileFeeder.next().getAddress().getHostAddress());
		assertTrue(fileFeeder.hasNext());
		assertEquals("10.11.12.14", fileFeeder.next().getAddress().getHostAddress());
		assertTrue(fileFeeder.hasNext());
		assertEquals("10.11.12.15", fileFeeder.next().getAddress().getHostAddress());
		assertFalse(fileFeeder.hasNext());
	}

	@Test
	public void allLocalAddressesGetInterface() {
		var fileFeeder = new FileFeeder(new StringReader("127.0.0.1 127.0.0.2"));
		assertNotNull(fileFeeder.next().getInterface());
		assertNotNull(fileFeeder.next().getInterface());
	}

	@Test
	public void simpleHostnames() throws FeederException {
		var reader = new StringReader("angryip.org, hello.xyz.com www.google.ee");
		var fileFeeder = new FileFeeder(reader);
		assertTrue(fileFeeder.hasNext());
		assertEquals("hello.xyz.com", fileFeeder.next().getAddress().getHostName());
		assertTrue(fileFeeder.hasNext());
		assertEquals("www.google.ee", fileFeeder.next().getAddress().getHostName());
		assertFalse(fileFeeder.hasNext());
	}

	@Test
	public void testStringParams() {
		try {
			new FileFeeder(new File(LabelsTest.findBaseDir(), "Makefile").getPath());
			fail();
		}
		catch (FeederException e) {
			assertEquals("file.nothingFound", e.getMessage());
		}
	}
	
	@Test
	public void testNoFile() {
		try {
			new FileFeeder("no_such_file.txt");
			fail();
		}
		catch (FeederException e) {
			assertFeederException("file.notExists", e);
		}		
	}
	
	@Test
	public void testNothingFound() {
		try {
			var reader = new StringReader("no ip addresses here");
			new FileFeeder(reader);
			fail();
		}
		catch (FeederException e) {
			FeederTestUtils.assertFeederException("file.nothingFound", e);
		}
	}
	
	@Test
	public void extractFromDifferentFormats() {
		assertAddressCount("The 127.0.0.1 is the localhost IP,\n but 192.168.255.255 is probably a broadcast IP", 2);
		
		assertAddressCount("1.1.1.,1245\n2.2.2.2:123\n3.3.3.3.3.3\n\n\n9.9.9.9999", 1);
		
		assertAddressCount("1.2.3.4", 1);
		
		assertAddressCount("1.2.3.4:125\n2.3.4.255:347", 2);
		
		assertAddressCount("255.255.255.255\n\n\n\t0.0.0.0", 2);

		assertAddressCount("09.001.005.006", 1);

		assertAddressCount("999.999.999.999,1.1.1.1", 1);

		assertAddressCount("<xml>66.87.99.128</xml>\n<xml>10.87.99.129</xml>000.1.1.1", 2);
	}
			
	@Test
	public void testGetPercentageComplete() throws Exception {
		var reader = new StringReader("1.2.3.4, 2.3.4.5, mega cool 0.0.0.0");
		var fileFeeder = new FileFeeder(reader);
		assertEquals(0, fileFeeder.percentageComplete());
		fileFeeder.next();
		assertEquals(33, fileFeeder.percentageComplete());
		fileFeeder.next();
		assertEquals(67, fileFeeder.percentageComplete());
		fileFeeder.next();
		assertEquals(100, fileFeeder.percentageComplete());
		
		reader = new StringReader("255.255.255.255");
		fileFeeder = new FileFeeder(reader);
		assertEquals(0, fileFeeder.percentageComplete());
		fileFeeder.next();
		assertEquals(100, fileFeeder.percentageComplete());
	}	
	
	@Test
	public void testGetInfo() {
		var reader = new StringReader("255.255.255.255, 2.3.4.5, mega cool 0.0.0.0");
		var fileFeeder = new FileFeeder(reader);
		assertEquals("3", fileFeeder.getInfo());
	}
	
	@Test
	public void requestedPortsAreDetected() throws Exception {
		var reader = new StringReader("1.2.3.4:1234\n2.3.4.5:\n 7.6.5.4:789004\n 1.2.3.5:80  1.2.3.5:3128 ");
		var fileFeeder = new FileFeeder(reader);
		
		assertEquals(1234, (int)fileFeeder.next().requestedPortsIterator().next());
		assertFalse(fileFeeder.next().isAnyPortRequested());
		assertFalse(fileFeeder.next().isAnyPortRequested());

		var lastSubject = fileFeeder.next();
		assertEquals("1.2.3.5", lastSubject.getAddress().getHostAddress());
		var portIterator = lastSubject.requestedPortsIterator();
		assertEquals(80, (int)portIterator.next());
		assertEquals(3128, (int)portIterator.next());
	}

	@Test
	public void networksInCIDRNotation() {
		var feeder = new FileFeeder(new StringReader("10.0.1.77/30\n10.0.1.76/30\n1.2.3.4:80\n10.0.0.255/31."));
		assertAddresses(feeder, "1.2.3.4", "10.0.1.76", "10.0.1.77", "10.0.1.78", "10.0.1.79", "10.0.0.254", "10.0.0.255");
	}

	@Test
	public void ranges() {
		var feeder = new FileFeeder(new StringReader("10.0.0.254-10.0.1.1\n10.0.0.254-10.0.1.1, 2.126.99.62-2.126.99.60\n1.2.3.4:80\n7.7.7.7-7.7.7.7"));
		assertAddresses(feeder, "1.2.3.4", "10.0.0.254", "10.0.0.255", "10.0.1.0", "10.0.1.1", "2.126.99.62", "2.126.99.61", "2.126.99.60", "7.7.7.7");
	}

	@Test
	public void rangeSameAsNetworkIsScannedOnce() {
		assertAddressCount("10.0.0.0/30 10.0.0.0-10.0.0.3", 4);
	}

	@Test
	public void notRanges() {
		assertAddressCount("10.0.0.1 - 10.0.0.9", 2);
		assertAddressCount("10.0.0.1-", 1);
		assertAddressCount("10.0.0.1-50", 1);
		assertAddressCount("10.0.0.1-::1", 2);
	}

	@Test
	public void largeNetworksAreNotLoadedIntoMemory() {
		assertEquals("2147483648", new FileFeeder(new StringReader("128.0.0.0/1")).getInfo());
		assertEquals("2147483648", new FileFeeder(new StringReader("0.0.0.0-127.255.255.255")).getInfo());
	}

	@Test
	public void notNetworks() {
		assertAddressCount("http://1.2.3.4/24/page http://1.2.3.5/24.html 1.2.3.6/33 1.2.3.7/0 1.2.3.8/240 ::1/64", 6);
	}

	private void assertAddresses(FileFeeder feeder, String... expected) {
		assertEquals(String.valueOf(expected.length), feeder.getInfo());
		var addresses = new ArrayList<String>();
		while (feeder.hasNext()) addresses.add(feeder.next().getAddress().getHostAddress());
		assertEquals(List.of(expected), addresses);
		assertEquals(100, feeder.percentageComplete());
	}

	private void assertAddressCount(String s, int addressCount) {
		var reader = new StringReader(s);
		var feeder = new FileFeeder(reader);
		var numAddresses = 0;
		while (feeder.hasNext()) {
			feeder.next();
			numAddresses++;
		}
		assertEquals(addressCount, numAddresses);
	}

}
