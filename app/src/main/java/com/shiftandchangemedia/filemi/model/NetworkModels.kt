package com.shiftandchangemedia.filemi.model

import java.util.UUID

enum class NetworkProtocol(val label: String, val defaultPort: Int) {
    SMB("SMB / Windows LAN", 445),
    SFTP("SFTP (SSH)", 22),
    FTP("FTP", 21),
    FTPS("FTPS (TLS)", 990),
    WEBDAV("WebDAV (HTTP/HTTPS)", 443)
}

data class NetworkConnection(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val protocol: NetworkProtocol,
    val host: String,
    val port: Int = protocol.defaultPort,
    val shareOrBasePath: String = "",
    val username: String = "",
    val password: String = "",
    val domain: String = "",
    val useHttps: Boolean = true
)

data class WifiShareConfig(
    val folderPath: String = "",
    val folderName: String = "",
    val port: Int = 8089,
    val readOnly: Boolean = true,
    val requirePassword: Boolean = false,
    val password: String = "",
    val allowZipDownload: Boolean = true
)

data class WifiShareState(
    val isRunning: Boolean = false,
    val url: String = "",
    val folderPath: String = "",
    val folderName: String = "",
    val port: Int = 8089,
    val readOnly: Boolean = true,
    val passwordProtected: Boolean = false,
    val requestsServed: Int = 0,
    val error: String? = null
)
