plugins {
    `java-test-fixtures`
}

dependencies {
    implementation(project(":core"))
    implementation("com.google.code.gson:gson:2.15.0")
    implementation("com.googlecode.libphonenumber:libphonenumber:9.0.46")
}
