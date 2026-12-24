dependencies {
    implementation(project(":core"))
    testImplementation(testFixtures(project(":core")))
}

tasks.jar {
    archiveFileName = "crows-starter.jar"
    manifest {
        attributes("Main-Class" to "com.birblabs.crows.starter.StarterMain")
    }
    dependsOn(configurations.runtimeClasspath)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(configurations.runtimeClasspath.map { files -> files.map { zipTree(it) } })
}
