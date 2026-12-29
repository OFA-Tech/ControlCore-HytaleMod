import java.time.Duration

import java.util.zip.ZipFile

plugins {
    java
    `maven-publish`
    id("com.azuredoom.hytale-tools") version "1.0.51"
    id("com.diffplug.spotless") version "8.10.4"
}

fun prop(name: String): String = project.property(name).toString()

group = prop("group")
version = prop("version")

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(prop("java_version").toInt()))
    withSourcesJar()
    withJavadocJar()
}

hytaleTools {
    javaVersion = prop("java_version").toInt()
    hytaleVersion = prop("hytale_version")
    manifestServerVersion = prop("manifestServerVersion")
    manifestGroup = prop("manifest_group")
    modId = prop("mod_id")
    modDescription = prop("mod_description")
    modUrl = prop("mod_url")
    mainClass = prop("main_class")
    modCredits = prop("mod_author")
    manifestDependencies = prop("manifest_dependencies")
    manifestOptionalDependencies = prop("manifest_opt_dependencies")
    curseforgeId = prop("curseforgeID")
    disabledByDefault = prop("disabled_by_default").toBoolean()
    includesPack = prop("includes_pack").toBoolean()
    patchline = prop("patchline")
    injectServerJavadocsIntoSources = prop("injectServerJavadocsIntoSources").toBoolean()
    generateAssetsBinary = prop("generateAssetsBinary").toBoolean()
    // Code of another project that the plugin packs into the jar by default. We do not use it.
    bundleAssetEditorRuntime = false
    findProperty("hytaleHomeOverride")?.let { hytaleHomeOverride = it.toString() }
}

repositories {
    mavenCentral()
}

spotless {
    java {
        target("src/*/java/**/*.java")
        palantirJavaFormat()
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
}

dependencies {
    compileOnly("com.google.auto.service:auto-service-annotations:1.1.1")
    annotationProcessor("com.google.auto.service:auto-service:1.1.1")

    // Gson, BSON and JOML come from the server jar. Do not add a copy of any of them: the server's is the one that runs.
    testImplementation("com.hypixel.hytale:Server:${prop("hytale_version")}")

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.assertj:assertj-core:3.27.7")
    // Only for PanelPageSelectorsTest: it has to intercept a final page, and every class here stays final.
    testImplementation("org.mockito:mockito-core:5.20.0")
    testImplementation("com.tngtech.archunit:archunit-junit5:1.5.1")
    testCompileOnly("com.google.auto.service:auto-service-annotations:1.1.1")
    testAnnotationProcessor("com.google.auto.service:auto-service:1.1.1")
}

// A real server start, run by hand before a release: ./gradlew smokeTest. It is not part of build.
val smokeTest: SourceSet = sourceSets.create("smokeTest")

configurations["smokeTestImplementation"].extendsFrom(configurations.testImplementation.get())
configurations["smokeTestRuntimeOnly"].extendsFrom(configurations.testRuntimeOnly.get())

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-processing"))
    // CI only: incremental builds re-read @AutoService classes from bytecode, where
    // @SuppressWarnings("rawtypes") is lost, so the processor warns again on local rebuilds.
    if (providers.gradleProperty("strict").isPresent) {
        options.compilerArgs.add("-Werror")
    }
}

tasks.withType<Javadoc>().configureEach {
    (options as StandardJavadocDocletOptions).addStringOption("Xdoclint:-missing", "-quiet")
}

// runServer links run/mods/<Group>_<Name> (the plugin's data folder) to src/main/resources,
// so runtime files written there must never be packaged.
val runtimeDataFiles = listOf("Settings.json", "Settings.json.bak", "players.json", "players.json.tmp",
    "SettingValues.json", "SettingValues.json.tmp", "KeyBinds.json", "KeyBinds.json.tmp",
    "CustomKeyBinds.json", "CustomKeyBinds.json.tmp", "KeyGameActions.json", "KeyGameActions.json.tmp", "ActiveProfile.json", "ActiveProfile.json.tmp", "AutomationRules.json", "AutomationRules.json.tmp", "AutomationEventRules.json", "AutomationEventRules.json.tmp", "Maintenance.json", "Maintenance.json.tmp", "Announcements.json", "Announcements.json.tmp", "PendingRestore.json", "PendingRestore.json.tmp",
    "SettingPermissions.json", "SettingPermissions.json.tmp",
    "WorldSettings.json", "WorldSettings.json.tmp", "history/**", "snapshots/**", "diagnostics/**", "pending-restore/**", "*.broken-*")

tasks.processResources {
    exclude(runtimeDataFiles)
}

tasks.named<Jar>("sourcesJar") {
    exclude(runtimeDataFiles)
}

tasks.test {
    useJUnitPlatform()
    // A test that loops for ever ignores interrupts, so only ending the whole run stops it. A run takes under a minute.
    timeout.set(Duration.ofMinutes(5))
    // Hytale's classes refuse to load under Java's own log manager.
    systemProperty("java.util.logging.manager", "com.hypixel.hytale.logger.backend.HytaleLogManager")
    inputs.dir("wiki").withPropertyName("wiki").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("docs").withPropertyName("docs").withPathSensitivity(PathSensitivity.RELATIVE)
}

tasks.register<Test>("smokeTest") {
    description = "Starts a real Hytale server with the built jar."
    group = "verification"
    testClassesDirs = smokeTest.output.classesDirs
    classpath = smokeTest.runtimeClasspath
    useJUnitPlatform()
    outputs.upToDateWhen { false }
    val jar = tasks.named<Jar>("jar").flatMap { it.archiveFile }
    inputs.file(jar)
    val serverJars = configurations.testRuntimeClasspath.get()
    val assets = findProperty("hytaleHomeOverride")?.toString()
        ?: "${gradle.gradleUserHomeDir}/caches/hytale-assets/release-${prop("server_version")}-Assets.zip"
    val run = layout.buildDirectory.dir("smoke")
    doFirst {
        systemProperty("smoke.jar", jar.get().asFile.absolutePath)
        systemProperty("smoke.server", serverJars.first { it.name.startsWith("Server-") }.absolutePath)
        systemProperty("smoke.assets", assets)
        systemProperty("smoke.resources", file("src/main/resources").absolutePath)
        systemProperty("smoke.notpackaged", runtimeDataFiles.joinToString(","))
        systemProperty("smoke.dir", run.get().asFile.absolutePath)
    }
}
// The run directory holds the server's log lock files (run/logs/*.lck), which Windows will not let Gradle
// hash while a server runs or after one crashed. Tracking it gains nothing: the task must always run.
tasks.matching { it.name == "prepareRunServer" }.configureEach {
    doNotTrackState("The run directory contains locked server log files")
}

tasks.named<Jar>("jar") {
    archiveBaseName.set(prop("mod_name"))
    archiveVersion.set(prop("version"))
}

// The MIT license asks for its text in every copy.
tasks.withType<Jar>().configureEach {
    from(listOf("LICENSE", "NOTICE")) { into("META-INF") }
}

val checkJarNotices by tasks.registering {
    val jar = tasks.named<Jar>("jar").flatMap { it.archiveFile }
    val notices = listOf("LICENSE", "NOTICE").map { layout.projectDirectory.file(it).asFile }
    inputs.files(jar, notices)
    doLast {
        ZipFile(jar.get().asFile).use { zip ->
            notices.forEach { notice ->
                val packed = zip.getEntry("META-INF/${notice.name}")?.let { zip.getInputStream(it).readBytes() }
                check(packed != null && packed.contentEquals(notice.readBytes())) {
                    "The jar must hold the project's ${notice.name} as META-INF/${notice.name}"
                }
            }
            // We ship no library, so any other class is someone else's code without its notice.
            val foreign = zip.entries().asSequence().map { it.name }
                .filter { it.endsWith(".class") && !it.startsWith("net/ofatech/controlcore/") }.toList()
            check(foreign.isEmpty()) { "The jar must hold only our own classes, not $foreign" }
        }
    }
}

tasks.check {
    dependsOn(checkJarNotices)
}

publishing {
    publications {
        create<MavenPublication>("mod") {
            artifactId = prop("mod_id").lowercase()
            // Only the jars: the Hytale tooling adds a dev-only runtime dependency that mods must not inherit,
            // and everything else ControlCore uses is provided by the server.
            artifact(tasks.named("jar"))
            artifact(tasks.named("sourcesJar"))
            artifact(tasks.named("javadocJar"))
            pom {
                name.set(prop("mod_name"))
                description.set(prop("mod_description"))
                url.set(prop("mod_url"))
                licenses {
                    license { name.set(prop("mod_license")) }
                }
            }
        }
    }
    repositories {
        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/${prop("github_repository")}")
            credentials {
                username = System.getenv("GITHUB_ACTOR")
                password = System.getenv("GITHUB_TOKEN")
            }
        }
    }
}
