plugins {
    `java-test-fixtures`
}

dependencies {
    implementation(project(":core"))
    implementation("com.google.code.gson:gson:2.15.0")
    implementation("com.electronwill.night-config:toml:3.9.0")
    testImplementation(testFixtures(project(":account")))
}
