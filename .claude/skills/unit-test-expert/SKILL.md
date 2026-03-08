---
name: unit-test-expert
description: Unit testing expert for JUnit4, MockK, Truth, Turbine, fake-first strategy, and layer-by-layer testing
user-invocable: true
---

# Unit Test Expert Skill

This skill is used when writing unit tests for Android projects following Clean Architecture.
ALL rules below MUST be strictly followed.

First, read the project's CLAUDE.md file and follow the architectural rules.

---

## 1. TESTING STACK

| Category | Library | Version | Why |
|----------|---------|---------|-----|
| Framework | JUnit 4 | 4.13.2 | Standard Android test framework |
| Mocking | MockK | 1.13.+ | Kotlin-first, coroutine-native, clean DSL |
| Assertions | Google Truth | 1.4.+ | Fluent API, readable failure messages |
| Coroutines | kotlinx-coroutines-test | matches app version | Official coroutine test support |
| Flow | Turbine | 1.2.+ | De facto standard for Flow testing |
| Test Doubles | Fakes (manual) | N/A | Preferred over mocks; simple, no framework |

### 1.1 Gradle Setup
```kotlin
dependencies {
    // Unit Testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.google.truth:truth:1.4.5")
    testImplementation("io.mockk:mockk:1.13.16")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("app.cash.turbine:turbine:1.2.1")
}
```

> **RULE:** Use `testImplementation` for local tests, `androidTestImplementation` for instrumented tests. Never mix them.

---

## 2. TEST DOUBLES — FAKE-FIRST STRATEGY

### 2.1 Fakes Are the Default Choice

| Double | When to use | Framework? |
|--------|------------|-----------|
| **Fake** | Default choice for all dependencies | No |
| **Mock** | Only when verifying interaction (was method called?) | MockK |
| **Stub** | Avoid — use Fake instead | — |
| **Spy** | Avoid — prefer Fake or Mock | — |

### 2.2 Fake Repository Pattern
```kotlin
class FakeUserRepository : UserRepository {

    private val users = mutableListOf<User>()
    private val usersFlow = MutableSharedFlow<List<User>>(replay = 1)
    private var shouldReturnError = false

    fun setUsers(list: List<User>) {
        users.clear()
        users.addAll(list)
        usersFlow.tryEmit(users.toList())
    }

    fun setShouldReturnError(value: Boolean) {
        shouldReturnError = value
    }

    override suspend fun getUser(id: String): Result<User> {
        if (shouldReturnError) return Result.Error(IOException("Test error"))
        val user = users.find { it.id == id }
            ?: return Result.Error(NoSuchElementException("User not found"))
        return Result.Success(user)
    }

    override fun observeUser(id: String): Flow<User> {
        return usersFlow.map { list -> list.first { it.id == id } }
    }

    override suspend fun updateUser(user: User): Result<Unit> {
        if (shouldReturnError) return Result.Error(IOException("Test error"))
        val index = users.indexOfFirst { it.id == user.id }
        if (index != -1) users[index] = user else users.add(user)
        usersFlow.tryEmit(users.toList())
        return Result.Success(Unit)
    }

    override suspend fun deleteUser(id: String): Result<Unit> {
        if (shouldReturnError) return Result.Error(IOException("Test error"))
        users.removeAll { it.id == id }
        usersFlow.tryEmit(users.toList())
        return Result.Success(Unit)
    }
}
```

**Rules:**
- Located in `src/test/` under the same package as the real implementation.
- Provides `setX()` / `setShouldReturnError()` methods for test control.
- Uses `MutableSharedFlow(replay = 1)` for observable data.
- Returns `Result.Error` to simulate failures — no exceptions thrown.

### 2.3 When to Use MockK Instead
Use MockK only when you need to **verify that a specific method was called**:

```kotlin
// USE MOCK: Verifying analytics tracking
@Test
fun `login success tracks analytics event`() = runTest {
    val analytics = mockk<AnalyticsService>(relaxUnitFun = true)
    val viewModel = LoginViewModel(fakeAuthRepository, analytics)

    viewModel.onEvent(LoginContract.UiEvent.LoginClicked)
    advanceUntilIdle()

    coVerify(exactly = 1) { analytics.trackEvent("login_success") }
}
```

---

## 3. COROUTINE TEST INFRASTRUCTURE

### 3.1 MainDispatcherRule (MANDATORY for ViewModel Tests)
```kotlin
class MainDispatcherRule(
    val testDispatcher: TestDispatcher = UnconfinedTestDispatcher()
) : TestWatcher() {

    override fun starting(description: Description) {
        Dispatchers.setMain(testDispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
```

Place this in a shared test utilities file: `src/test/.../core/testing/MainDispatcherRule.kt`

### 3.2 runTest
```kotlin
@Test
fun `my coroutine test`() = runTest {
    // Test body runs inside TestScope
    // Delays are automatically skipped
    // All launched coroutines are tracked
}
```

### 3.3 TestDispatcher Selection

| Dispatcher | Behavior | When to use |
|-----------|----------|------------|
| `UnconfinedTestDispatcher` | Executes coroutines eagerly (immediately) | Default for ViewModels — simpler tests |
| `StandardTestDispatcher` | Queues coroutines, requires manual advancement | When you need to control execution order precisely |

### 3.4 Advancement Methods (StandardTestDispatcher Only)
```kotlin
@Test
fun `test with manual advancement`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val repository = Repository(dispatcher)

    repository.initialize()
    advanceUntilIdle()    // Run ALL queued coroutines
    // advanceTimeBy(500) // Advance virtual time by 500ms
    // runCurrent()       // Run coroutines scheduled at current time

    assertThat(repository.isInitialized).isTrue()
}
```

---

## 4. GOOGLE TRUTH ASSERTIONS

### 4.1 Basic Assertions
```kotlin
import com.google.truth.Truth.assertThat

// Equality
assertThat(actual).isEqualTo(expected)
assertThat(actual).isNotEqualTo(unexpected)

// Nullability
assertThat(result).isNull()
assertThat(result).isNotNull()

// Boolean
assertThat(condition).isTrue()
assertThat(condition).isFalse()

// Type checking
assertThat(result).isInstanceOf(Result.Success::class.java)
```

### 4.2 Collection Assertions
```kotlin
// Contains
assertThat(list).contains(item)
assertThat(list).doesNotContain(item)
assertThat(list).containsExactly(item1, item2, item3)
assertThat(list).containsExactly(item1, item2).inOrder()
assertThat(list).containsAtLeast(item1, item2)

// Size
assertThat(list).hasSize(3)
assertThat(list).isEmpty()
assertThat(list).isNotEmpty()
```

### 4.3 String Assertions
```kotlin
assertThat(string).contains("expected")
assertThat(string).startsWith("prefix")
assertThat(string).endsWith("suffix")
assertThat(string).matches("regex.*pattern")
assertThat(string).isEqualTo("exact match")
assertThat(string).ignoringCase().isEqualTo("CASE INSENSITIVE")
```

### 4.4 Numeric Assertions
```kotlin
assertThat(value).isGreaterThan(0)
assertThat(value).isLessThan(100)
assertThat(value).isAtLeast(1)
assertThat(value).isAtMost(99)
assertThat(floatValue).isWithin(0.01f).of(3.14f)
```

### 4.5 Custom Failure Messages
```kotlin
assertWithMessage("User should be loaded after initialization")
    .that(uiState.user)
    .isNotNull()
```

### 4.6 Why Truth Over JUnit Assertions

```kotlin
// JUnit — cryptic failure: "expected true but was false"
assertTrue(list.contains(item))

// Truth — clear failure: "expected to contain 'item' but was [a, b, c]"
assertThat(list).contains(item)
```

---

## 5. MOCKK PATTERNS

### 5.1 Creating Mocks
```kotlin
// Standard mock — must define behavior for all used methods
val repository = mockk<UserRepository>()

// Relaxed mock — returns defaults for undefined behavior
val analytics = mockk<AnalyticsService>(relaxed = true)

// Relaxed Unit mock — only Unit-returning functions auto-stubbed
val logger = mockk<Logger>(relaxUnitFun = true)
```

### 5.2 Stubbing
```kotlin
// Suspend function
coEvery { repository.getUser("1") } returns Result.Success(testUser)

// Regular function
every { formatter.format(any()) } returns "formatted"

// Multiple returns
every { repository.getNextId() } returnsMany listOf("1", "2", "3")

// Throwing
coEvery { repository.getUser("bad") } throws IOException("Network error")

// Unit function
every { logger.log(any()) } just runs

// Flow return
every { repository.observeUsers() } returns flowOf(listOf(testUser))
```

### 5.3 Verification
```kotlin
// Was called
coVerify { repository.getUser("1") }

// Was called exactly N times
coVerify(exactly = 1) { repository.getUser("1") }

// Was never called
coVerify(exactly = 0) { repository.deleteUser(any()) }
// or
verify { analytics wasNot called }

// Was called with specific argument
coVerify { repository.updateUser(withArg { assertThat(it.name).isEqualTo("John") }) }

// Verify all calls accounted for
confirmVerified(repository)
```

### 5.4 Capturing Arguments
```kotlin
val userSlot = slot<User>()
coEvery { repository.updateUser(capture(userSlot)) } returns Result.Success(Unit)

viewModel.onEvent(UiEvent.UpdateName("New Name"))
advanceUntilIdle()

assertThat(userSlot.captured.name).isEqualTo("New Name")
```

### 5.5 MockK Annotations (JUnit 4)
```kotlin
class MyTest {
    @get:Rule
    val mockkRule = MockKRule(this)

    @MockK
    lateinit var repository: UserRepository

    @MockK(relaxUnitFun = true)
    lateinit var analytics: AnalyticsService

    @RelaxedMockK
    lateinit var logger: Logger
}
```

### 5.6 Cleanup
```kotlin
@After
fun tearDown() {
    clearAllMocks()    // Clear mock state
    unmockkAll()       // Undo static/object mocking
}
```

---

## 6. TURBINE — FLOW TESTING

### 6.1 Basic Flow Test
```kotlin
@Test
fun `flow emits items in order`() = runTest {
    val flow = flowOf("one", "two", "three")

    flow.test {
        assertThat(awaitItem()).isEqualTo("one")
        assertThat(awaitItem()).isEqualTo("two")
        assertThat(awaitItem()).isEqualTo("three")
        awaitComplete()
    }
}
```

### 6.2 Testing StateFlow
```kotlin
@Test
fun `stateflow emits latest value`() = runTest {
    val stateFlow = MutableStateFlow(0)

    stateFlow.test {
        assertThat(awaitItem()).isEqualTo(0) // initial value

        stateFlow.value = 1
        assertThat(awaitItem()).isEqualTo(1)

        stateFlow.value = 2
        assertThat(awaitItem()).isEqualTo(2)

        cancelAndIgnoreRemainingEvents()
    }
}
```

### 6.3 Testing ViewModel StateFlow
```kotlin
@Test
fun `viewmodel emits loading then success`() = runTest {
    viewModel.uiState.test {
        // Initial state
        assertThat(awaitItem()).isEqualTo(UiState())

        viewModel.onEvent(UiEvent.LoadData)

        // Loading state
        val loading = awaitItem()
        assertThat(loading.isLoading).isTrue()

        // Success state
        val success = awaitItem()
        assertThat(success.isLoading).isFalse()
        assertThat(success.data).isNotNull()

        cancelAndIgnoreRemainingEvents()
    }
}
```

### 6.4 Testing Effects with Channel
```kotlin
@Test
fun `delete sends navigate back effect`() = runTest {
    viewModel.uiEffect.test {
        viewModel.onEvent(UiEvent.DeleteClicked)

        val effect = awaitItem()
        assertThat(effect).isInstanceOf(UiEffect.NavigateBack::class.java)

        cancelAndIgnoreRemainingEvents()
    }
}
```

### 6.5 Testing Multiple Flows
```kotlin
@Test
fun `test multiple flows concurrently`() = runTest {
    turbineScope {
        val stateTurbine = viewModel.uiState.testIn(backgroundScope)
        val effectTurbine = viewModel.uiEffect.testIn(backgroundScope)

        // Initial state
        assertThat(stateTurbine.awaitItem()).isEqualTo(UiState())

        viewModel.onEvent(UiEvent.DeleteClicked)

        // State changes
        assertThat(stateTurbine.awaitItem().isLoading).isTrue()
        assertThat(stateTurbine.awaitItem().isLoading).isFalse()

        // Effect emitted
        assertThat(effectTurbine.awaitItem()).isInstanceOf(UiEffect.NavigateBack::class.java)

        stateTurbine.cancelAndIgnoreRemainingEvents()
        effectTurbine.cancelAndIgnoreRemainingEvents()
    }
}
```

### 6.6 Error and Completion
```kotlin
@Test
fun `flow completes after single emission`() = runTest {
    flowOf("item").test {
        assertThat(awaitItem()).isEqualTo("item")
        awaitComplete() // asserts the flow completed
    }
}

@Test
fun `flow emits error`() = runTest {
    flow<String> { throw IOException("fail") }.test {
        val error = awaitError()
        assertThat(error).isInstanceOf(IOException::class.java)
        assertThat(error).hasMessageThat().isEqualTo("fail")
    }
}
```

### 6.7 Skipping and Ignoring
```kotlin
flow.test {
    skipItems(3)                    // Skip first 3 items
    assertThat(awaitItem()).isEqualTo(fourthItem)
    cancelAndIgnoreRemainingEvents() // Don't care about the rest
}

flow.test {
    val latest = expectMostRecentItem() // Get the most recent item
    assertThat(latest).isEqualTo(expected)
}
```

### 6.8 Timeout Configuration
```kotlin
// Default timeout: 3 seconds
// Override per-test:
flow.test(timeout = 10.seconds) {
    assertThat(awaitItem()).isEqualTo(expected)
}
```

---

## 7. TESTING EACH LAYER

### 7.1 UseCase Test
```kotlin
class GetUserUseCaseTest {

    private val fakeRepository = FakeUserRepository()
    private val useCase = GetUserUseCase(fakeRepository)

    @Test
    fun `returns user on success`() = runTest {
        // Arrange
        val expectedUser = User(id = "1", name = "John", email = "john@test.com")
        fakeRepository.setUsers(listOf(expectedUser))

        // Act
        val result = useCase("1")

        // Assert
        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data).isEqualTo(expectedUser)
    }

    @Test
    fun `returns error when user not found`() = runTest {
        // Arrange
        fakeRepository.setUsers(emptyList())

        // Act
        val result = useCase("nonexistent")

        // Assert
        assertThat(result).isInstanceOf(Result.Error::class.java)
    }

    @Test
    fun `returns error when repository fails`() = runTest {
        // Arrange
        fakeRepository.setShouldReturnError(true)

        // Act
        val result = useCase("1")

        // Assert
        assertThat(result).isInstanceOf(Result.Error::class.java)
        val error = (result as Result.Error).exception
        assertThat(error).isInstanceOf(IOException::class.java)
    }
}
```

### 7.2 Repository Test
```kotlin
class UserRepositoryImplTest {

    private val fakeApi = FakeUserApi()
    private val fakeDao = FakeUserDao()
    private val mapper = UserMapper()
    private val testDispatcher = StandardTestDispatcher()
    private val repository = UserRepositoryImpl(
        remoteDataSource = UserRemoteDataSource(fakeApi),
        localDataSource = fakeDao,
        mapper = mapper,
        ioDispatcher = testDispatcher
    )

    @Test
    fun `getUser fetches from network and caches locally`() = runTest(testDispatcher) {
        // Arrange
        val dto = UserDto(id = "1", fullName = "John", email = "j@t.com", avatarUrl = null, createdAt = "", isPremium = false)
        fakeApi.setResponse(dto)

        // Act
        val result = repository.getUser("1")

        // Assert
        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data.name).isEqualTo("John")
        // Verify cached locally
        assertThat(fakeDao.getUserById("1")).isNotNull()
    }

    @Test
    fun `getUser returns cache on network failure`() = runTest(testDispatcher) {
        // Arrange
        val entity = UserEntity(id = "1", name = "Cached", email = "c@t.com", avatarUrl = "")
        fakeDao.insertUser(entity)
        fakeApi.setShouldFail(true)

        // Act
        val result = repository.getUser("1")

        // Assert
        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data.name).isEqualTo("Cached")
    }

    @Test
    fun `getUser returns error when both network and cache fail`() = runTest(testDispatcher) {
        // Arrange
        fakeApi.setShouldFail(true)
        // No cache

        // Act
        val result = repository.getUser("1")

        // Assert
        assertThat(result).isInstanceOf(Result.Error::class.java)
    }

    @Test
    fun `observeUser emits from local source`() = runTest(testDispatcher) {
        // Arrange
        val entity = UserEntity(id = "1", name = "Alice", email = "a@t.com", avatarUrl = "")
        fakeDao.insertUser(entity)

        // Act & Assert
        repository.observeUser("1").test {
            val user = awaitItem()
            assertThat(user.name).isEqualTo("Alice")
            cancelAndIgnoreRemainingEvents()
        }
    }
}
```

### 7.3 ViewModel Test
```kotlin
class UserViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val fakeRepository = FakeUserRepository()
    private val getUserUseCase = GetUserUseCase(fakeRepository)
    private val deleteUserUseCase = DeleteUserUseCase(fakeRepository)
    private val savedStateHandle = SavedStateHandle(mapOf("userId" to "1"))

    private lateinit var viewModel: UserViewModel

    @Before
    fun setup() {
        fakeRepository.setUsers(listOf(
            User(id = "1", name = "John", email = "john@test.com", avatarUrl = "")
        ))
        viewModel = UserViewModel(getUserUseCase, deleteUserUseCase, savedStateHandle)
    }

    @Test
    fun `initial state loads user successfully`() = runTest {
        viewModel.uiState.test {
            // May receive initial + loading + success depending on dispatcher
            val latestState = expectMostRecentItem()
            assertThat(latestState.isLoading).isFalse()
            assertThat(latestState.user).isNotNull()
            assertThat(latestState.user?.name).isEqualTo("John")
            assertThat(latestState.error).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `shows error when loading fails`() = runTest {
        fakeRepository.setShouldReturnError(true)
        viewModel = UserViewModel(getUserUseCase, deleteUserUseCase, savedStateHandle)

        viewModel.uiState.test {
            val latestState = expectMostRecentItem()
            assertThat(latestState.isLoading).isFalse()
            assertThat(latestState.error).isNotNull()
            assertThat(latestState.user).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `retry reloads user after error`() = runTest {
        fakeRepository.setShouldReturnError(true)
        viewModel = UserViewModel(getUserUseCase, deleteUserUseCase, savedStateHandle)

        viewModel.uiState.test {
            // Skip to error state
            val errorState = expectMostRecentItem()
            assertThat(errorState.error).isNotNull()

            // Fix error and retry
            fakeRepository.setShouldReturnError(false)
            viewModel.onEvent(UserContract.UiEvent.Retry)

            val successState = expectMostRecentItem()
            assertThat(successState.user).isNotNull()
            assertThat(successState.error).isNull()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `delete triggers NavigateBack effect`() = runTest {
        viewModel.uiEffect.test {
            viewModel.onEvent(UserContract.UiEvent.DeleteAccount)

            val effect = awaitItem()
            assertThat(effect).isInstanceOf(UserContract.UiEffect.NavigateBack::class.java)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `delete failure shows snackbar effect`() = runTest {
        fakeRepository.setShouldReturnError(true)

        viewModel.uiEffect.test {
            viewModel.onEvent(UserContract.UiEvent.DeleteAccount)

            val effect = awaitItem()
            assertThat(effect).isInstanceOf(UserContract.UiEffect.ShowSnackbar::class.java)

            cancelAndIgnoreRemainingEvents()
        }
    }
}
```

### 7.4 Mapper Test
```kotlin
class UserMapperTest {

    private val mapper = UserMapper()

    @Test
    fun `toDomain from dto maps correctly`() {
        val dto = UserDto(
            id = "1",
            fullName = "John Doe",
            email = "john@test.com",
            avatarUrl = null,
            createdAt = "2024-01-01",
            isPremium = true
        )

        val result = mapper.toDomain(dto)

        assertThat(result.id).isEqualTo("1")
        assertThat(result.name).isEqualTo("John Doe")
        assertThat(result.email).isEqualTo("john@test.com")
        assertThat(result.avatarUrl).isEmpty()
    }

    @Test
    fun `toDomain from entity maps correctly`() {
        val entity = UserEntity(
            id = "1",
            name = "Jane",
            email = "jane@test.com",
            avatarUrl = "https://img.test/1.jpg"
        )

        val result = mapper.toDomain(entity)

        assertThat(result.id).isEqualTo("1")
        assertThat(result.name).isEqualTo("Jane")
        assertThat(result.avatarUrl).isEqualTo("https://img.test/1.jpg")
    }

    @Test
    fun `toEntity from dto maps correctly`() {
        val dto = UserDto(
            id = "1",
            fullName = "John",
            email = "j@t.com",
            avatarUrl = "url",
            createdAt = "",
            isPremium = false
        )

        val result = mapper.toEntity(dto)

        assertThat(result.id).isEqualTo("1")
        assertThat(result.name).isEqualTo("John")
    }
}
```

---

## 8. TEST NAMING CONVENTION

### 8.1 Format
Use backtick-enclosed descriptive names:
```kotlin
@Test
fun `returns user on success`() { }

@Test
fun `shows error when network fails`() { }

@Test
fun `emits loading then success states`() { }
```

**Pattern:** `[action/condition] [expected outcome]`

### 8.2 Naming Rules
- Use lowercase English.
- Describe behavior, not implementation.
- Start with what happens, end with what is expected.
- Keep it concise but clear.

```kotlin
// GOOD
fun `returns empty list when no users exist`()
fun `login button is disabled when fields are empty`()
fun `navigates back after successful delete`()

// BAD — too vague
fun `test1`()
fun `test getUser`()
fun `it works`()

// BAD — describes implementation
fun `calls repository getUser then maps to domain model`()
```

---

## 9. TEST STRUCTURE — AAA PATTERN

Every test follows **Arrange-Act-Assert**:

```kotlin
@Test
fun `returns user on success`() = runTest {
    // Arrange — set up preconditions
    val expectedUser = User(id = "1", name = "John")
    fakeRepository.setUsers(listOf(expectedUser))

    // Act — perform the action under test
    val result = useCase("1")

    // Assert — verify the outcome
    assertThat(result).isInstanceOf(Result.Success::class.java)
    assertThat((result as Result.Success).data).isEqualTo(expectedUser)
}
```

**Rules:**
- One logical assertion per test (multiple `assertThat` on the same result is OK).
- One action per test.
- If Arrange is complex, extract to `@Before` or helper method.

---

## 10. TEST FILE STRUCTURE

### 10.1 File Location
```
src/
├── main/
│   └── com/example/app/features/user/
│       ├── domain/usecase/GetUserUseCase.kt
│       ├── data/repository/UserRepositoryImpl.kt
│       └── presentation/UserViewModel.kt
└── test/
    └── com/example/app/features/user/
        ├── domain/usecase/GetUserUseCaseTest.kt
        ├── data/repository/UserRepositoryImplTest.kt
        ├── data/mapper/UserMapperTest.kt
        └── presentation/UserViewModelTest.kt
```

### 10.2 Shared Test Utilities Location
```
src/test/com/example/app/
├── core/testing/
│   ├── MainDispatcherRule.kt
│   └── TestData.kt          # Shared test fixtures
└── features/user/
    └── FakeUserRepository.kt # Reusable fake
```

### 10.3 Test Class Structure
```kotlin
class UserViewModelTest {

    // 1. Rules
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    // 2. Fakes and mocks
    private val fakeRepository = FakeUserRepository()

    // 3. Use cases (constructed with fakes)
    private val getUserUseCase = GetUserUseCase(fakeRepository)

    // 4. Subject under test (lateinit if needs @Before)
    private lateinit var viewModel: UserViewModel

    // 5. Setup
    @Before
    fun setup() {
        fakeRepository.setUsers(listOf(testUser))
        viewModel = UserViewModel(getUserUseCase, savedStateHandle)
    }

    // 6. Teardown (only if needed)
    @After
    fun tearDown() {
        clearAllMocks()
    }

    // 7. Tests grouped by feature/method
    @Test
    fun `initial load shows user`() = runTest { /* ... */ }

    @Test
    fun `retry after error reloads`() = runTest { /* ... */ }

    // 8. Test data (companion object or top-level)
    companion object {
        private val testUser = User(id = "1", name = "John", email = "j@t.com", avatarUrl = "")
    }
}
```

---

## 11. TESTING STATEFLOW WITH stateIn

When testing a ViewModel that uses `stateIn(WhileSubscribed)`, a collector MUST be present:

```kotlin
@Test
fun `stateIn viewmodel emits data`() = runTest {
    val viewModel = ArticlesViewModel(fakeUseCase)

    // MANDATORY: Start a collector for WhileSubscribed to activate
    viewModel.uiState.test {
        val initial = awaitItem()
        assertThat(initial.isLoading).isTrue()

        val loaded = awaitItem()
        assertThat(loaded.articles).isNotEmpty()

        cancelAndIgnoreRemainingEvents()
    }
}
```

> **WARNING:** Without an active collector, `stateIn(WhileSubscribed)` will never start collecting from the upstream Flow. Turbine's `.test {}` automatically creates a collector.

---

## 12. COMMON ANTI-PATTERNS

### 12.1 Testing Implementation, Not Behavior
```kotlin
// WRONG: Testing internal method calls
@Test
fun `loads user`() = runTest {
    viewModel.loadUser()
    coVerify { repository.getUser("1") }  // Testing HOW, not WHAT
}

// CORRECT: Testing observable outcome
@Test
fun `loads user successfully`() = runTest {
    viewModel.uiState.test {
        val state = expectMostRecentItem()
        assertThat(state.user?.name).isEqualTo("John")  // Testing WHAT
        cancelAndIgnoreRemainingEvents()
    }
}
```

### 12.2 Over-Mocking
```kotlin
// WRONG: Mocking everything, even things you own
val mapper = mockk<UserMapper>()
every { mapper.toDomain(any()) } returns testUser
val useCase = mockk<GetUserUseCase>()
coEvery { useCase("1") } returns Result.Success(testUser)

// CORRECT: Use real objects for things you own, fakes for boundaries
val mapper = UserMapper() // Real — it's your code, test it for real
val fakeRepository = FakeUserRepository()
val useCase = GetUserUseCase(fakeRepository) // Real with fake dependency
```

### 12.3 Non-Deterministic Tests
```kotlin
// WRONG: Depends on real time
@Test
fun `debounce test`() = runTest {
    viewModel.onSearchQueryChanged("test")
    Thread.sleep(500) // NEVER use Thread.sleep in tests
    assertThat(viewModel.results).isNotEmpty()
}

// CORRECT: Use virtual time
@Test
fun `debounce test`() = runTest {
    viewModel.onSearchQueryChanged("test")
    advanceTimeBy(500)
    assertThat(viewModel.uiState.value.results).isNotEmpty()
}
```

### 12.4 Testing Private Methods
```kotlin
// WRONG: Exposing internals for testing
class UserViewModel {
    @VisibleForTesting
    internal fun calculateScore(user: User): Int = /* ... */
}

// CORRECT: Test through public API
@Test
fun `user score is calculated correctly`() = runTest {
    viewModel.uiState.test {
        val state = expectMostRecentItem()
        assertThat(state.score).isEqualTo(42)
        cancelAndIgnoreRemainingEvents()
    }
}
```

### 12.5 Multiple Actions Per Test
```kotlin
// WRONG: Testing multiple behaviors in one test
@Test
fun `user operations`() = runTest {
    viewModel.loadUser()
    assertThat(viewModel.uiState.value.user).isNotNull()

    viewModel.deleteUser()
    assertThat(viewModel.uiState.value.user).isNull()

    viewModel.loadUser()
    assertThat(viewModel.uiState.value.user).isNotNull()
}

// CORRECT: One behavior per test
@Test
fun `loads user successfully`() = runTest { /* ... */ }

@Test
fun `deletes user successfully`() = runTest { /* ... */ }
```

### 12.6 Forgetting to Cancel Turbine
```kotlin
// WRONG: Turbine test hangs if flow never completes
viewModel.uiState.test {
    assertThat(awaitItem().isLoading).isTrue()
    // Missing: cancelAndIgnoreRemainingEvents()
    // Test may hang waiting for more items
}

// CORRECT: Always cancel when you're done
viewModel.uiState.test {
    assertThat(awaitItem().isLoading).isTrue()
    cancelAndIgnoreRemainingEvents()
}
```

---

## 13. TEST CREATION CHECKLIST

When writing tests for a feature:

### UseCase Tests
- [ ] Success case with valid input?
- [ ] Error case from repository failure?
- [ ] Edge case with empty/null/boundary input?
- [ ] Flow emission order and values? (if Flow-returning)

### Repository Tests
- [ ] Network success → data returned and cached?
- [ ] Network failure → cache fallback?
- [ ] Both fail → error returned?
- [ ] Flow emits from local source?
- [ ] Data mapping is correct?

### ViewModel Tests
- [ ] Initial state is correct?
- [ ] Loading state emitted?
- [ ] Success state with correct data?
- [ ] Error state with message?
- [ ] Retry reloads after error?
- [ ] Each UiEvent handled correctly?
- [ ] Each UiEffect emitted correctly?
- [ ] `MainDispatcherRule` applied?

### Mapper Tests
- [ ] DTO → Domain mapping correct?
- [ ] Entity → Domain mapping correct?
- [ ] Domain → Entity mapping correct?
- [ ] Null/default values handled?

---

## SOURCES

This skill was compiled from the following official sources:

- [Testing Fundamentals](https://developer.android.com/training/testing/fundamentals)
- [Local Unit Tests](https://developer.android.com/training/testing/local-tests)
- [Test Doubles](https://developer.android.com/training/testing/fundamentals/test-doubles)
- [Testing Coroutines](https://developer.android.com/kotlin/coroutines/test)
- [Testing Flows](https://developer.android.com/kotlin/flow/test)
- [Turbine](https://github.com/cashapp/turbine)
- [MockK](https://mockk.io)
- [Google Truth](https://truth.dev)