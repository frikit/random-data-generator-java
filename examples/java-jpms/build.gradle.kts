plugins {
    base
}

tasks.register("verifyJpms") {
    group = "verification"
    description = "Runs the named-module consumers of the jackson and junit automatic modules."
    dependsOn(":jackson-consumer:run", ":junit-consumer:run")
}
