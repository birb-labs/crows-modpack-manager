val javafxVersion = "21.0.13.1"
val javafxLinux: Configuration = configurations.create("javafxLinux")
val javafxWindows: Configuration = configurations.create("javafxWindows")

listOf("base", "graphics", "controls", "media", "web").forEach { module ->
    mapOf(javafxLinux to "linux", javafxWindows to "win").forEach { (configuration, classifier) ->
        dependencies.add(configuration.name, "org.openjfx:javafx-$module:$javafxVersion:$classifier") {
            (this as ModuleDependency).isTransitive = false
        }
    }
}

val hostJavafx = if (System.getProperty("os.name").startsWith("Windows")) javafxWindows else javafxLinux

configurations.compileOnly { extendsFrom(hostJavafx) }
configurations.testImplementation { extendsFrom(hostJavafx) }

dependencies {
    implementation(project(":core"))
    implementation(project(":account"))
    implementation(project(":modpack"))
    implementation("io.nayuki:qrcodegen:1.8.0")
    implementation("com.twelvemonkeys.imageio:imageio-webp:3.15.3")
    implementation("com.github.weisj:jsvg:2.2.0")
    implementation("org.commonmark:commonmark:0.33.0")
    implementation("org.commonmark:commonmark-ext-gfm-tables:0.33.0")
    implementation("org.jsoup:jsoup:1.24.1")
    testImplementation(testFixtures(project(":account")))
    testImplementation("com.google.code.gson:gson:2.15.0")
}

// Screen tests run for real where there is a display; the web engine must not write in the user's data.
tasks.test {
    environment("CROWS_HOME", layout.buildDirectory.dir("test-home").get().asFile.absolutePath)
}

tasks.jar {
    archiveFileName = "crows-app.jar"
    dependsOn(configurations.runtimeClasspath)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(configurations.runtimeClasspath.map { files -> files.map { zipTree(it) } })
    // A signature of one library would not match the merged jar.
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
}

tasks.register<JavaExec>("run") {
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "com.birblabs.crows.app.AppMain"
    jvmArgumentProviders.add {
        listOf("--module-path", hostJavafx.asPath, "--add-modules", "javafx.controls,javafx.web")
    }
    systemProperty("crows.version", project.version.toString())
}

tasks.register<Sync>("javafxAssets") {
    into(layout.buildDirectory.dir("javafx"))
    into("linux") { from(javafxLinux) }
    into("windows") { from(javafxWindows) }
}
