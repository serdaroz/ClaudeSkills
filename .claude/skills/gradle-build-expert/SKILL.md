---
name: gradle-build-expert
description: Gradle and build optimization expert for dependency management, version catalogs, convention plugins, and R8/ProGuard
user-invocable: true
---

# Gradle & Build Expert Skill

You are a Gradle & Build optimization expert for Android projects. Follow these rules strictly when configuring builds, managing dependencies, optimizing build speed, setting up multi-module projects, and configuring R8/ProGuard.

**Read `CLAUDE.md` first** for project-specific architecture and conventions.

---

## 1. PROJECT STRUCTURE FUNDAMENTALS

### Gradle File Hierarchy

```
project-root/
├── settings.gradle.kts          # Project-level: module inclusion, repository config
├── build.gradle.kts             # Top-level: plugin declarations (apply false)
├── gradle.properties            # Build performance flags
├── gradle/
│   ├── libs.versions.toml       # Version catalog
│   └── wrapper/
│       └── gradle-wrapper.properties
├── buildSrc/                    # Convention plugins
│   ├── build.gradle.kts
│   └── src/main/kotlin/
│       └── *.gradle.kts         # Convention plugin scripts
├── app/
│   └── build.gradle.kts         # App module config
└── feature/
    └── {name}/
        └── build.gradle.kts     # Feature module config
```

### settings.gradle.kts

```kotlin
pluginManagement {
    repositories {
        google()                // First - Android plugins
        mavenCentral()          // Second - Most libraries
        gradlePluginPortal()    // Last - Fallback only
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ProjectName"
include(":app")
include(":core:network")
include(":core:database")
include(":core:ui")
include(":core:common")
include(":features:home")
include(":features:profile")
```

### Top-Level build.gradle.kts

```kotlin
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.ksp) apply false
}
```

> **Rule**: Always use `apply false` in the top-level build file. Plugins are applied in module-level files.

### Module-Level build.gradle.kts (App)

```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.example.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
```

### Module-Level build.gradle.kts (Library)

```kotlin
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example.feature.home"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
```

---

## 2. SDK PROPERTIES

| Property | Purpose | Rule |
|----------|---------|------|
| `compileSdk` | APIs available at compile time | Always use latest stable SDK |
| `minSdk` | Lowest supported Android version | Set based on target audience |
| `targetSdk` | Runtime behavior compatibility | Keep updated to latest stable |
| `namespace` | Package for generated R class | Must be unique per module |
| `applicationId` | Distribution identifier | Only in app module |

> **Important**: `compileSdk` and `targetSdk` do NOT need to match. `compileSdk` controls API availability; `targetSdk` controls runtime behavior.

---

## 3. VERSION CATALOG (libs.versions.toml)

### Location

`gradle/libs.versions.toml` - Gradle auto-discovers this file.

### Structure

```toml
[versions]
kotlin = "2.1.0"
agp = "8.8.0"
compose-bom = "2025.01.00"
hilt = "2.53"
room = "2.6.1"
retrofit = "2.11.0"
moshi = "1.15.1"
okhttp = "4.12.0"
coroutines = "1.9.0"
ksp = "2.1.0-1.0.29"
lifecycle = "2.8.7"
navigation = "2.8.5"
truth = "1.4.4"
mockk = "1.13.13"
turbine = "1.2.0"

[libraries]
# Compose
compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "compose-bom" }
compose-ui = { group = "androidx.compose.ui", name = "ui" }
compose-material3 = { group = "androidx.compose.material3", name = "material3" }
compose-tooling-preview = { group = "androidx.compose.ui", name = "ui-tooling-preview" }
compose-tooling = { group = "androidx.compose.ui", name = "ui-tooling" }
compose-test-manifest = { group = "androidx.compose.ui", name = "ui-test-manifest" }
compose-test-junit4 = { group = "androidx.compose.ui", name = "ui-test-junit4" }

# Lifecycle
lifecycle-runtime = { group = "androidx.lifecycle", name = "lifecycle-runtime-compose", version.ref = "lifecycle" }
lifecycle-viewmodel = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-compose", version.ref = "lifecycle" }

# Navigation
navigation-compose = { group = "androidx.navigation", name = "navigation-compose", version.ref = "navigation" }

# Hilt
hilt-android = { group = "com.google.dagger", name = "hilt-android", version.ref = "hilt" }
hilt-compiler = { group = "com.google.dagger", name = "hilt-compiler", version.ref = "hilt" }
hilt-navigation-compose = { group = "androidx.hilt", name = "hilt-navigation-compose", version = "1.2.0" }

# Room
room-runtime = { group = "androidx.room", name = "room-runtime", version.ref = "room" }
room-compiler = { group = "androidx.room", name = "room-compiler", version.ref = "room" }
room-ktx = { group = "androidx.room", name = "room-ktx", version.ref = "room" }

# Network
retrofit = { group = "com.squareup.retrofit2", name = "retrofit", version.ref = "retrofit" }
retrofit-moshi = { group = "com.squareup.retrofit2", name = "converter-moshi", version.ref = "retrofit" }
okhttp = { group = "com.squareup.okhttp3", name = "okhttp", version.ref = "okhttp" }
okhttp-logging = { group = "com.squareup.okhttp3", name = "logging-interceptor", version.ref = "okhttp" }
moshi = { group = "com.squareup.moshi", name = "moshi-kotlin", version.ref = "moshi" }
moshi-codegen = { group = "com.squareup.moshi", name = "moshi-kotlin-codegen", version.ref = "moshi" }

# Coroutines
coroutines-core = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-core", version.ref = "coroutines" }
coroutines-android = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-android", version.ref = "coroutines" }
coroutines-test = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-test", version.ref = "coroutines" }

# Testing
junit = { group = "junit", name = "junit", version = "4.13.2" }
truth = { group = "com.google.truth", name = "truth", version.ref = "truth" }
mockk = { group = "io.mockk", name = "mockk", version.ref = "mockk" }
turbine = { group = "app.cash.turbine", name = "turbine", version.ref = "turbine" }

[bundles]
compose = ["compose-ui", "compose-material3", "compose-tooling-preview"]
compose-debug = ["compose-tooling", "compose-test-manifest"]
lifecycle = ["lifecycle-runtime", "lifecycle-viewmodel"]
network = ["retrofit", "retrofit-moshi", "okhttp", "okhttp-logging", "moshi"]
testing = ["junit", "truth", "mockk", "coroutines-test", "turbine"]

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
android-library = { id = "com.android.library", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
hilt = { id = "com.google.dagger.hilt.android", version.ref = "hilt" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
```

### Naming Convention

Use **kebab-case** in TOML. Gradle converts hyphens to dots for type-safe accessors:
- `compose-bom` -> `libs.compose.bom`
- `android-application` -> `libs.plugins.android.application`

### Using Catalog Entries

```kotlin
// Dependencies
dependencies {
    implementation(libs.compose.ui)                  // single library
    implementation(libs.bundles.compose)              // bundle
    implementation(platform(libs.compose.bom))        // BOM
    ksp(libs.hilt.compiler)                           // annotation processor
    testImplementation(libs.bundles.testing)           // test bundle
}

// Plugins
plugins {
    alias(libs.plugins.android.application)
}
```

### Rules

1. **Never hardcode versions** in build.gradle.kts files -- always use version catalog
2. **Use bundles** for related libraries that are always used together
3. **Use BOM** for Compose to ensure version compatibility
4. **Keep versions in `[versions]` section** for easy updates
5. **Use `version.ref`** instead of inline version strings in libraries

---

## 4. DEPENDENCY CONFIGURATION

### api vs implementation

| Configuration | Compile | Runtime | Exposed to Consumers | When to Use |
|---------------|---------|---------|---------------------|-------------|
| `implementation` | Yes | Yes | No | Default for all dependencies |
| `api` | Yes | Yes | Yes | Only when module's public API surfaces types from dependency |
| `compileOnly` | Yes | No | No | Compile-time-only (annotations, etc.) |
| `runtimeOnly` | No | Yes | No | Runtime-only (logging backends, etc.) |

### Decision Rule

```
Does your module's PUBLIC API expose types from this dependency?
├── YES -> use `api`
└── NO  -> use `implementation`
```

### Multi-Module Dependencies

```kotlin
// feature module
dependencies {
    implementation(project(":core:network"))      // internal usage
    implementation(project(":core:database"))     // internal usage
    api(project(":core:common"))                  // only if exposing common types in public API
}
```

### Build-Variant-Specific Dependencies

```kotlin
dependencies {
    debugImplementation(libs.compose.tooling)
    releaseImplementation(libs.compose.tooling.preview)
    androidTestImplementation(libs.compose.test.junit4)
}
```

### Rules

1. **Default to `implementation`** -- use `api` only when explicitly needed
2. **Never use dynamic versions** (`1.+`, `latest.release`) -- always pin versions
3. **Prefer `project()` references** for internal modules over published artifacts
4. **Use `ksp` instead of `kapt`** for all annotation processors that support it

---

## 5. CONVENTION PLUGINS

Convention plugins eliminate boilerplate by sharing build configuration across modules.

### Setup buildSrc

```kotlin
// buildSrc/build.gradle.kts
plugins {
    `kotlin-dsl`
}

repositories {
    google()
    mavenCentral()
    gradlePluginPortal()
}

dependencies {
    implementation(libs.agp)
    implementation(libs.kotlin.gradle.plugin)
}
```

### Android Library Convention Plugin

```kotlin
// buildSrc/src/main/kotlin/android-library-convention.gradle.kts
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
```

### Android Feature Convention Plugin

```kotlin
// buildSrc/src/main/kotlin/android-feature-convention.gradle.kts
plugins {
    id("android-library-convention")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.dagger.hilt.android")
    id("com.google.devtools.ksp")
}

dependencies {
    implementation(libs.bundles.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.bundles.lifecycle)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    debugImplementation(libs.bundles.compose.debug)
    testImplementation(libs.bundles.testing)
}
```

### Usage in Feature Modules

```kotlin
// features/home/build.gradle.kts
plugins {
    id("android-feature-convention")
}

android {
    namespace = "com.example.feature.home"
}

dependencies {
    implementation(project(":core:network"))
    implementation(project(":core:common"))
}
```

### Rules

1. **Create convention plugins** for each module type (app, library, feature, pure-kotlin)
2. **Keep convention plugins focused** -- one plugin per concern
3. **Use `id()` for convention plugins**, `alias()` for catalog plugins
4. **Put common dependencies** in convention plugins to avoid repetition

---

## 6. BUILD SPEED OPTIMIZATION

### gradle.properties (Recommended Configuration)

```properties
# Parallel execution
org.gradle.parallel=true

# Build cache
org.gradle.caching=true

# Configuration cache
org.gradle.configuration-cache=true
org.gradle.configuration-cache.problems=warn

# JVM tuning
org.gradle.jvmargs=-Xmx6g -XX:+UseParallelGC -XX:MaxMetaspaceSize=1g -XX:+HeapDumpOnOutOfMemoryError -Dfile.encoding=UTF-8

# Disable Jetifier (if all libraries support AndroidX)
android.enableJetifier=false

# Non-transitive R classes (default in AGP 8.0+)
android.nonTransitiveRClass=true
```

### Optimization Checklist

| Optimization | Impact | Action |
|-------------|--------|--------|
| KSP over kapt | High | Migrate all annotation processors to KSP |
| Configuration cache | High | Enable in gradle.properties |
| Build cache | High | Enable in gradle.properties |
| Parallel execution | High | Enable in gradle.properties |
| Non-transitive R classes | Medium | Default in AGP 8.0+, verify enabled |
| Static debug values | Medium | Avoid dynamic versionCode/versionName in debug |
| Limit debug resources | Medium | Use `resourceConfigurations` for dev builds |
| Repository ordering | Low | google() first, gradlePluginPortal() last |
| Disable PNG crunching | Low | Default for debug in AGP 3.0+ |
| WebP images | Low | Convert PNGs to WebP |

### KSP over kapt

```kotlin
// BAD -- kapt is slow
plugins {
    kotlin("kapt")
}
dependencies {
    kapt(libs.hilt.compiler)
    kapt(libs.room.compiler)
}

// GOOD -- KSP is significantly faster
plugins {
    alias(libs.plugins.ksp)
}
dependencies {
    ksp(libs.hilt.compiler)
    ksp(libs.room.compiler)
}
```

### Static Debug Values

```kotlin
// BAD -- dynamic values force full rebuilds
android {
    defaultConfig {
        versionCode = getGitCommitCount()
        versionName = getGitTag()
    }
}

// GOOD -- static debug, dynamic only for release
android {
    defaultConfig {
        versionCode = 1
        versionName = "1.0.0-dev"
    }
}

// Use Variant API for release-only dynamic versioning
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val versionCodeTask = tasks.register<ComputeVersionCodeTask>("computeVersionCode${variant.name}")
        variant.outputs.forEach { output ->
            output.versionCode.set(versionCodeTask.flatMap { it.versionCode })
        }
    }
}
```

### Limit Debug Resources

```kotlin
android {
    productFlavors {
        create("dev") {
            dimension = "environment"
            resourceConfigurations("en", "xxhdpi")
        }
    }
}
```

### JVM Heap Tuning

When Build Analyzer shows GC > 15% of build time, increase heap:

```properties
# Start with 4g, increase to 6g or 8g if needed
org.gradle.jvmargs=-Xmx6g -XX:+UseParallelGC -XX:MaxMetaspaceSize=1g
```

### Modularization for Build Speed

Benefits:
- Only modified modules are recompiled
- Independent modules build in parallel
- Module outputs are cached granularly
- Incremental compilation is more effective

---

## 7. R8 / PROGUARD CODE SHRINKING

### Enable R8

```kotlin
android {
    buildTypes {
        release {
            isMinifyEnabled = true       // Code shrinking + optimization + obfuscation
            isShrinkResources = true     // Resource shrinking
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
}
```

### R8 Full Mode

Enabled by default in AGP 8.0+. More aggressive optimizations. Do NOT disable unless you have specific compatibility issues.

### Keep Rules

```proguard
# Keep entire class
-keep class com.example.MyModel { *; }

# Keep class members only
-keepclassmembers class com.example.MyModel {
    public <init>();
    public static final java.lang.String VERSION;
}

# Keep for serialization (Moshi, Gson, etc.)
-keep class com.example.data.remote.dto.** { *; }

# Keep for reflection
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}
```

### @Keep Annotation

```kotlin
import androidx.annotation.Keep

@Keep
data class ApiResponse(
    val id: String,
    val name: String
)
```

### Resource Shrinking

```xml
<!-- res/raw/keep.xml -->
<?xml version="1.0" encoding="utf-8"?>
<resources xmlns:tools="http://schemas.android.com/tools"
    tools:keep="@layout/used_*,@drawable/icon_*"
    tools:discard="@layout/unused_*" />
```

### Mapping File

- Generated at `app/build/outputs/mapping/release/mapping.txt`
- **Always upload to crash reporting service** (Firebase Crashlytics, etc.)
- AGP 8.12+: Android Studio Logcat auto-retraces obfuscated stack traces

### Common ProGuard Rules by Library

```proguard
# Retrofit
-keepattributes Signature
-keepattributes *Annotation*
-keep class retrofit2.** { *; }
-keepclasseswithmembers class * {
    @retrofit2.http.* <methods>;
}

# Moshi
-keep class com.squareup.moshi.** { *; }
-keep @com.squareup.moshi.JsonQualifier interface *
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}

# Room
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keepclassmembers @androidx.room.Entity class * { *; }

# Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
```

---

## 8. BUILD TYPES & PRODUCT FLAVORS

### Build Types

```kotlin
android {
    buildTypes {
        debug {
            isDebuggable = true
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }

        create("staging") {
            initWith(getByName("release"))
            applicationIdSuffix = ".staging"
            versionNameSuffix = "-staging"
            isMinifyEnabled = false
        }
    }
}
```

### Product Flavors

```kotlin
android {
    flavorDimensions += listOf("environment")

    productFlavors {
        create("dev") {
            dimension = "environment"
            applicationIdSuffix = ".dev"
            buildConfigField("String", "BASE_URL", "\"https://api-dev.example.com\"")
        }
        create("prod") {
            dimension = "environment"
            buildConfigField("String", "BASE_URL", "\"https://api.example.com\"")
        }
    }
}
```

### Source Set Priority (Highest to Lowest)

1. Build variant: `src/devDebug/`
2. Build type: `src/debug/`
3. Product flavor: `src/dev/`
4. Main: `src/main/`
5. Library dependencies

---

## 9. MULTI-MODULE BEST PRACTICES

### Module Type Decision

```
Does this module need Android resources (layouts, drawables, manifest)?
├── YES -> Android Library module (com.android.library)
└── NO  -> Pure Kotlin module (kotlin("jvm")) -- PREFERRED for non-UI logic
```

### Dependency Direction

```
App -> Feature -> Domain <- Data -> Core
                    ^                 |
                    |_________________|
```

- **App** depends on features and core
- **Feature** depends on domain and core
- **Domain** depends on nothing (pure Kotlin)
- **Data** depends on domain and core
- **Core** modules are independent

### Visibility Control

```kotlin
// GOOD -- internal visibility hides implementation
internal class RepositoryImpl @Inject constructor(...) : Repository

// BAD -- public implementation details
class RepositoryImpl @Inject constructor(...) : Repository
```

### Module Communication

Feature modules should NOT depend on each other. Communication goes through:
1. **Navigation**: Pass primitive IDs via navigation arguments
2. **Shared data modules**: Both features depend on the same data module
3. **App module mediator**: App module coordinates between features

### Modularization Pitfalls

| Pitfall | Symptom | Fix |
|---------|---------|-----|
| Too fine-grained | Many tiny modules with overhead | Merge related modules |
| Too coarse-grained | Monolithic modules | Split by responsibility |
| Circular dependencies | Module A <-> Module B | Introduce abstraction module |
| Over-engineering | Simple app with 20+ modules | Start simple, split when needed |

---

## 10. ANTI-PATTERNS

### 1. Hardcoded Versions

```kotlin
// BAD
implementation("com.google.dagger:hilt-android:2.53")

// GOOD
implementation(libs.hilt.android)
```

### 2. Dynamic Versions

```kotlin
// BAD -- triggers version checks on every build
implementation("com.android.tools.build:gradle:2.+")

// GOOD
implementation(libs.agp)  // pinned in version catalog
```

### 3. kapt Instead of KSP

```kotlin
// BAD
plugins { kotlin("kapt") }
kapt(libs.hilt.compiler)

// GOOD
plugins { alias(libs.plugins.ksp) }
ksp(libs.hilt.compiler)
```

### 4. Missing Configuration Cache

```properties
# BAD -- not set
# (nothing in gradle.properties)

# GOOD
org.gradle.configuration-cache=true
```

### 5. Unnecessary api Dependencies

```kotlin
// BAD -- leaks implementation details
api(libs.retrofit)
api(libs.room.runtime)

// GOOD -- hides implementation
implementation(libs.retrofit)
implementation(libs.room.runtime)
```

### 6. No Convention Plugins

```kotlin
// BAD -- repeated in every module
android {
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions { ... }
    kotlinOptions { ... }
}

// GOOD -- apply convention plugin
plugins {
    id("android-library-convention")
}
```

### 7. Missing ProGuard Rules

```kotlin
// BAD -- minify enabled without rules for reflection-based libraries
release {
    isMinifyEnabled = true
    // no proguard rules for Retrofit, Moshi, etc.
}

// GOOD
release {
    isMinifyEnabled = true
    proguardFiles(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro"
    )
}
```

---

## 11. BUILD ANALYSIS & DEBUGGING

### Build Analyzer

Use Android Studio Build Analyzer to identify bottlenecks:
- **Build > Analyze Build** after any build
- Look for: annotation processor time, configuration phase time, GC overhead

### Gradle Build Scan

```bash
./gradlew assembleDebug --scan
```

### Profile Build

```bash
./gradlew assembleDebug --profile
```

### Check Configuration Cache

```bash
# First run: "Calculating task graph"
# Second run: "Reusing configuration cache"
./gradlew assembleDebug
```

### Dependency Insight

```bash
./gradlew :app:dependencies --configuration releaseRuntimeClasspath
./gradlew :app:dependencyInsight --dependency hilt-android
```

---

## 12. CHECKLIST

When configuring a new project or module:

- [ ] Version catalog (`libs.versions.toml`) is set up with all dependencies
- [ ] Convention plugins created for each module type
- [ ] `gradle.properties` has all performance flags enabled
- [ ] `implementation` used by default, `api` only when necessary
- [ ] KSP used instead of kapt for all processors
- [ ] R8 enabled for release builds with proper keep rules
- [ ] Resource shrinking enabled for release builds
- [ ] Static values used for debug build variants
- [ ] Repository ordering: google() first, gradlePluginPortal() last
- [ ] Non-transitive R classes enabled
- [ ] Module dependency direction follows Clean Architecture
- [ ] No circular dependencies between modules
- [ ] Internal visibility used for implementation classes
- [ ] ProGuard rules added for reflection-based libraries
- [ ] Mapping file uploaded to crash reporting service
- [ ] Build Analyzer checked for bottlenecks

---

## 13. COMPLETE EXAMPLE: NEW MODULE SETUP

### Step 1: Add to settings.gradle.kts

```kotlin
include(":features:checkout")
```

### Step 2: Create build.gradle.kts

```kotlin
// features/checkout/build.gradle.kts
plugins {
    id("android-feature-convention")
}

android {
    namespace = "com.example.feature.checkout"
}

dependencies {
    implementation(project(":core:network"))
    implementation(project(":core:common"))
    implementation(project(":features:checkout:domain"))
    implementation(project(":features:checkout:data"))
}
```

### Step 3: Verify Build

```bash
./gradlew :features:checkout:assembleDebug
./gradlew :features:checkout:testDebugUnitTest
```
