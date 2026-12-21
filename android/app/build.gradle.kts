import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

// Rust 核心（crates/omniget-mobile）编出来的东西：各 ABI 的 libomniget_mobile.so 和 UniFFI 生成的 Kotlin 绑定。
// 由 scripts/mobile/build-rust-android.sh 生成到仓库根的 target/mobile/，不入库。
val mobileOut = rootProject.layout.projectDirectory.dir("../target/mobile")
val coreJniLibs = mobileOut.dir("jniLibs")
val coreKotlin = mobileOut.dir("kotlin")

// Release signing. The keystore and its passwords never live in the repository. They come from
// android/keystore.properties (ignored by git) or from environment variables:
//   storeFile / TAKARAGET_KEYSTORE, storePassword / TAKARAGET_KEYSTORE_PASSWORD,
//   keyAlias / TAKARAGET_KEY_ALIAS, keyPassword / TAKARAGET_KEY_PASSWORD
// Without them the release build falls back to the debug key, so anyone can still build it.
val keystoreProps = Properties().apply {
  val f = rootProject.file("keystore.properties")
  if (f.isFile) f.inputStream().use { load(it) }
}
fun signingValue(prop: String, env: String): String? =
  keystoreProps.getProperty(prop)?.takeIf { it.isNotBlank() } ?: System.getenv(env)?.takeIf { it.isNotBlank() }
val releaseStoreFile = signingValue("storeFile", "TAKARAGET_KEYSTORE")
val hasReleaseKey = releaseStoreFile != null && rootProject.file(releaseStoreFile).isFile

android {
  namespace = "wtf.tonho.omniget.app"
  compileSdk = 37
  defaultConfig {
    applicationId = "io.github.ikuiku_dev.takaraget"
    minSdk = 26
    targetSdk = 36
    versionCode = 1
    versionName = "0.1.0"
  }
  signingConfigs {
    if (hasReleaseKey) {
      create("release") {
        storeFile = rootProject.file(releaseStoreFile!!)
        storePassword = signingValue("storePassword", "TAKARAGET_KEYSTORE_PASSWORD")
        keyAlias = signingValue("keyAlias", "TAKARAGET_KEY_ALIAS")
        keyPassword = signingValue("keyPassword", "TAKARAGET_KEY_PASSWORD")
      }
    }
  }
  buildTypes {
    // Release build: R8 (minify + shrink resources). Debug dex is ~35 MB and debug Compose is much slower.
    getByName("release") {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = if (hasReleaseKey) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    // 关于页显示版本号
    buildConfig = true
  }
  // Rust 核心和下载引擎都只编了 arm64-v8a、x86_64（M1.md 第 7 节、M3-android-engine.md 第 9 节）：按 ABI 分包，
  // 别的 ABI（JNA 自带的那些）不打进去，那些手机装上就崩
  splits {
    abi {
      isEnable = true
      reset()
      include("arm64-v8a", "x86_64")
      isUniversalApk = false
    }
  }
  packaging {
    // = extractNativeLibs=true：引擎的 yt-dlp、ffmpeg 等是 lib*.so，要解压到原生库目录才能执行
    jniLibs { useLegacyPackaging = true }
  }
  sourceSets {
    getByName("main") {
      kotlin.directories.add(coreKotlin.asFile.path)
      jniLibs.directories.add(coreJniLibs.asFile.path)
    }
    // sample inputs for every tool, shared by the computer tests (test) and the phone tests (androidTest)
    getByName("test") { kotlin.directories.add("src/sharedTest/kotlin") }
    getByName("androidTest") { kotlin.directories.add("src/sharedTest/kotlin") }
  }
  defaultConfig { testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
  testOptions { unitTests.isIncludeAndroidResources = true }
}

// 编译前检查 Rust 核心和绑定在不在；缺了就停下，告诉人跑哪个脚本
val checkOmniGetCore = tasks.register("checkOmniGetCore") {
  val so = coreJniLibs.file("arm64-v8a/libomniget_mobile.so").asFile
  val so86 = coreJniLibs.file("x86_64/libomniget_mobile.so").asFile
  val bindings = coreKotlin.file("uniffi/omniget_mobile/omniget_mobile.kt").asFile
  val tls = coreKotlin.file("wtf/tonho/omniget/core/OmniGetTls.kt").asFile
  val maven = mobileOut.dir("maven/org/rustls/rustls-platform-verifier").asFile
  inputs.files(so, so86, bindings, tls).optional()
  doLast {
    val missing = listOf(so, so86, bindings, tls, maven).filterNot { it.exists() }
    if (missing.isNotEmpty()) {
      throw GradleException(
        "缺少 Rust 核心或 Kotlin 绑定：\n" + missing.joinToString("\n") { "  $it" } +
          "\n先在仓库根目录跑 scripts/mobile/build-rust-android.sh（生成 target/mobile/jniLibs、kotlin、maven）",
      )
    }
  }
}
tasks.named("preBuild") { dependsOn(checkOmniGetCore) }

dependencies {
  implementation(project(":glass"))
  // 下载引擎（Python + yt-dlp + QuickJS + FFmpeg），同事负责的模块
  implementation(project(":engine"))
  implementation(libs.activity.compose)
  implementation(libs.core.ktx)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.compose.ui.tooling.preview)
  debugImplementation(libs.compose.ui.tooling)
  // UniFFI 生成的 Kotlin 绑定通过 JNA 调 .so（Apache-2.0 / LGPL-2.1 双许可，用 Apache-2.0）
  implementation("net.java.dev.jna:jna:5.17.0@aar")
  // 扫配对二维码：CameraX 取景（Apache-2.0）+ ZXing 解码（Apache-2.0，只用 core，纯 Java、不联网）
  implementation("androidx.camera:camera-camera2:1.5.0")
  implementation("androidx.camera:camera-lifecycle:1.5.0")
  implementation("androidx.camera:camera-view:1.5.0")
  implementation("com.google.zxing:core:3.5.3")
  // Rust 用系统证书校验的 Kotlin 部分（MIT / Apache-2.0），本地 Maven 仓库见 settings.gradle.kts
  implementation("org.rustls:rustls-platform-verifier:0.2.0")
  // 工具：音乐、视频播放器（ExoPlayer）和「剪辑室」（Transformer：剪切、改画幅、加标题，硬件编码，Apache-2.0）
  implementation("androidx.media3:media3-exoplayer:1.11.1")
  implementation("androidx.media3:media3-ui:1.11.1")
  implementation("androidx.media3:media3-transformer:1.11.1")
  implementation("androidx.media3:media3-effect:1.11.1")
  // 工具目录、JSON、参数的纯 JVM 单元测试
  testImplementation("junit:junit:4.13.2")
  // ToolActionsTest: the real Rust core built for the computer, through JNA (the jar has the desktop JNA library),
  // and throwaway SFTP / FTP servers for the file-transfer tool (Apache-2.0, tests only)
  testImplementation("net.java.dev.jna:jna:5.17.0")
  testImplementation("org.apache.sshd:sshd-sftp:2.21.0")
  testImplementation("org.apache.ftpserver:ftpserver-core:1.2.1")
  testImplementation("org.slf4j:slf4j-nop:2.0.17")
  // ToolScreensTest: every tool's screen opened in Robolectric (tests only)
  testImplementation("org.robolectric:robolectric:4.18.1")
  testImplementation(platform(libs.compose.bom))
  testImplementation("androidx.compose.ui:ui-test-junit4")
  debugImplementation("androidx.compose.ui:ui-test-manifest")
  testImplementation("androidx.test:core:1.7.0")
  testImplementation("androidx.test.ext:junit:1.3.0")
  // ToolsOnDeviceTest: the same checks on a real phone (./gradlew :app:connectedDebugAndroidTest)
  androidTestImplementation("junit:junit:4.13.2")
  androidTestImplementation("androidx.test:core:1.7.0")
  androidTestImplementation("androidx.test:runner:1.7.0")
  androidTestImplementation("androidx.test.ext:junit:1.3.0")
  androidTestImplementation(platform(libs.compose.bom))
  androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}

// ToolActionsTest loads target/debug/libomniget_mobile.so (cargo build -p omniget-mobile --lib).
// Network actions against the real services: ./gradlew :app:testDebugUnitTest -Ptakaraget.network=true
tasks.withType<Test>().configureEach {
  systemProperty("jna.library.path", rootProject.layout.projectDirectory.dir("../target/debug").asFile.path)
  systemProperty("takaraget.network", providers.gradleProperty("takaraget.network").getOrElse("false"))
  testLogging { showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

if (!hasReleaseKey) {
  logger.warn("TakaraGet: no release keystore configured (android/keystore.properties or TAKARAGET_KEYSTORE); release APK is signed with the debug key")
}
