import java.util.zip.ZipFile

plugins {
    id("net.fabricmc.fabric-loom") version "1.19.3"
    kotlin("jvm") version "2.4.21"
}

// Per-version values. Add a branch here when you add a Minecraft version in settings.gradle.kts.
val mcVersion: String = stonecutter.current.version

val javaTarget = 25
val fabricLoaderVersion = when (mcVersion) {
    "26.1.2", "26.2" -> "0.19.5"
    else -> "0.20.1"
}
val fabricApiVersion = when (mcVersion) {
    "26.1.2" -> "0.155.3+26.1.2"
    "26.2" -> "0.161.0+26.2"
    else -> "0.167.0+26.3"
}
// MoulConfig is published per minor version: 26.1.2 uses the 26.1 build
val moulconfigMcVersion = if (mcVersion.startsWith("26.1")) "26.1" else mcVersion
val fabricLanguageKotlinVersion = "1.14.2+kotlin.2.4.21"
val hypixelModApiVersion = "net.hypixel:mod-api:1.0.2"
val hypixelModApiFabricVersion = "maven.modrinth:hypixel-mod-api:1.0.2+build.1+mc26.1"
val gsonVersion = "2.15.0"
val moulconfigVersion = "org.notenoughupdates.moulconfig:modern-$moulconfigMcVersion:4.8.0"

version = "0.1.0+$mcVersion"
group = "com.kai"

base {
    archivesName.set("kai")
}

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/") {
        name = "Fabric"
    }
    // Hypixel Mod API
    maven("https://repo.hypixel.net/repository/Hypixel") {
        content {
            includeGroup("net.hypixel")
        }
    }
    // Modrinth (Hypixel Mod API fabric jar)
    maven("https://api.modrinth.com/maven") {
        content {
            includeGroup("maven.modrinth")
        }
    }
    // MoulConfig (config GUI, same library SkyHanni uses)
    maven("https://maven.notenoughupdates.org/releases") {
        content {
            includeGroupAndSubgroups("org.notenoughupdates")
        }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:$mcVersion")
    implementation("net.fabricmc:fabric-loader:$fabricLoaderVersion")
    implementation("net.fabricmc.fabric-api:fabric-api:$fabricApiVersion")
    implementation("net.fabricmc:fabric-language-kotlin:$fabricLanguageKotlinVersion")

    // Hypixel Mod API: compile against the API and run the Fabric jar in dev and production
    implementation(hypixelModApiVersion)
    runtimeOnly(hypixelModApiFabricVersion)

    // MoulConfig is bundled inside the mod jar (jar-in-jar)
    implementation(moulconfigVersion) {
        exclude("org.jetbrains.kotlin")
        exclude("org.jetbrains.kotlinx")
    }
    include(moulconfigVersion)

    // Mod Menu: adds the config button in Mods -> Kai. Optional at runtime.
    compileOnly("maven.modrinth:modmenu:21.0.1")

    // DevAuth Neo: signs in with a Microsoft account in the dev client (runClient), so it can join Hypixel.
    // Only in the dev run, never in the mod jar. Turned on by the devauth.* properties of the client run below.
    localRuntime("net.litetex.mcm:dev-auth-neo:1.2.1")

    // Minecraft ships Gson at runtime, so it is only needed at compile time.
    compileOnly("com.google.code.gson:gson:$gsonVersion")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(javaTarget))
    }
    withSourcesJar()
}

kotlin {
    jvmToolchain(javaTarget)
}

loom {
    runs {
        named("client") {
            generateRunConfig = true
            // IntelliJ runs the Gradle task
            preferGradleTask = true
            appendProjectPathToDisplayName.set(true)
            // DevAuth Neo: sign in with the Microsoft account (in the system browser the first time; the login is
            // then saved in %USERPROFILE%\.dev-auth-neo)
            jvmArguments.add("-Ddevauth.enabled=1")
            jvmArguments.add("-Ddevauth.account=main")
            jvmArguments.add("-Ddevauth.microsoft.oauth2.grant-flow=auth-code-external")
        }
        removeIf { it.name == "server" }
    }
}

tasks.processResources {
    // The versions this build needs, written into fabric.mod.json
    val properties = mapOf(
        "version" to project.version.toString(),
        "minecraft_version" to mcVersion,
        "loader_version" to fabricLoaderVersion,
        "fabric_api_version" to fabricApiVersion.substringBefore("+"),
    )
    inputs.properties(properties)
    filesMatching("fabric.mod.json") {
        expand(properties)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(javaTarget)
}

// Copies the built mod jar into the Minecraft instance the user plays with (kai.modsDir in gradle.properties);
// every build runs it. Older kai jars there are deleted first, so only the new version is loaded.
// While that game is open, Windows locks the jar: the new one waits in <instance>/kai-pending and the mod puts
// it in place when the game closes (see PendingJarInstaller).
// A version can have its own instance: kai.modsDir.<version> (26.3 goes to the "kaiaddons" Modrinth profile)
val modsDir: Provider<String> = providers.gradleProperty("kai.modsDir.$mcVersion")
    .orElse(providers.gradleProperty("kai.modsDir").filter { mcVersion == "26.1.2" })

/** A jar of this mod: kai-<version>.jar, or kaiaddons-<version>.jar from before it was renamed. */
fun File.isModJar() = (name.startsWith("kai-") || name.startsWith("kaiaddons-")) && name.endsWith(".jar")

val deployMod = tasks.register("deployMod") {
    group = "kai"
    description = "Copies the mod jar into the mods folder set in kai.modsDir"
    // 26.1.2 goes to the modpack, 26.3 to the "kaiaddons" Modrinth profile; 26.2 stays in its build/libs folder
    onlyIf { modsDir.isPresent }
    dependsOn(tasks.jar)
    doLast {
        val jar = tasks.jar.get().archiveFile.get().asFile
        val mods = file(modsDir.get())
        val old = mods.listFiles { f -> f.isModJar() }.orEmpty()
        val locked = old.filter { !it.delete() }
        // A game still running the jar from before the mod was renamed (KaiAddons) moves the one in its old folder
        val pending = File(mods.parentFile, if (locked.any { it.name.startsWith("kaiaddons-") }) "kaiaddons-pending" else "kai-pending")
        if (locked.isEmpty()) {
            jar.copyTo(File(mods, jar.name), overwrite = true)
            pending.deleteRecursively()
            println("Copied ${jar.name} to $mods")
        } else {
            pending.deleteRecursively()
            pending.mkdirs()
            jar.copyTo(File(pending, jar.name), overwrite = true)
            println("The game is open, so ${jar.name} waits in $pending and is put in mods when the game closes.")
        }
    }
}

// Hotswap: while the game is open, the code changed since it started goes into it without restarting it (see
// tools/hotswap). Only the code inside methods can change this way; new classes, methods, fields, mixins or resources
// still need a restart: then nothing goes in, so the game never runs half of a change. Every build runs it after
// deployMod; it does nothing when the game is closed.
val compileHotswap = tasks.register<JavaCompile>("compileHotswap") {
    source(rootProject.fileTree("tools/hotswap"))
    classpath = files()
    destinationDirectory.set(layout.buildDirectory.dir("hotswap/agent-classes"))
    // The game runs on Java 25, and the class file API it uses to compare classes is from Java 24
    options.release.set(25)
}

val hotswapAgentJar = tasks.register<Jar>("hotswapAgentJar") {
    from(compileHotswap)
    archiveFileName.set("kai-hotswap-agent.jar")
    destinationDirectory.set(layout.buildDirectory.dir("hotswap"))
    manifest {
        attributes(
            "Main-Class" to "com.kai.hotswap.Hotswap",
            "Agent-Class" to "com.kai.hotswap.Hotswap",
            "Can-Redefine-Classes" to "true",
        )
    }
}

val hotswap = tasks.register<JavaExec>("hotswap") {
    group = "kai"
    description = "Puts the changed code into the open game without restarting it"
    onlyIf { modsDir.isPresent }
    dependsOn(hotswapAgentJar, tasks.named("classes"))
    mustRunAfter(deployMod)
    mainClass.set("com.kai.hotswap.Hotswap")
    classpath(hotswapAgentJar)
    val work = layout.buildDirectory.dir("hotswap/work")
    doFirst {
        val mods = file(modsDir.get())
        val workDir = work.get().asFile
        val out = File(workDir, "classes")
        workDir.deleteRecursively()
        out.mkdirs()
        // The jar the open game loaded: Windows keeps it in mods while the game runs
        val running = mods.listFiles { f -> f.isModJar() }.orEmpty().firstOrNull()
        val resources = mutableListOf<String>()
        if (running != null) ZipFile(running).use { zip ->
            fun differs(rel: String, f: File): Boolean {
                val entry = zip.getEntry(rel) ?: return true
                return !zip.getInputStream(entry).use { it.readBytes() }.contentEquals(f.readBytes())
            }
            val output = sourceSets.main.get().output
            for (dir in output.classesDirs) {
                if (!dir.exists()) continue
                dir.walkTopDown().filter { it.isFile && it.name.endsWith(".class") }.forEach { f ->
                    val rel = f.relativeTo(dir).invariantSeparatorsPath
                    // Mixins are applied when the game starts: changing them needs a restart
                    if (rel.startsWith("com/kai/mixin/")) {
                        if (differs(rel, f)) resources += rel
                        return@forEach
                    }
                    if (differs(rel, f)) f.copyTo(File(out, rel), overwrite = true)
                }
            }
            output.resourcesDir?.takeIf { it.exists() }?.let { dir ->
                dir.walkTopDown().filter { it.isFile }.forEach { f ->
                    val rel = f.relativeTo(dir).invariantSeparatorsPath
                    // Loom rewrites fabric.mod.json in the jar, so it never matches
                    if (rel != "fabric.mod.json" && differs(rel, f)) resources += rel
                }
            }
        }
        if (resources.isNotEmpty()) {
            println("Hotswap: these changed but can't go in without a restart (mixins and resources):")
            resources.sorted().forEach { println("  --  $it") }
        }
        args(hotswapAgentJar.get().archiveFile.get().asFile.absolutePath, workDir.absolutePath, mods.parentFile.absolutePath, running?.absolutePath ?: "")
    }
}

tasks.build {
    finalizedBy(deployMod, hotswap)
}

