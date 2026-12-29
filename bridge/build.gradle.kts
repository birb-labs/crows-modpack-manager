dependencies {
    implementation(project(":core"))
    testImplementation(project(":starter"))
}

tasks.jar {
    archiveFileName = "crows-app.jar"
    manifest {
        attributes("Main-Class" to "com.birblabs.crows.app.AppMain")
    }
    dependsOn(configurations.runtimeClasspath)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(configurations.runtimeClasspath.map { files -> files.map { zipTree(it) } })
}

tasks.test {
    dependsOn(tasks.jar)
    systemProperty("crows.bridgeJar", tasks.jar.get().archiveFile.get().asFile.absolutePath)
    environment("JAVA_TOOL_OPTIONS", "-Djava.awt.headless=true")
    environment("CROWS_HOME", layout.buildDirectory.dir("test-home").get().asFile.absolutePath)
}

// A Prism instance that runs the native program built on this computer, for trying it out.
tasks.register<Zip>("devInstanceZip") {
    val windows = System.getProperty("os.name").startsWith("Windows")
    val binary = providers.gradleProperty("nativeBinary")
        .map { rootProject.file(it) }
        .orElse(rootProject.file("rust/target/release/crows" + if (windows) ".exe" else ""))
        .get()
    archiveFileName = "Crows-Rust-Dev.zip"
    destinationDirectory = rootProject.layout.buildDirectory.dir("dist")
    doFirst {
        require(binary.isFile) { "Build the program first, or pass -PnativeBinary=<path>: $binary" }
    }
    from("dev-instance")
    from(rootProject.file("instance")) { include("crows.png", "mmc-pack.json") }
    from(tasks.jar) { into("dev") }
    from(binary) {
        into("dev/native")
        rename { if (binary.extension == "exe") "crows.exe" else "crows" }
    }
}
