plugins {
    application
}

dependencies {
    implementation(project(":core"))
}

application {
    mainClass = "com.birblabs.crows.release.ReleaseTool"
}
