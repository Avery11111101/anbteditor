plugins {
    id("net.fabricmc.fabric-loom") version "1.20.2"
}

val mcVersion = property("minecraft_version").toString()

version = "${property("mod_version")}+mc$mcVersion"
group = property("maven_group").toString()

base {
    archivesName.set("${property("mod_id")}-fabric-$mcVersion")
}

repositories {
    mavenCentral()
}

dependencies {
    minecraft("com.mojang:minecraft:$mcVersion")
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")
}

java {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
    withSourcesJar()
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
    options.encoding = "UTF-8"
}

tasks.processResources {
    val props = mapOf(
        "version" to project.version.toString(),
        "mc_version" to mcVersion,
        "loader_version" to project.property("loader_version").toString(),
        "mod_id" to project.property("mod_id").toString(),
        "mod_name" to project.property("mod_name").toString()
    )
    inputs.properties(props)
    filesMatching("fabric.mod.json") {
        expand(props)
    }
}
