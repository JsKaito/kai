package com.kai.data.update

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.minecraft.ClientShutdownEvent
import com.kai.module.KaiModule
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files

/**
 * While the game is open its mod jar is locked, so the build leaves the new jar in `<game dir>/kai-pending`.
 * When the game closes, a small hidden PowerShell waits for it to exit and moves that jar into the mods folder.
 */
@KaiModule
object PendingJarInstaller {
    @HandleEvent
    fun onShutdown(event: ClientShutdownEvent) {
        if (Kai.isDevEnvironment) return
        val gameDir = FabricLoader.getInstance().gameDir
        val pending = gameDir.resolve("kai-pending")
        val jar = runCatching { Files.list(pending).use { files -> files.filter { it.toString().endsWith(".jar") }.findFirst().orElse(null) } }
            .getOrNull() ?: return
        val mods = gameDir.resolve("mods")
        val pid = ProcessHandle.current().pid()
        // Once this game has exited (and unlocked its jar): delete the old jars (also the kaiaddons ones from before the
        // rename), move the new one in
        val script = """
            while (Get-Process -Id $pid -ErrorAction SilentlyContinue) { Start-Sleep -Milliseconds 500 }
            Get-ChildItem -LiteralPath '${mods.ps()}' -Filter 'kai-*.jar' | Remove-Item -Force
            Get-ChildItem -LiteralPath '${mods.ps()}' -Filter 'kaiaddons-*.jar' | Remove-Item -Force
            Move-Item -LiteralPath '${jar.ps()}' -Destination '${mods.ps()}' -Force
            Remove-Item -LiteralPath '${pending.ps()}' -Recurse -Force
        """.trimIndent()
        runCatching {
            ProcessBuilder("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command", script).start()
        }.onFailure { Kai.logger.error("Could not install the pending Kai jar", it) }
    }

    /** A path inside single quotes in PowerShell: a quote is written twice. */
    private fun java.nio.file.Path.ps(): String = toAbsolutePath().toString().replace("'", "''")
}
