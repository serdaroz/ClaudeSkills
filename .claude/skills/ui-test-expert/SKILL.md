---
name: ui-test-expert
description: Compose UI testing expert for test rules, finders, assertions, actions, synchronization, and testing patterns
user-invocable: true
---

# UI Test Expert Skill

This skill is used when writing UI tests (instrumented tests) for Jetpack Compose screens.
ALL rules below MUST be strictly followed.

First, read the project's CLAUDE.md file and follow the architectural rules.

---

## 1. TESTING STACK

| Category | Library | Purpose |
|----------|---------|---------|
| Compose Test | `ui-test-junit4` | ComposeTestRule, finders, assertions, actions |
| Compose Manifest | `ui-test-manifest` (debug) | Required for `createComposeRule()` |
| Hilt Test | `hilt-android-testing` | DI replacement in tests |
| Truth | `com.google.truth:truth` | Fluent assertions |
| Navigation Test | `navigation-testing` | TestNavHostController |
| Runner | `AndroidJUnitRunner` / Hilt runner | Test execution |

### 1.1 Gradle Setup
```kotlin
dependencies {
    // Compose UI Testing
    androidTestImplementation("androidx.compose.ui:ui-test-junit4:$compose_version")
    debugImplementation("androidx.compose.ui:ui-test-manifest:$compose_version")

    // Hilt Testing
    androidTestImplementation("com.google.dagger:hilt-android-testing:$hilt_version")
    kspAndroidTest("com.google.dagger:hilt-compiler:$hilt_version")

    // Navigation Testing
    androidTestImplementation("androidx.navigation:navigation-testing:$nav_version")

    // Assertions
    androidTestImplementation("com.google.truth:truth:1.4.5")

    // Coroutines Test (shared with unit tests)
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:$coroutines_version")
}
```

### 1.2 Test Runner (Hilt)
```kotlin
// CustomTestRunner.kt in androidTest/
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

## 2. TEST RULES

### 2.1 createComposeRule() — Standalone (No Activity)
Test composables in isolation without launching an Activity:

```kotlin
class UserCardTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun displaysUserName() {
        composeTestRule.setContent {
            AppTheme {
                UserCard(name = "John", bio = "Developer")
            }
        }

        composeTestRule.onNodeWithText("John").assertIsDisplayed()
    }
}
```

**Use when:** Testing individual components, stateless composables, Content composables.

### 2.2 createAndroidComposeRule<Activity>() — With Activity
Test composables that need Activity context (string resources, permissions, etc.):

```kotlin
class UserScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun displaysLoginButton() {
        composeTestRule.setContent {
            AppTheme {
                LoginContent(uiState = LoginContract.UiState())
            }
        }

        // Access string resources from Activity
        val loginText = composeTestRule.activity.getString(R.string.login)
        composeTestRule.onNodeWithText(loginText).assertIsDisplayed()
    }
}
```

**Use when:** Need string resources, Activity context, or testing with Hilt.

### 2.3 With Hilt
```kotlin
@HiltAndroidTest
class UserScreenHiltTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setup() {
        hiltRule.inject()
    }
}
```

> **CRITICAL:** `HiltAndroidRule` MUST have `order = 0` (execute first). `ComposeTestRule` MUST have `order = 1`.

---

## 3. FINDERS — SELECTING NODES

### 3.1 Primary Finders

| Finder | Searches by | Preferred? |
|--------|------------|-----------|
| `onNodeWithTag("tag")` | `Modifier.testTag()` | YES — most stable |
| `onNodeWithText("text")` | Displayed text | For static text |
| `onNodeWithContentDescription("desc")` | Accessibility label | For icons/images |
| `onNode(matcher)` | Custom SemanticsMatcher | For complex queries |

```kotlin
// BEST: testTag is stable — doesn't break on text changes or translations
composeTestRule.onNodeWithTag("login_button").performClick()

// OK: For static text that won't change
composeTestRule.onNodeWithText("Submit").performClick()

// OK: For accessibility-labeled elements
composeTestRule.onNodeWithContentDescription("Close").performClick()

// Complex: Combine matchers
composeTestRule.onNode(hasText("Login") and hasClickAction()).performClick()
```

### 3.2 Multiple Node Finders
```kotlin
// Find all nodes
composeTestRule.onAllNodesWithTag("list_item").assertCountEquals(5)
composeTestRule.onAllNodesWithText("Delete").assertAll(hasClickAction())
composeTestRule.onAllNodesWithContentDescription("Star").assertAny(isSelected())
```

### 3.3 Hierarchical Navigation
```kotlin
composeTestRule.onNodeWithTag("user_list")
    .onChildren()
    .filter(hasClickAction())
    .assertCountEquals(3)
    .onFirst()
    .assert(hasText("Alice"))

composeTestRule.onNodeWithTag("user_card")
    .onChildren()
    .onLast()
    .assertTextContains("Details")
```

### 3.4 Unmerged Tree
By default, Compose merges semantics (Button merges child Text). Use `useUnmergedTree` to access individual children:

```kotlin
// Merged: Button with merged text
composeTestRule.onNodeWithText("Login").assertIsDisplayed()

// Unmerged: Access the Text inside the Button separately
composeTestRule.onNodeWithText("Login", useUnmergedTree = true).assertIsDisplayed()
```

### 3.5 Substring and Case-Insensitive Search
```kotlin
composeTestRule.onNodeWithText("hello", substring = true)          // matches "Say hello world"
composeTestRule.onNodeWithText("LOGIN", ignoreCase = true)         // matches "Login"
composeTestRule.onNodeWithText("error", substring = true, ignoreCase = true) // flexible
```

---

## 4. ASSERTIONS — VERIFYING STATE

### 4.1 Existence
```kotlin
.assertExists()
.assertDoesNotExist()
```

### 4.2 Visibility
```kotlin
.assertIsDisplayed()
.assertIsNotDisplayed()
```

### 4.3 Enabled State
```kotlin
.assertIsEnabled()
.assertIsNotEnabled()
```

### 4.4 Selection/Toggle
```kotlin
.assertIsSelected()
.assertIsNotSelected()
.assertIsOn()               // Checkbox/Switch ON
.assertIsOff()              // Checkbox/Switch OFF
.assertIsToggleable()
```

### 4.5 Text
```kotlin
.assertTextEquals("Expected Text")
.assertTextContains("partial")
.assertTextContains("partial", substring = true)
.assertContentDescriptionEquals("Close button")
```

### 4.6 Collection
```kotlin
.assertCountEquals(5)
.assertAny(hasText("Alice"))
.assertAll(hasClickAction())
```

### 4.7 Custom Assertion
```kotlin
.assert(hasText("Login") and isEnabled())
.assert(hasText("Login") or hasText("Sign In"))
```

---

## 5. ACTIONS — SIMULATING USER INPUT

### 5.1 Click
```kotlin
.performClick()
.performDoubleClick()
.performLongClick()
```

### 5.2 Text Input
```kotlin
.performTextInput("user@example.com")
.performTextClearance()
.performTextReplacement("new text")
```

### 5.3 Scroll
```kotlin
// Scroll to a node (in scrollable parent)
.performScrollTo()

// Scroll to index in LazyColumn/LazyRow
composeTestRule.onNodeWithTag("lazy_list").performScrollToIndex(15)

// Scroll to a key in LazyColumn/LazyRow
composeTestRule.onNodeWithTag("lazy_list").performScrollToKey("item_42")

// Scroll to a matching node
composeTestRule.onNodeWithTag("lazy_list").performScrollToNode(hasText("Target"))
```

### 5.4 Gestures
```kotlin
.performTouchInput {
    swipeUp()
    swipeDown()
    swipeLeft()
    swipeRight()
}

.performTouchInput {
    click(center)
    longClick(center)
    doubleClick(center)
}

.performTouchInput {
    down(center)
    moveBy(Offset(100f, 0f))
    up()
}
```

### 5.5 Key Input
```kotlin
.performKeyInput {
    pressKey(Key.Enter)
    pressKey(Key.Tab)
    pressKey(Key.Backspace)
}
```

---

## 6. MATCHERS — BUILDING QUERIES

### 6.1 Content Matchers
```kotlin
hasText("text")
hasText("text", ignoreCase = true, substring = true)
hasContentDescription("description")
hasTestTag("tag")
hasSetTextAction()
```

### 6.2 State Matchers
```kotlin
isEnabled()
isNotEnabled()
isSelected()
isNotSelected()
isToggleable()
isOn()
isOff()
isFocused()
isNotFocused()
```

### 6.3 Action Matchers
```kotlin
hasClickAction()
hasScrollAction()
hasSetTextAction()
```

### 6.4 Structural Matchers
```kotlin
isRoot()
isDialog()
isPopup()
hasParent(matcher)
hasAnyAncestor(matcher)
hasAnyDescendant(matcher)
hasAnySibling(matcher)
```

### 6.5 Logical Composition
```kotlin
// AND
hasText("Login") and hasClickAction()

// OR
hasText("Login") or hasText("Sign In")

// NOT
!isEnabled()
```

---

## 7. testTag STRATEGY

### 7.1 Naming Convention
```kotlin
// Pattern: {screen}_{element}_{qualifier}
Modifier.testTag("login_email_field")
Modifier.testTag("login_password_field")
Modifier.testTag("login_submit_button")
Modifier.testTag("login_error_text")

// For lists: {screen}_{element}_{id}
Modifier.testTag("user_list_item_${user.id}")
```

### 7.2 TestTag Constants Object
```kotlin
// Keep all test tags in a shared object for compile-time safety
object LoginTestTags {
    const val EMAIL_FIELD = "login_email_field"
    const val PASSWORD_FIELD = "login_password_field"
    const val SUBMIT_BUTTON = "login_submit_button"
    const val ERROR_TEXT = "login_error_text"
    const val LOADING_INDICATOR = "login_loading"
    fun listItem(id: String) = "login_list_item_$id"
}

// In composable
TextField(
    modifier = Modifier.testTag(LoginTestTags.EMAIL_FIELD)
)

// In test
composeTestRule.onNodeWithTag(LoginTestTags.EMAIL_FIELD)
    .performTextInput("user@test.com")
```

### 7.3 When to Use testTag vs Text vs ContentDescription

| Method | Use when |
|--------|---------|
| `testTag` | Element has no visible text, or text changes (i18n), or multiple elements with same text |
| `text` | Static English-only text that uniquely identifies the element |
| `contentDescription` | Icons, images, or elements already having accessibility labels |

---

## 8. SYNCHRONIZATION

### 8.1 Automatic Synchronization (Default)
Compose tests are automatically synchronized — assertions and actions wait for the UI to become idle:

```kotlin
@Test
fun autoSync() {
    composeTestRule.setContent { MyScreen() }

    // Framework waits for recomposition/animation to complete before asserting
    composeTestRule.onNodeWithText("Done").assertIsDisplayed()
}
```

### 8.2 waitUntil — Waiting for Async Conditions
```kotlin
// Wait for a condition (data loading, etc.)
composeTestRule.waitUntil(timeoutMillis = 5_000) {
    composeTestRule
        .onAllNodesWithTag("list_item")
        .fetchSemanticsNodes()
        .isNotEmpty()
}

// Convenience helpers
composeTestRule.waitUntilAtLeastOneExists(hasTestTag("list_item"), 5_000)
composeTestRule.waitUntilDoesNotExist(hasTestTag("loading"), 5_000)
composeTestRule.waitUntilExactlyOneExists(hasTestTag("success_message"), 5_000)
composeTestRule.waitUntilNodeCount(hasTestTag("list_item"), 10, 5_000)
```

### 8.3 waitForIdle
```kotlin
// Wait for all pending recompositions to finish
composeTestRule.waitForIdle()
```

### 8.4 Animation Testing — Manual Clock Control
```kotlin
@Test
fun testAnimationAtMidpoint() {
    composeTestRule.mainClock.autoAdvance = false

    composeTestRule.setContent {
        AnimatedContent(targetState = true)
    }

    // Advance to midpoint of 250ms animation
    composeTestRule.mainClock.advanceTimeBy(125)

    // Assert intermediate state
    composeTestRule.onNodeWithTag("animated_box").assertIsDisplayed()

    // Complete animation
    composeTestRule.mainClock.advanceTimeBy(125)
}
```

### 8.5 IdlingResource — External Async Work
```kotlin
// Register for background operations not tracked by Compose
val idlingResource = object : IdlingResource {
    override val isIdleNow: Boolean
        get() = !isBackgroundWorkInProgress

    override fun getDiagnosticMessageIfBusy(): String =
        "Waiting for background sync to complete"

    private var callback: (() -> Unit)? = null
    override fun registerIdleTransitionCallback(callback: () -> Unit) {
        this.callback = callback
    }
}

composeTestRule.registerIdlingResource(idlingResource)
// ... run tests ...
composeTestRule.unregisterIdlingResource(idlingResource)
```

---

## 9. TESTING PATTERNS BY SCREEN TYPE

### 9.1 Form Screen Test
```kotlin
@Test
fun loginForm_validInput_submitsSuccessfully() {
    val fakeState = LoginContract.UiState()

    composeTestRule.setContent {
        AppTheme {
            LoginContent(
                uiState = fakeState,
                onEvent = {}
            )
        }
    }

    // Enter email
    composeTestRule
        .onNodeWithTag(LoginTestTags.EMAIL_FIELD)
        .performTextInput("user@test.com")

    // Enter password
    composeTestRule
        .onNodeWithTag(LoginTestTags.PASSWORD_FIELD)
        .performTextInput("password123")

    // Submit button should be enabled
    composeTestRule
        .onNodeWithTag(LoginTestTags.SUBMIT_BUTTON)
        .assertIsEnabled()
}

@Test
fun loginForm_emptyFields_showsValidationErrors() {
    composeTestRule.setContent {
        AppTheme {
            LoginContent(
                uiState = LoginContract.UiState(
                    emailError = "Email is required",
                    passwordError = "Password is required"
                ),
                onEvent = {}
            )
        }
    }

    composeTestRule.onNodeWithText("Email is required").assertIsDisplayed()
    composeTestRule.onNodeWithText("Password is required").assertIsDisplayed()
}
```

### 9.2 List Screen Test
```kotlin
@Test
fun userList_displaysAllItems() {
    val users = listOf(
        User("1", "Alice", "alice@test.com", ""),
        User("2", "Bob", "bob@test.com", ""),
        User("3", "Charlie", "charlie@test.com", "")
    )

    composeTestRule.setContent {
        AppTheme {
            UserListContent(
                uiState = UserListContract.UiState(users = users),
                onEvent = {}
            )
        }
    }

    composeTestRule.onAllNodesWithTag("user_list_item").assertCountEquals(3)
    composeTestRule.onNodeWithText("Alice").assertIsDisplayed()
    composeTestRule.onNodeWithText("Bob").assertIsDisplayed()
    composeTestRule.onNodeWithText("Charlie").assertIsDisplayed()
}

@Test
fun userList_scrollsToItem() {
    val users = (1..50).map { User("$it", "User $it", "", "") }

    composeTestRule.setContent {
        AppTheme {
            UserListContent(
                uiState = UserListContract.UiState(users = users),
                onEvent = {}
            )
        }
    }

    composeTestRule
        .onNodeWithTag("user_lazy_list")
        .performScrollToNode(hasText("User 42"))

    composeTestRule.onNodeWithText("User 42").assertIsDisplayed()
}
```

### 9.3 State-Based Screen Test
```kotlin
@Test
fun screen_loadingState_showsIndicator() {
    composeTestRule.setContent {
        AppTheme {
            UserContent(
                uiState = UserContract.UiState(isLoading = true),
                onEvent = {}
            )
        }
    }

    composeTestRule.onNodeWithTag("loading_indicator").assertIsDisplayed()
    composeTestRule.onNodeWithTag("user_content").assertDoesNotExist()
    composeTestRule.onNodeWithTag("error_view").assertDoesNotExist()
}

@Test
fun screen_errorState_showsErrorWithRetry() {
    var retryCalled = false

    composeTestRule.setContent {
        AppTheme {
            UserContent(
                uiState = UserContract.UiState(error = "Network error"),
                onEvent = { event ->
                    if (event is UserContract.UiEvent.Retry) retryCalled = true
                }
            )
        }
    }

    composeTestRule.onNodeWithText("Network error").assertIsDisplayed()
    composeTestRule.onNodeWithTag("retry_button").performClick()
    assertThat(retryCalled).isTrue()
}

@Test
fun screen_successState_showsContent() {
    val user = User("1", "John", "john@test.com", "")

    composeTestRule.setContent {
        AppTheme {
            UserContent(
                uiState = UserContract.UiState(user = user),
                onEvent = {}
            )
        }
    }

    composeTestRule.onNodeWithText("John").assertIsDisplayed()
    composeTestRule.onNodeWithText("john@test.com").assertIsDisplayed()
    composeTestRule.onNodeWithTag("loading_indicator").assertDoesNotExist()
}
```

### 9.4 Dialog/BottomSheet Test
```kotlin
@Test
fun deleteConfirmation_displaysAndHandlesActions() {
    var confirmed = false
    var dismissed = false

    composeTestRule.setContent {
        AppTheme {
            DeleteConfirmationDialog(
                userName = "John",
                onConfirm = { confirmed = true },
                onDismiss = { dismissed = true }
            )
        }
    }

    // Dialog content is displayed
    composeTestRule.onNode(isDialog()).assertIsDisplayed()
    composeTestRule.onNodeWithText("Delete John?").assertIsDisplayed()

    // Confirm button works
    composeTestRule.onNodeWithText("Delete").performClick()
    assertThat(confirmed).isTrue()
}
```

### 9.5 Toggle/Checkbox Test
```kotlin
@Test
fun settingsScreen_togglesNotifications() {
    var currentValue = false

    composeTestRule.setContent {
        AppTheme {
            SettingsContent(
                notificationsEnabled = currentValue,
                onToggleNotifications = { currentValue = it }
            )
        }
    }

    composeTestRule
        .onNodeWithTag("notifications_toggle")
        .assertIsOff()
        .performClick()

    assertThat(currentValue).isTrue()
}
```

---

## 10. EVENT VERIFICATION

### 10.1 Verifying Event Callbacks
```kotlin
@Test
fun clickingDeleteEmitsDeleteEvent() {
    var receivedEvent: UserContract.UiEvent? = null

    composeTestRule.setContent {
        AppTheme {
            UserContent(
                uiState = UserContract.UiState(user = testUser),
                onEvent = { receivedEvent = it }
            )
        }
    }

    composeTestRule.onNodeWithTag("delete_button").performClick()

    assertThat(receivedEvent).isInstanceOf(UserContract.UiEvent.DeleteAccount::class.java)
}
```

### 10.2 Verifying Multiple Events
```kotlin
@Test
fun formSubmission_emitsCorrectEvent() {
    val events = mutableListOf<LoginContract.UiEvent>()

    composeTestRule.setContent {
        AppTheme {
            LoginContent(
                uiState = LoginContract.UiState(),
                onEvent = { events.add(it) }
            )
        }
    }

    composeTestRule.onNodeWithTag("email_field").performTextInput("user@test.com")
    composeTestRule.onNodeWithTag("password_field").performTextInput("pass123")
    composeTestRule.onNodeWithTag("submit_button").performClick()

    assertThat(events).hasSize(3)
    assertThat(events[0]).isInstanceOf(LoginContract.UiEvent.EmailChanged::class.java)
    assertThat(events[1]).isInstanceOf(LoginContract.UiEvent.PasswordChanged::class.java)
    assertThat(events[2]).isInstanceOf(LoginContract.UiEvent.LoginClicked::class.java)
}
```

---

## 11. DEVICE CONFIGURATION TESTING

### 11.1 Forced Size (Screen Sizes)
```kotlin
@Test
fun tabletLayout_showsTwoColumns() {
    composeTestRule.setContent {
        DeviceConfigurationOverride(
            DeviceConfigurationOverride.ForcedSize(DpSize(840.dp, 1024.dp))
        ) {
            AppTheme {
                ArticleListContent(uiState = testState, onEvent = {})
            }
        }
    }

    composeTestRule.onNodeWithTag("two_column_layout").assertIsDisplayed()
}
```

### 11.2 Dark Mode
```kotlin
@Test
fun darkMode_rendersCorrectly() {
    composeTestRule.setContent {
        DeviceConfigurationOverride(
            DeviceConfigurationOverride.DarkMode(enabled = true)
        ) {
            AppTheme {
                UserContent(uiState = testState, onEvent = {})
            }
        }
    }

    composeTestRule.onNodeWithTag("user_card").assertIsDisplayed()
}
```

### 11.3 Font Scale
```kotlin
@Test
fun largeFont_layoutDoesNotBreak() {
    composeTestRule.setContent {
        DeviceConfigurationOverride(
            DeviceConfigurationOverride.FontScale(2.0f)
        ) {
            AppTheme {
                UserContent(uiState = testState, onEvent = {})
            }
        }
    }

    composeTestRule.onNodeWithTag("user_name").assertIsDisplayed()
    composeTestRule.onNodeWithTag("user_email").assertIsDisplayed()
}
```

### 11.4 RTL Layout
```kotlin
@Test
fun rtlLayout_rendersCorrectly() {
    composeTestRule.setContent {
        DeviceConfigurationOverride(
            DeviceConfigurationOverride.LayoutDirection(LayoutDirection.Rtl)
        ) {
            AppTheme {
                UserContent(uiState = testState, onEvent = {})
            }
        }
    }

    composeTestRule.onNodeWithTag("user_card").assertIsDisplayed()
}
```

### 11.5 Combining Overrides
```kotlin
@Test
fun tabletDarkModeLargeFont() {
    composeTestRule.setContent {
        DeviceConfigurationOverride(
            DeviceConfigurationOverride.ForcedSize(DpSize(840.dp, 1024.dp)) then
                DeviceConfigurationOverride.DarkMode(enabled = true) then
                DeviceConfigurationOverride.FontScale(1.5f)
        ) {
            AppTheme {
                ArticleListContent(uiState = testState, onEvent = {})
            }
        }
    }
}
```

---

## 12. STATE RESTORATION TESTING

```kotlin
@Test
fun stateIsRestoredAfterRecreation() {
    val restorationTester = StateRestorationTester(composeTestRule)

    restorationTester.setContent {
        AppTheme {
            SearchContent(uiState = SearchContract.UiState(), onEvent = {})
        }
    }

    // Enter text
    composeTestRule
        .onNodeWithTag("search_field")
        .performTextInput("compose")

    // Simulate activity recreation (config change)
    restorationTester.emulateSavedInstanceStateRestore()

    // Verify state was restored
    composeTestRule
        .onNodeWithTag("search_field")
        .assertTextContains("compose")
}
```

---

## 13. DEBUGGING TESTS

### 13.1 Print Semantics Tree
```kotlin
@Test
fun debugSemantics() {
    composeTestRule.setContent {
        AppTheme { UserContent(uiState = testState, onEvent = {}) }
    }

    // Print merged tree
    composeTestRule.onRoot().printToLog("MERGED")

    // Print unmerged tree (more detail)
    composeTestRule.onRoot(useUnmergedTree = true).printToLog("UNMERGED")
}
```

**Output:**
```
Node #1 at (0, 0, 1080, 1920)px
 |-Node #2 at (0, 0, 1080, 200)px
   Role = 'Button'
   Text = '[Login]'
   Actions = [OnClick, GetTextLayoutResult]
   MergeDescendants = 'true'
```

### 13.2 Common Failures and Fixes

| Failure | Cause | Fix |
|---------|-------|-----|
| `AssertionError: Node not found` | Element not in tree | Check `printToLog`, verify `setContent`, check `useUnmergedTree` |
| `AssertionError: Expected 1 but found 0` | Text changed, tag missing | Add `testTag`, use `substring = true` |
| `IllegalStateException: No compose hierarchies` | Missing `@get:Rule` | Add `@get:Rule val composeTestRule = createComposeRule()` |
| Test hangs indefinitely | Waiting for idle but async work pending | Use `waitUntil()`, register `IdlingResource` |
| Hilt injection fails | Wrong rule order | Set `HiltAndroidRule(order = 0)`, `ComposeTestRule(order = 1)` |

---

## 14. ANTI-PATTERNS

### 14.1 Testing ViewModel Logic in UI Tests
```kotlin
// WRONG: Testing business logic in UI test
@Test
fun viewModelLoadsData() {
    // Don't test ViewModel internals here — that's a unit test
}

// CORRECT: Test what the user sees
@Test
fun userSeesDataAfterLoading() {
    composeTestRule.setContent {
        UserContent(
            uiState = UserContract.UiState(user = testUser),
            onEvent = {}
        )
    }
    composeTestRule.onNodeWithText("John").assertIsDisplayed()
}
```

### 14.2 Using Thread.sleep
```kotlin
// WRONG
Thread.sleep(3000)
composeTestRule.onNodeWithText("Done").assertIsDisplayed()

// CORRECT
composeTestRule.waitUntilExactlyOneExists(hasText("Done"), 5_000)
```

### 14.3 Hardcoding String Literals for i18n Apps
```kotlin
// WRONG: Breaks when language changes
composeTestRule.onNodeWithText("Login").performClick()

// CORRECT: Use testTag for i18n-safe testing
composeTestRule.onNodeWithTag("login_button").performClick()

// OR: Use string resources
val loginText = composeTestRule.activity.getString(R.string.login)
composeTestRule.onNodeWithText(loginText).performClick()
```

### 14.4 Testing Screen Instead of Content
```kotlin
// WRONG: Requires ViewModel, Hilt, real dependencies
@Test
fun testWithViewModel() {
    composeTestRule.setContent {
        UserScreen() // Creates real ViewModel — hard to control
    }
}

// CORRECT: Test the stateless Content composable
@Test
fun testContent() {
    composeTestRule.setContent {
        UserContent(
            uiState = UserContract.UiState(user = testUser),
            onEvent = {}
        )
    }
}
```

### 14.5 Not Wrapping in Theme
```kotlin
// WRONG: Missing theme — Material components may fail
composeTestRule.setContent {
    UserCard(name = "John")
}

// CORRECT: Always wrap in app theme
composeTestRule.setContent {
    AppTheme {
        UserCard(name = "John")
    }
}
```

---

## 15. TEST FILE STRUCTURE

```
src/
├── main/
│   └── com/example/app/features/user/presentation/
│       ├── UserScreen.kt
│       ├── UserContract.kt
│       └── UserTestTags.kt       # TestTag constants (ships with app, tiny)
├── test/                          # Unit tests
│   └── com/example/app/features/user/
│       └── presentation/
│           └── UserViewModelTest.kt
└── androidTest/                   # UI tests
    └── com/example/app/
        ├── CustomTestRunner.kt
        └── features/user/
            └── presentation/
                └── UserScreenTest.kt
```

---

## 16. UI TEST CHECKLIST

When writing UI tests for a feature:

### Screen States
- [ ] Loading state shows loading indicator?
- [ ] Success state displays all data correctly?
- [ ] Empty state shows empty message?
- [ ] Error state shows error with retry button?
- [ ] Retry button triggers correct event?

### User Interactions
- [ ] Button clicks trigger correct events?
- [ ] Text input works correctly?
- [ ] Form validation shows error messages?
- [ ] Toggle/checkbox changes state?
- [ ] List items are scrollable and clickable?
- [ ] Dialogs display and handle confirm/dismiss?

### Accessibility
- [ ] Content descriptions set for meaningful images/icons?
- [ ] Touch targets meet minimum 48dp?
- [ ] Screen works with large font scale (2.0x)?

### Edge Cases
- [ ] Long text doesn't break layout?
- [ ] Empty strings handled correctly?
- [ ] List with 0 items shows empty state?
- [ ] List with many items scrolls correctly?
- [ ] State restored after configuration change? (`StateRestorationTester`)

### Infrastructure
- [ ] TestTag constants defined for key elements?
- [ ] Content composable tested (not Screen with ViewModel)?
- [ ] Wrapped in AppTheme?
- [ ] No `Thread.sleep` — uses `waitUntil` instead?
- [ ] No hardcoded strings for i18n apps?

---

## SOURCES

This skill was compiled from the following official sources:

- [Testing Compose Layouts](https://developer.android.com/develop/ui/compose/testing)
- [Testing APIs](https://developer.android.com/develop/ui/compose/testing/apis)
- [Common Testing Patterns](https://developer.android.com/develop/ui/compose/testing/common-patterns)
- [Synchronization](https://developer.android.com/develop/ui/compose/testing/synchronization)
- [Testing Animations](https://developer.android.com/develop/ui/compose/animation/testing)
- [Testing Navigation](https://developer.android.com/guide/navigation/testing)
- [Testing Fundamentals](https://developer.android.com/training/testing/fundamentals)
- [Test Doubles](https://developer.android.com/training/testing/fundamentals/test-doubles)