---
name: hilt-expert
description: Hilt dependency injection expert for modules, scoping, qualifiers, ViewModel injection, and testing
user-invocable: true
---

# Hilt Dependency Injection Expert Skill

This skill is used when setting up dependency injection, creating modules, providing dependencies,
or resolving DI-related issues with Hilt in Android projects.
ALL rules below MUST be strictly followed.

First, read the project's CLAUDE.md file and follow the architectural rules.

---

## 1. CORE CONCEPTS

### 1.1 What Is Dependency Injection?
- A class receives its dependencies from external sources rather than constructing them itself.
- **Constructor injection** is the preferred pattern: pass dependencies through the constructor.
- Field injection is only used when the framework instantiates the class (Activity, Fragment, etc.).

### 1.2 Why Hilt?
- Compile-time safety — dependency graph is validated at build time, not runtime.
- Automatic lifecycle management — components are tied to Android lifecycle.
- Standardized components — every Android class has a predefined component.
- Built on Dagger — same performance, less boilerplate.

---

## 2. PROJECT SETUP

### 2.1 Gradle Configuration
```kotlin
// project-level build.gradle.kts
plugins {
    id("com.google.dagger.hilt.android") version "2.57.1" apply false
}

// app-level build.gradle.kts
plugins {
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
}

dependencies {
    implementation("com.google.dagger:hilt-android:2.57.1")
    ksp("com.google.dagger:hilt-compiler:2.57.1")

    // Hilt + Compose Navigation
    implementation("androidx.hilt:hilt-navigation-compose:1.3.0")

    // Testing
    testImplementation("com.google.dagger:hilt-android-testing:2.57.1")
    kspTest("com.google.dagger:hilt-compiler:2.57.1")
    androidTestImplementation("com.google.dagger:hilt-android-testing:2.57.1")
    kspAndroidTest("com.google.dagger:hilt-compiler:2.57.1")
}
```

> **NOTE:** Use KSP, not KAPT. KAPT is deprecated.

### 2.2 Application Class
```kotlin
@HiltAndroidApp
class MyApp : Application()
```
This is MANDATORY. Without it, Hilt cannot generate the root component.

### 2.3 Activity Entry Point
```kotlin
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    // Field injection is available here
    // But prefer ViewModel injection via hiltViewModel() in Compose
}
```

---

## 3. COMPONENT HIERARCHY AND SCOPES

### 3.1 Component Hierarchy
```
SingletonComponent (@Singleton)
├── ActivityRetainedComponent (@ActivityRetainedScoped)
│   ├── ViewModelComponent (@ViewModelScoped)
│   └── ActivityComponent (@ActivityScoped)
│       ├── FragmentComponent (@FragmentScoped)
│       ├── ViewComponent (@ViewScoped)
│       └── ViewWithFragmentComponent (@ViewScoped)
└── ServiceComponent (@ServiceScoped)
```

**Rule:** Bindings in a parent component are accessible in ALL child components.

### 3.2 Component Lifetimes

| Component | Created at | Destroyed at |
|-----------|-----------|-------------|
| `SingletonComponent` | `Application.onCreate()` | App process death |
| `ActivityRetainedComponent` | First `Activity.onCreate()` | Last `Activity.onDestroy()` (survives config changes) |
| `ViewModelComponent` | `ViewModel` created | `ViewModel` cleared |
| `ActivityComponent` | `Activity.onCreate()` | `Activity.onDestroy()` |
| `FragmentComponent` | `Fragment.onAttach()` | `Fragment.onDestroy()` |
| `ServiceComponent` | `Service.onCreate()` | `Service.onDestroy()` |

### 3.3 Default Bindings (Available Without Configuration)

| Component | Auto-provided bindings |
|-----------|----------------------|
| `SingletonComponent` | `Application` |
| `ViewModelComponent` | `SavedStateHandle` |
| `ActivityComponent` | `Application`, `Activity` |
| `FragmentComponent` | `Application`, `Activity`, `Fragment` |
| `ServiceComponent` | `Application`, `Service` |

### 3.4 Scope Selection Rules

**Use `@Singleton`** when:
- The instance MUST be shared across the entire app (e.g., database, HTTP client).
- The instance holds app-wide mutable state.
- Creation is expensive AND measured to be a bottleneck.

**Use `@ViewModelScoped`** when:
- The instance must be shared across multiple dependencies within the same ViewModel.
- The instance should survive recomposition but not outlive the screen.

**Use `@ActivityRetainedScoped`** when:
- The instance must survive configuration changes.
- The instance must be shared across multiple ViewModels in the same Activity.

**Use UNSCOPED (default)** when:
- None of the above apply.
- The object is stateless or lightweight.
- Each injection site should get its own instance.

```kotlin
// WRONG: Over-scoping — not everything needs to be a singleton
@Singleton // UNNECESSARY if stateless
class UserMapper @Inject constructor() {
    fun toUiModel(entity: UserEntity): User = User(entity.name)
}

// CORRECT: Unscoped — new instance per injection, which is fine for stateless objects
class UserMapper @Inject constructor() {
    fun toUiModel(entity: UserEntity): User = User(entity.name)
}
```

> **CRITICAL:** Do NOT scope by default. Scoping increases memory usage and reduces flexibility.
> Only scope when there is a concrete reason (shared state, expensive creation, synchronization).

---

## 4. PROVIDING DEPENDENCIES

### 4.1 Constructor Injection (@Inject)
The simplest and preferred way. Use for your own classes:

```kotlin
// Hilt knows how to create this because the constructor is annotated
class AnalyticsService @Inject constructor(
    private val api: AnalyticsApi,
    private val db: AppDatabase
) {
    fun trackEvent(event: String) { /* ... */ }
}
```

**Rule:** If you own the class and it has no interface, constructor injection is sufficient. No module needed.

### 4.2 @Binds — Interface to Implementation
Use when binding an interface to its implementation. The implementation MUST have `@Inject` constructor:

```kotlin
// Domain layer — interface
interface UserRepository {
    suspend fun getUser(id: String): User
}

// Data layer — implementation with @Inject constructor
class UserRepositoryImpl @Inject constructor(
    private val api: UserApi,
    private val dao: UserDao
) : UserRepository {
    override suspend fun getUser(id: String): User { /* ... */ }
}

// DI module
@Module
@InstallIn(SingletonComponent::class)
abstract class UserModule {

    @Binds
    @Singleton
    abstract fun bindUserRepository(
        impl: UserRepositoryImpl
    ): UserRepository
}
```

**Rules for @Binds:**
- Module MUST be `abstract class` (not `object`).
- Method MUST be `abstract`.
- Method has exactly ONE parameter (the implementation).
- Return type is the interface.
- More efficient than `@Provides` — generates less code.

### 4.3 @Provides — External Libraries & Complex Creation
Use when you cannot add `@Inject` to the constructor (third-party libraries, builder patterns):

```kotlin
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(
        authInterceptor: AuthInterceptor // Hilt injects this
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideMoshi(): Moshi {
        return Moshi.Builder()
            .add(KotlinJsonAdapterFactory())
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(
        okHttpClient: OkHttpClient,
        moshi: Moshi
    ): Retrofit {
        return Retrofit.Builder()
            .baseUrl(BuildConfig.BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
    }
}
```

**Rules for @Provides:**
- Module MUST be `object` (not `abstract class`).
- Methods are concrete (not abstract).
- Parameters are resolved by Hilt from the dependency graph.

### 4.4 @Binds vs @Provides Decision Table

| Scenario | Use | Module type |
|----------|-----|-------------|
| Interface → Implementation (you own both) | `@Binds` | `abstract class` |
| Third-party library instance | `@Provides` | `object` |
| Builder/factory pattern | `@Provides` | `object` |
| Instance requiring complex logic | `@Provides` | `object` |
| Companion object provides + abstract binds | Mixed | `abstract class` + `companion object` |

### 4.5 Mixed Module (Both @Binds and @Provides)
```kotlin
@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    // @Binds for interface binding
    @Binds
    @Singleton
    abstract fun bindUserRepository(
        impl: UserRepositoryImpl
    ): UserRepository

    companion object {
        // @Provides for complex creation
        @Provides
        @Singleton
        fun provideUserApi(retrofit: Retrofit): UserApi {
            return retrofit.create(UserApi::class.java)
        }
    }
}
```

---

## 5. QUALIFIERS

### 5.1 When to Use Qualifiers
Use qualifiers when providing multiple bindings of the **same type**:

```kotlin
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class MainDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher

@Module
@InstallIn(SingletonComponent::class)
object DispatcherModule {

    @Provides
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @MainDispatcher
    fun provideMainDispatcher(): CoroutineDispatcher = Dispatchers.Main

    @Provides
    @DefaultDispatcher
    fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default
}

// Usage
class UserRepositoryImpl @Inject constructor(
    private val api: UserApi,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : UserRepository {
    override suspend fun getUser(id: String): User = withContext(ioDispatcher) {
        api.getUser(id).toDomain()
    }
}
```

### 5.2 Built-in Qualifiers
```kotlin
// Application context — use in singletons and services
class MyService @Inject constructor(
    @ApplicationContext private val context: Context
)

// Activity context — use in activity-scoped components only
class MyAdapter @Inject constructor(
    @ActivityContext private val context: Context
)
```

**Rule:** ALWAYS qualify ALL implementations of the same type. Leaving one unqualified is error-prone.

---

## 6. VIEWMODEL INJECTION

### 6.1 @HiltViewModel
```kotlin
@HiltViewModel
class UserViewModel @Inject constructor(
    private val getUserUseCase: GetUserUseCase,
    private val savedStateHandle: SavedStateHandle // auto-provided
) : ViewModel() {

    private val userId: String = checkNotNull(savedStateHandle["userId"])

    private val _uiState = MutableStateFlow(UserContract.UiState())
    val uiState: StateFlow<UserContract.UiState> = _uiState.asStateFlow()

    init {
        loadUser()
    }

    private fun loadUser() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            when (val result = getUserUseCase(userId)) {
                is Result.Success -> _uiState.update {
                    it.copy(isLoading = false, user = result.data)
                }
                is Result.Error -> _uiState.update {
                    it.copy(isLoading = false, error = result.exception.message)
                }
                else -> Unit
            }
        }
    }
}
```

### 6.2 ViewModel in Compose
```kotlin
// CORRECT: Use hiltViewModel() when using Navigation Compose
@Composable
fun UserScreen(
    viewModel: UserViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    UserContent(uiState = uiState, onEvent = viewModel::onEvent)
}
```

**Rules:**
- Use `hiltViewModel()` from `androidx.hilt:hilt-navigation-compose` in Navigation Compose.
- Access ViewModel at **screen-level composables** only.
- **NEVER** pass ViewModel instances to child composables — pass data and callbacks instead.

### 6.3 Shared ViewModel (Navigation Graph Scoped)
```kotlin
@Composable
fun MyApp() {
    val navController = rememberNavController()
    NavHost(navController, startDestination = "home") {
        navigation(startDestination = "step1", route = "onboarding") {
            composable("step1") { backStackEntry ->
                val parentEntry = remember(backStackEntry) {
                    navController.getBackStackEntry("onboarding")
                }
                val sharedViewModel = hiltViewModel<OnboardingViewModel>(parentEntry)
                Step1Screen(sharedViewModel)
            }
            composable("step2") { backStackEntry ->
                val parentEntry = remember(backStackEntry) {
                    navController.getBackStackEntry("onboarding")
                }
                val sharedViewModel = hiltViewModel<OnboardingViewModel>(parentEntry)
                Step2Screen(sharedViewModel)
            }
        }
    }
}
```

---

## 7. MODULE ORGANIZATION

### 7.1 Module per Feature
Each feature has its own Hilt module in `features/{name}/di/`:

```kotlin
// features/user/di/UserModule.kt
@Module
@InstallIn(SingletonComponent::class)
abstract class UserModule {

    @Binds
    @Singleton
    abstract fun bindUserRepository(
        impl: UserRepositoryImpl
    ): UserRepository
}
```

### 7.2 Core Modules
Shared infrastructure lives in `core/di/`:

```kotlin
// core/di/NetworkModule.kt
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideMoshi(): Moshi {
        return Moshi.Builder()
            .add(KotlinJsonAdapterFactory())
            .build()
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor(HttpLoggingInterceptor().apply {
                level = if (BuildConfig.DEBUG)
                    HttpLoggingInterceptor.Level.BODY
                else
                    HttpLoggingInterceptor.Level.NONE
            })
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(
        okHttpClient: OkHttpClient,
        moshi: Moshi
    ): Retrofit {
        return Retrofit.Builder()
            .baseUrl(BuildConfig.BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
    }
}
```

```kotlin
// core/di/DatabaseModule.kt
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context
    ): AppDatabase {
        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            "app_database"
        ).build()
    }

    // Provide DAOs from the database
    @Provides
    fun provideUserDao(db: AppDatabase): UserDao = db.userDao()
}
```

```kotlin
// core/di/DispatcherModule.kt
@Module
@InstallIn(SingletonComponent::class)
object DispatcherModule {

    @Provides
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @MainDispatcher
    fun provideMainDispatcher(): CoroutineDispatcher = Dispatchers.Main

    @Provides
    @DefaultDispatcher
    fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default
}
```

### 7.3 API Provision Pattern
Provide feature-specific API interfaces from feature modules:

```kotlin
// features/user/di/UserModule.kt
@Module
@InstallIn(SingletonComponent::class)
abstract class UserModule {

    @Binds
    @Singleton
    abstract fun bindUserRepository(
        impl: UserRepositoryImpl
    ): UserRepository

    companion object {
        @Provides
        @Singleton
        fun provideUserApi(retrofit: Retrofit): UserApi {
            return retrofit.create(UserApi::class.java)
        }
    }
}
```

### 7.4 Module File Structure
```
com.example.app/
├── core/
│   └── di/
│       ├── NetworkModule.kt        // Retrofit, OkHttp, Moshi
│       ├── DatabaseModule.kt       // Room database + DAOs
│       ├── DispatcherModule.kt     // Coroutine dispatchers
│       └── Qualifiers.kt          // @IoDispatcher, etc.
├── features/
│   ├── user/
│   │   └── di/
│   │       └── UserModule.kt      // UserRepository binding + UserApi
│   ├── auth/
│   │   └── di/
│   │       └── AuthModule.kt
│   └── settings/
│       └── di/
│           └── SettingsModule.kt
```

---

## 8. TESTING WITH HILT

### 8.1 Unit Tests — NO Hilt Required
Constructor-injected classes are directly testable without Hilt:

```kotlin
class GetUserUseCaseTest {

    private val fakeRepository = FakeUserRepository()
    private val useCase = GetUserUseCase(fakeRepository)

    @Test
    fun `returns user on success`() = runTest {
        fakeRepository.setUser(User("1", "John"))

        val result = useCase("1")

        assertTrue(result is Result.Success)
        assertEquals("John", (result as Result.Success).data.name)
    }
}
```

### 8.2 Integration Tests — Replace Bindings
**Option A: @TestInstallIn (all tests)**
```kotlin
@Module
@TestInstallIn(
    components = [SingletonComponent::class],
    replaces = [UserModule::class]
)
abstract class FakeUserModule {
    @Binds
    @Singleton
    abstract fun bindUserRepository(
        fake: FakeUserRepository
    ): UserRepository
}
```

**Option B: @UninstallModules + @BindValue (single test)**
```kotlin
@HiltAndroidTest
@UninstallModules(UserModule::class)
class UserScreenTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @BindValue
    val userRepository: UserRepository = FakeUserRepository()

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @Test
    fun showsUserName() {
        (userRepository as FakeUserRepository).setUser(User("1", "John"))

        composeTestRule.onNodeWithText("John").assertIsDisplayed()
    }
}
```

### 8.3 Test Runner
```kotlin
// CustomTestRunner.kt
class CustomTestRunner : AndroidJUnitRunner() {
    override fun newApplication(
        cl: ClassLoader?,
        name: String?,
        context: Context?
    ): Application {
        return super.newApplication(cl, HiltTestApplication::class.java.name, context)
    }
}

// build.gradle.kts
android {
    defaultConfig {
        testInstrumentationRunner = "com.example.app.CustomTestRunner"
    }
}
```

---

## 9. COMMON ANTI-PATTERNS

### 9.1 Over-Scoping
```kotlin
// WRONG: Everything is a singleton for no reason
@Singleton
class UserMapper @Inject constructor() { /* stateless */ }

@Singleton
class DateFormatter @Inject constructor() { /* stateless */ }

// CORRECT: Only scope when there is a concrete reason
class UserMapper @Inject constructor() { /* stateless — no scope needed */ }
class DateFormatter @Inject constructor() { /* stateless — no scope needed */ }
```

### 9.2 Installing in the Wrong Component
```kotlin
// WRONG: Activity-specific binding in SingletonComponent
@Module
@InstallIn(SingletonComponent::class)
object WrongModule {
    @Provides
    fun provideActivitySpecificThing(
        @ActivityContext context: Context // ERROR: ActivityContext not available here
    ): SomeThing = SomeThing(context)
}

// CORRECT: Install in the appropriate component
@Module
@InstallIn(ActivityComponent::class)
object CorrectModule {
    @Provides
    fun provideActivitySpecificThing(
        @ActivityContext context: Context
    ): SomeThing = SomeThing(context)
}
```

### 9.3 Using Field Injection When Constructor Injection Is Possible
```kotlin
// WRONG: Field injection in your own class
class UserRepository {
    @Inject lateinit var api: UserApi    // WRONG
    @Inject lateinit var dao: UserDao    // WRONG
}

// CORRECT: Constructor injection
class UserRepository @Inject constructor(
    private val api: UserApi,
    private val dao: UserDao
)
```

### 9.4 Passing ViewModel to Child Composables
```kotlin
// WRONG: Passing ViewModel to children
@Composable
fun UserScreen(viewModel: UserViewModel = hiltViewModel()) {
    UserDetails(viewModel) // WRONG — couples child to ViewModel
}

@Composable
fun UserDetails(viewModel: UserViewModel) { // WRONG
    Text(viewModel.uiState.value.name)
}

// CORRECT: Pass only data and callbacks
@Composable
fun UserScreen(viewModel: UserViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    UserDetails(
        name = uiState.name,
        onEditClick = { viewModel.onEvent(UserContract.UiEvent.EditClicked) }
    )
}

@Composable
fun UserDetails(name: String, onEditClick: () -> Unit) {
    Text(name)
    Button(onClick = onEditClick) { Text("Edit") }
}
```

### 9.5 Forgetting @InstallIn
```kotlin
// WRONG: Module is silently ignored — no bindings are registered
@Module
object ForgottenModule {
    @Provides
    fun provideSomething(): Something = Something()
}

// CORRECT: Always include @InstallIn
@Module
@InstallIn(SingletonComponent::class)
object CorrectModule {
    @Provides
    fun provideSomething(): Something = Something()
}
```

### 9.6 Circular Dependencies
```kotlin
// WRONG: A depends on B, B depends on A — compile error
class ServiceA @Inject constructor(private val serviceB: ServiceB)
class ServiceB @Inject constructor(private val serviceA: ServiceA)

// CORRECT: Break the cycle with an interface or Lazy/Provider
class ServiceA @Inject constructor(private val serviceB: Lazy<ServiceB>)
class ServiceB @Inject constructor(private val serviceA: ServiceA)

// OR: Restructure to remove the cycle
class ServiceA @Inject constructor(private val sharedService: SharedService)
class ServiceB @Inject constructor(private val sharedService: SharedService)
```

### 9.7 Using Retained Fragments
```kotlin
// WRONG: Hilt does NOT support retained fragments
class MyFragment : Fragment() {
    init { retainInstance = true } // INCOMPATIBLE with Hilt
}

// CORRECT: Use ViewModel for retained state
@HiltViewModel
class MyViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    // State survives configuration changes
}
```

---

## 10. ADVANCED PATTERNS

### 10.1 Assisted Injection
For classes that need both Hilt-injected AND runtime parameters:

```kotlin
class NotificationWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted private val params: WorkerParameters,
    private val repository: NotificationRepository // Hilt-injected
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        repository.syncNotifications()
        return Result.success()
    }

    @AssistedFactory
    interface Factory {
        fun create(appContext: Context, params: WorkerParameters): NotificationWorker
    }
}
```

### 10.2 WorkManager Integration
```kotlin
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val repository: SyncRepository
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            repository.sync()
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}

// Application class
@HiltAndroidApp
class MyApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
```

> **NOTE:** Remove the default WorkManager initializer from AndroidManifest.xml.

### 10.3 Entry Points (Non-Hilt Classes)
For classes Hilt does not natively support (ContentProvider, third-party library callbacks):

```kotlin
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AnalyticsEntryPoint {
    fun analyticsService(): AnalyticsService
}

// Usage in a non-Hilt class
class MyContentProvider : ContentProvider() {
    override fun query(/*...*/): Cursor? {
        val entryPoint = EntryPointAccessors.fromApplication(
            context!!.applicationContext,
            AnalyticsEntryPoint::class.java
        )
        val analytics = entryPoint.analyticsService()
        // use analytics
        return null
    }
}
```

### 10.4 Multibindings (Set and Map)
```kotlin
@Module
@InstallIn(SingletonComponent::class)
abstract class InterceptorModule {

    @Binds
    @IntoSet
    abstract fun bindLoggingInterceptor(
        impl: LoggingInterceptor
    ): Interceptor

    @Binds
    @IntoSet
    abstract fun bindAuthInterceptor(
        impl: AuthInterceptor
    ): Interceptor
}

// Inject the Set
class ApiClient @Inject constructor(
    private val interceptors: Set<@JvmSuppressWildcards Interceptor>
) {
    fun buildClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
        interceptors.forEach { builder.addInterceptor(it) }
        return builder.build()
    }
}
```

---

## 11. MODULE CREATION CHECKLIST

When creating a new feature module:

### Required
- [ ] Feature DI module exists at `features/{name}/di/{Name}Module.kt`?
- [ ] Module is annotated with `@Module` AND `@InstallIn(...)`?
- [ ] Repository interface is bound to implementation via `@Binds`?
- [ ] API interface is provided via `@Provides` (if network feature)?
- [ ] DAO is provided from database (if local storage feature)?

### Scope Validation
- [ ] `@Singleton` is used ONLY for truly app-wide shared instances?
- [ ] Stateless classes (mappers, formatters) are UNSCOPED?
- [ ] `@ViewModelScoped` is used ONLY when sharing within a single ViewModel?

### Architecture
- [ ] Constructor injection is used wherever possible?
- [ ] `@Binds` is used for interface→implementation (not `@Provides`)?
- [ ] No `@ActivityContext` in `SingletonComponent` modules?
- [ ] No circular dependencies?
- [ ] ViewModel uses `@HiltViewModel` with `@Inject constructor`?
- [ ] Compose screens use `hiltViewModel()` (not `viewModel()`)?

### Testing
- [ ] Classes with `@Inject` constructor are unit-testable without Hilt?
- [ ] Fake implementations exist for repository interfaces?
- [ ] Integration tests use `@TestInstallIn` or `@UninstallModules`?

---

## 12. COMPLETE FEATURE DI EXAMPLE

```kotlin
// ──────────────────────────────────────────────
// features/user/domain/repository/UserRepository.kt
// ──────────────────────────────────────────────
interface UserRepository {
    suspend fun getUser(id: String): Result<User>
    fun observeUser(id: String): Flow<User>
}

// ──────────────────────────────────────────────
// features/user/data/repository/UserRepositoryImpl.kt
// ──────────────────────────────────────────────
class UserRepositoryImpl @Inject constructor(
    private val api: UserApi,
    private val dao: UserDao,
    private val mapper: UserMapper,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : UserRepository {

    override suspend fun getUser(id: String): Result<User> = withContext(ioDispatcher) {
        try {
            val response = api.getUser(id)
            val entity = mapper.toEntity(response)
            dao.insertUser(entity)
            Result.Success(mapper.toDomain(entity))
        } catch (e: Exception) {
            // Fallback to local cache
            val cached = dao.getUserById(id)
            if (cached != null) Result.Success(mapper.toDomain(cached))
            else Result.Error(e)
        }
    }

    override fun observeUser(id: String): Flow<User> {
        return dao.observeUser(id)
            .map { mapper.toDomain(it) }
            .flowOn(ioDispatcher)
    }
}

// ──────────────────────────────────────────────
// features/user/domain/usecase/GetUserUseCase.kt
// ──────────────────────────────────────────────
class GetUserUseCase @Inject constructor(
    private val repository: UserRepository
) {
    suspend operator fun invoke(userId: String): Result<User> {
        return repository.getUser(userId)
    }
}

// ──────────────────────────────────────────────
// features/user/di/UserModule.kt
// ──────────────────────────────────────────────
@Module
@InstallIn(SingletonComponent::class)
abstract class UserModule {

    @Binds
    @Singleton
    abstract fun bindUserRepository(
        impl: UserRepositoryImpl
    ): UserRepository

    companion object {
        @Provides
        @Singleton
        fun provideUserApi(retrofit: Retrofit): UserApi {
            return retrofit.create(UserApi::class.java)
        }
    }
}

// ──────────────────────────────────────────────
// features/user/presentation/UserViewModel.kt
// ──────────────────────────────────────────────
@HiltViewModel
class UserViewModel @Inject constructor(
    private val getUserUseCase: GetUserUseCase,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val userId: String = checkNotNull(savedStateHandle["userId"])

    private val _uiState = MutableStateFlow(UserContract.UiState())
    val uiState: StateFlow<UserContract.UiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<UserContract.UiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    init { loadUser() }

    fun onEvent(event: UserContract.UiEvent) {
        when (event) {
            is UserContract.UiEvent.Retry -> loadUser()
        }
    }

    private fun loadUser() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val result = getUserUseCase(userId)) {
                is Result.Success -> _uiState.update {
                    it.copy(isLoading = false, user = result.data)
                }
                is Result.Error -> _uiState.update {
                    it.copy(isLoading = false, error = result.exception.message)
                }
                else -> Unit
            }
        }
    }
}

// ──────────────────────────────────────────────
// features/user/presentation/UserScreen.kt
// ──────────────────────────────────────────────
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
    // Stateless UI implementation
}
```

---

## SOURCES

This skill was compiled from the following official sources:

- [Dependency Injection on Android](https://developer.android.com/training/dependency-injection)
- [Dependency Injection with Hilt](https://developer.android.com/training/dependency-injection/hilt-android)
- [Hilt and Jetpack Integrations](https://developer.android.com/training/dependency-injection/hilt-jetpack)
- [Hilt in Multi-Module Apps](https://developer.android.com/training/dependency-injection/hilt-multi-module)
- [Hilt Testing Guide](https://developer.android.com/training/dependency-injection/hilt-testing)
- [Hilt and Compose Integration](https://developer.android.com/develop/ui/compose/libraries)
- [Dagger Hilt Migration Guide](https://dagger.dev/hilt/migration-guide)