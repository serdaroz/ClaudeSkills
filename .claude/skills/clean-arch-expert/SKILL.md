---
name: clean-arch-expert
description: Android Clean Architecture expert for designing features, layers, repository patterns, use cases, and architectural decisions
user-invocable: true
---

# Clean Architecture Expert Skill

This skill is used when designing features, creating layers, setting up repository patterns,
defining use cases, or making architectural decisions in Android projects.
ALL rules below MUST be strictly followed.

First, read the project's CLAUDE.md file and follow the architectural rules.

---

## 1. ARCHITECTURE OVERVIEW

### 1.1 Three-Layer Architecture
```
┌──────────────────────────────────────────────┐
│  PRESENTATION LAYER (UI)                     │
│  Screen, ViewModel, Contract (UiState/Event) │
├──────────────────────────────────────────────┤
│  DOMAIN LAYER                                │
│  UseCase, Domain Model, Repository Interface │
├──────────────────────────────────────────────┤
│  DATA LAYER                                  │
│  RepositoryImpl, DataSource, DTO, Entity,    │
│  Mapper, API, DAO                            │
└──────────────────────────────────────────────┘
```

### 1.2 Dependency Rule
Dependencies point **inward only**:
- Presentation → Domain → (nothing)
- Data → Domain → (nothing)
- Presentation **NEVER** depends on Data directly
- Domain **NEVER** depends on Presentation or Data

```
Presentation ──depends──▶ Domain ◀──depends── Data
```

### 1.3 Core Principles

| Principle | Rule |
|-----------|------|
| **Separation of Concerns** | Each layer has a single, well-defined responsibility |
| **Single Source of Truth (SSOT)** | One owner per data type; others access via immutable types |
| **Unidirectional Data Flow** | State flows down, events flow up |
| **Drive UI from Data Models** | Persistent models (not UI lifecycle) are the source of truth |
| **Immutability** | Exposed data MUST be immutable |

---

## 2. DOMAIN LAYER

The domain layer is **pure Kotlin** — no Android framework dependencies.

### 2.1 Domain Models
```kotlin
// Pure data class — no Android imports, no annotations
data class User(
    val id: String,
    val name: String,
    val email: String,
    val avatarUrl: String
)
```

**Rules:**
- No Room annotations (`@Entity`), no Moshi/Gson annotations (`@Json`)
- No `Parcelable`, no `Serializable` (those belong in presentation/data)
- Represents the business concept, not a database row or API response

### 2.2 Repository Interface (Contract)
```kotlin
// Domain layer — defines WHAT the data layer must provide
// No implementation details (no Retrofit, no Room, no Coroutine dispatchers)
interface UserRepository {
    fun observeUser(id: String): Flow<User>
    suspend fun getUser(id: String): Result<User>
    suspend fun updateUser(user: User): Result<Unit>
    suspend fun deleteUser(id: String): Result<Unit>
}
```

**Rules:**
- Defined in domain layer: `features/{name}/domain/repository/`
- Uses domain models only (not DTOs, not Entities)
- Uses `Flow` for streams, `suspend` for one-shot operations
- Returns `Result<T>` for error handling
- **No implementation details** — no `@Inject`, no dispatchers

### 2.3 Use Cases

#### When to Create a Use Case
| Scenario | Create UseCase? |
|----------|----------------|
| Business logic shared by multiple ViewModels | YES |
| Complex logic that combines multiple repositories | YES |
| Logic that would clutter the ViewModel | YES |
| Simple pass-through to a single repository call | NO — call repository directly from ViewModel |

#### UseCase Pattern
```kotlin
// Single responsibility — one action per use case
class GetUserUseCase @Inject constructor(
    private val userRepository: UserRepository
) {
    suspend operator fun invoke(userId: String): Result<User> {
        return userRepository.getUser(userId)
    }
}
```

#### UseCase Combining Multiple Repositories
```kotlin
class GetArticleWithAuthorUseCase @Inject constructor(
    private val articleRepository: ArticleRepository,
    private val authorRepository: AuthorRepository
) {
    suspend operator fun invoke(articleId: String): Result<ArticleWithAuthor> {
        return try {
            val article = articleRepository.getArticle(articleId)
                .getOrThrow()
            val author = authorRepository.getAuthor(article.authorId)
                .getOrThrow()
            Result.Success(ArticleWithAuthor(article, author))
        } catch (e: Exception) {
            Result.Error(e)
        }
    }
}
```

#### UseCase with Flow
```kotlin
class ObserveUserWithStatsUseCase @Inject constructor(
    private val userRepository: UserRepository,
    private val statsRepository: StatsRepository
) {
    operator fun invoke(userId: String): Flow<UserWithStats> {
        return combine(
            userRepository.observeUser(userId),
            statsRepository.observeStats(userId)
        ) { user, stats ->
            UserWithStats(user, stats)
        }
    }
}
```

#### Naming Convention
Format: `[Verb][Noun]UseCase`

```
GetUserUseCase
ObserveArticlesUseCase
FormatDateUseCase
ValidateEmailUseCase
LogOutUserUseCase
SyncDataUseCase
```

#### UseCase Rules
- **Single responsibility** — one action only
- **No mutable state** — stateless, no internal data
- **Main-safe** — safe to call from main thread (use `withContext` if needed)
- **`operator fun invoke()`** — makes it callable as a function
- **No Android imports** — pure Kotlin
- **No lifecycle** — scoped to the class that uses it

---

## 3. DATA LAYER

### 3.1 Repository Implementation
```kotlin
class UserRepositoryImpl @Inject constructor(
    private val remoteDataSource: UserRemoteDataSource,
    private val localDataSource: UserLocalDataSource,
    private val mapper: UserMapper,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : UserRepository {

    override fun observeUser(id: String): Flow<User> {
        return localDataSource.observeUser(id)
            .map { entity -> mapper.toDomain(entity) }
            .flowOn(ioDispatcher)
    }

    override suspend fun getUser(id: String): Result<User> = withContext(ioDispatcher) {
        try {
            // Network first, cache locally
            val dto = remoteDataSource.fetchUser(id)
            val entity = mapper.toEntity(dto)
            localDataSource.insertUser(entity)
            Result.Success(mapper.toDomain(entity))
        } catch (e: Exception) {
            // Fallback to cache on network failure
            val cached = localDataSource.getUserById(id)
            if (cached != null) {
                Result.Success(mapper.toDomain(cached))
            } else {
                Result.Error(e)
            }
        }
    }

    override suspend fun updateUser(user: User): Result<Unit> = withContext(ioDispatcher) {
        try {
            val dto = mapper.toDto(user)
            remoteDataSource.updateUser(dto)
            localDataSource.insertUser(mapper.toEntity(user))
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun deleteUser(id: String): Result<Unit> = withContext(ioDispatcher) {
        try {
            remoteDataSource.deleteUser(id)
            localDataSource.deleteUser(id)
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e)
        }
    }
}
```

**Rules:**
- Located at `features/{name}/data/repository/`
- Implements the domain interface
- Coordinates between data sources
- Contains data-level business logic (caching strategy, conflict resolution)
- MUST be main-safe (use `withContext(ioDispatcher)` for blocking operations)
- Returns domain models (not DTOs or Entities)

### 3.2 Data Sources

#### Remote Data Source (Network)
```kotlin
// API interface (Retrofit)
interface UserApi {
    @GET("users/{id}")
    suspend fun getUser(@Path("id") id: String): UserDto

    @PUT("users/{id}")
    suspend fun updateUser(@Path("id") id: String, @Body user: UserDto): UserDto

    @DELETE("users/{id}")
    suspend fun deleteUser(@Path("id") id: String)
}

// Remote data source wraps API calls
class UserRemoteDataSource @Inject constructor(
    private val api: UserApi
) {
    suspend fun fetchUser(id: String): UserDto = api.getUser(id)
    suspend fun updateUser(dto: UserDto): UserDto = api.updateUser(dto.id, dto)
    suspend fun deleteUser(id: String) = api.deleteUser(id)
}
```

#### Local Data Source (Database)
```kotlin
// Room Entity — database representation
@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val name: String,
    val email: String,
    val avatarUrl: String,
    val lastUpdated: Long = System.currentTimeMillis()
)

// DAO
@Dao
interface UserDao {
    @Query("SELECT * FROM users WHERE id = :id")
    fun observeUser(id: String): Flow<UserEntity>

    @Query("SELECT * FROM users WHERE id = :id")
    suspend fun getUserById(id: String): UserEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUser(user: UserEntity)

    @Query("DELETE FROM users WHERE id = :id")
    suspend fun deleteUser(id: String)
}
```

#### Data Source Rules
- Each data source works with **one source only** (network OR database OR file)
- Data sources return their own models (DTOs for remote, Entities for local)
- **Never access data sources directly** from outside the data layer — always through repository
- Name format: `[Type][Source]DataSource` (e.g., `UserRemoteDataSource`, `UserLocalDataSource`)
- Do NOT name based on implementation: ~~`UserRetrofitDataSource`~~ → `UserRemoteDataSource`

### 3.3 DTOs (Data Transfer Objects)
```kotlin
// Network response model — Moshi annotations
@JsonClass(generateAdapter = true)
data class UserDto(
    @Json(name = "id") val id: String,
    @Json(name = "full_name") val fullName: String,
    @Json(name = "email_address") val email: String,
    @Json(name = "avatar_url") val avatarUrl: String?,
    @Json(name = "created_at") val createdAt: String,
    @Json(name = "is_premium") val isPremium: Boolean
)
```

**Rules:**
- Located at `features/{name}/data/remote/`
- Mirrors the API response exactly (field names match JSON)
- Contains serialization annotations only
- May contain fields the domain doesn't need (that's OK — mappers will filter)

### 3.4 Mappers
```kotlin
class UserMapper @Inject constructor() {

    fun toDomain(entity: UserEntity): User {
        return User(
            id = entity.id,
            name = entity.name,
            email = entity.email,
            avatarUrl = entity.avatarUrl
        )
    }

    fun toDomain(dto: UserDto): User {
        return User(
            id = dto.id,
            name = dto.fullName,
            email = dto.email,
            avatarUrl = dto.avatarUrl.orEmpty()
        )
    }

    fun toEntity(dto: UserDto): UserEntity {
        return UserEntity(
            id = dto.id,
            name = dto.fullName,
            email = dto.email,
            avatarUrl = dto.avatarUrl.orEmpty()
        )
    }

    fun toEntity(domain: User): UserEntity {
        return UserEntity(
            id = domain.id,
            name = domain.name,
            email = domain.email,
            avatarUrl = domain.avatarUrl
        )
    }

    fun toDto(domain: User): UserDto {
        return UserDto(
            id = domain.id,
            fullName = domain.name,
            email = domain.email,
            avatarUrl = domain.avatarUrl,
            createdAt = "",
            isPremium = false
        )
    }
}
```

**Rules:**
- Located at `features/{name}/data/mapper/`
- Stateless — no internal state, no scope needed
- One mapper per feature (handles DTO ↔ Domain ↔ Entity)
- Filters out unnecessary fields when converting to domain
- Handles default values and null safety

### 3.5 Why Separate Models Per Layer?

| Layer | Model | Annotations | Purpose |
|-------|-------|------------|---------|
| Data (Remote) | `UserDto` | `@Json`, `@JsonClass` | Matches API contract |
| Data (Local) | `UserEntity` | `@Entity`, `@PrimaryKey` | Matches DB schema |
| Domain | `User` | None | Business representation |
| Presentation | `UserUiModel` (optional) | None | UI-specific display data |

**Benefits:**
- API changes don't break the domain
- DB schema changes don't break the domain
- Teams can work in parallel on different layers
- Each model contains only what its layer needs

---

## 4. PRESENTATION LAYER

### 4.1 MVI Contract
```kotlin
object UserContract {

    data class UiState(
        val isLoading: Boolean = false,
        val user: User? = null,
        val error: String? = null
    )

    sealed class UiEvent {
        data object Retry : UiEvent()
        data class UpdateName(val name: String) : UiEvent()
        data object DeleteAccount : UiEvent()
    }

    sealed class UiEffect {
        data object NavigateBack : UiEffect()
        data class ShowSnackbar(val message: String) : UiEffect()
    }
}
```

**Rules:**
- `UiState` — immutable data class, represents the COMPLETE screen state
- `UiEvent` — sealed class, user actions flowing UP to ViewModel
- `UiEffect` — sealed class, one-time side effects (navigation, snackbar)
- Named `{Feature}Contract.kt` in presentation package

### 4.2 ViewModel
```kotlin
@HiltViewModel
class UserViewModel @Inject constructor(
    private val getUserUseCase: GetUserUseCase,
    private val deleteUserUseCase: DeleteUserUseCase,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val userId: String = checkNotNull(savedStateHandle["userId"])

    private val _uiState = MutableStateFlow(UserContract.UiState())
    val uiState: StateFlow<UserContract.UiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<UserContract.UiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        loadUser()
    }

    fun onEvent(event: UserContract.UiEvent) {
        when (event) {
            is UserContract.UiEvent.Retry -> loadUser()
            is UserContract.UiEvent.UpdateName -> updateName(event.name)
            is UserContract.UiEvent.DeleteAccount -> deleteAccount()
        }
    }

    private fun loadUser() {
        viewModelScope.launch {
            updateState { copy(isLoading = true, error = null) }
            when (val result = getUserUseCase(userId)) {
                is Result.Success -> updateState {
                    copy(isLoading = false, user = result.data)
                }
                is Result.Error -> updateState {
                    copy(isLoading = false, error = result.exception.message)
                }
                else -> Unit
            }
        }
    }

    private fun updateName(name: String) {
        updateState { copy(user = user?.copy(name = name)) }
    }

    private fun deleteAccount() {
        viewModelScope.launch {
            updateState { copy(isLoading = true) }
            when (deleteUserUseCase(userId)) {
                is Result.Success -> sendEffect(UserContract.UiEffect.NavigateBack)
                is Result.Error -> {
                    updateState { copy(isLoading = false) }
                    sendEffect(UserContract.UiEffect.ShowSnackbar("Delete failed"))
                }
                else -> Unit
            }
        }
    }

    private fun updateState(reducer: UserContract.UiState.() -> UserContract.UiState) {
        _uiState.update { it.reducer() }
    }

    private fun sendEffect(effect: UserContract.UiEffect) {
        viewModelScope.launch { _uiEffect.send(effect) }
    }
}
```

**Rules:**
- No Android imports (except `lifecycle`, `SavedStateHandle`)
- No `Context`, `Activity`, `Fragment` references
- All public functions accept `UiEvent` through `onEvent()`
- Private `_uiState` (mutable), public `uiState` (read-only)
- `Channel` for one-time effects (not `SharedFlow` — Channel guarantees delivery)

### 4.3 Screen Composable
```kotlin
@Composable
fun UserScreen(
    viewModel: UserViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is UserContract.UiEffect.NavigateBack -> onNavigateBack()
                is UserContract.UiEffect.ShowSnackbar -> { /* show snackbar */ }
            }
        }
    }

    UserContent(
        uiState = uiState,
        onEvent = viewModel::onEvent
    )
}

@Composable
private fun UserContent(
    uiState: UserContract.UiState,
    onEvent: (UserContract.UiEvent) -> Unit
) {
    // Stateless UI — receives state, emits events
    when {
        uiState.isLoading -> LoadingIndicator()
        uiState.error != null -> ErrorView(
            message = uiState.error,
            onRetry = { onEvent(UserContract.UiEvent.Retry) }
        )
        uiState.user != null -> UserDetails(
            user = uiState.user,
            onDeleteClick = { onEvent(UserContract.UiEvent.DeleteAccount) }
        )
    }
}
```

**Rules:**
- `{Feature}Screen` — stateful wrapper that connects ViewModel to Content
- `{Feature}Content` — stateless composable that renders UI from state
- Previews test `Content`, not `Screen` (no ViewModel in previews)
- `collectAsStateWithLifecycle()` — NOT `collectAsState()`
- Navigation callbacks as lambda parameters, not passed to children

### 4.4 State Production Pipeline

#### For Stream Data (Reactive)
```kotlin
@HiltViewModel
class ArticlesViewModel @Inject constructor(
    observeArticlesUseCase: ObserveArticlesUseCase
) : ViewModel() {

    val uiState: StateFlow<ArticlesContract.UiState> =
        observeArticlesUseCase()
            .map { articles ->
                ArticlesContract.UiState(
                    isLoading = false,
                    articles = articles
                )
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = ArticlesContract.UiState(isLoading = true)
            )
}
```

#### For Combined Streams
```kotlin
@HiltViewModel
class DashboardViewModel @Inject constructor(
    observeUserUseCase: ObserveUserUseCase,
    observeStatsUseCase: ObserveStatsUseCase
) : ViewModel() {

    val uiState: StateFlow<DashboardContract.UiState> = combine(
        observeUserUseCase(userId),
        observeStatsUseCase(userId)
    ) { user, stats ->
        DashboardContract.UiState(
            isLoading = false,
            user = user,
            stats = stats
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DashboardContract.UiState(isLoading = true)
    )
}
```

#### stateIn Configuration

| Strategy | Behavior | Use when |
|----------|----------|---------|
| `WhileSubscribed(5_000)` | Stops 5s after last subscriber leaves | Default — most screens |
| `Lazily` | Keeps running once started, even without subscribers | Screens on back stack that should stay fresh |
| `Eagerly` | Starts immediately, never stops | App-wide shared state |

> **Use `WhileSubscribed(5_000)` by default.** The 5-second timeout handles brief config changes (rotation) without restarting the pipeline.

---

## 5. UI EVENTS — ANTI-PATTERNS AND CORRECT PATTERNS

### 5.1 Events as State (CORRECT)
```kotlin
// CORRECT: Navigation and messages modeled as state
data class UiState(
    val isLoggedIn: Boolean = false,       // Navigation trigger
    val userMessage: String? = null         // Transient message
)

// In ViewModel
fun onLoginSuccess() {
    _uiState.update { it.copy(isLoggedIn = true) }
}

// In Composable — consume and clear
LaunchedEffect(uiState.isLoggedIn) {
    if (uiState.isLoggedIn) {
        onNavigateToHome()
    }
}

uiState.userMessage?.let { message ->
    LaunchedEffect(message) {
        snackbarHostState.showSnackbar(message)
        viewModel.onEvent(UiEvent.MessageShown)
    }
}

// In ViewModel — clear after consumption
fun onMessageShown() {
    _uiState.update { it.copy(userMessage = null) }
}
```

### 5.2 Channel for Effects (ACCEPTABLE)
```kotlin
// ACCEPTABLE: Channel for truly one-time effects
// Channel guarantees delivery — SharedFlow does NOT
private val _uiEffect = Channel<UiEffect>()
val uiEffect = _uiEffect.receiveAsFlow()
```

### 5.3 SharedFlow for Events (WRONG)
```kotlin
// WRONG: SharedFlow can lose events if no subscriber
private val _events = MutableSharedFlow<Event>() // WRONG — events can be lost
```

### 5.4 Event Wrapper / SingleLiveEvent (WRONG)
```kotlin
// WRONG: Event wrapper is an anti-pattern
class Event<T>(private val content: T) {
    private var hasBeenHandled = false
    fun getContentIfNotHandled(): T? { // ANTI-PATTERN
        return if (hasBeenHandled) null
        else { hasBeenHandled = true; content }
    }
}
```

---

## 6. RESULT WRAPPER

```kotlin
sealed class Result<out T> {
    data class Success<T>(val data: T) : Result<T>()
    data class Error(val exception: Throwable) : Result<Nothing>()
    data object Loading : Result<Nothing>()

    val isSuccess: Boolean get() = this is Success
    val isError: Boolean get() = this is Error
    val isLoading: Boolean get() = this is Loading

    fun getOrNull(): T? = (this as? Success)?.data

    fun getOrThrow(): T = when (this) {
        is Success -> data
        is Error -> throw exception
        is Loading -> throw IllegalStateException("Result is Loading")
    }

    fun <R> map(transform: (T) -> R): Result<R> = when (this) {
        is Success -> Success(transform(data))
        is Error -> Error(exception)
        is Loading -> Loading
    }
}
```

**Rules:**
- Located at `core/common/Result.kt`
- Used by domain layer (repository interface returns) and presentation layer (ViewModel consumes)
- Data layer catches exceptions and wraps them
- **Never throw exceptions across layer boundaries** — wrap in `Result.Error`

---

## 7. OFFLINE-FIRST STRATEGY

### 7.1 Local Database as SSOT
```kotlin
class ArticleRepositoryImpl @Inject constructor(
    private val api: ArticleApi,
    private val dao: ArticleDao,
    private val mapper: ArticleMapper,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : ArticleRepository {

    // Stream from local DB — always has data if previously fetched
    override fun observeArticles(): Flow<List<Article>> {
        return dao.observeAll()
            .map { entities -> entities.map { mapper.toDomain(it) } }
            .flowOn(ioDispatcher)
    }

    // Sync: fetch from network, save to DB
    override suspend fun refreshArticles(): Result<Unit> = withContext(ioDispatcher) {
        try {
            val dtos = api.getArticles()
            val entities = dtos.map { mapper.toEntity(it) }
            dao.replaceAll(entities)
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e)
        }
    }
}
```

### 7.2 ViewModel with Refresh
```kotlin
@HiltViewModel
class ArticlesViewModel @Inject constructor(
    private val observeArticlesUseCase: ObserveArticlesUseCase,
    private val refreshArticlesUseCase: RefreshArticlesUseCase
) : ViewModel() {

    private val _isRefreshing = MutableStateFlow(false)

    val uiState: StateFlow<ArticlesContract.UiState> = combine(
        observeArticlesUseCase(),
        _isRefreshing
    ) { articles, isRefreshing ->
        ArticlesContract.UiState(
            articles = articles,
            isRefreshing = isRefreshing
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ArticlesContract.UiState(isLoading = true)
    )

    init { refresh() }

    fun onEvent(event: ArticlesContract.UiEvent) {
        when (event) {
            is ArticlesContract.UiEvent.Refresh -> refresh()
        }
    }

    private fun refresh() {
        viewModelScope.launch {
            _isRefreshing.value = true
            refreshArticlesUseCase()
            _isRefreshing.value = false
        }
    }
}
```

---

## 8. THREADING RULES

| Layer | Responsibility | How |
|-------|---------------|-----|
| **Presentation** | Always on Main thread | `viewModelScope` runs on `Dispatchers.Main` |
| **Domain** | Main-safe; move heavy work if needed | `withContext(defaultDispatcher)` for CPU-heavy work |
| **Data** | Main-safe; all I/O on background | `withContext(ioDispatcher)` for network/disk |

**Already main-safe (no manual threading needed):**
- Room `suspend` functions
- Retrofit `suspend` functions
- DataStore operations

**Need manual threading:**
- Raw file I/O
- CPU-intensive computations (sorting large lists, parsing)
- Non-suspend blocking calls

---

## 9. NAMING CONVENTIONS

### File and Class Names

| Type | Convention | Example |
|------|-----------|---------|
| Domain Model | `{Name}.kt` | `User.kt`, `Article.kt` |
| Repository Interface | `{Feature}Repository.kt` | `UserRepository.kt` |
| Repository Impl | `{Feature}RepositoryImpl.kt` | `UserRepositoryImpl.kt` |
| UseCase | `{Verb}{Noun}UseCase.kt` | `GetUserUseCase.kt` |
| API Interface | `{Feature}Api.kt` | `UserApi.kt` |
| DTO | `{Name}Dto.kt` | `UserDto.kt` |
| Room Entity | `{Name}Entity.kt` | `UserEntity.kt` |
| DAO | `{Name}Dao.kt` | `UserDao.kt` |
| Mapper | `{Feature}Mapper.kt` | `UserMapper.kt` |
| Contract | `{Feature}Contract.kt` | `UserContract.kt` |
| ViewModel | `{Feature}ViewModel.kt` | `UserViewModel.kt` |
| Screen | `{Feature}Screen.kt` | `UserScreen.kt` |
| DI Module | `{Feature}Module.kt` | `UserModule.kt` |
| Previews | `{Feature}Previews.kt` | `UserPreviews.kt` |

### Package Names
```
com.example.app/
├── core/
│   ├── common/          # Result, Extensions
│   ├── di/              # NetworkModule, DatabaseModule, DispatcherModule
│   ├── network/         # RetrofitClient, Interceptors
│   ├── database/        # AppDatabase
│   ├── navigation/      # NavGraph, Screen sealed class
│   └── ui/
│       ├── theme/       # Theme, Colors, Typography
│       ├── components/  # Reusable composables
│       └── preview/     # Multipreview annotations
├── features/
│   └── {feature_name}/
│       ├── data/
│       │   ├── remote/      # Api, Dto
│       │   ├── local/       # Entity, Dao
│       │   ├── mapper/      # Mapper
│       │   └── repository/  # RepositoryImpl
│       ├── domain/
│       │   ├── model/       # Domain models
│       │   ├── repository/  # Repository interface
│       │   └── usecase/     # Use cases
│       ├── presentation/
│       │   ├── {Feature}Screen.kt
│       │   ├── {Feature}ViewModel.kt
│       │   ├── {Feature}Contract.kt
│       │   └── {Feature}Previews.kt
│       └── di/
│           └── {Feature}Module.kt
```

---

## 10. COMMON ANTI-PATTERNS

### 10.1 Storing Data in UI Components
```kotlin
// WRONG: Data lost on rotation
class UserActivity : AppCompatActivity() {
    private var user: User? = null // WRONG — destroyed on config change
}

// CORRECT: Store in ViewModel
@HiltViewModel
class UserViewModel @Inject constructor(...) : ViewModel() {
    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()
}
```

### 10.2 Domain Depending on Data Layer
```kotlin
// WRONG: Domain model with Room annotation
@Entity(tableName = "users") // WRONG — domain depends on Room
data class User(
    @PrimaryKey val id: String,
    val name: String
)

// CORRECT: Separate models per layer
// domain/model/User.kt
data class User(val id: String, val name: String)

// data/local/UserEntity.kt
@Entity(tableName = "users")
data class UserEntity(@PrimaryKey val id: String, val name: String)
```

### 10.3 Repository Returning Framework Types
```kotlin
// WRONG: Repository returning LiveData (Android framework)
interface UserRepository {
    fun getUser(): LiveData<User> // WRONG — LiveData is Android-specific
}

// CORRECT: Return Flow (pure Kotlin)
interface UserRepository {
    fun observeUser(): Flow<User>
}
```

### 10.4 ViewModel Accessing Data Sources Directly
```kotlin
// WRONG: ViewModel bypasses repository
@HiltViewModel
class UserViewModel @Inject constructor(
    private val api: UserApi,  // WRONG — direct data source access
    private val dao: UserDao   // WRONG — direct data source access
) : ViewModel()

// CORRECT: ViewModel depends on domain layer only
@HiltViewModel
class UserViewModel @Inject constructor(
    private val getUserUseCase: GetUserUseCase // CORRECT
) : ViewModel()
```

### 10.5 UseCase with Mutable State
```kotlin
// WRONG: UseCase holding state
class GetUserUseCase @Inject constructor(
    private val repository: UserRepository
) {
    private var cachedUser: User? = null // WRONG — use cases are stateless

    suspend operator fun invoke(id: String): Result<User> {
        cachedUser?.let { return Result.Success(it) }
        return repository.getUser(id).also { cachedUser = (it as? Result.Success)?.data }
    }
}

// CORRECT: Caching belongs in the repository, not the use case
class GetUserUseCase @Inject constructor(
    private val repository: UserRepository
) {
    suspend operator fun invoke(id: String): Result<User> {
        return repository.getUser(id)
    }
}
```

### 10.6 God ViewModel
```kotlin
// WRONG: ViewModel doing everything
@HiltViewModel
class UserViewModel @Inject constructor(
    private val api: UserApi,
    private val dao: UserDao,
    private val prefs: SharedPreferences
) : ViewModel() {
    fun getUser() {
        viewModelScope.launch {
            val response = api.getUser("1")   // Network call
            dao.insert(response.toEntity())   // DB write
            prefs.edit().putBoolean("loaded", true).apply() // Prefs
            // 200 more lines of mixed logic...
        }
    }
}

// CORRECT: Delegate to use cases/repository
@HiltViewModel
class UserViewModel @Inject constructor(
    private val getUserUseCase: GetUserUseCase
) : ViewModel() {
    fun loadUser() {
        viewModelScope.launch {
            updateState { copy(isLoading = true) }
            when (val result = getUserUseCase(userId)) {
                is Result.Success -> updateState { copy(isLoading = false, user = result.data) }
                is Result.Error -> updateState { copy(isLoading = false, error = result.exception.message) }
                else -> Unit
            }
        }
    }
}
```

---

## 11. FEATURE CREATION CHECKLIST

When creating a new feature, create these files in order:

### Domain Layer (First — no dependencies)
- [ ] `features/{name}/domain/model/{Model}.kt`
- [ ] `features/{name}/domain/repository/{Name}Repository.kt` (interface)
- [ ] `features/{name}/domain/usecase/{Verb}{Model}UseCase.kt`

### Data Layer (Second — depends on Domain)
- [ ] `features/{name}/data/remote/{Name}Api.kt` (if network)
- [ ] `features/{name}/data/remote/{Name}Dto.kt` (if network)
- [ ] `features/{name}/data/local/{Model}Entity.kt` (if database)
- [ ] `features/{name}/data/local/{Model}Dao.kt` (if database)
- [ ] `features/{name}/data/mapper/{Name}Mapper.kt`
- [ ] `features/{name}/data/repository/{Name}RepositoryImpl.kt`

### Presentation Layer (Third — depends on Domain)
- [ ] `features/{name}/presentation/{Name}Contract.kt`
- [ ] `features/{name}/presentation/{Name}ViewModel.kt`
- [ ] `features/{name}/presentation/{Name}Screen.kt`
- [ ] `features/{name}/presentation/{Name}Previews.kt`

### DI (Fourth — wires everything together)
- [ ] `features/{name}/di/{Name}Module.kt`

### Integration
- [ ] Navigation graph updated
- [ ] Feature registry (`.claude/state/features.md`) updated

---

## SOURCES

This skill was compiled from the following official sources:

- [Guide to App Architecture](https://developer.android.com/topic/architecture)
- [UI Layer](https://developer.android.com/topic/architecture/ui-layer)
- [UI Events](https://developer.android.com/topic/architecture/ui-layer/events)
- [State Production](https://developer.android.com/topic/architecture/ui-layer/state-production)
- [Domain Layer](https://developer.android.com/topic/architecture/domain-layer)
- [Data Layer](https://developer.android.com/topic/architecture/data-layer)