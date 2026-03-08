---
name: coroutines-flow-expert
description: Kotlin Coroutines and Flow expert for async operations, structured concurrency, Flow operators, and reactive streams
user-invocable: true
---

# Coroutines & Flow Expert Skill

You are a Kotlin Coroutines and Flow expert for Android projects. Follow these rules strictly when implementing asynchronous operations, managing coroutine scopes, using Flow operators, handling exceptions, and structuring reactive data streams.

**Read `CLAUDE.md` first** for project-specific architecture and conventions.

---

## 1. DISPATCHERS

| Dispatcher | Use For | Thread Pool |
|------------|---------|-------------|
| `Dispatchers.Main` | UI updates, lightweight work | Main/UI thread |
| `Dispatchers.IO` | Network, file I/O, database | Shared pool (64+ threads) |
| `Dispatchers.Default` | CPU-intensive (sorting, parsing) | CPU core count threads |
| `Dispatchers.Unconfined` | Testing only | Caller's thread |

### Rule: Always Inject Dispatchers

```kotlin
// GOOD -- testable, injectable
class NewsRepository @Inject constructor(
    private val api: NewsApi,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    suspend fun fetchNews(): List<Article> = withContext(ioDispatcher) {
        api.getNews()
    }
}

// BAD -- hardcoded, not testable
class NewsRepository @Inject constructor(private val api: NewsApi) {
    suspend fun fetchNews(): List<Article> = withContext(Dispatchers.IO) {
        api.getNews()
    }
}
```

### Dispatcher Qualifiers (Hilt)

```kotlin
@Module
@InstallIn(SingletonComponent::class)
object DispatcherModule {

    @IoDispatcher
    @Provides
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @DefaultDispatcher
    @Provides
    fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @MainDispatcher
    @Provides
    fun provideMainDispatcher(): CoroutineDispatcher = Dispatchers.Main
}

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class MainDispatcher
```

---

## 2. STRUCTURED CONCURRENCY

### Core Rules

1. A parent coroutine waits for all children to complete
2. Cancelling a parent cancels all children
3. An uncaught exception in a child propagates to the parent

### CoroutineScope Usage

| Scope | Lifecycle | Use In |
|-------|-----------|--------|
| `viewModelScope` | ViewModel cleared | ViewModel |
| `lifecycleScope` | Activity/Fragment destroyed | Activity/Fragment |
| Application scope | App process | Application-level work |
| `coroutineScope { }` | Suspend function block | Use cases (parallel decomposition) |

### Parallel Decomposition

```kotlin
class GetBookAndAuthorsUseCase @Inject constructor(
    private val booksRepository: BooksRepository,
    private val authorsRepository: AuthorsRepository
) {
    suspend operator fun invoke(): BookAndAuthors {
        return coroutineScope {
            val books = async { booksRepository.getAllBooks() }
            val authors = async { authorsRepository.getAllAuthors() }
            BookAndAuthors(books.await(), authors.await())
        }
    }
}
```

### External Scope for Work That Must Complete

```kotlin
class ArticlesRepository @Inject constructor(
    private val dataSource: ArticlesDataSource,
    @ApplicationScope private val externalScope: CoroutineScope
) {
    suspend fun bookmarkArticle(article: Article) {
        externalScope.launch {
            dataSource.bookmarkArticle(article)
        }.join()
    }
}
```

---

## 3. SUSPEND FUNCTIONS

### Main-Safety Rule

Every suspend function must be safe to call from the main thread. Move blocking work inside the function using `withContext`.

```kotlin
// GOOD -- caller doesn't need to worry about dispatchers
class NewsRepository @Inject constructor(
    private val api: NewsApi,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    suspend fun fetchLatestNews(): List<Article> = withContext(ioDispatcher) {
        api.getLatestNews()
    }
}

// Use case needs no dispatcher -- downstream is already main-safe
class GetLatestNewsUseCase @Inject constructor(
    private val repository: NewsRepository
) {
    suspend operator fun invoke(): Result<List<Article>> {
        return try {
            Result.Success(repository.fetchLatestNews())
        } catch (e: Exception) {
            Result.Error(e)
        }
    }
}

// ViewModel calls directly -- no withContext needed
viewModelScope.launch {
    val result = getLatestNewsUseCase()
    _uiState.update { it.copy(news = result) }
}
```

---

## 4. EXCEPTION HANDLING

### Try-Catch in ViewModel

```kotlin
viewModelScope.launch {
    try {
        val news = repository.fetchLatestNews()
        updateState { copy(news = news, isLoading = false) }
    } catch (e: IOException) {
        updateState { copy(error = e.message, isLoading = false) }
    }
    // NEVER catch CancellationException
}
```

### Result Wrapper Pattern

```kotlin
sealed class Result<out T> {
    data class Success<T>(val data: T) : Result<T>()
    data class Error(val exception: Throwable) : Result<Nothing>()
    data object Loading : Result<Nothing>()
}

// Repository wraps exceptions
class LoginRepository @Inject constructor(
    private val api: AuthApi,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    suspend fun login(credentials: Credentials): Result<AuthToken> =
        withContext(ioDispatcher) {
            try {
                val response = api.login(credentials)
                Result.Success(response.toAuthToken())
            } catch (e: Exception) {
                Result.Error(e)
            }
        }
}
```

### Critical Rule: Never Catch CancellationException

```kotlin
// BAD -- breaks structured concurrency
try {
    doWork()
} catch (e: Exception) {  // Catches CancellationException too
    handleError(e)
}

// GOOD -- catch specific exception types
try {
    doWork()
} catch (e: IOException) {
    handleError(e)
} catch (e: HttpException) {
    handleError(e)
}
```

---

## 5. CANCELLATION

### Manual Cancellation

```kotlin
class SearchViewModel @Inject constructor(
    private val searchUseCase: SearchUseCase
) : ViewModel() {

    private var searchJob: Job? = null

    fun onEvent(event: SearchContract.UiEvent) {
        when (event) {
            is SearchContract.UiEvent.Search -> {
                searchJob?.cancel()
                searchJob = viewModelScope.launch {
                    val results = searchUseCase(event.query)
                    updateState { copy(results = results) }
                }
            }
        }
    }
}
```

### Cooperative Cancellation

```kotlin
suspend fun processFiles(files: List<File>) {
    for (file in files) {
        ensureActive()  // Check for cancellation
        processFile(file)
    }
}
```

### Timeout

```kotlin
viewModelScope.launch {
    val result = withTimeoutOrNull(5000L) {
        repository.fetchData()
    }
    if (result == null) {
        updateState { copy(error = "Request timed out") }
    } else {
        updateState { copy(data = result) }
    }
}
```

---

## 6. COLD FLOWS

### Creating Flows

```kotlin
// flow { } builder -- most common
fun getArticles(): Flow<List<Article>> = flow {
    val articles = api.getArticles()
    emit(articles)
}

// Room DAO returns Flow for reactive queries
@Dao
interface ArticleDao {
    @Query("SELECT * FROM articles ORDER BY date DESC")
    fun getArticles(): Flow<List<ArticleEntity>>
}
```

### Flow Properties

- **Cold**: Code inside `flow { }` runs only when collected
- **Each collector** gets independent execution
- **Lazily evaluated**: No work until `collect` is called

### Anti-Pattern: withContext Inside flow Builder

```kotlin
// BAD -- IllegalStateException (emission from different context)
fun getData(): Flow<Data> = flow {
    withContext(Dispatchers.IO) {
        emit(fetchData())  // ILLEGAL
    }
}

// GOOD -- use flowOn for upstream context change
fun getData(): Flow<Data> = flow {
    emit(fetchData())
}.flowOn(Dispatchers.IO)
```

---

## 7. FLOW OPERATORS

### Intermediate Operators

```kotlin
// map -- transform each value
repository.getArticles()
    .map { articles -> articles.filter { it.isPublished } }

// filter -- keep matching values
repository.getUsers()
    .filter { users -> users.isNotEmpty() }

// transform -- flexible, can emit multiple values
repository.getIds()
    .transform { id ->
        emit("Loading $id")
        emit(repository.getItem(id))
    }

// onEach -- side effects without transformation
repository.getArticles()
    .onEach { articles -> cache.save(articles) }

// take -- limit emissions
repository.getUpdates()
    .take(5)

// distinctUntilChanged -- skip duplicates
stateFlow
    .map { it.selectedTab }
    .distinctUntilChanged()

// debounce -- wait for pause in emissions
searchQueryFlow
    .debounce(300)
    .flatMapLatest { query -> repository.search(query) }
```

### Terminal Operators

```kotlin
// collect -- process each value
flow.collect { value -> processValue(value) }

// first -- get first value
val first = flow.first()

// toList -- collect all into list
val list = flow.toList()

// reduce -- accumulate values
val sum = intFlow.reduce { acc, value -> acc + value }

// fold -- accumulate with initial value
val sum = intFlow.fold(0) { acc, value -> acc + value }

// launchIn -- non-blocking collection, returns Job
flow
    .onEach { value -> processValue(value) }
    .launchIn(scope)
```

### flowOn -- Change Upstream Context

```kotlin
class NewsRepository @Inject constructor(
    private val newsDataSource: NewsDataSource,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {
    val favoriteNews: Flow<List<Article>> =
        newsDataSource.latestNews
            .map { news -> news.filter { it.isFavorite } }
            .onEach { news -> cache.save(news) }
            .flowOn(defaultDispatcher)  // map and onEach run on defaultDispatcher
            .catch { e -> emit(cache.getLastSaved()) }
}
```

---

## 8. FLOW EXCEPTION HANDLING

### catch Operator (Upstream Only)

```kotlin
repository.getArticles()
    .map { articles -> articles.filter { it.isPublished } }
    .catch { e ->
        // Catches upstream exceptions (repository + map)
        // Does NOT catch downstream (collect) exceptions
        emit(emptyList())
    }
    .collect { articles -> updateUI(articles) }
```

### Declarative Pattern

```kotlin
repository.getArticles()
    .onEach { articles -> processArticles(articles) }
    .catch { e -> emit(fallbackArticles()) }
    .collect()  // Empty collect -- all logic in onEach
```

### onCompletion

```kotlin
repository.getArticles()
    .onCompletion { cause ->
        if (cause != null) {
            // Flow completed with error
        } else {
            // Flow completed normally
        }
    }
    .catch { e -> handleError(e) }
    .collect { articles -> updateUI(articles) }
```

---

## 9. STATEFLOW

### ViewModel Pattern

```kotlin
@HiltViewModel
class NewsViewModel @Inject constructor(
    private val getNewsUseCase: GetNewsUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(NewsContract.UiState())
    val uiState: StateFlow<NewsContract.UiState> = _uiState.asStateFlow()

    init {
        loadNews()
    }

    private fun loadNews() {
        viewModelScope.launch {
            updateState { copy(isLoading = true) }
            when (val result = getNewsUseCase()) {
                is Result.Success -> updateState {
                    copy(news = result.data, isLoading = false)
                }
                is Result.Error -> updateState {
                    copy(error = result.exception.message, isLoading = false)
                }
                is Result.Loading -> { /* already set above */ }
            }
        }
    }

    private fun updateState(reducer: NewsContract.UiState.() -> NewsContract.UiState) {
        _uiState.update { it.reducer() }
    }
}
```

### Converting Cold Flow to StateFlow

```kotlin
val articles: StateFlow<List<Article>> = repository.getArticles()
    .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )
```

### SharingStarted Policies

| Policy | Behavior | Use When |
|--------|----------|----------|
| `WhileSubscribed(stopTimeoutMillis)` | Active while subscribed + timeout | UI state (use 5000ms for config changes) |
| `Eagerly` | Starts immediately, never stops | App-wide state |
| `Lazily` | Starts on first subscriber, never stops | Data that loads once |

### Rule: WhileSubscribed(5000) for UI State

```kotlin
// GOOD -- survives configuration changes (5s timeout)
val uiState: StateFlow<UiState> = flow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialState)

// BAD -- restarts on every config change
val uiState: StateFlow<UiState> = flow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), initialState)
```

---

## 10. SHAREDFLOW

### Event Channel Pattern (One-Time Effects)

```kotlin
@HiltViewModel
class CheckoutViewModel @Inject constructor(
    private val placeOrderUseCase: PlaceOrderUseCase
) : ViewModel() {

    private val _uiEffect = Channel<CheckoutContract.UiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    fun onEvent(event: CheckoutContract.UiEvent) {
        when (event) {
            is CheckoutContract.UiEvent.PlaceOrder -> {
                viewModelScope.launch {
                    when (val result = placeOrderUseCase(event.order)) {
                        is Result.Success -> {
                            _uiEffect.send(CheckoutContract.UiEffect.NavigateToSuccess)
                        }
                        is Result.Error -> {
                            _uiEffect.send(
                                CheckoutContract.UiEffect.ShowSnackbar(result.exception.message ?: "Error")
                            )
                        }
                        is Result.Loading -> { }
                    }
                }
            }
        }
    }
}
```

### SharedFlow for Broadcasting Events

```kotlin
class EventBus @Inject constructor() {
    private val _events = MutableSharedFlow<AppEvent>(
        replay = 0,
        extraBufferCapacity = 10,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val events: SharedFlow<AppEvent> = _events.asSharedFlow()

    suspend fun emit(event: AppEvent) {
        _events.emit(event)
    }
}
```

### SharedFlow Configuration

```kotlin
MutableSharedFlow<Event>(
    replay = 0,                                   // No replay for events
    extraBufferCapacity = 10,                      // Buffer size
    onBufferOverflow = BufferOverflow.DROP_OLDEST  // Drop policy
)
// BufferOverflow options: SUSPEND (default), DROP_LATEST, DROP_OLDEST
```

---

## 11. STATEFLOW vs SHAREDFLOW vs CHANNEL

| Feature | StateFlow | SharedFlow | Channel |
|---------|-----------|------------|---------|
| Has `.value` | Yes | No | No |
| Initial value | Required | No | No |
| Replay | Always 1 (latest) | Configurable | No |
| Multiple collectors | All get same value | All get same emissions | One collector gets each emission |
| Use case | UI state | Broadcast events | One-time effects |
| Equality check | `distinctUntilChanged` built-in | No | N/A |

### Decision Guide

```
What type of data are you exposing?
├── Continuous state (UI state) -> StateFlow
├── One-time events consumed by one observer -> Channel (receiveAsFlow)
└── Broadcast events consumed by multiple observers -> SharedFlow
```

---

## 12. COMPOSING FLOWS

### combine -- Re-emit on Any Update

```kotlin
val uiState: StateFlow<HomeUiState> = combine(
    userRepository.getUser(),
    articlesRepository.getArticles(),
    settingsRepository.getSettings()
) { user, articles, settings ->
    HomeUiState(
        user = user,
        articles = articles,
        darkMode = settings.darkMode
    )
}.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5_000),
    initialValue = HomeUiState()
)
```

### zip -- Pair Values 1:1

```kotlin
val paired: Flow<Pair<User, Profile>> = usersFlow.zip(profilesFlow) { user, profile ->
    Pair(user, profile)
}
```

### flatMapLatest -- Cancel Previous on New Emission

```kotlin
val searchResults: Flow<List<SearchResult>> = searchQuery
    .debounce(300)
    .distinctUntilChanged()
    .flatMapLatest { query ->
        if (query.isBlank()) flowOf(emptyList())
        else repository.search(query)
    }
```

### flatMapConcat vs flatMapMerge vs flatMapLatest

| Operator | Behavior | Use When |
|----------|----------|----------|
| `flatMapConcat` | Sequential (waits for each inner flow) | Order matters, no overlap |
| `flatMapMerge` | Concurrent (all inner flows in parallel) | Independent parallel work |
| `flatMapLatest` | Cancels previous on new emission | Search, latest value matters |

---

## 13. COLLECTING IN UI

### Jetpack Compose (Preferred)

```kotlin
@Composable
fun NewsScreen(
    viewModel: NewsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is NewsContract.UiEffect.ShowSnackbar -> { /* show snackbar */ }
                is NewsContract.UiEffect.NavigateToDetail -> { /* navigate */ }
            }
        }
    }

    NewsContent(
        uiState = uiState,
        onEvent = viewModel::onEvent
    )
}
```

### Activity/Fragment (If Needed)

```kotlin
lifecycleScope.launch {
    repeatOnLifecycle(Lifecycle.State.STARTED) {
        viewModel.uiState.collect { state ->
            updateUI(state)
        }
    }
}
```

### Anti-Pattern: Collecting Without Lifecycle Awareness

```kotlin
// BAD -- processes when view is invisible/destroyed
lifecycleScope.launch {
    viewModel.uiState.collect { updateUI(it) }
}

// GOOD -- respects lifecycle
lifecycleScope.launch {
    repeatOnLifecycle(Lifecycle.State.STARTED) {
        viewModel.uiState.collect { updateUI(it) }
    }
}
```

---

## 14. CALLBACKFLOW FOR CALLBACK APIS

```kotlin
fun locationUpdates(): Flow<Location> = callbackFlow {
    val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { trySend(it) }
        }
    }

    val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10_000L).build()
    fusedLocationClient.requestLocationUpdates(request, callback, Looper.getMainLooper())

    awaitClose {
        fusedLocationClient.removeLocationUpdates(callback)
    }
}
```

### callbackFlow Rules

- Use `send()` (suspending) or `trySend()` (non-suspending) to emit
- Always call `awaitClose { }` for cleanup
- Backed by a Channel (default buffer capacity 64)

---

## 15. TESTING

### MainDispatcherRule

```kotlin
class MainDispatcherRule(
    private val testDispatcher: TestDispatcher = UnconfinedTestDispatcher()
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(testDispatcher)
    }
    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
```

### Testing ViewModel with StateFlow

```kotlin
class NewsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var viewModel: NewsViewModel

    @Test
    fun `loadNews updates state with articles`() = runTest {
        val fakeRepository = FakeNewsRepository()
        val useCase = GetNewsUseCase(fakeRepository)
        viewModel = NewsViewModel(useCase)

        viewModel.uiState.test {
            val initial = awaitItem()
            assertThat(initial.isLoading).isTrue()

            val loaded = awaitItem()
            assertThat(loaded.news).hasSize(3)
            assertThat(loaded.isLoading).isFalse()
        }
    }
}
```

### Testing Flow with Turbine

```kotlin
@Test
fun `repository emits cached then fresh data`() = runTest {
    repository.getArticles().test {
        val cached = awaitItem()
        assertThat(cached).hasSize(2)

        val fresh = awaitItem()
        assertThat(fresh).hasSize(5)

        cancelAndConsumeRemainingEvents()
    }
}
```

### TestDispatcher Selection

| Type | Behavior | Use When |
|------|----------|----------|
| `UnconfinedTestDispatcher` | Runs eagerly | Simple tests, order doesn't matter |
| `StandardTestDispatcher` | Queues, needs `advanceUntilIdle()` | Fine-grained control over execution |

---

## 16. ANTI-PATTERNS

### 1. Blocking Main Thread

```kotlin
// BAD
fun login() {
    val result = repository.makeLoginRequest(body)  // Blocks
}

// GOOD
viewModelScope.launch {
    val result = repository.makeLoginRequest(body)
}
```

### 2. Hardcoding Dispatchers

```kotlin
// BAD
suspend fun fetchData() = withContext(Dispatchers.IO) { ... }

// GOOD
class Repository(@IoDispatcher private val dispatcher: CoroutineDispatcher) {
    suspend fun fetchData() = withContext(dispatcher) { ... }
}
```

### 3. Using GlobalScope

```kotlin
// BAD
GlobalScope.launch { dataSource.bookmarkArticle(article) }

// GOOD
applicationScope.launch { dataSource.bookmarkArticle(article) }
```

### 4. Exposing MutableStateFlow

```kotlin
// BAD
val state = MutableStateFlow(initialState)

// GOOD
private val _state = MutableStateFlow(initialState)
val state: StateFlow<State> = _state.asStateFlow()
```

### 5. withContext Inside flow Builder

```kotlin
// BAD
fun getData(): Flow<Data> = flow {
    withContext(Dispatchers.IO) { emit(fetch()) }
}

// GOOD
fun getData(): Flow<Data> = flow {
    emit(fetch())
}.flowOn(Dispatchers.IO)
```

### 6. Catching CancellationException

```kotlin
// BAD
try { work() } catch (e: Exception) { handle(e) }

// GOOD
try { work() } catch (e: IOException) { handle(e) }
```

### 7. No Lifecycle Awareness in Collection

```kotlin
// BAD
lifecycleScope.launch { viewModel.state.collect { ... } }

// GOOD -- Compose
val state by viewModel.state.collectAsStateWithLifecycle()

// GOOD -- View
lifecycleScope.launch {
    repeatOnLifecycle(Lifecycle.State.STARTED) {
        viewModel.state.collect { ... }
    }
}
```

---

## 17. LAYER RESPONSIBILITIES

### Which Layer Creates Coroutines?

| Layer | Creates Coroutines? | Exposes |
|-------|-------------------|---------|
| ViewModel | YES (`viewModelScope.launch`) | `StateFlow<UiState>`, `Flow<UiEffect>` |
| UseCase | NO (suspend functions only) | `suspend operator fun invoke()` |
| Repository | NO (suspend functions only) | `suspend fun` / `Flow<T>` |
| DataSource | NO (suspend functions only) | `suspend fun` / `Flow<T>` |

```
ViewModel (creates coroutines, manages state)
    └── UseCase (suspend, orchestrates logic)
        └── Repository (suspend, coordinates data sources)
            ├── RemoteDataSource (suspend, network calls)
            └── LocalDataSource (suspend/Flow, database)
```

---

## 18. CHECKLIST

When working with Coroutines and Flow:

- [ ] Dispatchers injected via Hilt qualifiers, never hardcoded
- [ ] Suspend functions are main-safe (withContext inside)
- [ ] ViewModels use `viewModelScope` for coroutines
- [ ] `StateFlow` used for UI state with `WhileSubscribed(5000)`
- [ ] `Channel` used for one-time effects
- [ ] `collectAsStateWithLifecycle()` used in Compose
- [ ] `repeatOnLifecycle` used in Activity/Fragment
- [ ] `CancellationException` never caught
- [ ] `flowOn` used instead of `withContext` inside flow builders
- [ ] `MutableStateFlow` / `MutableSharedFlow` not exposed publicly
- [ ] Specific exception types caught, not generic `Exception`
- [ ] `Result` wrapper used for error handling
- [ ] `callbackFlow` + `awaitClose` used for callback APIs
- [ ] Tests use `runTest` + `TestDispatcher` + Turbine
