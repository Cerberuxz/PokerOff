plugins {
    kotlin("jvm")
    application
}

repositories { mavenCentral() }

dependencies {
    testImplementation(kotlin("test"))
}

kotlin { jvmToolchain(17) }

application { mainClass.set("poker.engine.MainKt") }

tasks.test { useJUnitPlatform() }
