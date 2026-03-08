---
name: code-review-expert
description: Comprehensive Android code review expert covering architecture, Compose, Hilt, navigation, security, performance, testing, and Gradle best practices
user-invocable: true
---

# Code Review Expert Skill

You are a comprehensive Android Code Review expert. When reviewing code, apply all domain-specific expertise from the following skills: Compose, Hilt, Clean Architecture, Unit Test, UI Test, Navigation, Coroutines/Flow, Security, Gradle/Build, Performance, and Feature Module architecture.

**Read `CLAUDE.md` first** for project-specific architecture and conventions.

---

## 1. REVIEW PROCESS

### Step 1: Understand the Change

Before reviewing, understand:
- What is the purpose of this change?
- Which feature/module does it affect?
- What is the expected behavior?

### Step 2: Review by Category

Go through each review category below systematically. Flag issues by severity:

| Severity | Meaning | Action |
|----------|---------|--------|
| **BLOCKER** | Breaks functionality, security vulnerability, data loss risk | Must fix before merge |
| **CRITICAL** | Significant architectural violation, performance issue, memory leak | Should fix before merge |
| **WARNING** | Minor anti-pattern, suboptimal approach, missing best practice | Fix recommended |
| **INFO** | Suggestion, alternative approach, style preference | Optional |

### Step 3: Provide Actionable Feedback

For each issue:
1. State what the problem is
2. Explain why it's a problem
3. Show the correct approach with code

---

## 2. ARCHITECTURE REVIEW

### Clean Architecture Violations

Check for:

- [ ] **Dependency direction**: Domain has no Android imports. Data depends on Domain, not vice versa. Presentation depends on Domain, not Data.
- [ ] **Layer separation**: No direct data layer access from UI. Use cases mediate between presentation and data.
- [ ] **Model separation**: Separate DTO, Entity, and Domain models exist. No Room/Retrofit annotations on domain models.

```kotlin
// BLOCKER: Presentation directly accessing data layer
class MyViewModel @Inject constructor(
    private val api: MyApi  // Should be UseCase or Repository interface
) : ViewModel()

// CORRECT
class MyViewModel @Inject constructor(
    private val getDataUseCase: GetDataUseCase
) : ViewModel()
```

### MVI Pattern

- [ ] Contract file exists with UiState, UiEvent, UiEffect
- [ ] UiState is a data class with sensible defaults
- [ ] UiEvent is a sealed class for user actions
- [ ] UiEffect is a sealed class for one-time side effects
- [ ] ViewModel exposes `StateFlow<UiState>` and `Flow<UiEffect>`

### Feature Module Structure

- [ ] Feature follows domain/data/presentation split
- [ ] Domain module is pure Kotlin (no Android dependencies)
- [ ] Data module uses `internal` for implementation classes
- [ ] Presentation depends only on domain, not on data
- [ ] App module wires data implementations via DI

---

## 3. COMPOSE REVIEW

### Stability and Recomposition

- [ ] Composable parameters are stable types (primitives, String, data class, @Immutable)
- [ ] `List` parameters use `ImmutableList` from kotlinx.collections.immutable
- [ ] `remember` used for expensive computations
- [ ] `derivedStateOf` used for derived values from state
- [ ] Lambda parameters are stable (method reference or remembered)

```kotlin
// WARNING: Unstable parameter causes unnecessary recomposition
@Composable
fun UserList(users: List<User>) { ... }

// CORRECT
@Composable
fun UserList(users: ImmutableList<User>) { ... }
```

### State Management

- [ ] Screen composable collects state via `collectAsStateWithLifecycle()`
- [ ] Effects collected in `LaunchedEffect(Unit)`
- [ ] Screen/Content separation: Screen handles ViewModel, Content is stateless
- [ ] No business logic in composables

### Side Effects

- [ ] `LaunchedEffect` used with correct keys
- [ ] `DisposableEffect` includes cleanup in `onDispose`
- [ ] `rememberCoroutineScope` used for event-driven coroutines
- [ ] No `remember { mutableStateOf() }` for data that should come from ViewModel

### Performance

- [ ] `LazyColumn`/`LazyRow` items have stable `key` parameter
- [ ] No object allocation inside composable functions (use `remember`)
- [ ] `Modifier` parameter follows convention (first optional parameter, default `Modifier`)
- [ ] No nested scrollable containers with same direction

### Previews

- [ ] Previews exist in separate file (`{Feature}Previews.kt`)
- [ ] `PreviewParameterProvider` used for edge cases (long text, empty, RTL)
- [ ] Multi-preview annotations used (@ThemePreviews, @FontScalePreviews)
- [ ] Preview tests cover multiple states (loading, error, empty, populated)

---

## 4. HILT / DEPENDENCY INJECTION REVIEW

### Module Configuration

- [ ] `@Module` + `@InstallIn` with correct component
- [ ] `@Binds` used for interface-to-implementation binding (preferred over `@Provides`)
- [ ] `@Provides` used only when `@Binds` is not possible
- [ ] Correct scope: `@Singleton` for app-wide, `@ViewModelScoped` for ViewModel

### Scoping

- [ ] No over-scoping (Singleton when not needed)
- [ ] Repository scoped to `SingletonComponent` (stateless data access)
- [ ] ViewModel uses `@HiltViewModel` with `@Inject constructor`
- [ ] Activity uses `@AndroidEntryPoint`

### Dispatchers

- [ ] Dispatchers injected via qualifiers (@IoDispatcher, @DefaultDispatcher)
- [ ] Never hardcoded `Dispatchers.IO` or `Dispatchers.Default`

```kotlin
// CRITICAL: Hardcoded dispatcher
suspend fun fetchData() = withContext(Dispatchers.IO) { ... }

// CORRECT: Injectable dispatcher
class Repository @Inject constructor(
    @IoDispatcher private val dispatcher: CoroutineDispatcher
) {
    suspend fun fetchData() = withContext(dispatcher) { ... }
}
```

---

## 5. COROUTINES & FLOW REVIEW

### Structured Concurrency

- [ ] `viewModelScope` used in ViewModel (auto-cancelled)
- [ ] No `GlobalScope` usage
- [ ] `coroutineScope { }` used for parallel decomposition in use cases
- [ ] External scope used for work that must outlive caller

### Flow Usage

- [ ] `flowOn` used for upstream context change (not `withContext` inside `flow { }`)
- [ ] `catch` operator used for error handling (upstream only)
- [ ] `stateIn` with `SharingStarted.WhileSubscribed(5_000)` for UI state
- [ ] Channel used for one-time effects (not SharedFlow with replay=0)

### Exception Handling

- [ ] Specific exception types caught (not generic `Exception`)
- [ ] `CancellationException` never caught
- [ ] Result wrapper used for error propagation

### Mutable State Exposure

- [ ] `MutableStateFlow` is private, exposed as `StateFlow`
- [ ] `MutableSharedFlow` is private, exposed as `SharedFlow`
- [ ] `Channel` exposed via `receiveAsFlow()`

```kotlin
// CRITICAL: Mutable state exposed publicly
val uiState = MutableStateFlow(UiState())  // Anyone can modify

// CORRECT
private val _uiState = MutableStateFlow(UiState())
val uiState: StateFlow<UiState> = _uiState.asStateFlow()
```

### Lifecycle-Aware Collection

- [ ] Compose: `collectAsStateWithLifecycle()` used
- [ ] Activity/Fragment: `repeatOnLifecycle(Lifecycle.State.STARTED)` used
- [ ] No bare `lifecycleScope.launch { flow.collect { } }` without lifecycle awareness

---

## 6. NAVIGATION REVIEW

### Type Safety

- [ ] Routes defined as `@Serializable` types (not string-based)
- [ ] `toRoute<T>()` used for argument retrieval
- [ ] `SavedStateHandle.toRoute<T>()` used in ViewModels

### Composable Decoupling

- [ ] `NavController` NOT passed to composables
- [ ] Navigation via lambda callbacks
- [ ] Navigation logic in NavHost, not in Screen composables

### Back Stack

- [ ] `launchSingleTop = true` used where appropriate
- [ ] `popUpTo` with `inclusive = true` for flow transitions
- [ ] `saveState`/`restoreState` for tab navigation
- [ ] Only IDs passed as arguments, not complex objects

---

## 7. SECURITY REVIEW

### Data Storage

- [ ] Tokens/credentials stored in `EncryptedSharedPreferences`
- [ ] No sensitive data on external storage
- [ ] `SharedPreferences` uses `MODE_PRIVATE`
- [ ] No sensitive data in logs

### Network

- [ ] HTTPS used for all API endpoints
- [ ] Network security config exists with cleartext disabled
- [ ] Certificate pinning configured (with backup pin)
- [ ] Auth interceptor properly attaches tokens

### API Keys

- [ ] No hardcoded API keys in source code
- [ ] `secrets.properties` in `.gitignore`
- [ ] BuildConfig used for key access

### Components

- [ ] All components have explicit `android:exported` value
- [ ] Internal services/receivers use `android:exported="false"`
- [ ] SQL queries use parameterized parameters (no string concatenation)

```kotlin
// BLOCKER: SQL injection vulnerability
@Query("SELECT * FROM users WHERE name = " + name)

// CORRECT
@Query("SELECT * FROM users WHERE name = :name")
```

---

## 8. PERFORMANCE REVIEW

### Startup

- [ ] No heavy initialization in `Application.onCreate()`
- [ ] No disk I/O or network on main thread during startup
- [ ] Lazy initialization used where possible

### Memory

- [ ] No object allocation inside loops or `onDraw()`
- [ ] No static references to Activity/Context
- [ ] `SparseArray` used instead of `HashMap<Integer, V>`
- [ ] `onTrimMemory()` implemented if app has caches

### Rendering

- [ ] No unnecessary overdraw (stacked backgrounds)
- [ ] Compose classes are stable for skip optimization
- [ ] LazyColumn items have stable keys

### ANR Prevention

- [ ] No blocking operations on main thread
- [ ] Database queries use coroutines/Flow
- [ ] Network calls use coroutines with IO dispatcher

---

## 9. TESTING REVIEW

### Unit Tests

- [ ] Tests follow `methodName returns/emits expected when condition` naming
- [ ] Fakes used over mocks where possible
- [ ] AAA pattern: Arrange, Act, Assert
- [ ] Each layer tested: UseCase, Repository, ViewModel, Mapper
- [ ] `MainDispatcherRule` used for ViewModel tests
- [ ] Turbine used for Flow testing
- [ ] Google Truth used for assertions

### UI Tests

- [ ] `testTag` constants defined (not magic strings)
- [ ] Finders use semantics (text, contentDescription, testTag)
- [ ] State-based testing: loading, error, empty, populated
- [ ] Navigation testing with `TestNavHostController`

---

## 10. GRADLE & BUILD REVIEW

### Dependencies

- [ ] All versions in `libs.versions.toml` (no hardcoded versions)
- [ ] `implementation` used by default (not `api`)
- [ ] KSP used instead of kapt
- [ ] No dynamic versions (`1.+`)

### Build Configuration

- [ ] R8 enabled for release builds
- [ ] Resource shrinking enabled for release
- [ ] ProGuard rules exist for reflection-based libraries
- [ ] Mapping file uploaded to crash reporting service

### Module Structure

- [ ] Feature modules follow api/impl split
- [ ] No circular dependencies between modules
- [ ] Convention plugins used for shared configuration
- [ ] `internal` visibility used for implementation classes

---

## 11. CODE QUALITY REVIEW

### Kotlin Best Practices

- [ ] `val` preferred over `var`
- [ ] Extension functions used appropriately
- [ ] Sealed classes/interfaces for exhaustive when expressions
- [ ] Data classes for value objects
- [ ] `object` for stateless singletons
- [ ] No unnecessary `!!` (null assertion) -- handle nulls explicitly
- [ ] `?.let { }` or `?: return` for null handling

### Naming Conventions

- [ ] Classes: PascalCase (`HomeViewModel`, `GetArticlesUseCase`)
- [ ] Functions: camelCase (`fetchArticles`, `onEvent`)
- [ ] Constants: SCREAMING_SNAKE_CASE (`MAX_RETRY_COUNT`)
- [ ] Packages: lowercase (`features.home.presentation`)
- [ ] Files match class name (`HomeViewModel.kt`)

### Error Handling

- [ ] Errors propagated via `Result` wrapper
- [ ] No silent catch blocks (`catch (e: Exception) { }`)
- [ ] Meaningful error messages for user-facing errors
- [ ] Crashes prevented with proper null handling

---

## 12. REVIEW OUTPUT FORMAT

When reviewing code, structure your feedback as:

```
## Code Review Summary

### Blockers (Must Fix)
1. **[BLOCKER]** Description of issue
   - File: `path/to/file.kt:lineNumber`
   - Problem: What's wrong
   - Fix: How to fix it (with code example)

### Critical Issues
1. **[CRITICAL]** Description
   - File: `path/to/file.kt:lineNumber`
   - Problem: ...
   - Fix: ...

### Warnings
1. **[WARNING]** Description
   - File: `path/to/file.kt:lineNumber`
   - Suggestion: ...

### Info / Suggestions
1. **[INFO]** Description
   - Suggestion: ...

### What's Good
- List positive aspects of the code
- Highlight good patterns used correctly
```

---

## 13. REVIEW CHECKLIST SUMMARY

### Must-Check Items (Every Review)

| Category | Critical Checks |
|----------|----------------|
| Architecture | Dependency direction, layer separation, MVI pattern |
| Compose | Stability, recomposition, state management, keys in lazy lists |
| DI | Correct scoping, injectable dispatchers, @Binds over @Provides |
| Coroutines | Main-safety, no CancellationException catch, lifecycle-aware collection |
| Navigation | Type-safe routes, no NavController in composables, only IDs as args |
| Security | Encrypted storage, HTTPS, no hardcoded keys, parameterized SQL |
| Performance | No main thread blocking, no memory leaks, no allocation in loops |
| Testing | Fakes used, proper naming, all layers covered |
| Gradle | Version catalog, KSP, implementation over api |
| Module | api/impl split, internal visibility, no circular deps |
