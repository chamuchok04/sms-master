import org.jetbrains.kotlin.gradle.dsl.JvmTarget
plugins { kotlin("jvm") version "1.9.25" }
val androidJar = providers.gradleProperty("androidJar").get()
sourceSets["main"].java.srcDir("build/gen")
dependencies {
    compileOnly(files(androidJar))
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
}
java { sourceCompatibility = JavaVersion.VERSION_1_8; targetCompatibility = JavaVersion.VERSION_1_8 }
tasks.withType<JavaCompile> { options.release.set(8) }
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_1_8)
        freeCompilerArgs.addAll("-Xlambdas=class", "-Xsam-conversions=class", "-Xstring-concat=inline", "-Xjdk-release=1.8", "-Xno-param-assertions", "-Xno-call-assertions", "-Xno-receiver-assertions")
    }
}
tasks.test { useJUnit() }
val copyRuntime by tasks.registering(Copy::class) { from(configurations.runtimeClasspath); into("build/runtime-libs") }
