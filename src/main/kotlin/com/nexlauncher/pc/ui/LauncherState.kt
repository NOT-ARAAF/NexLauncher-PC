package com.nexlauncher.pc.ui

import com.nexlauncher.pc.accounts.AccountStore
import com.nexlauncher.pc.accounts.DeviceCode
import com.nexlauncher.pc.accounts.MicrosoftAccount
import com.nexlauncher.pc.accounts.MsaClient
import com.nexlauncher.pc.cosmetics.Wardrobe
import com.nexlauncher.pc.installer.ContentHub
import com.nexlauncher.pc.installer.ContentKind
import com.nexlauncher.pc.instances.Instance
import com.nexlauncher.pc.instances.InstanceStore
import com.nexlauncher.pc.loaders.FabricInstallResult
import com.nexlauncher.pc.loaders.FabricLoader
import com.nexlauncher.pc.loaders.ForgeLoader
import com.nexlauncher.pc.mc.Account
import com.nexlauncher.pc.mc.GameLauncher
import com.nexlauncher.pc.mc.InstallOptions
import com.nexlauncher.pc.mc.InstallReport
import com.nexlauncher.pc.mc.Installer
import com.nexlauncher.pc.mc.JavaFinder
import com.nexlauncher.pc.mc.JavaRuntime
import com.nexlauncher.pc.mc.LaunchPlanner
import com.nexlauncher.pc.mc.LaunchResult
import com.nexlauncher.pc.modpacks.ModpackService
import com.nexlauncher.pc.mods.Modrinth
import com.nexlauncher.pc.perf.OptimizationReport
import com.nexlauncher.pc.perf.Optimizer
import com.nexlauncher.pc.perf.Presets
import com.nexlauncher.pc.settings.LauncherSettings
import com.nexlauncher.pc.settings.SettingsStore
import com.nexlauncher.pc.util.LauncherPaths
import com.nexlauncher.pc.util.sanitizeInstanceName
import java.awt.Desktop
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import javax.swing.SwingUtilities

/**
 * Everything the window needs: the engine services, the selected instance and the
 * listeners that redraw a screen when something changed. Screens stay thin; all slow
 * work goes through [background], so the window never freezes during a download.
 */
class LauncherState(val paths: LauncherPaths = LauncherPaths.default) {

    val installer = Installer(paths)
    val instances = InstanceStore(paths)
    val settingsStore = SettingsStore(paths)
    val accounts = AccountStore(paths)
    val fabric = FabricLoader(paths)
    private val forge = ForgeLoader(paths)
    val wardrobe = Wardrobe(paths)
    val downloads = DownloadCenter()
    val modrinth = Modrinth()
    private val modpacks = ModpackService(paths, installer, instances)
    val hub = ContentHub(paths, instances, modpacks)
    private val optimizer = Optimizer(modrinth)

    val launchLog = CopyOnWriteArrayList<String>()

    var selectedInstance: String? = null
        private set

    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun onChange(listener: () -> Unit) {
        listeners += listener
    }

    fun fireChanged() {
        SwingUtilities.invokeLater { listeners.forEach { runCatching { it() } } }
    }

    fun settings(): LauncherSettings = settingsStore.load()

    fun instanceList(): List<Instance> = runCatching { instances.list() }.getOrElse { emptyList() }

    fun javaRuntimes(): List<JavaRuntime> = runCatching { JavaFinder.detect(paths) }.getOrElse { emptyList() }

    fun account(): MicrosoftAccount? = runCatching { accounts.defaultAccount() }.getOrNull()

    fun currentInstance(): Instance? {
        val all = instanceList()
        return all.firstOrNull { it.name == selectedInstance } ?: all.firstOrNull()
    }

    fun select(name: String?) {
        selectedInstance = name
        fireChanged()
    }

    fun log(line: String) {
        launchLog += line
        while (launchLog.size > 500) launchLog.removeAt(0)
    }

    fun clearLog() = launchLog.clear()

    // ------------------------------------------------------------------ install

    class InstallOutcome(
        val versionId: String,
        val minecraftVersion: String,
        val loader: String?,
        val loaderVersion: String?,
        val report: InstallReport
    ) {
        fun describe(): String = buildString {
            append("Minecraft $minecraftVersion")
            if (loader != null) append(" + $loader $loaderVersion")
            append(" — ${report.summary()}")
            if (report.failures.isNotEmpty()) append(" (${report.failures.size} file(s) failed)")
        }
    }

    /** Downloads a version, merges the Fabric loader when asked, and returns the ids. */
    fun installVersion(
        versionId: String,
        loader: String?,
        onStage: (String) -> Unit,
        onProgress: (done: Int, total: Int) -> Unit
    ): InstallOutcome {
        onStage("Reading metadata for $versionId")
        val meta = installer.meta(versionId)
        onStage("Downloading Minecraft $versionId")
        val report = installer.install(
            meta,
            InstallOptions(concurrency = settings().downloadConcurrency)
        ) { done, total, _ -> onProgress(done, total) }

        var mergedVersion = meta.id
        var loaderName: String? = null
        var loaderVersion: String? = null
        when (loader) {
            "fabric" -> {
                onStage("Merging the Fabric loader")
                val result: FabricInstallResult = fabric.install(meta.id, null)
                mergedVersion = result.versionId
                loaderName = "fabric"
                loaderVersion = result.loaderVersion
                onStage(fabric.describe(result))
            }
            "forge", "neoforge" -> {
                val flavour = if (loader == "neoforge") ForgeLoader.Flavour.NEOFORGE else ForgeLoader.Flavour.FORGE
                onStage("Running the ${flavour.label} installer")
                val runtimes = JavaFinder.detect(paths)
                val java = JavaFinder.pick(runtimes, meta.javaMajorVersion)?.executable
                    ?: Path.of(System.getProperty("java.home"), "bin", if (com.nexlauncher.pc.util.Platform.isWindows) "java.exe" else "java")
                val result = forge.install(flavour, meta.id, null, java)
                mergedVersion = result.versionId
                loaderName = flavour.label.lowercase()
                loaderVersion = result.loaderVersion
                onStage(forge.describe(result))
            }
        }
        return InstallOutcome(mergedVersion, meta.id, loaderName, loaderVersion, report)
    }

    fun createInstance(
        name: String,
        outcome: InstallOutcome,
        memoryMb: Int = settings().defaultMemoryMb
    ): Instance {
        val safe = sanitizeInstanceName(name)
        val existing = instances.find(safe)
        if (existing != null) throw IllegalStateException("An instance named '${existing.name}' already exists")
        val instance = Instance(
            name = safe,
            versionId = outcome.versionId,
            minecraftVersion = outcome.minecraftVersion,
            loader = outcome.loader,
            loaderVersion = outcome.loaderVersion,
            memoryMb = memoryMb,
            javaPath = settings().javaPath
        )
        instances.save(instance)
        select(instance.name)
        fireChanged()
        return instance
    }

    fun suggestInstanceName(versionId: String): String {
        val wanted = sanitizeInstanceName(versionId)
        if (instances.find(wanted) == null) return wanted
        var index = 2
        while (instances.find("$wanted-$index") != null) index++
        return "$wanted-$index"
    }

    fun repair(instance: Instance): List<String> {
        val meta = installer.localMeta(instance.versionId)
            ?: throw IllegalStateException("${instance.versionId} is not installed")
        return installer.verify(meta)
    }

    fun deleteInstance(name: String) {
        instances.delete(name)
        if (selectedInstance == name) selectedInstance = instanceList().firstOrNull()?.name
        fireChanged()
    }

    fun updateInstance(instance: Instance): Instance {
        val saved = instances.save(instance)
        fireChanged()
        return saved
    }

    // ---------------------------------------------------------------------- play

    fun play(instance: Instance, onLine: (String) -> Unit, onDone: (LaunchResult) -> Unit): LaunchResult {
        val meta = installer.localMeta(instance.versionId)
            ?: throw IllegalStateException(
                "Version ${instance.versionId} is not installed yet. Install it from the Versions screen first."
            )
        val settings = settings()
        val runtimes = JavaFinder.detect(paths)
        val selected = instance.javaPath?.let { path -> runtimes.firstOrNull { it.executable.toString() == path } }
            ?: settings.javaPath?.let { path -> runtimes.firstOrNull { it.executable.toString() == path } }
            ?: JavaFinder.pick(runtimes, meta.javaMajorVersion)
            ?: throw IllegalStateException(
                "No Java runtime found. Install Java ${meta.javaMajorVersion ?: 17} (Temurin) and start NexLauncher again."
            )

        val stored = account()
        val account = stored?.let { Account(it.name, it.uuid, it.minecraftAccessToken, "msa", it.xuid) }
            ?: Account.offline

        val instancePaths = instances.pathsFor(instance.name).createAll()
        val command = LaunchPlanner(paths).build(meta, instance, instancePaths, selected.executable, account)
        command.warnings.forEach { onLine("warning: $it") }
        instances.touch(instance.name)
        val result = GameLauncher(paths).launch(instance.name, command) { line ->
            log(line)
            onLine(line)
        }
        onDone(result)
        fireChanged()
        return result
    }

    // ------------------------------------------------------------------- optimize

    fun optimize(instance: Instance, presetId: String, onStage: (String) -> Unit): OptimizationReport {
        val preset = Presets.byId(presetId) ?: throw IllegalArgumentException("Unknown preset '$presetId'")
        val loader = instance.loader ?: "vanilla"
        onStage("Resolving performance mods for ${instance.baseVersion} ($loader)")
        val report = optimizer.apply(
            instance,
            instances.pathsFor(instance.name).createAll(),
            preset,
            loader,
            download = true,
            minecraftVersion = instance.baseVersion
        )
        instances.update(instance.name) { it.copy(memoryMb = preset.memoryMb, jvmArgs = preset.jvmArgs) }
        fireChanged()
        return report
    }

    // -------------------------------------------------------------------- content

    /** Installs Modrinth content into one instance and records the download for the Downloads screen. */
    fun installContent(
        instance: Instance,
        kind: ContentKind,
        slug: String,
        title: String,
        onStage: (String) -> Unit = {}
    ): ContentHub.InstallReport {
        val task = downloads.begin("${kind.label}: $title")
        return runCatching {
            hub.install(instance.name, kind, slug, includeDependencies = true) { file, done, total ->
                downloads.progress(task, file, done, total)
                onStage(file)
            }
        }.onSuccess { report ->
            downloads.finish(
                task,
                "${report.files.size} file(s)" + if (report.dependencies > 0) ", ${report.dependencies} dependenc${if (report.dependencies == 1) "y" else "ies"}" else ""
            )
            fireChanged()
        }.onFailure { error ->
            downloads.fail(task, error.message ?: "install failed")
        }.getOrThrow()
    }

    /** Updates every launcher-installed project in an instance, or one project when [slug] is set. */
    fun updateContent(instance: Instance, slug: String? = null): List<String> {
        val task = downloads.begin("Update ${instance.name}${slug?.let { ": $it" } ?: ""}")
        return runCatching {
            hub.update(instance.name, slug) { file, done, total -> downloads.progress(task, file, done, total) }
        }.onSuccess { messages ->
            downloads.finish(task, "${messages.count { it.contains(" -> ") }} updated")
            fireChanged()
        }.onFailure { error ->
            downloads.fail(task, error.message ?: "update failed")
        }.getOrThrow()
    }

    fun removeContent(instance: Instance, slug: String): String {
        val removed = hub.remove(instance.name, slug)
        fireChanged()
        return removed
    }

    fun installedContent(instance: Instance): List<ContentHub.InstalledItem> = runCatching { hub.installed(instance.name) }.getOrElse { emptyList() }

    // --------------------------------------------------------------------- worlds

    fun worlds(instance: Instance): List<ContentHub.WorldItem> = runCatching { hub.worlds(instance.name) }.getOrElse { emptyList() }

    fun importWorld(instance: Instance, zip: Path, name: String? = null): ContentHub.WorldItem {
        val task = downloads.begin("Import world ${zip.fileName}")
        return runCatching { hub.importWorld(instance.name, zip, name) }
            .onSuccess { downloads.finish(task, it.name) }
            .onFailure { downloads.fail(task, it.message ?: "import failed") }
            .getOrThrow()
            .also { fireChanged() }
    }

    fun exportWorld(instance: Instance, world: String, output: Path): Path =
        hub.exportWorld(instance.name, world, output).also { fireChanged() }

    fun deleteWorld(instance: Instance, world: String): Boolean =
        hub.deleteWorld(instance.name, world).also { fireChanged() }

    // ---------------------------------------------------------------------- auth

    fun signIn(clientId: String, onCode: (DeviceCode) -> Unit): MicrosoftAccount {
        val client = MsaClient(clientId)
        val code = client.requestDeviceCode()
        onCode(code)
        val tokens = client.waitForTokens(code)
        val account = client.signIn(tokens)
        accounts.add(account)
        fireChanged()
        return account
    }

    fun signOut(uuid: String) {
        accounts.remove(uuid)
        fireChanged()
    }

    // --------------------------------------------------------------------- utils

    fun openFolder(path: Path) {
        runCatching {
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(path.toFile())
        }
    }

    fun openUrl(url: String) {
        runCatching {
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().browse(java.net.URI(url))
        }
    }

    /** Smallest newest log file of an instance, for the Logs screen. */
    fun newestLog(instance: Instance): Path? {
        val dir = instances.pathsFor(instance.name).logs
        return runCatching {
            java.nio.file.Files.list(dir).use { stream ->
                stream.filter { it.toString().endsWith(".log") }
                    .sorted(compareByDescending { java.nio.file.Files.getLastModifiedTime(it) })
                    .findFirst().orElse(null)
            }
        }.getOrNull()
    }
}

/** Runs [work] off the event thread, then hands the result back on it. */
fun <T> background(work: () -> T, done: (Result<T>) -> Unit = {}) {
    Thread({
        val result = runCatching(work)
        SwingUtilities.invokeLater { done(result) }
    }, "nex-ui-worker").apply { isDaemon = true }.start()
}
