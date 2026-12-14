import java.io.File
import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.intellij.platform")
    id("org.jetbrains.changelog")
}

dependencies {
    testImplementation("junit:junit:4.13.2")

    intellijPlatform {
        intellijIdea(providers.gradleProperty("platformVersion").getOrElse("2026.2.6"))
        testFramework(TestFrameworkType.Platform)
    }
}

val jetbrainsTokenPath = System.getProperty("user.home") + "/.config/ops-agent/jetbrains/token"

intellijPlatform {
    pluginConfiguration {
        ideaVersion {
            sinceBuild = "262"
            untilBuild = provider { null }
        }
    }

    pluginVerification {
        ides {
            recommended()
        }
    }

    publishing {
        token = providers.fileContents(layout.projectDirectory.file(jetbrainsTokenPath))
            .asText
            .map { it.trim() }
    }
}

tasks.named("publishPlugin") {
    val tokenPath = jetbrainsTokenPath
    doFirst {
        if (!File(tokenPath).isFile) {
            throw GradleException("token file missing: $tokenPath")
        }
    }
}
