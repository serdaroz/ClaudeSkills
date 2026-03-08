---
name: navigation-expert
description: Navigation Compose expert for type-safe routes, NavHost, deep links, bottom navigation, and back stack management
user-invocable: true
---

# Navigation Expert Skill

You are a Navigation Compose expert for Android projects. Follow these rules strictly when implementing navigation, defining routes, managing back stack, setting up deep links, and organizing navigation graphs.

**Read `CLAUDE.md` first** for project-specific architecture and conventions.

---

## 1. SETUP AND DEPENDENCIES

### Required Dependencies

```toml
# libs.versions.toml
[versions]
navigation = "2.9.7"
serialization = "1.7.3"
kotlin = "2.1.0"

[libraries]
navigation-compose = { group = "androidx.navigation", name = "navigation-compose", version.ref = "navigation" }
navigation-testing = { group = "androidx.navigation", name = "navigation-testing", version.ref = "navigation" }
serialization-json = { group = "org.jetbrains.kotlinx", name = "kotlinx-serialization-json", version.ref = "serialization" }

[plugins]
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
```

### Module build.gradle.kts

```kotlin
plugins {
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    implementation(libs.navigation.compose)
    implementation(libs.serialization.json)
    androidTestImplementation(libs.navigation.testing)
}
```

---

## 2. TYPE-SAFE ROUTE DEFINITIONS

### Route Declaration Rules

Always use `@Serializable` types for routes. Never use string-based routes.

```kotlin
// Simple route (no arguments) -- use object
@Serializable
object Home

@Serializable
object Settings

// Route with required arguments -- use data class
@Serializable
data class Profile(val userId: String)

// Route with optional/default arguments
@Serializable
data class Search(
    val query: String = "",
    val category: String? = null,
    val sortBy: String = "relevance"
)

// Nested graph route marker
@Serializable
object AuthGraph

@Serializable
object MainGraph
```

### Route File Organization

Define all routes in `core/navigation/`:

```kotlin
// core/navigation/Screen.kt
package com.example.app.core.navigation

import kotlinx.serialization.Serializable

// Top-level destinations
@Serializable object Home
@Serializable object Settings

// Feature destinations
@Serializable data class Profile(val userId: String)
@Serializable data class ProductDetail(val productId: String)
@Serializable data class OrderDetail(val orderId: String)

// Graph markers for nested navigation
@Serializable object AuthGraph
@Serializable object MainGraph
@Serializable object OnboardingGraph
```

### Anti-Pattern: String Routes

```kotlin
// BAD -- no type safety, error-prone
composable("profile/{userId}") { backStackEntry ->
    val userId = backStackEntry.arguments?.getString("userId") ?: ""
    ProfileScreen(userId = userId)
}
navController.navigate("profile/123")

// GOOD -- compile-time type safety
composable<Profile> { backStackEntry ->
    val profile: Profile = backStackEntry.toRoute()
    ProfileScreen(userId = profile.userId)
}
navController.navigate(Profile(userId = "123"))
```

---

## 3. NAVHOST AND NAVCONTROLLER

### Basic NavHost Setup

```kotlin
@Composable
fun AppNavHost(
    navController: NavHostController = rememberNavController(),
    modifier: Modifier = Modifier
) {
    NavHost(
        navController = navController,
        startDestination = Home,
        modifier = modifier
    ) {
        composable<Home> {
            HomeScreen(
                onNavigateToProfile = { userId ->
                    navController.navigate(Profile(userId = userId))
                },
                onNavigateToSettings = {
                    navController.navigate(Settings)
                }
            )
        }

        composable<Profile> { backStackEntry ->
            val profile: Profile = backStackEntry.toRoute()
            ProfileScreen(
                userId = profile.userId,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable<Settings> {
            SettingsScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
```

### NavHost in MainActivity

```kotlin
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme {
                val navController = rememberNavController()
                Scaffold { paddingValues ->
                    AppNavHost(
                        navController = navController,
                        modifier = Modifier.padding(paddingValues)
                    )
                }
            }
        }
    }
}
```

### Rule: Never Pass NavController to Composables

```kotlin
// BAD -- couples composable to navigation
@Composable
fun HomeScreen(navController: NavController) {
    Button(onClick = { navController.navigate(Profile(userId = "123")) }) {
        Text("Go to Profile")
    }
}

// GOOD -- navigation via lambda callbacks
@Composable
fun HomeScreen(
    onNavigateToProfile: (String) -> Unit,
    onNavigateToSettings: () -> Unit
) {
    Button(onClick = { onNavigateToProfile("123") }) {
        Text("Go to Profile")
    }
}
```

---

## 4. NAVIGATION WITH ARGUMENTS

### Passing Arguments

```kotlin
// Navigate with data
navController.navigate(Profile(userId = "user-123"))
navController.navigate(Search(query = "android", category = "development"))
```

### Retrieving Arguments in Composable

```kotlin
composable<Profile> { backStackEntry ->
    val profile: Profile = backStackEntry.toRoute()
    ProfileScreen(userId = profile.userId)
}
```

### Retrieving Arguments in ViewModel

```kotlin
@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val getUserUseCase: GetUserUseCase,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val route: Profile = savedStateHandle.toRoute<Profile>()
    private val userId: String = route.userId

    private val _uiState = MutableStateFlow(ProfileContract.UiState())
    val uiState: StateFlow<ProfileContract.UiState> = _uiState.asStateFlow()

    init {
        loadUser()
    }

    private fun loadUser() {
        viewModelScope.launch {
            when (val result = getUserUseCase(userId)) {
                is Result.Success -> updateState { copy(user = result.data, isLoading = false) }
                is Result.Error -> updateState { copy(error = result.exception.message, isLoading = false) }
                is Result.Loading -> updateState { copy(isLoading = true) }
            }
        }
    }
}
```

### Critical Rule: Pass Only IDs, Not Complex Objects

```kotlin
// BAD -- data loss risk, inconsistency
navController.navigate(UserDetailRoute(user = fullUserObject))

// GOOD -- load from single source of truth
navController.navigate(UserDetailRoute(userId = "123"))
// ViewModel loads user from repository using userId
```

---

## 5. BACK STACK MANAGEMENT

### Back Stack Operations

| Operation | Code | Result |
|-----------|------|--------|
| Simple navigate | `navigate(B)` | Stack: ...A, B |
| Pop current | `popBackStack()` | Stack: ...A |
| Pop to (exclusive) | `navigate(B) { popUpTo(A) }` | Stack: A, B |
| Pop to (inclusive) | `navigate(B) { popUpTo(A) { inclusive = true } }` | Stack: B |
| Single top | `navigate(B) { launchSingleTop = true }` | Only one B at top |
| Save/restore state | `navigate(B) { popUpTo(A) { saveState = true }; restoreState = true }` | Preserves A's state |

### Auth Flow Pattern (Login -> Dashboard)

```kotlin
// After successful login, prevent back navigation to login
navController.navigate(Home) {
    popUpTo(Login) { inclusive = true }
}
```

### Handle Empty Back Stack

```kotlin
if (!navController.popBackStack()) {
    // Back stack is empty, finish activity
    finish()
}
```

### Prevent Duplicate Destinations

```kotlin
navController.navigate(Home) {
    launchSingleTop = true
}
```

### Bottom Navigation Pattern

```kotlin
fun NavController.navigateToTab(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}
```

---

## 6. NESTED NAVIGATION GRAPHS

### When to Use

- Group related screens into features (auth flow, onboarding, settings)
- Encapsulate internal navigation from external destinations
- Organize large navigation graphs for readability

### Implementation

```kotlin
@Serializable object AuthGraph
@Serializable object Login
@Serializable object Signup
@Serializable object ForgotPassword

@Serializable object MainGraph
@Serializable object Home
@Serializable object Profile

NavHost(navController = navController, startDestination = AuthGraph) {

    // Auth nested graph
    navigation<AuthGraph>(startDestination = Login) {
        composable<Login> {
            LoginScreen(
                onLoginSuccess = {
                    navController.navigate(MainGraph) {
                        popUpTo(AuthGraph) { inclusive = true }
                    }
                },
                onNavigateToSignup = {
                    navController.navigate(Signup)
                },
                onNavigateToForgotPassword = {
                    navController.navigate(ForgotPassword)
                }
            )
        }
        composable<Signup> {
            SignupScreen(
                onSignupSuccess = {
                    navController.navigate(MainGraph) {
                        popUpTo(AuthGraph) { inclusive = true }
                    }
                },
                onNavigateBack = { navController.popBackStack() }
            )
        }
        composable<ForgotPassword> {
            ForgotPasswordScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }

    // Main nested graph
    navigation<MainGraph>(startDestination = Home) {
        composable<Home> {
            HomeScreen(
                onNavigateToProfile = { userId ->
                    navController.navigate(Profile(userId = userId))
                }
            )
        }
        composable<Profile> { backStackEntry ->
            val profile: Profile = backStackEntry.toRoute()
            ProfileScreen(userId = profile.userId)
        }
    }
}
```

### Graph Scope

Routes are **global identifiers**. Any destination can navigate to any route. Encapsulation is a design principle -- navigate to the nested graph route, not directly to internal destinations.

```kotlin
// GOOD -- navigate to graph entry point
navController.navigate(AuthGraph)

// AVOID -- bypasses graph encapsulation (works but breaks abstraction)
navController.navigate(Signup)
```

---

## 7. DEEP LINKS

### Implicit Deep Links in Compose

```kotlin
@Serializable
data class Profile(val userId: String)

val baseUri = "https://www.example.com"

composable<Profile>(
    deepLinks = listOf(
        navDeepLink<Profile>(basePath = "$baseUri/profile")
    )
) { backStackEntry ->
    val profile: Profile = backStackEntry.toRoute()
    ProfileScreen(userId = profile.userId)
}
```

### Manifest Configuration

```xml
<activity android:name=".MainActivity">
    <intent-filter>
        <action android:name="android.intent.action.VIEW" />
        <category android:name="android.intent.category.DEFAULT" />
        <category android:name="android.intent.category.BROWSABLE" />
        <data android:scheme="https" android:host="www.example.com" />
    </intent-filter>
</activity>
```

### Explicit Deep Links (Notifications)

```kotlin
val context = LocalContext.current
val deepLinkIntent = Intent(
    Intent.ACTION_VIEW,
    "https://www.example.com/profile/$userId".toUri(),
    context,
    MainActivity::class.java
)

val deepLinkPendingIntent: PendingIntent? = TaskStackBuilder.create(context).run {
    addNextIntentWithParentStack(deepLinkIntent)
    getPendingIntent(0, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}
```

### URI Matching Rules

| Rule | Pattern | Matches |
|------|---------|---------|
| Path params required | `/users/{id}` | `/users/4` (yes), `/users` (no) |
| Query params optional | `/users/{id}?sort={sort}` | `/users/4` (yes, sort is null) |
| Extra params ignored | `/users/{id}` | `/users/4?extra=7` (yes) |
| Scheme optional | `www.example.com` | Both http:// and https:// |

---

## 8. DIALOG DESTINATIONS

```kotlin
@Serializable
data class ConfirmDialog(val message: String)

NavHost(navController = navController, startDestination = Home) {
    composable<Home> {
        HomeScreen(
            onShowConfirm = { message ->
                navController.navigate(ConfirmDialog(message = message))
            }
        )
    }

    dialog<ConfirmDialog> { backStackEntry ->
        val route: ConfirmDialog = backStackEntry.toRoute()
        ConfirmDialogContent(
            message = route.message,
            onConfirm = {
                navController.popBackStack()
                // Handle confirmation
            },
            onDismiss = { navController.popBackStack() }
        )
    }
}
```

---

## 9. VIEWMODEL SCOPING

### Per-Destination ViewModel (Default)

```kotlin
composable<Profile> {
    // Each navigation to Profile gets its own ViewModel instance
    val viewModel: ProfileViewModel = hiltViewModel()
    ProfileScreen(viewModel = viewModel)
}
```

### Shared ViewModel (Scoped to Navigation Graph)

```kotlin
navigation<CheckoutGraph>(startDestination = Cart) {
    composable<Cart> { backStackEntry ->
        // Shared across all destinations in CheckoutGraph
        val parentEntry = remember(backStackEntry) {
            navController.getBackStackEntry(CheckoutGraph)
        }
        val viewModel: CheckoutViewModel = hiltViewModel(parentEntry)
        CartScreen(viewModel = viewModel)
    }

    composable<Payment> { backStackEntry ->
        val parentEntry = remember(backStackEntry) {
            navController.getBackStackEntry(CheckoutGraph)
        }
        val viewModel: CheckoutViewModel = hiltViewModel(parentEntry)
        PaymentScreen(viewModel = viewModel)
    }
}
```

---

## 10. NAVIGATION WITH BOTTOM BAR / TABS

### Complete Bottom Navigation Pattern

```kotlin
@Serializable object HomeTab
@Serializable object SearchTab
@Serializable object ProfileTab

data class BottomNavItem(
    val route: Any,
    val icon: ImageVector,
    val label: String
)

val bottomNavItems = listOf(
    BottomNavItem(HomeTab, Icons.Default.Home, "Home"),
    BottomNavItem(SearchTab, Icons.Default.Search, "Search"),
    BottomNavItem(ProfileTab, Icons.Default.Person, "Profile")
)

@Composable
fun MainScreen() {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                bottomNavItems.forEach { item ->
                    NavigationBarItem(
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label) },
                        selected = currentRoute == item.route::class.qualifiedName,
                        onClick = {
                            navController.navigate(item.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }
            }
        }
    ) { paddingValues ->
        NavHost(
            navController = navController,
            startDestination = HomeTab,
            modifier = Modifier.padding(paddingValues)
        ) {
            composable<HomeTab> { HomeScreen() }
            composable<SearchTab> { SearchScreen() }
            composable<ProfileTab> { ProfileScreen() }
        }
    }
}
```

---

## 11. TESTING

### Test Setup

```kotlin
class NavigationTest {
    @get:Rule
    val composeTestRule = createComposeRule()
    lateinit var navController: TestNavHostController

    @Before
    fun setup() {
        composeTestRule.setContent {
            navController = TestNavHostController(LocalContext.current).apply {
                navigatorProvider.addNavigator(ComposeNavigator())
            }
            AppNavHost(navController = navController)
        }
    }
}
```

### Test Start Destination

```kotlin
@Test
fun appNavHost_verifyStartDestination() {
    composeTestRule
        .onNodeWithContentDescription("Home Screen")
        .assertIsDisplayed()
}
```

### Test Navigation Action

```kotlin
@Test
fun appNavHost_clickProfile_navigatesToProfile() {
    composeTestRule
        .onNodeWithText("View Profile")
        .performClick()

    assertTrue(
        navController.currentBackStackEntry?.destination?.hasRoute<Profile>() ?: false
    )
}
```

### Test Composable in Isolation

```kotlin
@Test
fun profileScreen_displaysUserName() {
    composeTestRule.setContent {
        ProfileContent(
            uiState = ProfileContract.UiState(
                user = User(name = "John"),
                isLoading = false
            ),
            onEvent = {}
        )
    }

    composeTestRule
        .onNodeWithText("John")
        .assertIsDisplayed()
}
```

---

## 12. BEST PRACTICES

### Architecture

1. **Use `@Serializable` routes** for compile-time type safety
2. **Pass lambda callbacks** instead of NavController to composables
3. **Use `SavedStateHandle.toRoute<T>()`** in ViewModels
4. **Organize routes** in `core/navigation/` package
5. **Use nested graphs** for feature-based organization
6. **Single Activity architecture** with multiple Compose destinations
7. **Keep navigation logic in NavHost**, not inside Screen composables

### Data

8. **Pass only IDs** as arguments, never complex objects
9. **Load data from repository** in ViewModel using the passed ID
10. **Use SavedStateHandle** for state preservation across config changes

### Back Stack

11. **Use `popUpTo` with `inclusive = true`** for flow transitions (login -> home)
12. **Use `launchSingleTop = true`** to prevent duplicate destinations
13. **Use `saveState`/`restoreState`** for tab-based navigation
14. **Handle empty back stack** when `popBackStack()` returns false

### Deep Links

15. **Use standard launch mode** for automatic deep link handling
16. **Test deep links** on physical devices
17. **Configure manifest** for implicit deep links

---

## 13. ANTI-PATTERNS

### 1. Passing Complex Objects as Arguments

```kotlin
// BAD
navController.navigate(UserDetailRoute(user = fullUserObject))

// GOOD
navController.navigate(UserDetailRoute(userId = "123"))
```

### 2. Not Using launchSingleTop

```kotlin
// BAD -- creates duplicates
repeat(5) { navController.navigate(Home) }

// GOOD
navController.navigate(Home) { launchSingleTop = true }
```

### 3. Ignoring popUpTo for Flow Transitions

```kotlin
// BAD -- user can press back to return to login
navController.navigate(Dashboard)

// GOOD
navController.navigate(Dashboard) {
    popUpTo(Login) { inclusive = true }
}
```

### 4. Direct NavController Access in Composables

```kotlin
// BAD
@Composable fun MyScreen(navController: NavController) { ... }

// GOOD
@Composable fun MyScreen(onNavigateToDetail: (String) -> Unit) { ... }
```

### 5. String-Based Routes

```kotlin
// BAD
composable("profile/{name}") { ... }

// GOOD
composable<Profile> { ... }
```

### 6. Navigation Logic in ViewModel

```kotlin
// BAD -- ViewModel should not know about NavController
class MyViewModel(private val navController: NavController) : ViewModel()

// GOOD -- ViewModel sends effects, Screen handles navigation
sealed class UiEffect {
    data class NavigateToDetail(val id: String) : UiEffect()
}
```

---

## 14. CHECKLIST

When implementing navigation:

- [ ] All routes defined as `@Serializable` types in `core/navigation/`
- [ ] NavHost set up with type-safe route destinations
- [ ] Lambda callbacks used instead of NavController in composables
- [ ] `SavedStateHandle.toRoute<T>()` used in ViewModels
- [ ] Only IDs passed as navigation arguments
- [ ] `launchSingleTop = true` used where appropriate
- [ ] `popUpTo` used for flow transitions
- [ ] `saveState`/`restoreState` used for tab navigation
- [ ] Nested graphs created for feature flows
- [ ] Deep links configured if needed
- [ ] Navigation tested with TestNavHostController
- [ ] Empty back stack handled properly
- [ ] Navigation graph updated in `CLAUDE.md` feature registry
