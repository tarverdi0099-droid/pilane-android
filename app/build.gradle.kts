
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

fun configString(name: String, default: String): String {
    return (project.findProperty(name) as? String)
        ?.takeIf { it.isNotBlank() }
        ?: default
}

fun configBoolean(name: String, default: Boolean): Boolean {
    return configString(name, default.toString()).toBoolean()
}

fun configInt(name: String, default: Int): Int {
    return configString(name, default.toString()).toIntOrNull() ?: default
}

fun buildConfigString(value: String): String {
    return "\"" + value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r") + "\""
}

val appId = configString("APP_ID", "ir.pilane.app")
val appLabel = configString("APP_LABEL", "پیلانه")
val appVersionName = configString("APP_VERSION_NAME", "1.0.0")
val appVersionCode = configInt("APP_VERSION_CODE", 1)
val appUrl = configString("APP_URL", "https://pilane.ir")

android {
    namespace = "ir.pilane.app"
    compileSdk = 35

    defaultConfig {
        applicationId = appId

        minSdk = 23
        targetSdk = 35

        versionCode = appVersionCode
        versionName = appVersionName

        manifestPlaceholders["appLabel"] = appLabel
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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

    defaultConfig {
        buildConfigField(
            "String",
            "SITE_URL",
            buildConfigString(appUrl)
        )

        buildConfigField(
            "String",
            "APP_ORIENTATION",
            buildConfigString(configString("APP_ORIENTATION", "portrait"))
        )

        buildConfigField(
            "String",
            "PRIMARY_COLOR",
            buildConfigString(configString("PRIMARY_COLOR", "#6750A4"))
        )

        buildConfigField(
            "String",
            "STATUS_BAR_COLOR",
            buildConfigString(configString("STATUS_BAR_COLOR", "#6750A4"))
        )

        buildConfigField(
            "String",
            "NAVIGATION_BAR_COLOR",
            buildConfigString(configString("NAVIGATION_BAR_COLOR", "#000000"))
        )

        buildConfigField(
            "String",
            "EXTERNAL_LINKS_MODE",
            buildConfigString(configString("EXTERNAL_LINKS_MODE", "browser"))
        )

        buildConfigField(
            "String",
            "CACHE_MODE",
            buildConfigString(configString("CACHE_MODE", "default"))
        )

        buildConfigField(
            "String",
            "MIXED_CONTENT_MODE",
            buildConfigString(configString("MIXED_CONTENT_MODE", "never"))
        )

        buildConfigField(
            "String",
            "OFFLINE_MESSAGE",
            buildConfigString(configString("OFFLINE_MESSAGE", "اتصال اینترنت برقرار نیست."))
        )

        buildConfigField(
            "String",
            "LOADING_BACKGROUND_COLOR",
            buildConfigString(configString("LOADING_BACKGROUND_COLOR", "#FFFFFF"))
        )

        buildConfigField(
            "String",
            "CUSTOM_USER_AGENT",
            buildConfigString(configString("CUSTOM_USER_AGENT", ""))
        )

        buildConfigField("boolean", "FULLSCREEN", configBoolean("FULLSCREEN", false).toString())
        buildConfigField("boolean", "WEBVIEW_ENABLED", configBoolean("WEBVIEW_ENABLED", true).toString())
        buildConfigField("boolean", "JAVASCRIPT_ENABLED", configBoolean("JAVASCRIPT_ENABLED", true).toString())
        buildConfigField("boolean", "COOKIE_ENABLED", configBoolean("COOKIE_ENABLED", true).toString())
        buildConfigField("boolean", "THIRD_PARTY_COOKIES_ENABLED", configBoolean("THIRD_PARTY_COOKIES_ENABLED", true).toString())
        buildConfigField("boolean", "DOM_STORAGE_ENABLED", configBoolean("DOM_STORAGE_ENABLED", true).toString())
        buildConfigField("boolean", "DATABASE_STORAGE_ENABLED", configBoolean("DATABASE_STORAGE_ENABLED", true).toString())
        buildConfigField("boolean", "FILE_UPLOAD_ENABLED", configBoolean("FILE_UPLOAD_ENABLED", true).toString())
        buildConfigField("boolean", "FILE_DOWNLOAD_ENABLED", configBoolean("FILE_DOWNLOAD_ENABLED", true).toString())
        buildConfigField("boolean", "MEDIA_AUTOPLAY", configBoolean("MEDIA_AUTOPLAY", true).toString())
        buildConfigField("boolean", "ZOOM_ENABLED", configBoolean("ZOOM_ENABLED", true).toString())
        buildConfigField("boolean", "KEEP_SCREEN_ON", configBoolean("KEEP_SCREEN_ON", false).toString())
        buildConfigField("boolean", "PULL_TO_REFRESH", configBoolean("PULL_TO_REFRESH", false).toString())
        buildConfigField("boolean", "OFFLINE_ENABLED", configBoolean("OFFLINE_ENABLED", true).toString())
        buildConfigField("boolean", "CLEAR_CACHE", configBoolean("CLEAR_CACHE", false).toString())
        buildConfigField("boolean", "TEL_SMS_MAILTO_ENABLED", configBoolean("TEL_SMS_MAILTO_ENABLED", true).toString())

        buildConfigField("int", "TEXT_ZOOM", configInt("TEXT_ZOOM", 100).toString())
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.10.0")
}
