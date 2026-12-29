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
