package com.nexlauncher.pc

import com.nexlauncher.pc.accounts.AccountStore
import com.nexlauncher.pc.accounts.MsaClient
import com.nexlauncher.pc.accounts.MicrosoftAccount
import com.nexlauncher.pc.instances.Instance
import com.nexlauncher.pc.instances.InstanceStore
import com.nexlauncher.pc.cosmetics.Wardrobe
import com.nexlauncher.pc.loaders.FabricLoader
import com.nexlauncher.pc.loaders.ForgeLoader
import com.nexlauncher.pc.modpacks.ModpackService
import com.nexlauncher.pc.mc.Account
import com.nexlauncher.pc.mc.GameLauncher
import com.nexlauncher.pc.mc.InstallOptions
import com.nexlauncher.pc.mc.Installer
import com.nexlauncher.pc.mc.JavaFinder
import com.nexlauncher.pc.mc.LaunchPlanner
import com.nexlauncher.pc.mc.VersionManifest
import com.nexlauncher.pc.installer.ContentHub
import com.nexlauncher.pc.installer.ContentKind
import com.nexlauncher.pc.mods.Modrinth
import com.nexlauncher.pc.perf.Optimizer
import com.nexlauncher.pc.perf.Presets
import com.nexlauncher.pc.settings.SettingsStore
import com.nexlauncher.pc.util.Http
import com.nexlauncher.pc.util.LauncherPaths
import com.nexlauncher.pc.util.Platform
import com.nexlauncher.pc.util.Sizes
import com.nexlauncher.pc.util.VersionInfo
import com.nexlauncher.pc.util.sanitizeInstanceName
import java.nio.file.Files
import java.time.Instant
import kotlin.io.path.exists

/** Tiny argument parser: `--flag`, `--key=value` and `--key value`. */
private class Args(private val raw: List<String>) {
    val positional = ArrayList<String>()
    private val values = LinkedHashMap<String, String>()
    private val flags = HashSet<String>()

    init {
        var index = 0
        while (index < raw.size) {
            val token = raw[index]
            if (token.startsWith("--")) {
                val body = token.removePrefix("--")
                if (body.contains('=')) {
                    val (key, value) = body.split('=', limit = 2)
                    values[key] = value
                } else if (index + 1 < raw.size && !raw[index + 1].startsWith("--") && KEYED.contains(body)) {
                    values[body] = raw[index + 1]
                    index++
                } else {
                    flags += body
                }
            } else {
                positional += token
            }
            index++
        }
    }

    fun flag(name: String): Boolean = flags.contains(name) || values[name] == "true"
    fun value(name: String): String? = values[name]
    fun value(name: String, fallback: String): String = values[name] ?: fallback
    fun int(name: String, fallback: Int): Int = values[name]?.toIntOrNull() ?: fallback

    companion object {
        private val KEYED = setOf(
            "loader", "memory", "preset", "loader-version", "client-id", "limit", "java",
            "width", "height", "concurrency", "query", "mc", "jvm", "account",
            "version", "kind", "name", "out", "visibility", "pack"
        )
    }
}

class Cli(private val paths: LauncherPaths = LauncherPaths.default) {

    private val installer by lazy { Installer(paths) }
    private val instances by lazy { InstanceStore(paths) }
    private val settingsStore by lazy { SettingsStore(paths) }
    private val fabric by lazy { FabricLoader(paths) }
    private val accounts by lazy { AccountStore(paths) }
    private val modrinth by lazy { Modrinth() }
    private val forge by lazy { ForgeLoader(paths) }
    private val wardrobe by lazy { Wardrobe(paths) }
    private val modpacks by lazy { ModpackService(paths, installer, instances) }
    private val hub by lazy { ContentHub(paths, instances, modpacks) }

    fun run(arguments: List<String>): Int {
        val args = Args(arguments)
        val command = args.positional.firstOrNull() ?: "help"
        val rest = args.positional.drop(1)
        return try {
            when (command) {
                "help", "--help", "-h" -> help()
                "version", "--version" -> {
                    println("${VersionInfo.launcherName} ${VersionInfo.version} (${Platform.osName}/${Platform.osArch})")
                    0
                }
                "java" -> java()
                "versions" -> versions(args.int("limit", 15), args.flag("all"))
                "plan" -> plan(rest.firstOrNull(), !args.flag("no-assets"))
                "install" -> install(rest.firstOrNull(), args)
                "instances" -> listInstances()
                "create" -> create(rest.getOrNull(0), rest.getOrNull(1), args)
                "delete" -> deleteInstance(rest.firstOrNull())
                "presets" -> presets()
                "optimize" -> optimize(rest.firstOrNull(), args)
                "launch" -> launch(rest.firstOrNull(), args)
                "mods" -> mods(rest.joinToString(" "), args)
                "settings" -> settings(rest.getOrNull(0), rest.getOrNull(1))
                "auth" -> auth(rest.firstOrNull(), args)
                "forge" -> installLoader(ForgeLoader.Flavour.FORGE, rest, args)
                "neoforge" -> installLoader(ForgeLoader.Flavour.NEOFORGE, rest, args)
                "pack", "modpack" -> pack(rest, args)
                "installer", "library" -> installer(rest, args)
                "cosmetics", "wardrobe" -> cosmetics(rest, args)
                "marketplace", "store" -> marketplace(rest, args)
                "selftest" -> selftest()
                else -> {
                    System.err.println("Unknown command '$command'. Run `help`.")
                    2
                }
            }
        } catch (error: Exception) {
            System.err.println("error: ${error.message}")
            1
        }
    }

    private fun help(): Int {
        println(
            """
            ${VersionInfo.launcherName} ${VersionInfo.version} — Minecraft launcher engine
            Home: ${paths.home}

            Usage: nexlauncher <command> [arguments]

            Minecraft
              versions [--all] [--limit N]     List Mojang releases (or every version)
              plan <version>                   Show the download plan and size
              install <version>                Install a version (+ --loader fabric[:ver])
  forge <mc> [--version V]         Install Forge (vendor installer, headless)
  neoforge <mc> [--version V]      Install NeoForge
  forge/neoforge --list <mc>       List available loader builds
              presets                          List performance presets
              optimize <instance> --preset X   Install performance mods + apply options.txt
              launch <instance> [--dry-run]    Build and run the real Java command

            Instances
              instances                        List instances
              create <name> <version>          Create an instance (--loader fabric|forge|neoforge)
                                   options: --version <loader version> --memory 4096
              delete <name>                    Delete an instance and its game directory

            Library
              mods <query> [--loader fabric] [--mc 1.21.4]
  pack export <instance> --out F   Export an instance as a .mrpack modpack
  pack import <file> [--name N]    Import a .mrpack (Forge/NeoForge/Fabric aware)
  pack info <file>                 Show a modpack's manifest without installing

            Installer (Modrinth; one page on the desktop UI, one command here)
              installer search <kind> <query> [--mc V] [--loader L]
              installer info <kind> <slug>
              installer versions <kind> <slug> [--mc V] [--loader L]
              installer install <instance> <kind> <slug> [--version V] [--no-deps]
              installer installed <instance>
              installer update <instance> [slug]
              installer remove <instance> <slug>
              kind = mod | modpack | resourcepack | shader
              installer worlds <instance>         List worlds in an instance
              installer world-import <instance> <file.zip> [--name N] [--force]
              installer world-download <instance> <url> [--name N] [--force]
              installer world-export <instance> <world> [--out file.zip]
              installer world-rename <instance> <world> <new name>
              installer world-delete <instance> <world> --force
  marketplace [--kind capes] [q]   Browse the free cosmetics catalogue
  cosmetics                        Show the wardrobe (owned + equipped)
  cosmetics install <id>           Install a cosmetic texture locally
  cosmetics equip <id> [--visibility everyone|friends|self] [--slot S]
  cosmetics unequip <slot>
              java                             Detect installed Java runtimes
              settings [key] [value]           Show or change launcher settings

            Accounts
              auth login [--client-id ID]      Microsoft device-code sign-in
              auth status                      Show the signed-in account

            Diagnostics
              selftest                         Live checks against Mojang, Modrinth, Fabric

            Exit codes: 0 success, 1 failure, 2 usage.
            """.trimIndent()
        )
        return 0
    }

    private fun java(): Int {
        val runtimes = JavaFinder.detect(paths)
        if (runtimes.isEmpty()) {
            println("No Java runtime found. Install Java 17 or 21 (Temurin/Adoptium) and run again.")
            return 1
        }
        println("Detected ${runtimes.size} Java runtime(s):")
        runtimes.forEach { println("  ${it.major.toString().padStart(2)}  $it") }
        return 0
    }

    private fun versions(limit: Int, all: Boolean): Int {
        val manifest = VersionManifest.fetch()
        val list = if (all) manifest.versions else manifest.versions.filter { it.type == "release" }
        println("Latest release: ${manifest.latestRelease}   Latest snapshot: ${manifest.latestSnapshot}")
        list.take(limit).forEach { version ->
            println("  ${version.id.padEnd(16)} ${version.type.padEnd(10)} ${version.releaseTime.take(10)}")
        }
        if (list.size > limit) println("  … ${list.size - limit} more (--limit N or --all)")
        return 0
    }

    private fun plan(versionId: String?, includeAssets: Boolean): Int {
        if (versionId == null) {
            System.err.println("usage: plan <minecraft version>")
            return 2
        }
        val meta = installer.meta(versionId)
        val plan = installer.plan(meta, includeAssets)
        println("Plan for ${meta.id} (${meta.type})")
        println("  main class      ${meta.mainClass}")
        println("  libraries       ${plan.libraryCount}")
        println("  native jars     ${plan.nativeCount}")
        println("  asset objects   ${plan.assetCount}")
        println("  files total     ${plan.files.size}")
        println("  download size   ${Sizes.human(plan.totalBytes)}")
        println("  java            ${meta.javaMajorVersion ?: "-"}")
        return 0
    }

    private fun install(versionId: String?, args: Args): Int {
        if (versionId == null) {
            System.err.println("usage: install <minecraft version> [--loader fabric[:version]] [--no-assets]")
            return 2
        }
        val meta = installer.meta(versionId)
        val plan = installer.plan(meta, !args.flag("no-assets"))
        println("Installing ${meta.id}: ${plan.files.size} files, ${Sizes.human(plan.totalBytes)}")
        var lastPercent = -1
        val started = System.nanoTime()
        val librariesOnly = args.flag("libraries-only")
        val options = InstallOptions(
            includeAssets = !args.flag("no-assets") && !librariesOnly,
            includeLibraries = true,
            includeClient = !librariesOnly,
            concurrency = args.int("concurrency", settingsStore.load().downloadConcurrency)
        )
        val report = installer.install(meta, options) { done, total, bytes ->
            val percent = if (total > 0) done * 100 / total else 0
            if (percent != lastPercent && (percent % 5 == 0 || done == total)) {
                lastPercent = percent
                print("\r  ${percent.toString().padStart(3)}%  $done/$total files  ${Sizes.human(bytes)}      ")
                System.out.flush()
            }
        }
        println()
        println("  ${report.summary()}")
        if (report.failures.isNotEmpty()) {
            report.failures.take(8).forEach { println("  ! $it") }
        }
        val seconds = (System.nanoTime() - started) / 1_000_000_000.0
        println("  finished in ${"%.1f".format(seconds)}s")

        val loaderFlag = args.value("loader")
        if (loaderFlag != null) {
            val loaderName = loaderFlag.substringBefore(':')
            val loaderVersion = loaderFlag.substringAfter(':', "").ifBlank { null }
            if (loaderName.equals("fabric", ignoreCase = true)) {
                val result = fabric.install(meta.id, loaderVersion)
                println("  ${fabric.describe(result)}")
            } else {
                println("  Loader '$loaderName' is not implemented in this build (Fabric is).")
            }
        }
        return if (report.failures.isEmpty()) 0 else 1
    }

    private fun listInstances(): Int {
        val instances = instances.list()
        if (instances.isEmpty()) {
            println("No instances yet. Create one: create <name> <version>")
            return 0
        }
        println("${instances.size} instance(s):")
        for (instance in instances) {
            val loader = instance.loader?.let { "$it ${instance.loaderVersion ?: ""}".trim() } ?: "vanilla"
            val last = instance.lastPlayed?.take(16)?.replace('T', ' ') ?: "never"
            println("  ${instance.name.padEnd(18)} ${instance.versionId.padEnd(24)} ${loader.padEnd(18)} ${instance.memoryMb} MB  last: $last")
        }
        return 0
    }

    private fun create(name: String?, versionId: String?, args: Args): Int {
        if (name == null || versionId == null) {
            System.err.println(
                "usage: create <name> <minecraft version> [--loader fabric|forge|neoforge[:version]] [--memory 4096]"
            )
            return 2
        }
        val safeName = sanitizeInstanceName(name)
        var resolvedVersion = versionId
        var loaderName: String? = null
        var loaderVersion: String? = null

        val loaderFlag = args.value("loader")
        if (loaderFlag != null) {
            val requested = loaderFlag.substringBefore(':')
            val requestedVersion = loaderFlag.substringAfter(':', "").ifBlank { null }
                ?: args.value("loader-version")
                ?: args.value("version")
            when {
                requested.equals("fabric", ignoreCase = true) -> {
                    val result = fabric.install(versionId, requestedVersion)
                    resolvedVersion = result.versionId
                    loaderName = "fabric"
                    loaderVersion = result.loaderVersion
                }
                requested.equals("forge", ignoreCase = true) -> {
                    val result = forge.install(ForgeLoader.Flavour.FORGE, versionId, requestedVersion, jvmPath(args))
                    resolvedVersion = result.versionId
                    loaderName = "forge"
                    loaderVersion = result.loaderVersion
                }
                requested.equals("neoforge", ignoreCase = true) -> {
                    val result = forge.install(ForgeLoader.Flavour.NEOFORGE, versionId, requestedVersion, jvmPath(args))
                    resolvedVersion = result.versionId
                    loaderName = "neoforge"
                    loaderVersion = result.loaderVersion
                }
                else -> {
                    System.err.println("Unknown loader '$requested'. Use fabric, forge or neoforge.")
                    return 1
                }
            }
        }

        val instance = Instance(
            name = safeName,
            versionId = resolvedVersion,
            minecraftVersion = versionId,
            loader = loaderName,
            loaderVersion = loaderVersion,
            memoryMb = args.int("memory", settingsStore.load().defaultMemoryMb),
            javaPath = args.value("java"),
            createdAt = Instant.now().toString()
        )
        instances.save(instance)
        println("Created instance '${instance.name}' on ${instance.versionId}")
        return 0
    }

    private fun deleteInstance(name: String?): Int {
        if (name == null) {
            System.err.println("usage: delete <name>")
            return 2
        }
        return if (instances.delete(sanitizeInstanceName(name))) {
            println("Deleted '$name'")
            0
        } else {
            System.err.println("No instance named '$name'")
            1
        }
    }

    private fun presets(): Int {
        println("Performance presets:")
        for (preset in Presets.all) {
            println("  ${preset.id.padEnd(10)} ${preset.label.padEnd(20)} ${preset.memoryMb} MB, render ${preset.renderDistance}, sim ${preset.simulationDistance}")
            println("             ${preset.summary}")
        }
        return 0
    }

    private fun optimize(instanceName: String?, args: Args): Int {
        if (instanceName == null) {
            System.err.println("usage: optimize <instance> --preset potato|low|balanced|high|quality")
            return 2
        }
        val instance = instances.find(sanitizeInstanceName(instanceName))
        if (instance == null) {
            System.err.println("No instance named '$instanceName'")
            return 1
        }
        val preset = Presets.byId(args.value("preset", "balanced"))
            ?: run {
                System.err.println("Unknown preset. Try: ${Presets.all.joinToString(", ") { it.id }}")
                return 2
            }
        val loader = instance.loader ?: run {
            System.err.println("This instance is vanilla: performance mods need Fabric. Create one with --loader fabric.")
            return 1
        }
        val instancePaths = instances.pathsFor(instance.name).createAll()
        val dryRun = args.flag("dry-run")
        val optimizer = Optimizer(modrinth)
        val resolutions = optimizer.resolve(instance.baseVersion, loader)
        println("Performance set for ${instance.baseVersion} ($loader), preset ${preset.label}:")
        for (resolution in resolutions) {
            val status = if (resolution.compatible) "ok      " else "skip    "
            println("  $status ${resolution.candidate.name.padEnd(18)} ${resolution.reason}")
        }
        val report = optimizer.apply(instance, instancePaths, preset, loader, download = !dryRun, minecraftVersion = instance.baseVersion)
        instances.update(instance.name) { it.copy(memoryMb = preset.memoryMb, jvmArgs = preset.jvmArgs) }
        println()
        println("Installed ${report.installed.size} mod(s)${if (dryRun) " (dry run — nothing downloaded)" else ""}:")
        report.installed.forEach { println("  + $it") }
        if (report.skipped.isNotEmpty()) {
            println("Skipped ${report.skipped.size}:")
            report.skipped.forEach { (mod, reason) -> println("  - $mod: $reason") }
        }
        println("Applied ${preset.label} settings to ${instancePaths.gameDir.resolve("options.txt")}")
        return 0
    }

    private fun launch(instanceName: String?, args: Args): Int {
        if (instanceName == null) {
            System.err.println("usage: launch <instance> [--dry-run] [--account UUID]")
            return 2
        }
        val instance = instances.find(sanitizeInstanceName(instanceName))
        if (instance == null) {
            System.err.println("No instance named '$instanceName'")
            return 1
        }
        val meta = installer.localMeta(instance.versionId)
            ?: run {
                System.err.println("Version ${instance.versionId} is not installed. Run: install ${instance.versionId}")
                return 1
            }

        val settings = settingsStore.load()
        val runtimes = JavaFinder.detect(paths)
        val selected = instance.javaPath?.let { path -> runtimes.firstOrNull { it.executable.toString() == path } }
            ?: settings.javaPath?.let { path -> runtimes.firstOrNull { it.executable.toString() == path } }
            ?: JavaFinder.pick(runtimes, meta.javaMajorVersion)
            ?: run {
                System.err.println("No Java runtime found. Install Java ${meta.javaMajorVersion ?: 17} (Temurin) and retry.")
                return 1
            }

        val stored = accounts.list().let { list ->
            args.value("account")?.let { uuid -> list.firstOrNull { it.uuid == uuid } } ?: list.firstOrNull()
        }
        val account = stored?.let { Account(it.name, it.uuid, it.minecraftAccessToken, "msa", it.xuid) }
            ?: Account.offline
        if (stored == null) println("Signing in offline as '${account.name}'. Run `auth login` for online play.")

        val instancePaths = instances.pathsFor(instance.name).createAll()
        val planner = LaunchPlanner(paths)
        val command = planner.build(meta, instance, instancePaths, selected.executable, account)
        command.warnings.forEach { println("warning: $it") }

        if (args.flag("dry-run")) {
            println(command.redacted())
            return 0
        }

        println("Launching ${instance.name} (${instance.versionId}) with Java ${selected.major}…")
        instances.touch(instance.name)
        val result = GameLauncher(paths).launch(instance.name, command) { line ->
            if (line.contains("Setting user") || line.contains("Backend library") || line.contains("OpenAL")) {
                println("  $line")
            }
        }
        println("Exited with code ${result.exitCode} after ${"%.1f".format(result.seconds)}s")
        println("Log: ${result.logFile}")
        if (result.crashReport != null) {
            println("Crash report: ${result.crashReport}")
            result.crashLines.take(6).forEach { println("  $it") }
        }
        return if (result.exitCode == 0) 0 else 1
    }

    private fun mods(query: String, args: Args): Int {
        if (query.isBlank()) {
            System.err.println("usage: mods <query> [--loader fabric] [--mc 1.21.4]")
            return 2
        }
        val hits = modrinth.search(query, loader = args.value("loader"), gameVersion = args.value("mc"), limit = args.int("limit", 8))
        if (hits.isEmpty()) {
            println("No results.")
            return 0
        }
        for (hit in hits) {
            println("  ${hit.title}  (${hit.slug})")
            println("    ${hit.description.take(110)}")
            println("    ${hit.downloads} downloads · ${hit.categories.take(4).joinToString(", ")}")
        }
        return 0
    }

    private fun settings(key: String?, value: String?): Int {
        if (key != null && value != null) {
            val updated = settingsStore.set(key, value)
            println("$key = ${valueFor(updated, key)}")
            return 0
        }
        val current = settingsStore.load()
        println("Launcher settings (${paths.configFile}):")
        println("  memory              ${current.defaultMemoryMb} MB")
        println("  javaPath            ${current.javaPath ?: "(auto)"}")
        println("  downloadConcurrency ${current.downloadConcurrency}")
        println("  language            ${current.language}")
        println("  theme               ${current.theme}")
        println("  checkForUpdates     ${current.checkForUpdates}")
        println("  notifications       ${current.notifications}")
        println("  backgroundDownloads ${current.backgroundDownloads}")
        println("Change one with: settings memory 8192")
        return 0
    }

    private fun valueFor(settings: com.nexlauncher.pc.settings.LauncherSettings, key: String): String =
        when (key.lowercase()) {
            "memory", "defaultmemory", "defaultmemorymb" -> settings.defaultMemoryMb.toString()
            "java", "javapath" -> settings.javaPath ?: "(auto)"
            "concurrency", "downloads" -> settings.downloadConcurrency.toString()
            "language", "lang" -> settings.language
            "theme" -> settings.theme
            else -> "(saved)"
        }

    private fun auth(action: String?, args: Args): Int {
        when (action) {
            "status", null -> {
                val list = accounts.list()
                if (list.isEmpty()) {
                    println("No Microsoft account signed in.")
                    println("Sign in with: auth login --client-id <azure app id>  (or set NEX_MSA_CLIENT_ID)")
                    return 0
                }
                list.forEach { account ->
                    val state = if (account.expired) "session expired — run auth login again" else "session valid"
                    println("  ${account.name}  ${account.uuid}  $state")
                }
                return 0
            }
            "logout" -> {
                accounts.list().forEach { accounts.remove(it.uuid) }
                println("Signed out of all accounts on this PC.")
                return 0
            }
            "login" -> {
                val clientId = args.value("client-id")
                    ?: System.getenv("NEX_MSA_CLIENT_ID")
                    ?: run {
                        System.err.println(
                            "Microsoft sign-in needs an Azure app (client) id.\n" +
                                "Register a public client app in the Azure portal (consumers tenant),\n" +
                                "then run: auth login --client-id <id>   (or set NEX_MSA_CLIENT_ID)."
                        )
                        return 1
                    }
                val client = MsaClient(clientId)
                val device = client.requestDeviceCode()
                println(device.message)
                println("Open ${device.verificationUri} and enter code: ${device.userCode}")
                val tokens = client.waitForTokens(device) { print(".") }
                println()
                val account = client.signIn(tokens)
                accounts.add(account)
                println("Signed in as ${account.name} (${account.uuid})")
                return 0
            }
            else -> {
                System.err.println("usage: auth login|status|logout")
                return 2
            }
        }
    }

    /** Live checks. This is what `selftest` proves, not a mock. */
    private fun selftest(): Int {
        var failures = 0
        fun check(name: String, block: () -> String) {
            try {
                val detail = block()
                println("  PASS  $name — $detail")
            } catch (error: Exception) {
                failures++
                println("  FAIL  $name — ${error.message}")
            }
        }

        println("NexLauncher PC selftest")
        println("  home: ${paths.home}")
        check("Mojang manifest") {
            val manifest = VersionManifest.fetch()
            "latest release ${manifest.latestRelease}, ${manifest.versions.size} versions"
        }
        check("Version metadata") {
            val meta = installer.meta(VersionManifest.fetch().latestRelease)
            "${meta.id}: ${meta.libraries.size} libraries, main class ${meta.mainClass}"
        }
        check("Download plan") {
            val meta = installer.meta(VersionManifest.fetch().latestRelease)
            val plan = installer.plan(meta, includeAssets = false)
            "${plan.files.size} files, ${Sizes.human(plan.totalBytes)}"
        }
        check("Mojang CDN reachable") {
            val meta = installer.meta(VersionManifest.fetch().latestRelease)
            val client = meta.client ?: error("no client download")
            val length = Http.head(client.url)
            if (length <= 0) error("no content-length") else Sizes.human(length)
        }
        check("Fabric meta") {
            val loaders = fabric.loaderVersions(VersionManifest.fetch().latestRelease)
            if (loaders.isEmpty()) error("no loaders returned")
            "${loaders.size} loaders, newest stable ${loaders.firstOrNull { it.second }?.first ?: loaders.first().first}"
        }
        check("Modrinth API") {
            val hits = modrinth.search("sodium", loader = "fabric", limit = 3)
            if (hits.isEmpty()) error("no results")
            hits.first().title
        }
        check("Performance catalogue") {
            val resolutions = Optimizer(modrinth).resolve("1.21.4", "fabric")
            val ok = resolutions.count { it.compatible }
            "$ok/${resolutions.size} mods have a Fabric 1.21.4 build"
        }
        check("Launcher settings round-trip") {
            val store = SettingsStore(paths)
            val before = store.load()
            store.save(before)
            "wrote ${paths.configFile.fileName}"
        }
        check("Java detection") {
            val runtimes = JavaFinder.detect(paths)
            if (runtimes.isEmpty()) error("no Java found on this machine")
            runtimes.joinToString(", ") { "Java ${it.major}" }
        }

        println()
        if (failures == 0) {
            println("All checks passed.")
            return 0
        }
        println("$failures check(s) failed.")
        return 1
    }

    // ------------------------------------------------------------------ loaders

    private fun jvmPath(args: Args): java.nio.file.Path {
        val explicit = args.value("java") ?: settingsStore.load().javaPath
        if (explicit != null && explicit.isNotBlank()) return java.nio.file.Path.of(explicit)
        val home = System.getProperty("java.home") ?: throw IllegalStateException("No Java runtime found; pass --java")
        val exe = if (Platform.osName.equals("Windows", ignoreCase = true)) "java.exe" else "java"
        return java.nio.file.Path.of(home, "bin", exe)
    }

    private fun installLoader(flavour: ForgeLoader.Flavour, rest: List<String>, args: Args): Int {
        val target = rest.firstOrNull()
        if (target == null) {
            System.err.println(
                "usage: ${flavour.label.lowercase()} <minecraft version> [--version <loader>] [--java path]\n" +
                    "       ${flavour.label.lowercase()} --list <minecraft version>"
            )
            return 2
        }
        val listOnly = args.flag("list")
        if (listOnly) {
            val versions = forge.versions(flavour, target)
            if (versions.isEmpty()) {
                println("${flavour.label} has no build for Minecraft $target")
                return 1
            }
            println("${flavour.label} for Minecraft $target (${versions.size} builds):")
            versions.take(12).forEach { println("  $it") }
            return 0
        }
        println("Installing ${flavour.label} for Minecraft $target…")
        val result = forge.install(flavour, target, args.value("version"), jvmPath(args))
        println("  " + forge.describe(result))
        println("  version id: ${result.versionId}")
        println("  create an instance with: create <name> ${result.minecraftVersion} --loader ${flavour.label.lowercase()} --version ${result.loaderVersion}")
        return 0
    }

    // ------------------------------------------------------------------ modpacks

    private fun pack(rest: List<String>, args: Args): Int {
        val action = rest.firstOrNull()
        return when (action) {
            "info" -> {
                val file = rest.getOrNull(1) ?: return usage("pack info <file.mrpack>")
                val manifest = modpacks.readManifest(java.nio.file.Path.of(file))
                println("${manifest.name} ${manifest.versionId}".trim())
                if (manifest.summary.isNotBlank()) println("  ${manifest.summary}")
                println("  Minecraft ${manifest.minecraft}")
                manifest.fabricLoader?.let { println("  Fabric $it") }
                manifest.forge?.let { println("  Forge $it") }
                manifest.neoforge?.let { println("  NeoForge $it") }
                println("  ${manifest.files.size} files")
                0
            }
            "import" -> {
                val file = rest.getOrNull(1) ?: return usage("pack import <file.mrpack> [--name <instance>]")
                val path = java.nio.file.Path.of(file)
                if (!path.exists()) {
                    System.err.println("No such pack: $file")
                    return 1
                }
                val name = args.value("name")
                    ?: path.fileName.toString().removeSuffix(".mrpack").replace(Regex("[^A-Za-z0-9 _-]"), "").trim()
                println("Importing ${path.fileName} as instance '$name'")
                val result = modpacks.importPack(path, name, onStep = { step ->
                    if (step.total > 0) {
                        print("\r  ${step.message}".padEnd(60))
                        System.out.flush()
                    }
                }, java = runCatching { jvmPath(args) }.getOrNull())
                println()
                println("  instance: ${result.instance.name} (${result.instance.versionId})")
                println("  files: ${result.files}, ${Sizes.human(result.bytes)}, overrides: ${result.overrides}")
                if (result.skipped.isNotEmpty()) {
                    println("  skipped ${result.skipped.size}:")
                    result.skipped.take(8).forEach { println("   - $it") }
                }
                0
            }
            "export" -> {
                val name = rest.getOrNull(1) ?: return usage("pack export <instance> [--out file.mrpack]")
                val out = java.nio.file.Path.of(args.value("out") ?: ("${sanitizeInstanceName(name)}.mrpack"))
                val file = modpacks.exportPack(name, out)
                println("Exported $name to $file (${Sizes.human(java.nio.file.Files.size(file))})")
                0
            }
            else -> usage("pack <info|import|export> …")
        }
    }

    // ------------------------------------------------------------------ installer

    private fun installer(rest: List<String>, args: Args): Int {
        val action = rest.firstOrNull()
        val printer = installProgressPrinter()
        return when (action) {
            "search" -> {
                val kind = ContentKind.parse(rest.getOrNull(1) ?: "")
                    ?: return usage("installer search <mod|modpack|resourcepack|shader> <query>")
                val query = rest.drop(2).joinToString(" ")
                if (kind == ContentKind.WORLD) {
                    System.err.println(ContentHub.WORLDS_MESSAGE)
                    return 1
                }
                val hits = hub.search(
                    kind = kind,
                    query = query,
                    loader = args.value("loader"),
                    gameVersion = args.value("mc"),
                    limit = args.int("limit", 12)
                )
                if (hits.isEmpty()) {
                    println("No results for '$query'.")
                    return 0
                }
                hits.forEach { hit ->
                    println("  ${hit.title}  (${hit.slug})")
                    println("    ${hit.description.take(110)}")
                    println(
                        "    ${Sizes.count(hit.downloads)} downloads" +
                            if (hit.author.isNotBlank()) " · by ${hit.author}" else "" +
                            if (hit.gameVersions.isNotEmpty()) " · ${hit.gameVersions.take(3).joinToString(", ")}" else ""
                    )
                }
                0
            }
            "info" -> {
                val kind = ContentKind.parse(rest.getOrNull(1) ?: "")
                    ?: return usage("installer info <kind> <slug>")
                val slug = rest.getOrNull(2) ?: return usage("installer info <kind> <slug>")
                val project = hub.project(kind, slug)
                println("${project.title} (${project.slug})")
                println("  ${project.description}")
                if (project.author.isNotBlank()) println("  by ${project.author}")
                println("  ${Sizes.count(project.downloads)} downloads · updated ${project.updated}")
                if (project.gameVersions.isNotEmpty()) println("  Minecraft: ${project.gameVersions.take(8).joinToString(", ")}")
                if (project.loaders.isNotEmpty()) println("  Loaders: ${project.loaders.joinToString(", ")}")
                if (project.license.isNotBlank()) println("  License: ${project.license}")
                if (project.gallery.isNotEmpty()) println("  Screenshots: ${project.gallery.size}")
                0
            }
            "versions" -> {
                val kind = ContentKind.parse(rest.getOrNull(1) ?: "")
                    ?: return usage("installer versions <kind> <slug> [--mc 1.20.1] [--loader fabric]")
                val slug = rest.getOrNull(2) ?: return usage("installer versions <kind> <slug>")
                val list = hub.versions(kind, slug, args.value("loader"), args.value("mc"))
                if (list.isEmpty()) {
                    println("No versions match those filters.")
                    return 1
                }
                list.take(args.int("limit", 10)).forEach { version ->
                    println(
                        "  ${version.versionNumber.padEnd(18)} ${version.versionType.padEnd(8)} " +
                            "${version.gameVersions.take(3).joinToString(",")} ${version.loaders.joinToString(",")}"
                    )
                }
                0
            }
            "install" -> {
                val instance = rest.getOrNull(1) ?: return usage("installer install <instance> <kind> <slug> [--version V] [--no-deps]")
                val kind = ContentKind.parse(rest.getOrNull(2) ?: "")
                    ?: return usage("installer install <instance> <mod|modpack|resourcepack|shader> <slug>")
                val slug = rest.getOrNull(3) ?: return usage("installer install <instance> <kind> <slug>")
                if (kind == ContentKind.WORLD) {
                    System.err.println("Use: installer world-import <instance> <file.zip> or installer world-download <instance> <url>")
                    return 2
                }
                val report = hub.install(
                    instanceName = sanitizeInstanceName(instance),
                    kind = kind,
                    slug = slug,
                    versionId = args.value("version"),
                    includeDependencies = !args.flag("no-deps"),
                    onProgress = printer
                )
                System.out.flush()
                println()
                if (kind == ContentKind.MODPACK) {
                    println("Installed modpack '${report.title}' as a separate instance: ${report.instance}")
                    report.skipped.take(6).forEach { println("  skipped: $it") }
                    return if (report.instance != null) 0 else 1
                }
                report.files.forEach { println("  installed $it") }
                report.skipped.forEach { println("  skipped $it") }
                if (report.dependencies > 0) println("  plus ${report.dependencies} required dependencies")
                println("${report.title} is ready in $instance")
                0
            }
            "installed" -> {
                val instance = rest.getOrNull(1) ?: return usage("installer installed <instance>")
                val name = sanitizeInstanceName(instance)
                val items = hub.installed(name)
                if (items.isEmpty()) {
                    println("Nothing installed through the installer in $name.")
                } else {
                    println("${items.size} installed item(s) in $name:")
                    items.forEach { item ->
                        println("  ${item.kind.label.padEnd(14)} ${item.title.padEnd(28)} ${item.versionNumber.padEnd(14)} ${item.relativePath}")
                    }
                }
                ContentKind.entries.filter { it != ContentKind.MODPACK && it != ContentKind.WORLD }.forEach { kind ->
                    val untracked = hub.untrackedFiles(name, kind)
                    if (untracked.isNotEmpty()) println("  imported by hand (${kind.folder}): ${untracked.joinToString(", ")}")
                }
                val worlds = hub.worlds(name)
                if (worlds.isNotEmpty()) println("  worlds: ${worlds.joinToString(", ") { it.name }}")
                0
            }
            "update" -> {
                val instance = rest.getOrNull(1) ?: return usage("installer update <instance> [slug]")
                val messages = hub.update(sanitizeInstanceName(instance), rest.getOrNull(2), onProgress = printer)
                System.out.flush()
                println()
                messages.forEach { println("  $it") }
                0
            }
            "remove" -> {
                val instance = rest.getOrNull(1) ?: return usage("installer remove <instance> <slug>")
                val slug = rest.getOrNull(2) ?: return usage("installer remove <instance> <slug>")
                println("Removed ${hub.remove(sanitizeInstanceName(instance), slug)} from $instance")
                0
            }
            "worlds" -> {
                val instance = rest.getOrNull(1) ?: return usage("installer worlds <instance>")
                val worlds = hub.worlds(sanitizeInstanceName(instance))
                if (worlds.isEmpty()) {
                    println("No worlds in $instance yet.")
                } else {
                    worlds.forEach { world ->
                        println("  ${world.name.padEnd(34)} ${Sizes.human(world.size)}")
                    }
                }
                0
            }
            "world-import" -> {
                val instance = rest.getOrNull(1) ?: return usage("installer world-import <instance> <file.zip> [--name N] [--force]")
                val file = rest.getOrNull(2) ?: return usage("installer world-import <instance> <file.zip>")
                val world = hub.importWorld(
                    sanitizeInstanceName(instance),
                    java.nio.file.Path.of(file),
                    args.value("name"),
                    args.flag("force")
                )
                println("Imported world '${world.name}' (${Sizes.human(world.size)}) into $instance")
                0
            }
            "world-download" -> {
                val instance = rest.getOrNull(1) ?: return usage("installer world-download <instance> <url> [--name N] [--force]")
                val url = rest.getOrNull(2) ?: return usage("installer world-download <instance> <url>")
                val world = hub.downloadWorld(
                    sanitizeInstanceName(instance),
                    url,
                    args.value("name"),
                    args.flag("force")
                )
                println("Installed world '${world.name}' (${Sizes.human(world.size)}) into $instance")
                0
            }
            "world-export" -> {
                val instance = rest.getOrNull(1) ?: return usage("installer world-export <instance> <world> [--out file.zip]")
                val world = rest.getOrNull(2) ?: return usage("installer world-export <instance> <world>")
                val out = java.nio.file.Path.of(args.value("out") ?: "$world.zip")
                val file = hub.exportWorld(sanitizeInstanceName(instance), world, out)
                println("Exported $world to $file (${Sizes.human(java.nio.file.Files.size(file))})")
                0
            }
            "world-rename" -> {
                val instance = rest.getOrNull(1) ?: return usage("installer world-rename <instance> <world> <new name>")
                val world = rest.getOrNull(2) ?: return usage("installer world-rename <instance> <world> <new name>")
                val newName = rest.drop(3).joinToString(" ").ifBlank { return usage("installer world-rename <instance> <world> <new name>") }
                val renamed = hub.renameWorld(sanitizeInstanceName(instance), world, newName)
                println("Renamed to '${renamed.name}'")
                0
            }
            "world-delete" -> {
                val instance = rest.getOrNull(1) ?: return usage("installer world-delete <instance> <world>")
                val world = rest.getOrNull(2) ?: return usage("installer world-delete <instance> <world>")
                if (!args.flag("force")) {
                    System.err.println("This deletes the world folder. Add --force to confirm.")
                    return 2
                }
                val removed = hub.deleteWorld(sanitizeInstanceName(instance), world)
                println(if (removed) "Deleted world '$world'" else "Could not delete '$world'")
                if (removed) 0 else 1
            }
            else -> usage(
                "installer <search|info|versions|install|installed|update|remove|worlds|world-import|world-export|world-rename|world-delete|world-download> …"
            )
        }
    }

    /** Prints at most one line per 10% so a big pack does not flood the console. */
    private fun installProgressPrinter(): (String, Long, Long) -> Unit {
        var lastPercent = -1
        var lastLabel = ""
        return { label, done, total ->
            val percent = if (total > 0) (done * 100 / total).toInt() else -1
            if (label != lastLabel || percent != lastPercent || done == total) {
                lastLabel = label
                lastPercent = percent
                val detail = if (total > 0) " $percent% ${Sizes.human(done)}/${Sizes.human(total)}" else " ${Sizes.human(done)}"
                print("\r  " + (label.take(52) + detail).padEnd(78))
                System.out.flush()
            }
        }
    }

    // ------------------------------------------------------------------ cosmetics

    private fun cosmetics(rest: List<String>, args: Args): Int {
        val action = rest.firstOrNull()
        return when (action) {
            null, "list", "wardrobe" -> {
                val state = wardrobe.state()
                println("Wardrobe — ${state.owned.size} owned, ${state.equipped.size} equipped")
                Wardrobe.Kind.entries.forEach { kind ->
                    val equippedId = state.equipped[kind.slot]
                    val item = equippedId?.let { wardrobe.item(it) }
                    val owned = wardrobe.search(kind).count { state.owned.contains(it.id) }
                    val label = item?.name ?: "—"
                    println("  ${kind.label.padEnd(9)} equipped: ${label.padEnd(18)} owned: $owned/${wardrobe.search(kind).size}")
                }
                println()
                println("Free items: `marketplace` · install: `cosmetics install <id>` · equip: `cosmetics equip <id>`")
                0
            }
            "install" -> {
                val id = rest.getOrNull(1) ?: return usage("cosmetics install <id>")
                val result = wardrobe.install(id)
                println("Installed ${result.item.name} → ${result.file} (${result.bytes} bytes)")
                0
            }
            "equip" -> {
                val id = rest.getOrNull(1) ?: return usage("cosmetics equip <id> [--visibility friends|everyone|self|hidden]")
                val state = wardrobe.equip(id, args.value("visibility", "friends"))
                val item = wardrobe.item(id)!!
                println("Equipped ${item.name} in the ${item.kind.slot} slot (visible to: ${state.visibility[item.kind.slot]})")
                0
            }
            "unequip" -> {
                val kind = rest.getOrNull(1)?.let { Wardrobe.Kind.parse(it) }
                    ?: return usage("cosmetics unequip <capes|wings|hats|auras|emotes|skins>")
                wardrobe.unequip(kind)
                println("Unequipped ${kind.label.lowercase()}")
                0
            }
            "export" -> {
                val id = rest.getOrNull(1) ?: return usage("cosmetics export <id> --out file.png")
                val out = args.value("out") ?: return usage("cosmetics export <id> --out file.png")
                val file = wardrobe.export(id, java.nio.file.Path.of(out))
                println("Wrote $file")
                0
            }
            else -> usage("cosmetics [list|install|equip|unequip|export] …")
        }
    }

    private fun marketplace(rest: List<String>, args: Args): Int {
        val query = rest.filterNot { it.startsWith("--") }.joinToString(" ")
        val kind = args.value("kind")?.let { Wardrobe.Kind.parse(it) }
        val state = wardrobe.state()
        val items = wardrobe.search(kind, query)
        if (items.isEmpty()) {
            println("Nothing matches '$query'. Try `marketplace --kind capes` or no filter.")
            return 0
        }
        println("Marketplace — ${items.size} free items" + if (query.isNotBlank()) " matching '$query'" else "")
        items.forEach { item ->
            val owned = if (state.owned.contains(item.id)) "owned" else "free "
            println("  [${owned}] ${item.id.padEnd(15)} ${item.name.padEnd(18)} ${item.kind.label}")
        }
        println()
        println("Install one with `cosmetics install <id>`. Everything here is generated by NexLauncher (CC0).")
        return 0
    }

    private fun usage(text: String): Int {
        System.err.println("usage: $text")
        return 2
    }
}


fun touchInstances(store: InstanceStore): List<Instance> = store.list()

fun summarize(account: MicrosoftAccount?): String =
    account?.let { "${it.name} (${it.uuid.take(8)}…)" } ?: "offline"

fun fileExists(path: java.nio.file.Path): Boolean = path.exists() && Files.isReadable(path)
