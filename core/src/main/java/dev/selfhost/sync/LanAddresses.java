package dev.selfhost.sync;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class LanAddresses {
	private LanAddresses() {
	}

	/** This PC's addresses that friends may reach, Radmin VPN first. */
	public static List<String> mine() {
		List<String> radmin = new ArrayList<>();
		List<String> others = new ArrayList<>();
		try {
			for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
				if (!network.isUp() || network.isLoopback()) {
					continue;
				}
				for (InetAddress address : Collections.list(network.getInetAddresses())) {
					if (!(address instanceof Inet4Address)) {
						continue;
					}
					if (isRadmin(network, address)) {
						radmin.add(address.getHostAddress());
					} else if (address.isSiteLocalAddress()) {
						others.add(address.getHostAddress());
					}
				}
			}
		} catch (SocketException e) {
			// Same as having no network.
		}
		radmin.addAll(others);
		return radmin;
	}

	public static boolean hasRadmin() {
		return mine().stream().anyMatch(a -> a.startsWith("26."));
	}

	private static boolean isRadmin(NetworkInterface network, InetAddress address) {
		String name = network.getDisplayName();
		// Radmin VPN hands out 26.0.0.0/8 addresses.
		return address.getAddress()[0] == 26 || name != null && name.toLowerCase(Locale.ROOT).contains("radmin");
	}

	/** First address that accepts a connection, or null. */
	public static String firstReachable(List<String> addresses, int port) throws InterruptedException {
		for (String address : addresses) {
			if (Thread.interrupted()) {
				throw new InterruptedException();
			}
			try (Socket socket = new Socket()) {
				socket.connect(new InetSocketAddress(address, port), 3000);
				return address;
			} catch (IOException | IllegalArgumentException e) {
				// Try the next one.
			}
		}
		return null;
	}
}
