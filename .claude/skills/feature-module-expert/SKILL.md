---
name: feature-module-expert
description: Multi-module architecture expert for feature modules, api/impl splits, module dependencies, and build optimization
user-invocable: true
---

# Feature Module Expert Skill

You are a Multi-Module Architecture expert for Android projects. Follow these rules strictly when creating feature modules, structuring api/impl splits, managing module dependencies, and optimizing build times through proper modularization.

**Read `CLAUDE.md` first** for project-specific architecture and conventions.

---

## 1. MODULE TYPES

| Module Type | Plugin | Purpose | Depends On |
|-------------|--------|---------|------------|
| App | `com.android.application` | Entry point, root navigation, DI wiring | Features, Core |
| Feature | `com.android.library` | UI + business logic for a screen/flow | Domain (api), Core |
| Domain (api) | `kotlin("jvm")` | Interfaces, models, use cases | Nothing |
| Data (impl) | `com.android.library` | Repository implementation, API, DB | Domain (api), Core |
| Core | `com.android.library` or `kotlin("jvm")` | Shared utilities, networking, database | Nothing (minimal) |

### Decision: Android Library vs Pure Kotlin Module

```
Does this module need Android resources, manifest, or Android APIs?
├── YES -> com.android.library
└── NO  -> kotlin("jvm") -- PREFERRED (faster compilation, no AGP overhead)
```

**Always prefer `kotlin("jvm")`** for domain/model modules -- they should have zero Android dependencies.

---

## 2. API/IMPL MODULE SPLIT

### Why Split?

The api/impl split is the most impactful pattern for build time optimization:

1. **Feature modules depend only on api** -- When impl changes, features don't recompile
2. **Parallel compilation** -- api and feature modules can compile simultaneously
3. **Swappable implementations** -- Mock, test, and production implementations
4. **Enforced encapsulation** -- Implementation details are truly hidden

### Dependency Flow

```
┌──────────┐
│   App    │ ── wires impl to api via DI
└────┬─────┘
     │
     ├───────────────────────┐
     │                       │
     ▼                       ▼
┌──────────┐          ┌──────────┐
│ feature: │          │ feature: │
│  home    │          │ profile  │
└────┬─────┘          └────┬─────┘
     │                     │
     │  implementation     │  implementation
     │                     │
     ▼                     ▼
┌──────────┐          ┌──────────┐
│  domain  │          │  domain  │
│  (api)   │          │  (api)   │
└────▲─────┘          └────▲─────┘
     │                     │
     │  implements         │  implements
     │                     │
┌──────────┐          ┌──────────┐
│  data    │          │  data    │
│  (impl)  │          │  (impl)  │
└──────────┘          └──────────┘
```

### Build Time Impact

```
Without api/impl split:
  Feature A ──depends──> Repository + API + DB + DTOs
  Change in DB layer -> Feature A recompiles

With api/impl split:
  Feature A ──depends──> Repository interface (api only)
  Change in DB layer -> Only data module recompiles
  Feature A is NOT affected -> NO recompilation
```

---

## 3. PROJECT STRUCTURE

### Complete Multi-Module Layout

```
project/
├── gradle/
│   └── libs.versions.toml
├── buildSrc/
│   └── src/main/kotlin/
│       ├── android-app-convention.gradle.kts
│       ├── android-library-convention.gradle.kts
│       ├── android-feature-convention.gradle.kts
│       └── kotlin-library-convention.gradle.kts
├── app/
│   ├── build.gradle.kts
│   └── src/main/kotlin/
│       ├── MyApp.kt
│       ├── MainActivity.kt
│       └── navigation/
│           └── AppNavHost.kt
├── core/
│   ├── common/                     # Pure Kotlin: Result, extensions
│   │   └── build.gradle.kts        # kotlin("jvm")
│   ├── network/                    # Retrofit, OkHttp, interceptors
│   │   └── build.gradle.kts        # android library
│   ├── database/                   # Room AppDatabase
│   │   └── build.gradle.kts        # android library
│   ├── ui/                         # Shared composables, theme
│   │   └── build.gradle.kts        # android library
│   └── navigation/                 # Route definitions
│       └── build.gradle.kts        # kotlin("jvm") or android library
├── features/
│   ├── home/
│   │   ├── domain/                 # API module (interfaces + models)
│   │   │   ├── build.gradle.kts    # kotlin("jvm")
│   │   │   └── src/main/kotlin/
│   │   │       ├── model/
│   │   │       │   └── Article.kt
│   │   │       ├── repository/
│   │   │       │   └── HomeRepository.kt
│   │   │       └── usecase/
│   │   │           └── GetArticlesUseCase.kt
│   │   ├── data/                   # IMPL module
│   │   │   ├── build.gradle.kts    # android library
│   │   │   └── src/main/kotlin/
│   │   │       ├── remote/
│   │   │       │   ├── HomeApi.kt
│   │   │       │   └── ArticleDto.kt
│   │   │       ├── local/
│   │   │       │   ├── ArticleEntity.kt
│   │   │       │   └── ArticleDao.kt
│   │   │       ├── mapper/
│   │   │       │   └── HomeMapper.kt
│   │   │       ├── repository/
│   │   │       │   └── HomeRepositoryImpl.kt
│   │   │       └── di/
│   │   │           └── HomeDataModule.kt
│   │   └── presentation/           # UI module
│   │       ├── build.gradle.kts    # android library (feature convention)
│   │       └── src/main/kotlin/
│   │           ├── HomeScreen.kt
│   │           ├── HomeViewModel.kt
│   │           └── HomeContract.kt
│   └── profile/
│       ├── domain/
│       ├── data/
│       └── presentation/
```

### settings.gradle.kts

```kotlin
rootProject.name = "MyApp"

include(":app")

// Core modules
include(":core:common")
include(":core:network")
include(":core:database")
include(":core:ui")
include(":core:navigation")

// Feature modules (api/impl/presentation split)
include(":features:home:domain")
include(":features:home:data")
include(":features:home:presentation")

include(":features:profile:domain")
include(":features:profile:data")
include(":features:profile:presentation")
```

---

## 4. BUILD FILES

### Domain Module (API -- Pure Kotlin)

```kotlin
// features/home/domain/build.gradle.kts
plugins {
    id("kotlin-library-convention")
}

dependencies {
    implementation(project(":core:common"))
    // NO Android dependencies
    // NO Hilt (use javax.inject for @Inject)
    implementation(libs.javax.inject)
}
```

### Data Module (IMPL)

```kotlin
// features/home/data/build.gradle.kts
plugins {
    id("android-library-convention")
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.example.feature.home.data"
}

dependencies {
    // Depends on its own domain (api)
    implementation(project(":features:home:domain"))

    // Core dependencies
    implementation(project(":core:network"))
    implementation(project(":core:database"))
    implementation(project(":core:common"))

    // DI
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // Network
    implementation(libs.retrofit)
    implementation(libs.moshi)

    // Database
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
}
```

### Presentation Module (Feature UI)

```kotlin
// features/home/presentation/build.gradle.kts
plugins {
    id("android-feature-convention")
}

android {
    namespace = "com.example.feature.home.presentation"
}

dependencies {
    // Depends ONLY on domain (api), NOT on data (impl)
    implementation(project(":features:home:domain"))

    // Core UI
    implementation(project(":core:ui"))
    implementation(project(":core:common"))
    implementation(project(":core:navigation"))
}
```

### App Module (Wires Everything)

```kotlin
// app/build.gradle.kts
plugins {
    id("android-app-convention")
}

dependencies {
    // Feature presentation modules
    implementation(project(":features:home:presentation"))
    implementation(project(":features:profile:presentation"))

    // Feature data modules (impl) -- wired here, not in features
    implementation(project(":features:home:data"))
    implementation(project(":features:profile:data"))

    // Core
    implementation(project(":core:network"))
    implementation(project(":core:database"))
    implementation(project(":core:ui"))
    implementation(project(":core:navigation"))
    implementation(project(":core:common"))
}
```

---

## 5. API MODULE CONTENTS

### Domain Model (Pure Kotlin)

```kotlin
// features/home/domain/model/Article.kt
package com.example.feature.home.domain.model

data class Article(
    val id: String,
    val title: String,
    val content: String,
    val author: String,
    val publishedAt: Long,
    val imageUrl: String?
)
```

### Repository Interface

```kotlin
// features/home/domain/repository/HomeRepository.kt
package com.example.feature.home.domain.repository

import com.example.core.common.Result
import com.example.feature.home.domain.model.Article
import kotlinx.coroutines.flow.Flow

interface HomeRepository {
    fun getArticles(): Flow<Result<List<Article>>>
    suspend fun getArticleById(id: String): Result<Article>
    suspend fun refreshArticles(): Result<Unit>
}
```

### Use Case

```kotlin
// features/home/domain/usecase/GetArticlesUseCase.kt
package com.example.feature.home.domain.usecase

import com.example.core.common.Result
import com.example.feature.home.domain.model.Article
import com.example.feature.home.domain.repository.HomeRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class GetArticlesUseCase @Inject constructor(
    private val repository: HomeRepository
) {
    operator fun invoke(): Flow<Result<List<Article>>> {
        return repository.getArticles()
    }
}
```

---

## 6. IMPL MODULE CONTENTS

### API Interface

```kotlin
// features/home/data/remote/HomeApi.kt
package com.example.feature.home.data.remote

import retrofit2.http.GET
import retrofit2.http.Path

interface HomeApi {
    @GET("articles")
    suspend fun getArticles(): List<ArticleDto>

    @GET("articles/{id}")
    suspend fun getArticleById(@Path("id") id: String): ArticleDto
}
```

### DTO

```kotlin
// features/home/data/remote/ArticleDto.kt
package com.example.feature.home.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ArticleDto(
    @Json(name = "id") val id: String,
    @Json(name = "title") val title: String,
    @Json(name = "content") val content: String,
    @Json(name = "author") val author: String,
    @Json(name = "published_at") val publishedAt: Long,
    @Json(name = "image_url") val imageUrl: String?
)
```

### Entity

```kotlin
// features/home/data/local/ArticleEntity.kt
package com.example.feature.home.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "articles")
data class ArticleEntity(
    @PrimaryKey val id: String,
    val title: String,
    val content: String,
    val author: String,
    val publishedAt: Long,
    val imageUrl: String?
)
```

### DAO

```kotlin
// features/home/data/local/ArticleDao.kt
package com.example.feature.home.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ArticleDao {
    @Query("SELECT * FROM articles ORDER BY publishedAt DESC")
    fun getArticles(): Flow<List<ArticleEntity>>

    @Query("SELECT * FROM articles WHERE id = :id")
    suspend fun getArticleById(id: String): ArticleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(articles: List<ArticleEntity>)

    @Query("DELETE FROM articles")
    suspend fun deleteAll()
}
```

### Mapper

```kotlin
// features/home/data/mapper/HomeMapper.kt
package com.example.feature.home.data.mapper

import com.example.feature.home.data.local.ArticleEntity
import com.example.feature.home.data.remote.ArticleDto
import com.example.feature.home.domain.model.Article
import javax.inject.Inject

class HomeMapper @Inject constructor() {

    fun dtoToDomain(dto: ArticleDto): Article = Article(
        id = dto.id,
        title = dto.title,
        content = dto.content,
        author = dto.author,
        publishedAt = dto.publishedAt,
        imageUrl = dto.imageUrl
    )

    fun entityToDomain(entity: ArticleEntity): Article = Article(
        id = entity.id,
        title = entity.title,
        content = entity.content,
        author = entity.author,
        publishedAt = entity.publishedAt,
        imageUrl = entity.imageUrl
    )

    fun dtoToEntity(dto: ArticleDto): ArticleEntity = ArticleEntity(
        id = dto.id,
        title = dto.title,
        content = dto.content,
        author = dto.author,
        publishedAt = dto.publishedAt,
        imageUrl = dto.imageUrl
    )
}
```

### Repository Implementation

```kotlin
// features/home/data/repository/HomeRepositoryImpl.kt
package com.example.feature.home.data.repository

import com.example.core.common.Result
import com.example.feature.home.data.local.ArticleDao
import com.example.feature.home.data.mapper.HomeMapper
import com.example.feature.home.data.remote.HomeApi
import com.example.feature.home.domain.model.Article
import com.example.feature.home.domain.repository.HomeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import javax.inject.Inject

internal class HomeRepositoryImpl @Inject constructor(
    private val api: HomeApi,
    private val dao: ArticleDao,
    private val mapper: HomeMapper
) : HomeRepository {

    override fun getArticles(): Flow<Result<List<Article>>> {
        return dao.getArticles()
            .map<List<com.example.feature.home.data.local.ArticleEntity>, Result<List<Article>>> { entities ->
                Result.Success(entities.map { mapper.entityToDomain(it) })
            }
            .onStart { refreshArticles() }
            .catch { e -> emit(Result.Error(e)) }
    }

    override suspend fun getArticleById(id: String): Result<Article> {
        return try {
            val entity = dao.getArticleById(id)
            if (entity != null) {
                Result.Success(mapper.entityToDomain(entity))
            } else {
                val dto = api.getArticleById(id)
                Result.Success(mapper.dtoToDomain(dto))
            }
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun refreshArticles(): Result<Unit> {
        return try {
            val dtos = api.getArticles()
            val entities = dtos.map { mapper.dtoToEntity(it) }
            dao.deleteAll()
            dao.insertAll(entities)
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e)
        }
    }
}
```

### DI Module (in Data Module)

```kotlin
// features/home/data/di/HomeDataModule.kt
package com.example.feature.home.data.di

import com.example.feature.home.data.repository.HomeRepositoryImpl
import com.example.feature.home.domain.repository.HomeRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class HomeDataModule {

    @Binds
    @Singleton
    abstract fun bindHomeRepository(
        impl: HomeRepositoryImpl
    ): HomeRepository

    companion object {
        @Provides
        @Singleton
        fun provideHomeApi(retrofit: Retrofit): com.example.feature.home.data.remote.HomeApi {
            return retrofit.create(com.example.feature.home.data.remote.HomeApi::class.java)
        }
    }
}
```

---

## 7. VISIBILITY RULES

### internal Modifier

```kotlin
// GOOD -- implementation class is internal to data module
internal class HomeRepositoryImpl @Inject constructor(...) : HomeRepository

// GOOD -- DAO is internal
internal interface ArticleDao { ... }

// GOOD -- Mapper is internal
internal class HomeMapper @Inject constructor() { ... }

// BAD -- implementation details are public
class HomeRepositoryImpl @Inject constructor(...) : HomeRepository
```

### What Should Be Public

| Module | Public | Internal |
|--------|--------|----------|
| Domain (api) | Models, Repository interface, UseCases | Nothing |
| Data (impl) | DI Module only | Everything else |
| Presentation | Screen composable, ViewModel (for Hilt) | Content composables |

---

## 8. MODULE COMMUNICATION

### Rule: Features Never Depend on Each Other

```kotlin
// BAD -- circular dependency risk
// features/home/build.gradle.kts
dependencies {
    implementation(project(":features:profile"))  // NEVER
}
```

### Communication Patterns

**Pattern 1: Navigation with IDs**

```kotlin
// Home feature navigates to Profile
onNavigateToProfile = { userId ->
    navController.navigate(Profile(userId = userId))
}

// Profile ViewModel loads data using ID
class ProfileViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getUserUseCase: GetUserUseCase
) : ViewModel() {
    private val userId = savedStateHandle.toRoute<Profile>().userId
    // Load from repository
}
```

**Pattern 2: Shared Domain Module**

```kotlin
// core/common or a shared domain module
// Both features depend on it
interface UserRepository {
    suspend fun getUser(id: String): Result<User>
}
```

**Pattern 3: App Module Mediator**

The app module coordinates between features via navigation and DI wiring.

---

## 9. CONVENTION PLUGINS

### Pure Kotlin Library Convention

```kotlin
// buildSrc/src/main/kotlin/kotlin-library-convention.gradle.kts
plugins {
    kotlin("jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
```

### Android Library Convention

```kotlin
// buildSrc/src/main/kotlin/android-library-convention.gradle.kts
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
```

### Android Feature Convention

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

---

## 10. BUILD TIME OPTIMIZATION

### Modularization Benefits for Builds

| Benefit | Explanation |
|---------|-------------|
| Incremental compilation | Only changed modules recompile |
| Parallel compilation | Independent modules compile simultaneously |
| Build cache | Module outputs cached for future builds |
| api/impl isolation | impl changes don't trigger feature recompilation |

### Dependency Configuration Rules

```kotlin
// ALWAYS use implementation by default
implementation(project(":core:common"))

// Use api ONLY when your public API exposes types from the dependency
api(project(":core:navigation"))  // Only if Screen types are in your public API

// Use compileOnly for compile-time-only dependencies
compileOnly(libs.javax.inject)
```

### Avoid Transitive Dependency Bloat

```kotlin
// BAD -- everything in core:network is exposed to consumers
api(project(":core:network"))

// GOOD -- hide implementation details
implementation(project(":core:network"))
```

---

## 11. MODULARIZATION PITFALLS

| Pitfall | Symptom | Fix |
|---------|---------|-----|
| Too fine-grained | 50+ tiny modules, build overhead | Merge related modules |
| Too coarse-grained | Monolithic module, long compile times | Split by responsibility |
| Circular dependencies | A <-> B | Introduce abstraction (api) module |
| Over-engineering | Simple app with 20 modules | Start simple, split when needed |
| Missing convention plugins | Repeated build config everywhere | Create buildSrc conventions |
| public impl classes | Implementation details leak | Use `internal` keyword |

### When to Split a Module

Split when:
- Module has multiple distinct responsibilities
- Team ownership boundaries exist
- Build times are impacted
- You need to swap implementations

Don't split when:
- Module is small and focused
- Splitting adds more overhead than benefit
- No clear dependency direction

---

## 12. TESTING IN MULTI-MODULE

### Test Dependencies

```kotlin
// features/home/presentation/build.gradle.kts
dependencies {
    testImplementation(project(":features:home:domain"))
    testImplementation(libs.bundles.testing)
}
```

### Fake Implementation for Testing

```kotlin
// features/home/domain/src/test/kotlin/ (or shared test module)
class FakeHomeRepository : HomeRepository {
    private val articles = mutableListOf<Article>()

    override fun getArticles(): Flow<Result<List<Article>>> = flow {
        emit(Result.Success(articles.toList()))
    }

    override suspend fun getArticleById(id: String): Result<Article> {
        return articles.find { it.id == id }
            ?.let { Result.Success(it) }
            ?: Result.Error(NoSuchElementException("Article not found"))
    }

    override suspend fun refreshArticles(): Result<Unit> = Result.Success(Unit)

    fun addArticles(vararg newArticles: Article) {
        articles.addAll(newArticles)
    }
}
```

---

## 13. FEATURE CREATION CHECKLIST

When adding a new feature module:

### Domain (API) Module
- [ ] Create `features/{name}/domain/` with `kotlin("jvm")` plugin
- [ ] Define domain model in `model/`
- [ ] Define repository interface in `repository/`
- [ ] Create use cases in `usecase/`
- [ ] Verify: zero Android dependencies

### Data (IMPL) Module
- [ ] Create `features/{name}/data/` with android library plugin
- [ ] Implement API interface in `remote/`
- [ ] Define DTOs in `remote/`
- [ ] Define Room entities in `local/` (if needed)
- [ ] Define DAO in `local/` (if needed)
- [ ] Implement mapper in `mapper/`
- [ ] Implement repository in `repository/` (as `internal class`)
- [ ] Create DI module in `di/` binding impl to interface
- [ ] Verify: depends on domain, NOT on presentation

### Presentation Module
- [ ] Create `features/{name}/presentation/` with feature convention plugin
- [ ] Define Contract (UiState, UiEvent, UiEffect)
- [ ] Implement ViewModel
- [ ] Implement Screen + Content composables
- [ ] Verify: depends on domain, NOT on data

### Integration
- [ ] Add all 3 modules to `settings.gradle.kts`
- [ ] Add data module dependency in `app/build.gradle.kts`
- [ ] Add presentation module dependency in `app/build.gradle.kts`
- [ ] Add navigation route to `core/navigation/`
- [ ] Update NavHost with new destination
- [ ] Update feature registry (`.claude/state/features.md`)
