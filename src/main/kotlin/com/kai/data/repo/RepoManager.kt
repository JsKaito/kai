package com.kai.data.repo

import com.google.gson.JsonParser
import com.kai.Kai
import com.kai.config.ConfigManager
import com.kai.events.RepositoryReloadEvent
import com.kai.module.KaiModule
import com.kai.test.command.ErrorManager
import com.kai.utils.ChatUtils
import com.kai.utils.repopatterns.RepoPattern
import net.minecraft.client.Minecraft
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.zip.ZipInputStream
import kotlin.io.path.exists

/**
 * Downloads the data repository from GitHub and loads it, like SkyHanni's repo.
 *
 * The repository is a normal GitHub repo with:
 * - patterns.json: `{ "key": "regex" }`, overrides for [RepoPattern] regexes
 * - constants/<Name>.json: any data features need, read with [RepositoryReloadEvent.getConstant]
 *
 * It is extracted to config/kai/repo. Without a repository set in the config, that local folder is used
 * as is, which is handy for testing.
 */
@KaiModule
object RepoManager {
    val repoDirectory: Path = ConfigManager.directory.resolve("repo")

    private val httpClient: HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(15))
        .build()

    /** The GitHub repository (owner/name) to download the data from; empty uses only the local folder. */
    private const val REPOSITORY = ""
    private const val BRANCH = "main"

    init {
        reload(download = true)
    }

    fun reload(download: Boolean) {
        CompletableFuture.runAsync {
            try {
                if (download) downloadRepo()
                val overrides = readPatterns()
                Minecraft.getInstance().execute {
                    RepoPattern.setOverrides(overrides)
                    RepositoryReloadEvent(repoDirectory).post()
                }
            } catch (e: Exception) {
                Minecraft.getInstance().execute { ErrorManager.logError(e, "Failed to load the repository") }
            }
        }
    }

    private fun downloadRepo() {
        val repository = REPOSITORY
        if (repository.isEmpty()) return
        val branch = BRANCH
        val url = "https://github.com/$repository/archive/refs/heads/$branch.zip"

        val request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60)).GET().build()
        val response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream())
        if (response.statusCode() != 200) {
            response.body().close()
            Minecraft.getInstance().execute {
                ChatUtils.error("Could not download the repository $repository ($branch): HTTP ${response.statusCode()}")
            }
            return
        }

        val tempDir = repoDirectory.resolveSibling("repo-download")
        tempDir.toFile().deleteRecursively()
        ZipInputStream(response.body()).use { zip -> extractZip(zip, tempDir) }

        repoDirectory.toFile().deleteRecursively()
        Files.move(tempDir, repoDirectory)
        Kai.logger.info("Downloaded repository $repository ($branch)")
    }

    /** Extracts the zip, dropping the top folder GitHub adds ("repo-main/"). */
    private fun extractZip(zip: ZipInputStream, target: Path) {
        val normalizedTarget = target.toAbsolutePath().normalize()
        while (true) {
            val entry = zip.nextEntry ?: break
            val relative = entry.name.substringAfter('/', "")
            if (relative.isEmpty()) continue

            val output = normalizedTarget.resolve(relative).normalize()
            // Never write outside the target folder
            if (!output.startsWith(normalizedTarget)) continue

            if (entry.isDirectory) {
                Files.createDirectories(output)
            } else {
                Files.createDirectories(output.parent)
                Files.copy(zip, output)
            }
        }
    }

    /**
     * Reads constants/<name>.json: from the downloaded repository if it has the file, otherwise from the copy
     * bundled in the mod (src/main/resources/assets/kai/repo/constants). Returns null if neither exists
     * or the file is broken.
     */
    fun <T> getConstant(name: String, type: Class<T>): T? {
        val text = readRepoFile("constants/$name.json") ?: readBundledFile("constants/$name.json") ?: return null
        return try {
            ConfigManager.gson.fromJson(text, type)
        } catch (e: Exception) {
            ErrorManager.logError(e, "The repository file constants/$name.json is broken")
            null
        }
    }

    inline fun <reified T> getConstant(name: String): T? = getConstant(name, T::class.java)

    private fun readRepoFile(path: String): String? =
        repoDirectory.resolve(path).takeIf { it.exists() }?.let(Files::readString)

    private fun readBundledFile(path: String): String? =
        RepoManager::class.java.getResourceAsStream("$BUNDLED_REPO/$path")?.use { it.readBytes().decodeToString() }

    private const val BUNDLED_REPO = "/assets/kai/repo"

    private fun readPatterns(): Map<String, String> {
        val file = repoDirectory.resolve("patterns.json")
        if (!file.exists()) return emptyMap()
        val json = JsonParser.parseString(Files.readString(file)).asJsonObject
        return json.entrySet().associate { (key, value) -> key to value.asString }
    }
}
