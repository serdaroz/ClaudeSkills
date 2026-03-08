# Claude Skills - Android Project Architecture

Bu dosya, tum skill'lerin referans aldigi merkezi mimari dokumandir.
Her skill bu dosyayi okuyarak tutarli kod uretir.

## Teknoloji Stack

| Kategori | Teknoloji |
|----------|-----------|
| UI | Jetpack Compose + Material 3 |
| Mimari | Clean Architecture + MVI |
| DI | Hilt |
| Database | Room |
| Network | Retrofit + OkHttp + Moshi |
| Navigation | Compose Navigation (type-safe) |
| Async | Coroutines + Flow |
| Min SDK | 26 |
| Target SDK | 36 |
| Language | Kotlin 2.1+ |

## Proje Yapisi

```
com.example.claudeskills/
├── ClaudeSkillsApp.kt              # Application class (@HiltAndroidApp)
├── MainActivity.kt                  # Single Activity (@AndroidEntryPoint)
├── core/
│   ├── di/                          # NetworkModule, DatabaseModule
│   ├── network/                     # RetrofitClient, ApiInterceptors
│   ├── database/                    # AppDatabase
│   ├── navigation/                  # NavGraph, Screen sealed class
│   ├── ui/
│   │   ├── theme/                   # Theme, Colors, Typography
│   │   └── components/              # Reusable composables
│   └── common/                      # Result wrapper, Extensions
├── features/
│   └── [feature_name]/
│       ├── data/
│       │   ├── remote/              # API interface, DTOs
│       │   ├── local/               # Entity, DAO
│       │   ├── mapper/              # DTO <-> Domain mappers
│       │   └── repository/          # Repository implementation
│       ├── domain/
│       │   ├── model/               # Domain models
│       │   ├── repository/          # Repository interface
│       │   └── usecase/             # Use cases
│       └── presentation/
│           ├── [Feature]Screen.kt   # Composable UI
│           ├── [Feature]ViewModel.kt
│           └── [Feature]Contract.kt # UiState, UiEvent, UiEffect
```

## Naming Conventions

### Dosya ve Sinif Isimleri
- **Feature paket adi:** `features/{feature_name}/` (lowercase, snake_case)
- **Screen:** `{Feature}Screen.kt` -> `@Composable fun {Feature}Screen(...)`
- **ViewModel:** `{Feature}ViewModel.kt` -> `class {Feature}ViewModel`
- **Contract:** `{Feature}Contract.kt` -> `object {Feature}Contract`
- **UseCase:** `{Action}{Entity}UseCase.kt` -> `class Get{Entity}UseCase`
- **Repository Interface:** `{Feature}Repository.kt` (domain katmaninda)
- **Repository Impl:** `{Feature}RepositoryImpl.kt` (data katmaninda)
- **API Interface:** `{Feature}Api.kt`
- **DTO:** `{Feature}Dto.kt` veya `{Entity}Response.kt`
- **Entity (Room):** `{Entity}Entity.kt`
- **DAO:** `{Entity}Dao.kt`
- **Mapper:** `{Feature}Mapper.kt`
- **DI Module:** `{Feature}Module.kt`

### Paket Isimleri
- Tamamen lowercase
- Feature isimleri snake_case: `features/user_profile/`
- Core modulleri: `core/di/`, `core/network/`, `core/database/`

## MVI Pattern

Her feature icin `{Feature}Contract.kt` dosyasi olusturulur:

```kotlin
package com.example.claudeskills.features.{feature_name}.presentation

object {Feature}Contract {

    data class UiState(
        val isLoading: Boolean = false,
        val error: String? = null,
        // Feature-specific fields
    )

    sealed class UiEvent {
        // Kullanici aksiyonlari
    }

    sealed class UiEffect {
        // Tek seferlik yan etkiler (navigation, snackbar, vb.)
    }
}
```

### ViewModel Pattern

```kotlin
package com.example.claudeskills.features.{feature_name}.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class {Feature}ViewModel @Inject constructor(
    private val useCase: {Action}{Entity}UseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow({Feature}Contract.UiState())
    val uiState: StateFlow<{Feature}Contract.UiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<{Feature}Contract.UiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    fun onEvent(event: {Feature}Contract.UiEvent) {
        when (event) {
            // Handle events
        }
    }

    private fun updateState(reducer: {Feature}Contract.UiState.() -> {Feature}Contract.UiState) {
        _uiState.update { it.reducer() }
    }

    private fun sendEffect(effect: {Feature}Contract.UiEffect) {
        viewModelScope.launch { _uiEffect.send(effect) }
    }
}
```

### Screen Pattern

```kotlin
package com.example.claudeskills.features.{feature_name}.presentation

import androidx.compose.runtime.*
import androidx.hilt.navigation.compose.hiltViewModel

@Composable
fun {Feature}Screen(
    viewModel: {Feature}ViewModel = hiltViewModel(),
    onNavigate: (route: String) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                // Handle effects
            }
        }
    }

    {Feature}Content(
        uiState = uiState,
        onEvent = viewModel::onEvent
    )
}

@Composable
private fun {Feature}Content(
    uiState: {Feature}Contract.UiState,
    onEvent: ({Feature}Contract.UiEvent) -> Unit
) {
    // UI implementation
}
```

## UseCase Pattern

```kotlin
package com.example.claudeskills.features.{feature_name}.domain.usecase

import com.example.claudeskills.core.common.Result
import javax.inject.Inject

class {Action}{Entity}UseCase @Inject constructor(
    private val repository: {Feature}Repository
) {
    suspend operator fun invoke(params: Params): Result<ReturnType> {
        return repository.doSomething(params)
    }
}
```

## Repository Pattern

```kotlin
// Domain layer - Interface
package com.example.claudeskills.features.{feature_name}.domain.repository

interface {Feature}Repository {
    suspend fun getData(): Result<DomainModel>
}

// Data layer - Implementation
package com.example.claudeskills.features.{feature_name}.data.repository

import javax.inject.Inject

class {Feature}RepositoryImpl @Inject constructor(
    private val api: {Feature}Api,
    private val dao: {Entity}Dao,
    private val mapper: {Feature}Mapper
) : {Feature}Repository {
    override suspend fun getData(): Result<DomainModel> {
        return try {
            val response = api.getData()
            Result.Success(mapper.toDomain(response))
        } catch (e: Exception) {
            Result.Error(e)
        }
    }
}
```

## DI Module Pattern

```kotlin
package com.example.claudeskills.features.{feature_name}.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class {Feature}Module {

    @Binds
    @Singleton
    abstract fun bind{Feature}Repository(
        impl: {Feature}RepositoryImpl
    ): {Feature}Repository
}
```

## Mapper Pattern

```kotlin
package com.example.claudeskills.features.{feature_name}.data.mapper

import javax.inject.Inject

class {Feature}Mapper @Inject constructor() {
    fun toDomain(dto: {Feature}Dto): DomainModel {
        return DomainModel(...)
    }

    fun toEntity(domain: DomainModel): {Entity}Entity {
        return {Entity}Entity(...)
    }

    fun fromEntity(entity: {Entity}Entity): DomainModel {
        return DomainModel(...)
    }
}
```

## Result Wrapper

```kotlin
sealed class Result<out T> {
    data class Success<T>(val data: T) : Result<T>()
    data class Error(val exception: Throwable) : Result<Nothing>()
    data object Loading : Result<Nothing>()
}
```

## Navigation

Type-safe navigation kullanilir. `core/navigation/Screen.kt` icinde tum route'lar tanimlanir:

```kotlin
sealed class Screen(val route: String) {
    data object Home : Screen("home")
    // Yeni ekranlar buraya eklenir
}
```

## Kurallar

1. **Her feature kendi paketinde yasasin.** Feature'lar arasi dogrudan bagimlilik olmasin.
2. **Domain katmani saf Kotlin olsun.** Android framework bagimliligi olmasin.
3. **Data katmani domain'e bagimli olsun**, tersi degil.
4. **Presentation katmani domain'e bagimli olsun**, data'ya degil.
5. **DI ile bagimliliklar cozulsun.** Manuel instance olusturma yapilmasin.
6. **UseCase'ler tek bir is yapsin.** Birden fazla sorumluluk tasimamali.
7. **ViewModel'de Android import'u olmasin** (lifecycle haric).
8. **Compose Screen'ler stateless olsun.** State ViewModel'den gelsin.
9. **Side effect'ler Channel uzerinden iletilsin** (navigation, snackbar vb.).
10. **Hata yonetimi Result wrapper ile yapilsin.**

## Feature Olusturma Kontrol Listesi

Yeni bir feature eklerken asagidaki dosyalar olusturulmali:

- [ ] `features/{name}/domain/model/{Model}.kt`
- [ ] `features/{name}/domain/repository/{Name}Repository.kt`
- [ ] `features/{name}/domain/usecase/{Action}{Model}UseCase.kt`
- [ ] `features/{name}/data/remote/{Name}Api.kt` (gerekiyorsa)
- [ ] `features/{name}/data/remote/{Name}Dto.kt` (gerekiyorsa)
- [ ] `features/{name}/data/local/{Model}Entity.kt` (gerekiyorsa)
- [ ] `features/{name}/data/local/{Model}Dao.kt` (gerekiyorsa)
- [ ] `features/{name}/data/mapper/{Name}Mapper.kt`
- [ ] `features/{name}/data/repository/{Name}RepositoryImpl.kt`
- [ ] `features/{name}/presentation/{Name}Contract.kt`
- [ ] `features/{name}/presentation/{Name}ViewModel.kt`
- [ ] `features/{name}/presentation/{Name}Screen.kt`
- [ ] `features/{name}/di/{Name}Module.kt`
- [ ] Navigation graph guncellenmeli
- [ ] Feature registry (.claude/state/features.md) guncellenmeli

## Mevcut Feature'lar

Guncel feature listesi icin `.claude/state/features.md` dosyasina bakiniz.
