plugins {
    `java-library`
    jacoco
    alias(libs.plugins.run.paper)
    alias(libs.plugins.spotless)
}

group = "io.github.xreatlabz"
version = "0.1.0-SNAPSHOT"
description = "Minecraft practice core plugin for Modern Paper 1.21.11"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
    withSourcesJar()
}

dependencyLocking {
    lockAllConfigurations()
}

dependencies {
    compileOnly(libs.paper.api)

    implementation(libs.hikaricp)
    implementation(libs.flyway.core)
    implementation(libs.flyway.database.postgresql)
    runtimeOnly(libs.postgresql)
    runtimeOnly(libs.sqlite.jdbc)

    testImplementation(libs.paper.api)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.mockbukkit)
    testImplementation(libs.testcontainers.junit.jupiter)
    testImplementation(libs.testcontainers.postgresql)
    testRuntimeOnly(libs.junit.platform.launcher)
}

jacoco {
    toolVersion = libs.versions.jacoco.get()
}

spotless {
    java {
        target("src/**/*.java")
        trimTrailingWhitespace()
        endWithNewline()
    }

    kotlinGradle {
        target("*.gradle.kts")
        trimTrailingWhitespace()
        endWithNewline()
    }

    format("misc") {
        target(
            "*.md",
            ".gitignore",
            ".github/**/*.yml",
            ".github/**/*.yaml",
            "docs/**/*.md",
            "gradle/**/*.toml",
            "scripts/**/*.sh",
            "src/main/resources/**/*.yml",
            "src/main/resources/**/*.yaml",
        )
        trimTrailingWhitespace()
        endWithNewline()
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
    options.compilerArgs.addAll(listOf("-Xlint:deprecation", "-Xlint:unchecked"))
}

tasks.processResources {
    filteringCharset = "UTF-8"
    val props = mapOf(
        "version" to project.version,
        "hikari" to libs.versions.hikaricp.get(),
        "flyway" to libs.versions.flyway.get(),
        "postgres" to libs.versions.postgresql.get(),
        "sqlite" to libs.versions.sqlite.jdbc.get(),
    )
    inputs.properties(props)
    filesMatching("plugin.yml") {
        expand(props)
    }
}

tasks.test {
    useJUnitPlatform()
    val runtimeLibraries = listOf(libs.hikaricp, libs.flyway.core, libs.flyway.database.postgresql, libs.postgresql, libs.sqlite.jdbc)
    systemProperty("revprac.libraries", runtimeLibraries.joinToString(",") { it.get().toString() })
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports {
        xml.required.set(true)
        html.required.set(true)
    }
}

tasks.jar {
    archiveBaseName.set("RevPrac")
}

tasks.runServer {
    minecraftVersion("1.21.11")
}
