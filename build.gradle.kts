plugins {
    java
    id("com.gradleup.shadow") version "8.3.0"
}

group = "pl.twojserwer"
version = "1.0.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT")
    implementation("net.dv8tion:JDA:5.2.1") {
        exclude(module = "opus-java")
    }
}

tasks {
    shadowJar {
        archiveBaseName.set("DiscordAvatarGate")
        archiveClassifier.set("")
        mergeServiceFiles()
    }
    build {
        dependsOn(shadowJar)
    }
}