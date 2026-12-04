package ua.smokedev1.endlesspaintings.image;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * Hardcoded, non-disableable validator that rejects loopback, private, link-local,
 * multicast, unspecified, cloud metadata, CGNAT, documentation, and IPv4-mapped/NAT64/6to4
 * IPv6 addresses pointing to non-public ranges.
 */
public final class IpAddressValidator {
	private IpAddressValidator() {
	}

	public static boolean isPublicAddress(InetAddress address) {
		if (address == null) {
			return false;
		}
		if (address.isAnyLocalAddress()
				|| address.isLoopbackAddress()
				|| address.isLinkLocalAddress()
				|| address.isSiteLocalAddress()
				|| address.isMulticastAddress()) {
			return false;
		}
		byte[] bytes = address.getAddress();
		if (address instanceof Inet4Address || bytes.length == 4) {
			return isPublicIpv4(bytes);
		}
		if (address instanceof Inet6Address || bytes.length == 16) {
			return isPublicIpv6(bytes);
		}
		return false;
	}

	private static boolean isPublicIpv4(byte[] b) {
		int b0 = b[0] & 0xFF;
		int b1 = b[1] & 0xFF;
		int b2 = b[2] & 0xFF;

		// 0.0.0.0/8 (unspecified / "this" network)
		if (b0 == 0) return false;
		// 10.0.0.0/8 (RFC 1918 private)
		if (b0 == 10) return false;
		// 100.64.0.0/10 (RFC 6598 CGNAT)
		if (b0 == 100 && (b1 & 0xC0) == 64) return false;
		// 127.0.0.0/8 (loopback)
		if (b0 == 127) return false;
		// 169.254.0.0/16 (link-local & cloud metadata 169.254.169.254)
		if (b0 == 169 && b1 == 254) return false;
		// 172.16.0.0/12 (RFC 1918 private)
		if (b0 == 172 && (b1 & 0xF0) == 16) return false;
		// 192.0.0.0/24 (IETF protocol assignments)
		if (b0 == 192 && b1 == 0 && b2 == 0) return false;
		// 192.0.2.0/24 (TEST-NET-1)
		if (b0 == 192 && b1 == 0 && b2 == 2) return false;
		// 192.168.0.0/16 (RFC 1918 private)
		if (b0 == 192 && b1 == 168) return false;
		// 198.18.0.0/15 (benchmarking)
		if (b0 == 198 && (b1 == 18 || b1 == 19)) return false;
		// 198.51.100.0/24 (TEST-NET-2)
		if (b0 == 198 && b1 == 51 && b2 == 100) return false;
		// 203.0.113.0/24 (TEST-NET-3)
		if (b0 == 203 && b1 == 0 && b2 == 113) return false;
		// 224.0.0.0/4 (multicast) and 240.0.0.0/4 (reserved + broadcast)
		if (b0 >= 224) return false;

		return true;
	}

	private static boolean isPublicIpv6(byte[] b) {
		// ::/128 (unspecified) and ::1/128 (loopback)
		boolean allZeroPrefix = true;
		for (int i = 0; i < 15; i++) {
			if (b[i] != 0) {
				allZeroPrefix = false;
				break;
			}
		}
		if (allZeroPrefix && (b[15] == 0 || b[15] == 1)) {
			return false;
		}

		int b0 = b[0] & 0xFF;
		int b1 = b[1] & 0xFF;

		// fc00::/7 (Unique Local Address)
		if ((b0 & 0xFE) == 0xFC) return false;
		// fe80::/10 (Link-local) and fec0::/10 (deprecated site-local)
		if (b0 == 0xFE && ((b1 & 0xC0) == 0x80 || (b1 & 0xC0) == 0xC0)) return false;
		// ff00::/8 (Multicast)
		if (b0 == 0xFF) return false;

		// ::ffff:0:0/96 (IPv4-mapped IPv6)
		boolean isV4Mapped = true;
		for (int i = 0; i < 10; i++) {
			if (b[i] != 0) {
				isV4Mapped = false;
				break;
			}
		}
		if (isV4Mapped && (b[10] & 0xFF) == 0xFF && (b[11] & 0xFF) == 0xFF) {
			return isPublicIpv4(new byte[]{b[12], b[13], b[14], b[15]});
		}

		// 64:ff9b::/96 (NAT64 well-known prefix) and 64:ff9b:1::/48 (NAT64 local-use)
		if (b0 == 0x00 && b1 == 0x64 && (b[2] & 0xFF) == 0xFF && (b[3] & 0xFF) == 0x9B) {
			return isPublicIpv4(new byte[]{b[12], b[13], b[14], b[15]});
		}

		// 2002::/16 (6to4 — embeds IPv4 in bytes 2..5)
		if (b0 == 0x20 && b1 == 0x02) {
			return isPublicIpv4(new byte[]{b[2], b[3], b[4], b[5]});
		}

		// 2001::/32 (Teredo) and 2001:db8::/32 (Documentation)
		if (b0 == 0x20 && b1 == 0x01) {
			int b2 = b[2] & 0xFF;
			int b3 = b[3] & 0xFF;
			if ((b2 == 0x00 && b3 == 0x00) || (b2 == 0x0D && b3 == 0xB8)) {
				return false;
			}
		}

		// 100::/64 (Discard-Only RFC 6666)
		if (b0 == 0x01 && b1 == 0x00) {
			boolean zeroRest = true;
			for (int i = 2; i < 8; i++) {
				if (b[i] != 0) {
					zeroRest = false;
					break;
				}
			}
			if (zeroRest) return false;
		}

		return true;
	}

	public static InetAddress[] resolveAllPublic(String asciiHost) throws UnknownHostException {
		return InetAddress.getAllByName(asciiHost);
	}
}
