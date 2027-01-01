/*
  This file is a part of Angry IP Scanner source code,
  see http://www.angryip.org/ for more information.
  Licensed under GPLv2.
 */
package net.azib.ipscan.feeders;

import net.azib.ipscan.config.LoggerFactory;
import net.azib.ipscan.config.Version;
import net.azib.ipscan.core.ScanningSubject;
import net.azib.ipscan.util.InetAddressUtils;

import java.io.*;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import static java.util.logging.Level.WARNING;
import static net.azib.ipscan.util.InetAddressUtils.HOSTNAME_REGEX;

/**
 * Feeder, taking IP addresses from text files in any format.
 * It uses regular expressions for matching of IP addresses.
 *
 * @author Anton Keks
 */
public class FileFeeder extends AbstractFeeder {
	
	private static final Pattern PORT_REGEX = Pattern.compile("\\d{1,5}\\b");
	private static final Pattern IPV4_REGEX = Pattern.compile("[\\d.]+");
	/** Prefix length after an IPv4 address, but not a part of a longer URL path */
	private static final Pattern CIDR_REGEX = Pattern.compile("/([12]\\d|3[0-2]|[1-9])(?![\\w/]|\\.\\w)");
	
	static final Logger LOG = LoggerFactory.getLogger();
	
	/** Found IP address Strings are put here */
	private Map<String, ScanningSubject> foundHosts;
	private Iterator<ScanningSubject> foundIPAddressesIterator;
	/** Networks in CIDR notation, iterated lazily after the single hosts */
	private Map<String, RangeFeeder> foundNetworks;
	private Iterator<RangeFeeder> foundNetworksIterator;
	private RangeFeeder currentNetwork;
	private List<NetworkInterface> networkInterfaces = List.of();
	
	private long currentIndex;
	private long totalCount;

	public String getId() {
		return "feeder.file";
	}
	
	public FileFeeder() {
		try {
			networkInterfaces = NetworkInterface.networkInterfaces().toList();
		}
		catch (SocketException e) {
			LOG.log(WARNING, "", e);
		}
	}
	
	public FileFeeder(String fileName) {
		this();
		try {
			var file = new File(fileName).getCanonicalFile();
			if (!file.isFile())
				throw new FeederException("file.notExists");
			findHosts(new FileReader(file));
		}
		catch (FeederException e) {
			throw e;
		}
		catch (IOException e) {
			throw new FeederException("file.notExists");
		}
	}

	public FileFeeder(Reader reader) {
		this();
		findHosts(reader);
	}

	private String readLines(BufferedReader fileReader, int num) throws IOException {
		var index = 1;
		var sb = new StringBuilder();
		String fileLine;
		while ((fileLine = fileReader.readLine()) != null) {
			sb.append(fileLine).append("\n");
			index++;
			if (index > num) break;
		}
		return sb.toString();
	}

	private void findHosts(Reader reader) {
		currentIndex = 0;
		totalCount = 0;
		foundHosts = new LinkedHashMap<>();
		foundNetworks = new LinkedHashMap<>();
		var startTime = System.currentTimeMillis();

		try (var fileReader = new BufferedReader(reader)) {
			String fileLine;
			while (!(fileLine = readLines(fileReader, 20)).isEmpty()) {
				var lineTime = System.currentTimeMillis();
				var matcher = HOSTNAME_REGEX.matcher(fileLine);
				while (matcher.find()) {
					try {
						var host = matcher.group();
						if (host.equals(Version.OWN_HOST)) continue;

						var cidrMatcher = CIDR_REGEX.matcher(fileLine).region(matcher.end(), fileLine.length());
						if (IPV4_REGEX.matcher(host).matches() && cidrMatcher.lookingAt()) {
							addNetwork(host, Integer.parseInt(cidrMatcher.group(1)));
							continue;
						}

						var subject = foundHosts.get(host);
						if (subject == null) {
							var address = InetAddress.getByName(host);
							subject = new ScanningSubject(address, InetAddressUtils.getInterface(address, networkInterfaces.stream()));
						}
						
						if (!matcher.hitEnd() && fileLine.charAt(matcher.end()) == ':') {
							// see if any valid port is requested
							var portMatcher = PORT_REGEX.matcher(fileLine.substring(matcher.end()+1));
							if (portMatcher.lookingAt()) {
								subject.addRequestedPort(Integer.valueOf(portMatcher.group()));
							}
						}
						
						foundHosts.put(host, subject);
					}
					catch (UnknownHostException e) {
						LOG.log(WARNING, e.toString());
					}
				}
			}
			LOG.fine("File processed in " + (System.currentTimeMillis() - startTime) + " ms");
			totalCount += foundHosts.size();
			if (totalCount == 0) {
				throw new FeederException("file.nothingFound");
			}
		}
		catch (IOException e) {
			throw new FeederException("file.errorWhileReading");
		}

		foundIPAddressesIterator = foundHosts.values().iterator();
		foundNetworksIterator = foundNetworks.values().iterator();
	}

	private void addNetwork(String host, int prefixBits) throws UnknownHostException {
		var netmask = InetAddressUtils.parseNetmask(prefixBits);
		var address = InetAddress.getByName(host);
		var start = InetAddressUtils.startRangeByNetmask(address, netmask).getHostAddress();
		var end = InetAddressUtils.endRangeByNetmask(address, netmask).getHostAddress();
		if (foundNetworks.putIfAbsent(start + "/" + prefixBits, new RangeFeeder(start, end)) == null)
			totalCount += 1L << (32 - prefixBits);
	}
	
	public int percentageComplete() {
		return Math.round((float) currentIndex * 100 / totalCount);
	}

	public boolean hasNext() {
		return foundIPAddressesIterator.hasNext() || currentNetwork != null && currentNetwork.hasNext() || foundNetworksIterator.hasNext();
	}

	public ScanningSubject next() {
		currentIndex++;
		if (foundIPAddressesIterator.hasNext()) return foundIPAddressesIterator.next();
		if (currentNetwork == null || !currentNetwork.hasNext()) currentNetwork = foundNetworksIterator.next();
		return currentNetwork.next();
	}

	public String getInfo() {
		// let's return the number of found addresses
		return Long.toString(totalCount);
	}
}
