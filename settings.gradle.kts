plugins {
    // 本機沒有 JDK 25 時自動下載
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "koikoi"
include("core", "server")
