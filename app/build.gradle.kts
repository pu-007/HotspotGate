plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.hotspotgate.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.hotspotgate.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "2.5.0-chopin-preview"
    }

    buildTypes {
        release {
            // Compose 在没优化过的包里慢得多：同一个首页，debug 包每次刷新会掉帧，release 包才是真实手感
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // 跟 debug 包用同一把钥匙：手上装着旧版 debug 包的，可以直接覆盖安装，配置和流量记录都在
            signingConfig = signingConfigs.getByName("debug")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    ksp {
        arg("room.schemaLocation", "$projectDir/schemas")
        arg("room.generateKotlin", "true")
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    // 桥接 dex 是构建产物，跟手写的 assets 放在两处，别混
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("systemBridge/assets"))
}

// ---------------------------------------------------------------------------
// root 侧的 telephony 桥
//
// SystemBridge 要用 `app_process` 以 root 跑起来，所以它必须是一个**独立的小 dex**：
// 拿整包 apk 当 CLASSPATH 试过，app_process 秒退（Killed）——Compose 那套 dex 太大。
// 于是这里把它单独 javac + d8 成一个几 KB 的 dex，塞进 assets，运行时释放出来跑。
// ---------------------------------------------------------------------------

val bridgeClassesDir = layout.buildDirectory.dir("systemBridge/classes")
val bridgeDexDir = layout.buildDirectory.dir("systemBridge/dex")
val bridgeAssetsDir = layout.buildDirectory.dir("systemBridge/assets")

val androidJar = providers.provider {
    android.sdkDirectory.resolve("platforms/android-${android.compileSdk}/android.jar")
}
val d8Jar = providers.provider {
    android.sdkDirectory.resolve("build-tools/${android.buildToolsVersion}/lib/d8.jar")
}

val compileSystemBridge by tasks.registering(JavaCompile::class) {
    description = "编译 root 侧 telephony 桥的 Java 源码"
    source = fileTree("src/systemBridge/java")
    classpath = files(androidJar)
    destinationDirectory.set(bridgeClassesDir)
    options.release.set(17)
    // 只用反射 + framework 类，不需要模块路径推断；开着会跟 android.jar 打架
    modularity.inferModulePath.set(false)
}

val dexSystemBridge by tasks.registering(JavaExec::class) {
    description = "把 telephony 桥转成 dex"
    dependsOn(compileSystemBridge)
    inputs.dir(bridgeClassesDir)
    outputs.dir(bridgeDexDir)

    classpath = files(d8Jar)
    mainClass.set("com.android.tools.r8.D8")
    doFirst {
        val out = bridgeDexDir.get().asFile.apply { mkdirs() }
        val classes = fileTree(bridgeClassesDir).matching { include("**/*.class") }
        args = listOf(
            "--min-api", android.defaultConfig.minSdk.toString(),
            "--lib", androidJar.get().absolutePath,
            "--output", out.absolutePath,
        ) + classes.files.map { it.absolutePath }
    }
}

/** d8 只会往输出目录里写 classes.dex，改个名字免得跟别的 dex 混淆。 */
val systemBridgeAsset by tasks.registering(Copy::class) {
    dependsOn(dexSystemBridge)
    from(bridgeDexDir) {
        include("classes.dex")
        rename { "system-bridge.dex" }
    }
    into(bridgeAssetsDir)
}

tasks.named("preBuild") { dependsOn(systemBridgeAsset) }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.zxing.core)
    implementation(libs.nanohttpd)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
}
