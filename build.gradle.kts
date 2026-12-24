subprojects {
    apply(plugin = "java-library")

    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion = JavaLanguageVersion.of(21)
        }
    }
    tasks.withType<JavaCompile>().configureEach {
        options.release = 21
        options.encoding = "UTF-8"
    }
    dependencies {
        "testImplementation"(platform("org.junit:junit-bom:6.1.3"))
        "testImplementation"("org.junit.jupiter:junit-jupiter")
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    }
    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }
}

evaluationDependsOnChildren()

val dist = layout.buildDirectory.dir("dist")

tasks.register<Copy>("releaseAssets") {
    into(dist)
    from(project(":app").tasks.named("jar"))
    from(project(":starter").tasks.named("jar"))
    into("javafx") {
        from(project(":app").tasks.named("javafxAssets"))
    }
}

tasks.register<Zip>("instanceZip") {
    archiveFileName = "Crows-Modpack-Manager.zip"
    destinationDirectory = dist
    from("instance")
    from(project(":starter").tasks.named("jar"))
}
