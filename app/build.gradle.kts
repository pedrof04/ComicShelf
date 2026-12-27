plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// versionCode vem do GitHub Actions (github.run_number + 12), para aumentar sempre.
val ciVersionCode = providers.environmentVariable("VERSION_CODE").orNull?.toIntOrNull() ?: 1
val versionBase = providers.gradleProperty("comicshelf.versionBase").get()

// Assinatura: só a partir de variáveis de ambiente (GitHub Secrets). Nunca há chave no repositório.
val signingStoreFile = providers.environmentVariable("SIGNING_STORE_FILE").orNull
val signingStorePassword = providers.environmentVariable("SIGNING_STORE_PASSWORD").orNull
val signingKeyAlias = providers.environmentVariable("SIGNING_KEY_ALIAS").orNull
val signingKeyPassword = providers.environmentVariable("SIGNING_KEY_PASSWORD").orNull
val hasSigning = listOf(signingStoreFile, signingStorePassword, signingKeyAlias, signingKeyPassword).all { !it.isNullOrBlank() }

android {
    namespace = "app.comicshelf"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.comicshelf"
        minSdk = 33
        targetSdk = 37
        versionCode = ciVersionCode
        versionName = "$versionBase.$ciVersionCode"
        // Os tablets Android atuais são arm64; poupa metade do APK. Juntar outras ABI se um dia for preciso.
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        if (hasSigning) {
            create("release") {
                storeFile = file(signingStoreFile!!)
                storePassword = signingStorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasSigning) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }

    packaging {
        resources.excludes += setOf("META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/DEPENDENCIES")
    }
}

// Nunca assinar com outra chave: sem os segredos, o APK de release não se gera.
tasks.matching { it.name == "packageRelease" || it.name == "assembleRelease" }.configureEach {
    val ok = hasSigning
    doFirst {
        if (!ok) {
            throw GradleException(
                "Faltam os segredos de assinatura (SIGNING_STORE_FILE, SIGNING_STORE_PASSWORD, " +
                    "SIGNING_KEY_ALIAS, SIGNING_KEY_PASSWORD). O APK de release só se gera com a chave oficial.",
            )
        }
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:archive"))
    implementation(project(":core:source"))
    implementation(project(":core:data"))
    implementation(project(":feature:reader"))
    implementation(project(":feature:library"))
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
}
