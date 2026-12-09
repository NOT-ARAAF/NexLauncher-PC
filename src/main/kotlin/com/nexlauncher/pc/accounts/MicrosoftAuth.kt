package com.nexlauncher.pc.accounts

import com.nexlauncher.pc.util.Http
import com.nexlauncher.pc.util.Json
import com.nexlauncher.pc.util.LauncherPaths
import com.nexlauncher.pc.util.arr
import com.nexlauncher.pc.util.ensureDir
import com.nexlauncher.pc.util.num
import com.nexlauncher.pc.util.obj
import com.nexlauncher.pc.util.parseJson
import com.nexlauncher.pc.util.str
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.time.Instant
import kotlin.io.path.exists

data class DeviceCode(
    val userCode: String,
    val deviceCode: String,
    val verificationUri: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int,
    val message: String
)

data class MsaTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Instant
)

data class MicrosoftAccount(
    val name: String,
    val uuid: String,
    val minecraftAccessToken: String,
    val xuid: String,
    val refreshToken: String,
    val expiresAt: Instant
) {
    val expired: Boolean get() = Instant.now().isAfter(expiresAt.minusSeconds(60))

    fun toJson(): Json = obj(
        "name" to str(name),
        "uuid" to str(uuid),
        "accessToken" to str(minecraftAccessToken),
        "xuid" to str(xuid),
        "refreshToken" to str(refreshToken),
        "expiresAt" to str(expiresAt.toString())
    )

    companion object {
        fun fromJson(json: Json): MicrosoftAccount = MicrosoftAccount(
            name = json.string("name"),
            uuid = json.string("uuid"),
            minecraftAccessToken = json.string("accessToken"),
            xuid = json.string("xuid"),
            refreshToken = json.string("refreshToken"),
            expiresAt = runCatching { Instant.parse(json.string("expiresAt")) }.getOrDefault(Instant.EPOCH)
        )
    }
}

/**
 * Microsoft account sign-in using the OAuth 2.0 device code flow, then Xbox Live,
 * XSTS and Minecraft services — the same chain the official launcher uses. The user's
 * password is only ever typed into Microsoft's page; this launcher never sees it, and
 * tokens are written to a 0600 file on the user's machine, never to a server.
 *
 * A client id must be supplied (the launcher ships without one because app ids belong
 * to whoever registers them): create an Azure app registration with "Allow public
 * client flows" enabled for the "consumers" tenant.
 */
class MsaClient(private val clientId: String) {

    init {
        require(clientId.isNotBlank()) {
            "Microsoft sign-in needs an Azure application (client) id. Set NEX_MSA_CLIENT_ID or pass --client-id."
        }
    }

    private val scope = "XboxLive.signin offline_access"

    fun requestDeviceCode(): DeviceCode {
        val json = Http.postForm(
            "$DEVICE_CODE_URL",
            mapOf("client_id" to clientId, "scope" to scope)
        )
        return DeviceCode(
            userCode = json.string("user_code"),
            deviceCode = json.string("device_code"),
            verificationUri = json.string("verification_uri"),
            expiresInSeconds = json.intOrNull("expires_in") ?: 900,
            intervalSeconds = json.intOrNull("interval") ?: 5,
            message = json.string("message")
        )
    }

    /** Polls until the user approves; throws with Microsoft's error description otherwise. */
    fun waitForTokens(device: DeviceCode, onTick: (String) -> Unit = {}): MsaTokens {
        val deadline = Instant.now().plusSeconds(device.expiresInSeconds.toLong())
        var interval = device.intervalSeconds.coerceAtLeast(1)
        while (Instant.now().isBefore(deadline)) {
            Thread.sleep(interval * 1000L)
            onTick("Waiting for approval…")
            val response = runCatching {
                Http.postForm(
                    TOKEN_URL,
                    mapOf(
                        "client_id" to clientId,
                        "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                        "device_code" to device.deviceCode
                    )
                )
            }.getOrElse { error ->
                val message = error.message ?: ""
                when {
                    message.contains("authorization_pending") -> null
                    message.contains("slow_down") -> {
                        interval += 5
                        null
                    }
                    message.contains("authorization_declined") -> throw IllegalStateException("Sign-in was declined")
                    message.contains("expired_token") -> throw IllegalStateException("The device code expired")
                    else -> throw error
                }
            }
            if (response != null && response.string("access_token").isNotEmpty()) {
                return MsaTokens(
                    accessToken = response.string("access_token"),
                    refreshToken = response.string("refresh_token"),
                    expiresAt = Instant.now().plusSeconds((response.intOrNull("expires_in") ?: 3600).toLong())
                )
            }
        }
        throw IllegalStateException("Timed out waiting for Microsoft approval")
    }

    fun refresh(refreshToken: String): MsaTokens {
        val json = Http.postForm(
            TOKEN_URL,
            mapOf(
                "client_id" to clientId,
                "grant_type" to "refresh_token",
                "refresh_token" to refreshToken,
                "scope" to scope
            )
        )
        return MsaTokens(
            accessToken = json.string("access_token"),
            refreshToken = json.string("refresh_token").ifBlank { refreshToken },
            expiresAt = Instant.now().plusSeconds((json.intOrNull("expires_in") ?: 3600).toLong())
        )
    }

    /** Full chain: MSA -> Xbox Live -> XSTS -> Minecraft. */
    fun signIn(msa: MsaTokens): MicrosoftAccount {
        val xbl = xboxLive(msa.accessToken)
        val xsts = xsts(xbl.token)
        val minecraft = minecraftLogin(xsts.token, xsts.userHash)
        val profile = profile(minecraft.token)
        return MicrosoftAccount(
            name = profile.name,
            uuid = profile.uuid,
            minecraftAccessToken = minecraft.token,
            xuid = xbl.userHash,
            refreshToken = msa.refreshToken,
            expiresAt = minecraft.expiresAt
        )
    }

    private data class XblToken(val token: String, val userHash: String)
    private data class XstsToken(val token: String, val userHash: String)
    private data class McToken(val token: String, val expiresAt: Instant)
    private data class Profile(val name: String, val uuid: String)

    private fun xboxLive(accessToken: String): XblToken {
        val body = obj(
            "Properties" to obj(
                "AuthMethod" to str("RPS"),
                "SiteName" to str("user.auth.xboxlive.com"),
                "RpsTicket" to str("d=$accessToken")
            ),
            "RelyingParty" to str("http://auth.xboxlive.com"),
            "TokenType" to str("JWT")
        ).encode()
        val json = Http.postJson(XBOX_LIVE_URL, body)
        val token = json.string("Token")
        val userHash = json.obj("DisplayClaims")?.array("xui")?.firstOrNull()?.string("uhs")
            ?: throw IllegalStateException("Xbox Live response had no user hash")
        return XblToken(token, userHash)
    }

    private fun xsts(xblToken: String): XstsToken {
        val body = obj(
            "Properties" to obj(
                "SandboxId" to str("RETAIL"),
                "UserTokens" to arr(listOf(str(xblToken)))
            ),
            "RelyingParty" to str("rp://api.minecraftservices.com/"),
            "TokenType" to str("JWT")
        ).encode()
        val json = Http.postJson(XSTS_URL, body)
        val token = json.string("Token")
        if (token.isEmpty()) {
            val xerr = json.stringOrNull("XErr")
            throw IllegalStateException("XSTS refused the sign-in (XErr=$xerr). Usually: no Xbox profile, or the account does not own Minecraft.")
        }
        val userHash = json.obj("DisplayClaims")?.array("xui")?.firstOrNull()?.string("uhs")
            ?: throw IllegalStateException("XSTS response had no user hash")
        return XstsToken(token, userHash)
    }

    private fun minecraftLogin(xstsToken: String, userHash: String): McToken {
        val body = obj("identityToken" to str("XBL3.0 x=$userHash;$xstsToken")).encode()
        val json = Http.postJson(MINECRAFT_LOGIN_URL, body)
        val token = json.string("access_token")
        if (token.isEmpty()) throw IllegalStateException("Minecraft services did not return a session token")
        val expiresIn = json.intOrNull("expires_in") ?: 86400
        return McToken(token, Instant.now().plusSeconds(expiresIn.toLong()))
    }

    private fun profile(token: String): Profile {
        val json = Http.getJson(
            PROFILE_URL,
            mapOf("Authorization" to "Bearer $token")
        )
        val name = json.string("name")
        val id = json.string("id")
        if (name.isEmpty() || id.isEmpty()) {
            throw IllegalStateException("This Microsoft account does not own Minecraft: Java Edition")
        }
        return Profile(name, id)
    }

    companion object {
        private const val DEVICE_CODE_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode"
        private const val TOKEN_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token"
        private const val XBOX_LIVE_URL = "https://user.auth.xboxlive.com/user/authenticate"
        private const val XSTS_URL = "https://xsts.auth.xboxlive.com/xsts/authorize"
        private const val MINECRAFT_LOGIN_URL = "https://api.minecraftservices.com/authentication/login_with_xbox"
        private const val PROFILE_URL = "https://api.minecraftservices.com/minecraft/profile"
    }
}

/** Accounts are stored locally only. Tokens are never sent to any NexLauncher service. */
class AccountStore(private val paths: LauncherPaths) {

    private val file: Path get() = paths.home.resolve("accounts.json")

    fun list(): List<MicrosoftAccount> {
        if (!file.exists()) return emptyList()
        return runCatching { parseJson(Files.readString(file)).array("accounts").map(MicrosoftAccount::fromJson) }
            .getOrElse { emptyList() }
    }

    fun defaultAccount(): MicrosoftAccount? = list().firstOrNull()

    fun add(account: MicrosoftAccount) {
        val others = list().filterNot { it.uuid == account.uuid }
        write(others + account)
    }

    fun update(account: MicrosoftAccount) = add(account)

    fun remove(uuid: String) = write(list().filterNot { it.uuid == uuid })

    private fun write(accounts: List<MicrosoftAccount>) {
        paths.createAll()
        Files.writeString(file, obj("accounts" to arr(accounts.map { it.toJson() })).encode())
        runCatching {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"))
        }
    }
}
