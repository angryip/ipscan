package net.azib.ipscan.util;

import java.io.IOException;
import java.net.NetworkInterface;

/**
 * Link-Local Multicast Name Resolution (RFC 4795), supported by Windows hosts.
 * Uses the same packet format as DNS. Hosts ignore unicast UDP queries, so they must be multicast.
 */
public class LLMNRResolver extends MDNSResolver {
	public LLMNRResolver(int timeout, NetworkInterface netIf) throws IOException {
		super(timeout, "224.0.0.252", 5355);
		if (netIf != null) socket.setNetworkInterface(netIf);
	}
}
