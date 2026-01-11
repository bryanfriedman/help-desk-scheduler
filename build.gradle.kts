import org.gradle.api.tasks.bundling.War

plugins {
    id("java")
    id("war")
    id("org.openrewrite.rewrite") version "latest.release"
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(8))
    }
}

repositories {
    mavenCentral()
}

rewrite {
    activeRecipe("com.bryanfriedman.rewrite.UpgradeHDS")
    exclusion("recipes/**")
    exclusion("archive/**")
}

dependencies {
    // OpenRewrite runtime on the 'rewrite' configuration
    rewrite(platform("org.openrewrite.recipe:rewrite-recipe-bom:latest.release"))
    rewrite("org.openrewrite.recipe:rewrite-migrate-java")
    rewrite(project(":recipes"))

    implementation("javax.servlet:servlet-api:2.3")
    implementation("javax.servlet:jstl:1.0")
    implementation("com.sun.mail:javax.mail:1.6.2")
    implementation(files("libs/struts.jar"))
}

tasks.withType<JavaCompile>().configureEach {
    exclude("hds/auth/**")
}


tasks.named<War>("war") {
    destinationDirectory = layout.buildDirectory.dir("dist")
    archiveFileName.set("hds.war")
}