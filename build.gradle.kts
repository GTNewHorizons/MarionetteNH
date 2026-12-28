import com.gtnewhorizons.retrofuturagradle.mcp.GenSrgMappingsTask

plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

tasks.test {
    useJUnitPlatform()
}

// -Pmarionette.jvmArgs="-Dfile.encoding=Cp1252" and friends, for dev launches.
val marionetteJvmArgs = providers.gradleProperty("marionette.jvmArgs").getOrElse("").split(' ').filter { it.isNotBlank() }
tasks.withType<com.gtnewhorizons.retrofuturagradle.minecraft.RunMinecraftTask>().configureEach {
    extraJvmArgs.addAll(marionetteJvmArgs)
}

// runFullPackClient / runFullPackServer: test against a GTNH daily build
apply(from = "gradle/fullpack.gradle.kts")

val mainOutput = the<SourceSetContainer>()["main"].output

// The CLI is plain Java with no game classes, so it needs nothing but these packages. PackagesTest keeps it that way.
val cliJar = tasks.register<Jar>("cliJar") {
    group = "marionette"
    description = "Builds build/cli/marionette.jar, used by bin/marionette"
    from(mainOutput) {
        include("com/gtnewhorizons/marionettenh/command/**")
        include("com/gtnewhorizons/marionettenh/log/**")
        include("com/gtnewhorizons/marionettenh/session/**")
        include("com/gtnewhorizons/marionettenh/util/**")
        include("com/gtnewhorizons/marionettenh/cli/**")
        include("com/gtnewhorizons/marionettenh/agent/**")
        // Scripts that run --file finds by name
        include("assets/marionettenh/scripts/**")
        // Example replies, for help
        include("assets/marionettenh/replies/**")
    }
    // What run compiles scripts with: the names in the sources, for a pack that only has SRG ones
    val names = tasks.named<GenSrgMappingsTask>("generateForgeSrgMappings")
    from(listOf(names.flatMap { it.methodsCsv }, names.flatMap { it.fieldsCsv })) {
        into("mcp")
    }
    archiveFileName.set("marionette.jar")
    destinationDirectory.set(layout.buildDirectory.dir("cli"))
    manifest {
        // The same jar is loaded into the game as a Java agent by hotswap.
        attributes(
            "Main-Class" to "com.gtnewhorizons.marionettenh.cli.Main",
            "Agent-Class" to "com.gtnewhorizons.marionettenh.agent.Agent",
            "Premain-Class" to "com.gtnewhorizons.marionettenh.agent.Agent",
            "Can-Redefine-Classes" to "true",
            "Can-Retransform-Classes" to "true")
    }
}

tasks.named("assemble") {
    dependsOn(cliJar)
}

tasks.register<JavaExec>("generateDocs") {
    group = "marionette"
    description = "Regenerates docs/commands.md from the command table"
    classpath = mainOutput
    mainClass.set("com.gtnewhorizons.marionettenh.command.GenerateDocs")
    args(layout.projectDirectory.file("docs/commands.md").asFile.absolutePath)
}
