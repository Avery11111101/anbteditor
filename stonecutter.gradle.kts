plugins {
    id("dev.kikugie.stonecutter")
}
stonecutter active "26.4"

tasks.register("chiseledBuild") {
    group = "project"
    dependsOn(stonecutter.tasks.names("build").map { it.values })
}
