import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType

plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "2.4.21"
    id("org.jetbrains.intellij.platform") version "2.20.1"
}

group = "dev.redwest"
version = "0.2.0"

repositories {
    mavenCentral()

    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        val localPlatformPath = providers.gradleProperty("localPlatformPath").orNull
        val platformVersion = providers.gradleProperty("platformVersion").getOrElse("2026.3")

        if (localPlatformPath != null) {
            local(localPlatformPath)
        } else {
            create(IntelliJPlatformType.WebStorm, platformVersion)
        }
    }

    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        // Use JVM default methods instead of generating delegating bridges in implementing
        // classes: the bridges call ToolWindowFactory's @ApiStatus.Internal default methods
        // (getAnchor/getIcon/manage), which fails :verifyPlugin with INTERNAL_API_USAGES.
        freeCompilerArgs.add("-Xjvm-default=all")
    }
}

val changeNotesFromChangelog = providers.fileContents(layout.projectDirectory.file("CHANGELOG.md")).asText.map { markdown ->
    Regex("(?ms)^## .*?(?=^## |\\z)").find(markdown)?.value?.trim().orEmpty()
}

intellijPlatform {
    pluginConfiguration {
        id = "dev.redwest.tree-lint"
        name = "Tree-lint"
        version = project.version.toString()
        changeNotes = changeNotesFromChangelog

        ideaVersion {
            sinceBuild = "251"
            untilBuild = "263.*"
        }
    }

    signing {
        certificateChain = providers.environmentVariable("CERTIFICATE_CHAIN")
        privateKey = providers.environmentVariable("PRIVATE_KEY")
        password = providers.environmentVariable("PRIVATE_KEY_PASSWORD")
    }

    publishing {
        token = providers.environmentVariable("PUBLISH_TOKEN")
        channels = listOf("default")
    }

    pluginVerification {
        ides {
            recommended()
        }
    }
}
