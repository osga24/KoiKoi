plugins {
    `java-library`
}

java.toolchain.languageVersion = JavaLanguageVersion.of(25)

repositories { mavenCentral() }

dependencies {
    api("org.apache.commons:commons-csv:1.14.1")

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test { useJUnitPlatform() }
