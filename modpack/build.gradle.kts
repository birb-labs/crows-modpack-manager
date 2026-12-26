plugins {
    `java-test-fixtures`
}

dependencies {
    implementation(project(":core"))
    implementation("com.google.code.gson:gson:2.15.0")
    implementation("com.electronwill.night-config:toml:3.9.0")
    implementation("org.eclipse.jgit:org.eclipse.jgit:7.8.1.202611041320-r")
    implementation("org.slf4j:slf4j-nop:2.0.18")
    testImplementation(testFixtures(project(":account")))
}
