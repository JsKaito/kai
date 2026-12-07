package com.kai.module

import com.kai.Kai
import com.kai.api.event.KaiEvents
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.isDirectory

/**
 * Finds every object annotated with @[KaiModule] by scanning the mod's own classes, and registers them with
 * [KaiEvents]. SkyHanni generates this list at compile time with KSP; scanning at runtime instead lets
 * [reload] pick up modules added while the game is running.
 */
object ModuleLoader {
    private const val BASE_PACKAGE = "com.kai"

    // Mixin classes must never be loaded directly, so they are skipped by the scan.
    private const val MIXIN_PACKAGE = "$BASE_PACKAGE.mixins"

    var modules: List<Any> = emptyList()
        private set

    fun loadAll() {
        modules = findModules()
        modules.forEach(KaiEvents::register)
        Kai.logger.info("Loaded ${modules.size} modules")
    }

    /** Unregisters every module and loads them again, picking up new and changed modules. */
    fun reload() {
        KaiEvents.clear()
        loadAll()
    }

    private fun findModules(): List<Any> = scanClassNames().mapNotNull(::loadModule)

    private fun loadModule(className: String): Any? {
        val clazz = try {
            Class.forName(className, false, ModuleLoader::class.java.classLoader)
        } catch (e: Throwable) {
            return null
        }
        if (!clazz.isAnnotationPresent(KaiModule::class.java)) return null
        return try {
            clazz.getDeclaredField("INSTANCE").get(null)
        } catch (e: NoSuchFieldException) {
            Kai.logger.error("@KaiModule ${clazz.name} must be a Kotlin object")
            null
        } catch (e: Throwable) {
            Kai.logger.error("Failed to load module ${clazz.name}", e)
            null
        }
    }

    /**
     * In production the mod root is the jar. In development Fabric's root paths may only contain the resources
     * folder, so the folder this class was loaded from (the compiled classes) is scanned as well.
     */
    private fun scanRoots(): List<Path> {
        val container = FabricLoader.getInstance().getModContainer(Kai.MOD_ID).orElseThrow()
        val codeSource = runCatching {
            Path.of(ModuleLoader::class.java.protectionDomain.codeSource.location.toURI())
        }.getOrNull()?.takeIf { it.isDirectory() }
        return (container.rootPaths + listOfNotNull(codeSource)).distinct()
    }

    private fun scanClassNames(): List<String> {
        val names = mutableListOf<String>()

        for (root in scanRoots()) {
            val packageDir = root.resolve(BASE_PACKAGE.replace('.', '/'))
            if (!packageDir.isDirectory()) continue

            Files.walk(packageDir).use { paths ->
                paths.filter { it.extension == "class" }.forEach { path ->
                    val name = path.toClassName(root)
                    if (!name.startsWith(MIXIN_PACKAGE)) names += name
                }
            }
        }
        return names.distinct()
    }

    private fun Path.toClassName(root: Path): String =
        root.relativize(this).joinToString(".").removeSuffix(".class")
}
