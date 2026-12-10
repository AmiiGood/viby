import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Jinx para Windows (y, de paso, Linux para probar): Compose para escritorio.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.desktop)
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

/** FFmpeg trae código nativo: solo el del sistema donde se compila (Windows en tu laptop). */
val plataforma: String = run {
    val os = System.getProperty("os.name").lowercase()
    when {
        "win" in os -> "windows-x86_64"
        "mac" in os -> if (System.getProperty("os.arch") == "aarch64") "macosx-arm64" else "macosx-x86_64"
        else -> "linux-x86_64"
    }
}

/** Las librerías nativas de FFmpeg (DLL en Windows) para el sistema donde se compila. */
val nativos: Configuration by configurations.creating

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(libs.compose.icons.extended)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.okhttp)
    implementation(libs.org.json)
    implementation(libs.jaudiotagger.desktop)
    // Solo FFmpegFrameGrabber: sin OpenCV ni el resto de lo que javacv arrastra.
    implementation(libs.javacv) { isTransitive = false }
    implementation(libs.ffmpeg)
    implementation(libs.javacpp)
    // Lo nativo no va en el classpath: se desempaca aquí al compilar (ver prepararNativos).
    nativos(variantOf(libs.ffmpeg) { classifier(plataforma) })
    nativos(variantOf(libs.javacpp) { classifier(plataforma) })
    testImplementation(libs.junit)
}

/*
 * Las DLL de FFmpeg van ya desempacadas dentro de la app. Si no, JavaCPP las escribe
 * en la carpeta del usuario al reproducir y las carga de ahí: los antivirus lo ven
 * como un programa que suelta y ejecuta DLLs (falso positivo de ransomware).
 * Los ejecutables ffmpeg/ffprobe que vienen en el paquete no se usan y se quedan fuera.
 */
val prepararNativos by tasks.registering(Sync::class) {
    from(nativos.elements.map { jars -> jars.map { zipTree(it) } }) {
        include("org/bytedeco/**/$plataforma/**")
        exclude("**/ffmpeg", "**/ffprobe", "**/*.exe")
        eachFile { path = name }
        includeEmptyDirs = false
    }
    into(layout.buildDirectory.dir("nativos/common/nativos"))
}

compose.desktop {
    application {
        mainClass = "com.sweetcode.viby.escritorio.MainKt"
        jvmArgs += listOf(
            "-Dfile.encoding=UTF-8",
            // Mac: barra de título oscura, como el resto de la app (en Windows se ignora).
            "-Dapple.awt.application.appearance=NSAppearanceNameDarkAqua",
        )
        nativeDistributions {
            appResourcesRootDir.set(layout.buildDirectory.dir("nativos"))
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Dmg)
            packageName = "Jinx"
            packageVersion = "1.0.1"
            description = "Tu música con Jinx"
            vendor = "SweetCode"
            // java.prefs/java.sql: los usan librerías; jdk.unsupported: JavaCPP.
            modules("java.prefs", "java.sql", "java.naming", "jdk.unsupported", "jdk.crypto.ec")
            macOS {
                bundleID = "com.sweetcode.viby.escritorio"
                dockName = "Jinx"
                appCategory = "public.app-category.music"
                iconFile.set(project.file("src/main/resources/jinx.icns"))
            }
            windows {
                menu = true
                shortcut = true
                dirChooser = true
                perUserInstall = true
                menuGroup = "Jinx"
                // Fijo: así una versión nueva reemplaza a la anterior al instalar.
                upgradeUuid = "6b2f1d4e-3a8c-4f6e-9d1b-7c5a2e8f0b31"
                iconFile.set(project.file("src/main/resources/jinx.ico"))
            }
        }
    }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(prepararNativos) }
