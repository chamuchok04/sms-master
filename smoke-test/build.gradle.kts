plugins { kotlin("jvm") version "1.9.25" }
repositories { mavenCentral() }
dependencies {
    testImplementation(files("/home/user/work/app-src/build/libs/sms-manager.jar"))
    testImplementation(files("/opt/dl/androidall/android-api.jar"))
    testImplementation("org.jetbrains.kotlin:kotlin-stdlib:1.9.25")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1") { exclude(group = "androidx.test"); exclude(group = "androidx.test.espresso"); exclude(module = "nativeruntime-dist-compat") }
    testImplementation(files("/opt/dl/ndc/nativeruntime-dist-compat-1.0.20.jar"))
}
kotlin { jvmToolchain(21) }
tasks.test {
    testLogging { events("passed", "failed", "skipped"); showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    systemProperty("robolectric.logging", "stdout")
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", "/opt/dl/robo-sdk")
    systemProperty("robolectric.usePreinstrumentedJars", "false")
    systemProperty("robolectric.enabledSdks", "36")
    jvmArgs("-Xmx3g")
    systemProperty("render.dir", "/tmp/render")
    filter { if (project.hasProperty("renderOnly")) includeTestsMatching("RenderTest") }
}
tasks.register<Copy>("deps") { from(configurations.testRuntimeClasspath); into("build/deps") }
