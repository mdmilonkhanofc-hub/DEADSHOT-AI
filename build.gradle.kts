plugins {
    id("com.android.application") version "9.4.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
    id("com.google.devtools.ksp") version "2.2.10-2.0.2" apply false
    id("org.cyclonedx.bom") version "3.6.1"
}

allprojects {
    group = "com.deadshot.ai"
    version = "0.1.0-foundation"

    // Pin vulnerable transitive libraries across runtime, compiler and Android build-tool configurations.
    configurations.configureEach {
        resolutionStrategy.force(
            "com.google.guava:guava:33.7.2-android",
            "org.apache.commons:commons-lang3:3.18.0",
            "org.apache.httpcomponents:httpclient:4.5.13",
            "org.apache.httpcomponents:httpmime:4.5.13",
            "org.bouncycastle:bcpkix-jdk18on:1.85",
            "org.bouncycastle:bcprov-jdk18on:1.85",
            "org.bouncycastle:bcutil-jdk18on:1.85"
        )
    }
}
