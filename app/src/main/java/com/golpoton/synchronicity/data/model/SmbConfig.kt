package com.golpoton.synchronicity.data.model

/**
 * Connection credentials and endpoint configuration for the target SMB/CIFS server.
 *
 * @property host IPv4 address or local hostname of the SMB server (e.g., "192.168.1.50").
 * @property port TCP port used by SMB (standard port is 445).
 * @property shareName Optional default share name; individual [FolderMapping] entries can override it.
 * @property username SMB account username (supports optional "DOMAIN\\user" format).
 * @property password SMB password (encrypted at rest via Android Keystore in SettingsRepository).
 * @property anonymous When true, connects as a guest/anonymous SMB session without credentials.
 */
data class SmbConfig(
    val host: String = "",
    val port: Int = 445,
    val shareName: String = "",
    val username: String = "",
    val password: String = "",
    val anonymous: Boolean = false
) {
    /** True when both host and a default share name are configured. */
    val isConfigured: Boolean
        get() = host.isNotBlank() && shareName.isNotBlank()
}

/**
 * Represents an SMB server found on the local network during LAN discovery.
 */
data class DiscoveredServer(
    val name: String,
    val host: String,
    val port: Int = 445,
    val source: DiscoverySource
)

/** Method used to discover a [DiscoveredServer]. */
enum class DiscoverySource {
    /** Found via Multicast DNS (_smb._tcp.). */
    MDNS,
    /** Found via parallel TCP port 445 probe across the local /24 subnet. */
    PORT_SCAN
}
