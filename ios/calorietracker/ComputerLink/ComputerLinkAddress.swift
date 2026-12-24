import Foundation
import Network

/// The addresses a computer can reach this phone at.
enum ComputerLinkAddress {
    private struct Entry {
        let interface: String
        let host: NWEndpoint.Host
    }

    /// On the Wi-Fi, for when the computer can't find the phone.
    static var wifi: String? { text { $0.interface == "en0" } }

    /// In the person's own Tailscale network, while the Tailscale app is on.
    static var tailscale: String? { text { $0.interface.hasPrefix("utun") && isTailscale($0.host) } }

    /// Tailscale gives every device an address from 100.64.0.0/10 and fd7a:115c:a1e0::/48.
    static func isTailscale(_ host: NWEndpoint.Host) -> Bool {
        let bytes = [UInt8](bytes(of: host))
        return bytes.count == 4 ? bytes[0] == 100 && bytes[1] & 0xC0 == 64 : bytes.starts(with: [0xFD, 0x7A, 0x11, 0x5C, 0xA1, 0xE0])
    }

    /// Whether this is the phone's own address on the mobile network.
    static func isCellular(_ host: NWEndpoint.Host) -> Bool {
        let bytes = bytes(of: host)
        return entries().contains { $0.interface.hasPrefix("pdp_ip") && self.bytes(of: $0.host) == bytes }
    }

    private static func text(_ matches: (Entry) -> Bool) -> String? {
        for entry in entries() where matches(entry) {
            if case .ipv4(let address) = entry.host { return address.rawValue.map(String.init).joined(separator: ".") }
        }
        return nil
    }

    private static func bytes(of host: NWEndpoint.Host) -> Data {
        switch host {
        case .ipv4(let address): address.rawValue
        case .ipv6(let address): address.asIPv4?.rawValue ?? address.rawValue
        default: Data()
        }
    }

    private static func entries() -> [Entry] {
        var list: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&list) == 0 else { return [] }
        defer { freeifaddrs(list) }
        return sequence(first: list, next: { $0?.pointee.ifa_next }).compactMap { item in
            guard let item = item?.pointee, let address = item.ifa_addr else { return nil }
            let host: NWEndpoint.Host? = switch Int32(address.pointee.sa_family) {
            case AF_INET:
                address.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { address in
                    IPv4Address(withUnsafeBytes(of: address.pointee.sin_addr) { Data($0) }).map { .ipv4($0) }
                }
            case AF_INET6:
                address.withMemoryRebound(to: sockaddr_in6.self, capacity: 1) { address in
                    IPv6Address(withUnsafeBytes(of: address.pointee.sin6_addr) { Data($0) }).map { .ipv6($0) }
                }
            default: nil
            }
            return host.map { Entry(interface: String(cString: item.ifa_name), host: $0) }
        }
    }
}
