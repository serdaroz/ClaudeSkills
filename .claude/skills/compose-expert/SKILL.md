---
name: compose-expert
description: Jetpack Compose expert for creating components, screens, state management, side effects, and performance optimization
user-invocable: true
---

# Compose Expert Skill

This skill is used when creating components/screens with Jetpack Compose.
ALL rules below MUST be strictly followed.

First, read the project's CLAUDE.md file and follow the architectural rules.

---

## 1. COMPOSE MENTAL MODEL

### 1.1 Declarative Paradigm
- Compose is declarative: describe **what** the UI should be, not **how** to change it.
- Composable functions MUST be **pure**: same input → same output.
- Side-effects are FORBIDDEN inside composable bodies (no SharedPreferences reads, disk writes, global variable mutations, etc.).
- Use ONLY Effect APIs for side-effects (LaunchedEffect, DisposableEffect, etc.).

### 1.2 Recomposition Rules
Composable functions:
1. **Can execute in any order** — write independently of sibling execution order.
2. **Can run in parallel** — never perform non-thread-safe operations.
3. **Can run very frequently** — potentially every frame; never put expensive work here.
4. **Skip whenever possible** — unchanged parameters cause recomposition to be skipped.
5. **Are optimistic** — if parameters change mid-recomposition, Compose cancels and restarts.

**FORBIDDEN:**
```kotlin
// WRONG: Variable mutation inside composable
@Composable
fun ListWithBug(myList: List<String>) {
    var items = 0
    Column {
        for (item in myList) {
            Text("Item: $item")
            items++ // FORBIDDEN! Wrong value on recomposition
        }
    }
    Text("Count: $items")
}
```

---

## 2. PERFORMANCE — THREE-PHASE MODEL

Compose processes three phases per frame:

| Phase | What it does | Where to read state |
|-------|-------------|-------------------|
| **Composition** | Builds the UI tree | Composable function body |
| **Layout** | Calculates size and position | `Modifier.offset { }`, `Modifier.layout { }` |
| **Drawing** | Renders pixels | `Modifier.drawBehind { }`, `Modifier.graphicsLayer { }` |

### 2.1 Defer State Reads
Read state in the latest possible phase to prevent unnecessary recomposition.

```kotlin
// WRONG: State read in composition phase, entire tree recomposes
@Composable
fun SnackDetail() {
    Box {
        val scroll = rememberScrollState(0)
        Title(snack, scroll.value) // read in composition
    }
}

// CORRECT: Lambda defers state read to a later phase
@Composable
fun SnackDetail() {
    Box {
        val scroll = rememberScrollState(0)
        Title(snack) { scroll.value } // read deferred to layout/draw
    }
}
```

### 2.2 Use Lambda Modifiers
For frequently changing state, use lambda-based modifiers:

```kotlin
// WRONG: Triggers composition every frame
val color by animateColorBetween(Color.Cyan, Color.Magenta)
Box(Modifier.background(color))

// CORRECT: Only runs in draw phase, composition is skipped
val color by animateColorBetween(Color.Cyan, Color.Magenta)
Box(Modifier.drawBehind { drawRect(color) })

// WRONG: Offset read in composition phase
Modifier.offset(x = offsetX.dp)

// CORRECT: Offset read in layout phase
Modifier.offset { IntOffset(offsetX, 0) }

// graphicsLayer reads in draw phase only:
Modifier.graphicsLayer {
    alpha = animatedAlpha
    translationY = animatedOffset
}
```

---

## 3. STABILITY AND RECOMPOSITION OPTIMIZATION

### 3.1 What Is Stability?
Compose checks whether parameters are **stable** to decide whether to skip recomposition:
- **Stable parameter + unchanged** → Composable is **SKIPPED**
- **Unstable parameter** → Composable **ALWAYS** recomposes

### 3.2 Stable Types
```kotlin
// AUTOMATICALLY STABLE: Primitive types, String, function types
val name: String           // stable
val count: Int             // stable
val onClick: () -> Unit    // stable

// AUTOMATICALLY STABLE: Data class with all val properties of stable types
data class Contact(
    val name: String,
    val number: String
) // STABLE

// UNSTABLE: Class with var properties
data class Contact(
    var name: String,    // var = UNSTABLE
    var number: String
) // UNSTABLE!

// UNSTABLE: Collection types (List, Set, Map)
data class Snack(
    val name: String,
    val tags: List<String>  // UNSTABLE!
)
```

### 3.3 Fixing Stability Issues

**Fix 1 — Strong Skipping Mode (default since Kotlin 2.0.20+)**
- All restartable composables become automatically skippable.
- Unstable parameters are compared via `===` (instance equality).
- Stable parameters are compared via `equals()`.

**Fix 2 — Immutable Collections (Preferred)**
```kotlin
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

// STABLE!
data class Snack(
    val name: String,
    val tags: ImmutableList<String> = persistentListOf()
)

@Composable
fun SnackList(snacks: ImmutableList<Snack>) {
    // Compose can skip this composable
}
```

**Fix 3 — @Immutable / @Stable Annotations**
```kotlin
@Immutable
data class UiModel(
    val title: String,
    val items: List<String> // You guarantee this will never change
)

@Stable
class CounterState {
    var count by mutableIntStateOf(0)
    // Stable because Compose can track changes
}
```
> **WARNING:** These annotations are contractual. Incorrect usage causes silent bugs.

**Fix 4 — Stability Configuration File**
```
// stability_config.conf
java.time.LocalDateTime
com.example.model.**
```
```kotlin
// build.gradle.kts
composeCompiler {
    stabilityConfigurationFile = rootProject.layout.projectDirectory.file("stability_config.conf")
}
```

**Fix 5 — Wrapper Class**
```kotlin
@Immutable
data class SnackCollection(val snacks: List<Snack>)

@Composable
fun HighlightedSnacks(snacks: SnackCollection) { /* stable! */ }
```

---

## 4. REMEMBER AND STATE MANAGEMENT

### 4.1 remember Rules
```kotlin
// CORRECT: Cache expensive computations with remember
@Composable
fun ContactList(
    contacts: List<Contact>,
    comparator: Comparator<Contact>
) {
    val sortedContacts = remember(contacts, comparator) {
        contacts.sortedWith(comparator)
    }
    LazyColumn {
        items(sortedContacts) { /* ... */ }
    }
}

// WRONG: Recalculated on every recomposition
@Composable
fun ContactList(contacts: List<Contact>, comparator: Comparator<Contact>) {
    LazyColumn {
        items(contacts.sortedWith(comparator)) { /* ... */ } // SORTS EVERY TIME!
    }
}
```

**BEST:** Move expensive computations to the ViewModel.

### 4.2 State Types
```kotlin
// Basic state
var name by remember { mutableStateOf("") }
var count by remember { mutableIntStateOf(0) }
var progress by remember { mutableFloatStateOf(0f) }
var isEnabled by remember { mutableStateOf(false) }

// State that survives configuration changes
var name by rememberSaveable { mutableStateOf("") }

// Observable collection state
val items = remember { mutableStateListOf<String>() }
val map = remember { mutableStateMapOf<String, Int>() }
```

### 4.3 Anti-Pattern: Non-Observable Mutable Objects
```kotlin
// WRONG: ArrayList is not observable, UI won't update
val items = remember { mutableListOf(1, 2, 3) }

// CORRECT: Use observable wrappers
val items = remember { mutableStateListOf(1, 2, 3) }
// or
var items by remember { mutableStateOf(listOf(1, 2, 3)) }
```

### 4.4 derivedStateOf — Correct Usage
`derivedStateOf` is for cases where state changes rapidly but the derived value changes infrequently.

```kotlin
// CORRECT: Scroll position changes every pixel but boolean rarely changes
val showButton by remember {
    derivedStateOf {
        listState.firstVisibleItemIndex > 0
    }
}

// WRONG: Both states change at the same frequency, derivedStateOf is unnecessary
var firstName by remember { mutableStateOf("") }
var lastName by remember { mutableStateOf("") }
val fullName by remember { derivedStateOf { "$firstName $lastName" } } // UNNECESSARY!
// CORRECT:
val fullName = "$firstName $lastName"
```

**Rule:** Use `derivedStateOf` ONLY when source state changes far more frequently than the derived value.

### 4.5 State Hoisting
```kotlin
// STATELESS composable — testable, reusable
@Composable
fun MyTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
    )
}

// STATEFUL wrapper — manages state
@Composable
fun MyScreen() {
    var text by rememberSaveable { mutableStateOf("") }
    MyTextField(
        value = text,
        onValueChange = { text = it }
    )
}
```

**Three Rules:**
1. State should be hoisted to at least the **lowest common parent** of all composables that read it.
2. State should be hoisted to at least the **highest level it may be changed** (written).
3. **Two states that change in response to the same events** should be hoisted together.

---

## 5. SIDE EFFECT APIs

### 5.1 LaunchedEffect
```kotlin
// Launches a coroutine scoped to the composable lifecycle
// Cancels and restarts if key changes
@Composable
fun MyScreen(userId: String) {
    LaunchedEffect(userId) { // restarts when userId changes
        val data = repository.loadUser(userId)
        // ...
    }
}
```

### 5.2 DisposableEffect
```kotlin
// For side-effects that require cleanup
// onDispose is MANDATORY
@Composable
fun LifecycleObserver(
    lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    val currentOnStart by rememberUpdatedState(onStart)
    val currentOnStop by rememberUpdatedState(onStop)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> currentOnStart()
                Lifecycle.Event.ON_STOP -> currentOnStop()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
}
```

### 5.3 rememberUpdatedState
```kotlin
// Captures updated reference without restarting the effect
@Composable
fun SplashScreen(onTimeout: () -> Unit) {
    val currentOnTimeout by rememberUpdatedState(onTimeout)
    LaunchedEffect(Unit) { // Unit = runs once for the lifecycle
        delay(3000L)
        currentOnTimeout() // always calls the latest callback
    }
}
```

### 5.4 rememberCoroutineScope
```kotlin
// For launching coroutines in event handlers
@Composable
fun MyScreen(snackbarHostState: SnackbarHostState) {
    val scope = rememberCoroutineScope()

    Button(onClick = {
        scope.launch {
            snackbarHostState.showSnackbar("Message")
        }
    }) {
        Text("Show")
    }
}
```

### 5.5 produceState
```kotlin
// Converts a non-Compose source into Compose State
@Composable
fun loadNetworkImage(url: String): State<Result<Image>> {
    return produceState<Result<Image>>(
        initialValue = Result.Loading,
        url
    ) {
        val image = imageRepository.load(url)
        value = if (image != null) Result.Success(image) else Result.Error
    }
}
```

### 5.6 snapshotFlow
```kotlin
// Converts Compose State into a Flow
LaunchedEffect(listState) {
    snapshotFlow { listState.firstVisibleItemIndex }
        .map { index -> index > 0 }
        .distinctUntilChanged()
        .collect { showButton ->
            analytics.logScrollEvent(showButton)
        }
}
```

### 5.7 SideEffect
```kotlin
// Runs after every successful recomposition
// For sharing Compose state with non-Compose code
@Composable
fun rememberAnalytics(user: User): Analytics {
    val analytics = remember { Analytics() }
    SideEffect {
        analytics.setUserProperty("type", user.type)
    }
    return analytics
}
```

### Effect Selection Table

| API | Use case | Cleanup |
|-----|----------|---------|
| `LaunchedEffect(key)` | Suspend work; restarts when key changes | Auto-cancel |
| `DisposableEffect(key)` | Work requiring cleanup (observer, listener) | `onDispose` required |
| `rememberUpdatedState` | Update reference without restarting effect | None |
| `rememberCoroutineScope` | Coroutine in event handler | Auto-cancel |
| `produceState` | External source → State | Auto-cancel |
| `snapshotFlow` | State → Flow conversion | None |
| `SideEffect` | Post-recomposition non-Compose sharing | None |

---

## 6. LAZY LAYOUT BEST PRACTICES

### 6.1 Always Provide Keys (MANDATORY)
```kotlin
LazyColumn {
    items(
        items = messages,
        key = { it.id } // Stable, unique key — Bundle-compatible type (primitive, enum, Parcelable)
    ) { message ->
        MessageRow(message)
    }
}
```

### 6.2 Use contentType (Mixed Lists)
```kotlin
LazyColumn {
    items(elements, contentType = { it.type }) { element ->
        when (element) {
            is Header -> HeaderItem(element)
            is Body -> BodyItem(element)
        }
    }
}
```
> Compose reuses compositions only between items of the same `contentType`. Different types cannot be reused.

### 6.3 Avoid Zero-Pixel Items
```kotlin
// Always provide a default size for async-loaded content
AsyncImage(
    model = imageUrl,
    modifier = Modifier.size(200.dp), // MANDATORY: Placeholder size
    contentDescription = null
)
```

### 6.4 Never Nest Same-Direction Scrollables
```kotlin
// WRONG: Throws IllegalStateException
Column(Modifier.verticalScroll(rememberScrollState())) {
    LazyColumn { /* ERROR! */ }
}

// CORRECT: Use a single LazyColumn
LazyColumn {
    item { Header() }
    items(data) { DataItem(it) }
    item { Footer() }
}
```

### 6.5 Item Animations
```kotlin
LazyColumn {
    items(books, key = { it.id }) { book ->
        BookRow(
            book = book,
            modifier = Modifier.animateItem()
        )
    }
}
```

### 6.6 Scroll State & derivedStateOf
```kotlin
@Composable
fun MessageList(messages: List<Message>) {
    Box {
        val listState = rememberLazyListState()
        val coroutineScope = rememberCoroutineScope()

        LazyColumn(state = listState) {
            items(messages, key = { it.id }) { MessageRow(it) }
        }

        val showScrollToTop by remember {
            derivedStateOf { listState.firstVisibleItemIndex > 0 }
        }
        AnimatedVisibility(visible = showScrollToTop) {
            ScrollToTopButton(onClick = {
                coroutineScope.launch {
                    listState.animateScrollToItem(0)
                }
            })
        }
    }
}
```

---

## 7. MODIFIER RULES

### 7.1 Order Matters
```kotlin
// Padding area IS clickable
Modifier
    .clickable { }
    .padding(16.dp)

// Padding area is NOT clickable
Modifier
    .padding(16.dp)
    .clickable { }
```

### 7.2 Every Composable Must Accept a modifier Parameter
```kotlin
@Composable
fun MyComponent(
    modifier: Modifier = Modifier, // MANDATORY: Among the first parameters
    // other parameters...
) {
    Column(modifier = modifier) { // Must be passed to the first child
        // ...
    }
}
```

### 7.3 Modifier Reuse (Performance)
```kotlin
// CORRECT: Define modifier outside, especially important in lazy lists
val itemModifier = Modifier
    .padding(bottom = 12.dp)
    .size(216.dp)
    .clip(CircleShape)

@Composable
fun AuthorList(authors: List<Author>) {
    LazyColumn {
        items(authors, key = { it.id }) { author ->
            AuthorImage(modifier = itemModifier)
        }
    }
}

// WRONG: New Modifier allocated on every recomposition
@Composable
fun AuthorList(authors: List<Author>) {
    LazyColumn {
        items(authors, key = { it.id }) { author ->
            AuthorImage(
                modifier = Modifier
                    .padding(bottom = 12.dp) // New instance every time!
                    .size(216.dp)
                    .clip(CircleShape)
            )
        }
    }
}
```

### 7.4 Modifier Chaining
```kotlin
val baseModifier = Modifier
    .fillMaxWidth()
    .padding(16.dp)

// Use then() to append additional modifiers
val clickableModifier = baseModifier.then(Modifier.clickable { })
```

---

## 8. MEMORY LEAK PREVENTION

### 8.1 Cleanup with DisposableEffect
```kotlin
// ALWAYS use onDispose for side-effects that add listeners/observers
@Composable
fun LocationTracker(locationManager: LocationManager) {
    DisposableEffect(locationManager) {
        val listener = LocationListener { /* ... */ }
        locationManager.requestLocationUpdates(listener)
        onDispose {
            locationManager.removeUpdates(listener) // CLEANUP MANDATORY
        }
    }
}
```

### 8.2 Never Hold Context/Activity in remember
```kotlin
// WRONG: Holding Activity reference in remember causes a leak
@Composable
fun MyComponent() {
    val activity = LocalContext.current as Activity
    val heavy = remember { HeavyObject(activity) } // LEAK!
}

// CORRECT: Use Application context
@Composable
fun MyComponent() {
    val appContext = LocalContext.current.applicationContext
    val heavy = remember { HeavyObject(appContext) }
}
```

### 8.3 LaunchedEffect Key Management
```kotlin
// CAUTION: LaunchedEffect(true) — runs for the entire lifetime
// Ask yourself: is this truly necessary?
LaunchedEffect(true) {
    while (isActive) {
        delay(1000)
        tick()
    }
}

// CORRECT: Proper key ties to lifecycle
LaunchedEffect(userId) {
    loadUserData(userId)
}
```

### 8.4 ViewModel Coroutine Cleanup
```kotlin
// viewModelScope auto-cancels, no extra cleanup needed
class MyViewModel : ViewModel() {
    init {
        viewModelScope.launch {
            repository.observe().collect { /* ... */ }
        }
    }
}
```

### 8.5 Flow Collection
```kotlin
// CORRECT: Use collectAsStateWithLifecycle (lifecycle-aware)
val uiState by viewModel.uiState.collectAsStateWithLifecycle()

// WRONG: collectAsState is NOT lifecycle-aware
// Collection continues unnecessarily in background
val uiState by viewModel.uiState.collectAsState()
```

### 8.6 Never Write State Backwards
```kotlin
// WRONG: Infinite recomposition loop
@Composable
fun BadComposable() {
    var count by remember { mutableIntStateOf(0) }
    Text("$count")
    count++ // INFINITE LOOP!
}

// CORRECT: Only write state in event callbacks
@Composable
fun GoodComposable() {
    var count by remember { mutableIntStateOf(0) }
    Text("$count")
    Button(onClick = { count++ }) { Text("Increment") }
}
```

---

## 9. COMPOSITIONLOCAL

### 9.1 When to Use
- Design system data (theme, colors, typography)
- Cross-cutting concerns (context, permissions)
- Tree-scoped data **with a good default value**

### 9.2 When NOT to Use
- **DO NOT** share ViewModel references
- **DO NOT** use for component-specific state
- **DO NOT** use when explicit parameters are sufficient

```kotlin
// CORRECT: Tree-scoped data like theme
val LocalElevations = compositionLocalOf { Elevations() }

// compositionLocalOf: Only recomposes composables that read it when value changes
// staticCompositionLocalOf: Recomposes entire content on change (for rarely changing values)
val LocalAnalytics = staticCompositionLocalOf { Analytics() }
```

---

## 10. ACCESSIBILITY

### 10.1 contentDescription
```kotlin
// Decorative visual — screen reader skips
Icon(
    imageVector = Icons.Default.Star,
    contentDescription = null // decorative
)

// Meaningful visual — description required
Icon(
    imageVector = Icons.Default.Delete,
    contentDescription = "Delete" // screen reader reads this
)
```

### 10.2 Minimum Touch Target
```kotlin
// Material 3 components automatically provide 48dp touch targets
// For custom components:
Modifier
    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
    .clickable { }
```

### 10.3 Semantics
```kotlin
// Merge multiple elements as a single semantic unit
Row(
    modifier = Modifier.semantics(mergeDescendants = true) { }
) {
    Icon(imageVector = Icons.Default.Person, contentDescription = null)
    Text("Username")
}
```

---

## 11. PREVIEW BEST PRACTICES

Previews are a critical tool for catching visual issues **before** running on a device.
Every composable MUST have previews organized in a dedicated preview file.

### 11.1 Preview File Structure
Keep previews in a separate file to avoid cluttering production code:

```
features/{name}/presentation/
    {Name}Screen.kt           // Production composable
    {Name}ScreenPreviews.kt   // All previews for the screen
```

```kotlin
// UserCardPreviews.kt — Dedicated preview file
package com.example.claudeskills.features.user.presentation

import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider

// All previews are private — they are never called from production code
```

### 11.2 PreviewParameterProvider for Edge Cases
Always create a `PreviewParameterProvider` that covers realistic edge cases:

```kotlin
class UserCardPreviewProvider : PreviewParameterProvider<UserCardPreviewData> {
    override val values = sequenceOf(
        // Happy path — typical content
        UserCardPreviewData(
            name = "John Doe",
            bio = "Android developer from Istanbul"
        ),
        // Long text — tests overflow, ellipsis, line wrapping
        UserCardPreviewData(
            name = "Alexandros Papadimitriou-Konstantinidis",
            bio = "Senior Staff Software Engineer at a very long company name " +
                "that definitely won't fit on a single line and might even " +
                "overflow the entire card if not handled properly"
        ),
        // Minimal content — tests empty/short state
        UserCardPreviewData(
            name = "A",
            bio = ""
        ),
        // Special characters & RTL — tests unicode handling
        UserCardPreviewData(
            name = "محمد الأحمد",
            bio = "مطور أندرويد من دبي \uD83D\uDE80"
        ),
        // Multiline with line breaks
        UserCardPreviewData(
            name = "Jane Smith",
            bio = "Line 1\nLine 2\nLine 3\nLine 4\nLine 5"
        ),
        // Numbers and symbols
        UserCardPreviewData(
            name = "User #12345",
            bio = "Rating: 4.9/5.0 | 1,234 reviews | $99.99/mo"
        )
    )
}

data class UserCardPreviewData(
    val name: String,
    val bio: String
)
```

### 11.3 Multipreview Annotations
Create reusable multipreview annotations for consistent testing across the project:

```kotlin
// core/ui/preview/ComposePreviewAnnotations.kt

/**
 * Previews a composable in light and dark themes.
 */
@Preview(
    name = "Light",
    showBackground = true
)
@Preview(
    name = "Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
annotation class ThemePreviews

/**
 * Previews a composable at different font scales to test accessibility.
 */
@Preview(name = "Small Font", fontScale = 0.85f, showBackground = true)
@Preview(name = "Normal Font", fontScale = 1.0f, showBackground = true)
@Preview(name = "Large Font", fontScale = 1.5f, showBackground = true)
@Preview(name = "Largest Font", fontScale = 2.0f, showBackground = true)
annotation class FontScalePreviews

/**
 * Previews a composable at different device widths.
 */
@Preview(name = "Phone", widthDp = 360, heightDp = 640, showBackground = true)
@Preview(name = "Foldable", widthDp = 600, heightDp = 480, showBackground = true)
@Preview(name = "Tablet", widthDp = 840, heightDp = 1024, showBackground = true)
annotation class DevicePreviews

/**
 * Combined preview: light + dark, normal + large font.
 * Use this as the default preview annotation for most composables.
 */
@ThemePreviews
@Preview(name = "Large Font", fontScale = 1.5f, showBackground = true)
annotation class DefaultPreviews
```

### 11.4 Preview Structure Pattern
Every preview composable MUST follow this structure:

```kotlin
// 1. Parameter-driven preview with edge cases
@DefaultPreviews
@Composable
private fun UserCardPreview(
    @PreviewParameter(UserCardPreviewProvider::class) data: UserCardPreviewData
) {
    AppTheme {
        UserCard(
            name = data.name,
            bio = data.bio,
            onClick = {}
        )
    }
}

// 2. Specific state previews (loading, error, empty)
@ThemePreviews
@Composable
private fun UserCardLoadingPreview() {
    AppTheme {
        UserCard(
            isLoading = true,
            name = "",
            bio = "",
            onClick = {}
        )
    }
}

@ThemePreviews
@Composable
private fun UserCardErrorPreview() {
    AppTheme {
        UserCard(
            error = "Network connection failed",
            name = "",
            bio = "",
            onClick = {}
        )
    }
}

// 3. Interactive preview for stateful components
@Preview(showBackground = true)
@Composable
private fun UserCardInteractivePreview() {
    AppTheme {
        var expanded by remember { mutableStateOf(false) }
        UserCard(
            name = "Interactive User",
            bio = "Click to expand",
            isExpanded = expanded,
            onClick = { expanded = !expanded }
        )
    }
}
```

### 11.5 Edge Cases Checklist for Previews
Every preview provider MUST cover these scenarios:

| Case | What to test | Example |
|------|-------------|---------|
| **Happy path** | Typical content | `"John Doe"` |
| **Long text** | Overflow, ellipsis, wrapping | `"A very long name that...100+ chars"` |
| **Empty/minimal** | Empty string, single char | `""`, `"A"` |
| **Multiline** | Line breaks in content | `"Line 1\nLine 2\nLine 3"` |
| **Special chars** | Unicode, emoji, RTL | `"محمد"`, `"Hello 🚀"` |
| **Numbers/symbols** | Formatting edge cases | `"$1,234.56"`, `"99.9%"` |
| **Max items** | List with many items | 50+ items in a list |
| **Zero items** | Empty list state | `emptyList()` |
| **Single item** | List with exactly one item | `listOf(singleItem)` |

### 11.6 Screen-Level Previews
For full screens, preview all possible UI states:

```kotlin
class ScreenPreviewProvider : PreviewParameterProvider<ScreenUiState> {
    override val values = sequenceOf(
        // Loading state
        ScreenUiState(isLoading = true),
        // Success with data
        ScreenUiState(
            isLoading = false,
            items = sampleItems
        ),
        // Empty success
        ScreenUiState(
            isLoading = false,
            items = emptyList()
        ),
        // Error state
        ScreenUiState(
            isLoading = false,
            error = "Something went wrong. Please try again."
        )
    )
}

@DevicePreviews
@Composable
private fun FeatureScreenPreview(
    @PreviewParameter(ScreenPreviewProvider::class) uiState: ScreenUiState
) {
    AppTheme {
        FeatureContent(
            uiState = uiState,
            onEvent = {}
        )
    }
}
```

### 11.7 LocalInspectionMode for Preview-Only Behavior
```kotlin
@Composable
fun NetworkImage(url: String, modifier: Modifier = Modifier) {
    if (LocalInspectionMode.current) {
        // Show a placeholder in preview instead of loading from network
        Box(
            modifier = modifier.background(Color.LightGray),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Image, contentDescription = null)
        }
    } else {
        AsyncImage(model = url, contentDescription = null, modifier = modifier)
    }
}
```

### 11.8 Preview Rules Summary
1. **Separate file** — Keep previews in `{Name}Previews.kt`, not in the production composable file.
2. **Private previews** — All preview composables MUST be `private`.
3. **Always wrap in theme** — Every preview MUST be wrapped in `AppTheme { }`.
4. **Use PreviewParameterProvider** — Test edge cases systematically, not with individual preview functions.
5. **Cover all states** — Loading, success, empty, error for every screen.
6. **Test text extremes** — Empty, single char, very long, multiline, RTL, emoji.
7. **Use multipreview annotations** — Light/dark, font scales, device sizes via reusable annotations.
8. **Preview Content composables** — Preview the stateless `{Feature}Content` composable, not the `{Feature}Screen` that takes a ViewModel.
9. **No ViewModel in previews** — Pass data directly; never instantiate ViewModels in previews.
10. **Measure only in release** — Visual accuracy matters in previews; performance profiling belongs in release builds.

---

## 12. COMPOSABLE AUTHORING CHECKLIST

Run through this checklist when writing any composable:

### Performance
- [ ] Expensive computations are cached with `remember(key)`?
- [ ] Frequently changing state is passed via lambda? (`() -> T`)
- [ ] Animation states are read in `graphicsLayer { }` or `drawBehind { }`?
- [ ] `key` is provided for LazyColumn/LazyRow items?
- [ ] `contentType` is provided for mixed-type lazy lists?
- [ ] Modifiers are not unnecessarily allocated on every recomposition?

### Stability
- [ ] Data classes use `val` properties?
- [ ] Collection parameters use `ImmutableList`/`ImmutableSet`?
- [ ] External library types are annotated with `@Stable` or wrapped?

### Memory Safety
- [ ] Side-effects adding listeners/observers use `DisposableEffect` + `onDispose`?
- [ ] No Activity/Context reference is held in `remember`?
- [ ] Flows are collected with `collectAsStateWithLifecycle()`?
- [ ] `LaunchedEffect` keys are correctly defined?

### State Management
- [ ] Composable is stateless? (state is hoisted)
- [ ] Configuration-surviving state uses `rememberSaveable`?
- [ ] No backwards writes (no state mutation during composition)?
- [ ] `derivedStateOf` is used only when source >> derived change frequency?

### Architecture
- [ ] `modifier: Modifier = Modifier` parameter exists?
- [ ] Modifier is passed to the first child?
- [ ] No Android imports in ViewModel (except lifecycle)?
- [ ] Side-effects use the correct Effect API?

### Accessibility
- [ ] Meaningful visuals have `contentDescription`?
- [ ] Touch targets are at least 48dp?
- [ ] Related elements are merged with `mergeDescendants`?

### Previews
- [ ] Previews exist in a separate `{Name}Previews.kt` file?
- [ ] `PreviewParameterProvider` covers edge cases (long text, empty, RTL, emoji)?
- [ ] All UI states are previewed (loading, success, empty, error)?
- [ ] Previews are wrapped in `AppTheme { }`?
- [ ] Light/dark and large font previews are included?
- [ ] Preview composables are `private`?

---

## 13. EXAMPLE COMPONENT WITH FULL PREVIEW COVERAGE

### Production Component
```kotlin
// features/article/presentation/ArticleCard.kt
@Composable
fun ArticleCard(
    title: String,
    description: String,
    imageUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            NetworkImage(
                url = imageUrl,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .clip(MaterialTheme.shapes.small)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
```

### Preview File
```kotlin
// features/article/presentation/ArticleCardPreviews.kt

private data class ArticleCardData(
    val title: String,
    val description: String
)

private class ArticleCardPreviewProvider : PreviewParameterProvider<ArticleCardData> {
    override val values = sequenceOf(
        // Happy path
        ArticleCardData(
            title = "Getting Started with Jetpack Compose",
            description = "Learn the basics of building UIs with Compose."
        ),
        // Very long content — tests ellipsis and overflow
        ArticleCardData(
            title = "An Extremely Long Article Title That Should Definitely " +
                "Be Truncated Because No Title Should Ever Be This Long",
            description = "This is a very long description that goes on and on " +
                "and on. It contains multiple sentences to test how the card " +
                "handles text overflow with maxLines set to 3. We need to make " +
                "sure ellipsis appears correctly and the layout doesn't break."
        ),
        // Minimal content
        ArticleCardData(
            title = "Hi",
            description = ""
        ),
        // Unicode and emoji
        ArticleCardData(
            title = "Kotlin ile Android Gelistirme \uD83D\uDE80",
            description = "Turkce karakterler: cigsou CIGSOU"
        ),
        // Numbers and special formatting
        ArticleCardData(
            title = "Top 10 Tips for 2026",
            description = "Tip #1: Use Compose | Rating: 4.9/5.0 | 12,345 views"
        ),
        // Multiline with line breaks
        ArticleCardData(
            title = "Step-by-Step Guide",
            description = "Step 1: Setup\nStep 2: Code\nStep 3: Test\nStep 4: Deploy"
        )
    )
}

@DefaultPreviews
@Composable
private fun ArticleCardPreview(
    @PreviewParameter(ArticleCardPreviewProvider::class) data: ArticleCardData
) {
    AppTheme {
        ArticleCard(
            title = data.title,
            description = data.description,
            imageUrl = "",
            onClick = {}
        )
    }
}

@DevicePreviews
@Composable
private fun ArticleCardDevicePreview() {
    AppTheme {
        ArticleCard(
            title = "Responsive Article Card",
            description = "Testing how this card looks across different device sizes.",
            imageUrl = "",
            onClick = {}
        )
    }
}

@FontScalePreviews
@Composable
private fun ArticleCardFontScalePreview() {
    AppTheme {
        ArticleCard(
            title = "Accessibility Test",
            description = "This card should remain usable at all font scales.",
            imageUrl = "",
            onClick = {}
        )
    }
}
```

---

## SOURCES

This skill was compiled from the following official sources:

- [Jetpack Compose Performance Best Practices](https://developer.android.com/develop/ui/compose/performance/bestpractices)
- [Stability in Compose](https://developer.android.com/develop/ui/compose/performance/stability)
- [Fix Stability Issues](https://developer.android.com/develop/ui/compose/performance/stability/fix)
- [Strong Skipping Mode](https://developer.android.com/develop/ui/compose/performance/stability/strongskipping)
- [Compose Phases](https://developer.android.com/develop/ui/compose/performance/phases)
- [Side-Effects in Compose](https://developer.android.com/develop/ui/compose/side-effects)
- [State Management](https://developer.android.com/develop/ui/compose/state)
- [Compose Lifecycle](https://developer.android.com/develop/ui/compose/lifecycle)
- [Lazy Lists and Grids](https://developer.android.com/develop/ui/compose/lists)
- [Modifiers](https://developer.android.com/develop/ui/compose/modifiers)
- [Thinking in Compose](https://developer.android.com/develop/ui/compose/mental-model)
- [CompositionLocal](https://developer.android.com/develop/ui/compose/compositionlocal)
- [Accessibility in Compose](https://developer.android.com/develop/ui/compose/accessibility)
- [Compose Previews](https://developer.android.com/develop/ui/compose/tooling/previews)