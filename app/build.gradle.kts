plugins {
    // AGP 9.0 は Kotlin Gradle Plugin を内部で適用済み。
    // ここで org.jetbrains.kotlin.android を重ねると
    // "Cannot add extension with name 'kotlin'" で落ちる。書かないのが正解。
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.aki.tasktimer"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.aki.tasktimer"
        minSdk = 34
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            // 個人利用。Play ストアに出さないので debug 鍵で署名する。
            // 同じ鍵で作り続けないと上書きインストールできないため、~/.android/debug.keystore は消さない。
            signingConfig = signingConfigs.getByName("debug")
            // 個人利用。R8 の難読化はリフレクション絡みが壊れる原因になるだけなので入れない。
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        // 設定画面の「日またぎのテスト記録を作る」をデバッグビルドだけに出すため BuildConfig.DEBUG が要る。
        buildConfig = true
    }

    androidResources {
        // 図鑑の画像 JSON を無圧縮のまま同梱し、読み込み時の解凍待ちを無くす。
        noCompress += "json"
    }
}

// worktree で pack 画像をコピーし忘れたまま APK を作らないための検知。
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }.configureEach {
    doFirst {
        val local = file("src/main/assets/pack/pk/6.jpg")
        val parentMain = rootProject.projectDir.resolve("../../app/src/main/assets/pack/pk/6.jpg")
        if (!local.exists() && parentMain.exists()) {
            throw GradleException("pack 画像が未コピーです。親リポジトリから app/src/main/assets/pack/{back.jpg,cov,pk,sets} をコピーしてからビルドしてください。")
        }
    }
}

ksp {
    // マイグレーションを書くときに前バージョンのスキーマ JSON が必要になるので出力しておく。
    // 出力先: app/schemas/com.aki.tasktimer.data.db.TaskTimerDatabase/1.json
    arg("room.schemaLocation", "$projectDir/schemas")
}

kotlin {
    compilerOptions {
        // compileOptions（Java 17）と揃えないと
        // "Inconsistent JVM-target compatibility" でビルドが落ちる。
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)

    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)

    implementation(libs.kotlinx.coroutines.core)

    // Notion 同期（Phase 2.5）。バックグラウンド送信と設定の永続化。
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.okhttp)

    // 2秒動画。撮影だけ CameraX、再生は Android の VideoView。
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.video)
    implementation(libs.androidx.camera.view)

    // 2秒動画の再生。TextureView に描くので Compose の角丸の中でも映像が消えない。
    implementation(libs.androidx.media3.exoplayer)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    // Notion に送る JSON の組み立てを JVM でテストするため。android.jar の org.json はスタブなので実体を足す。
    testImplementation(libs.org.json)
}
