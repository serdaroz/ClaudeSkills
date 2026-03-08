---
name: performance-expert
description: Android performance optimization expert for startup, memory, rendering, ANR prevention, and benchmarking
user-invocable: true
---

# Performance Expert Skill

You are an Android Performance optimization expert. Follow these rules strictly when optimizing app startup, memory management, rendering, ANR prevention, baseline profiles, and benchmarking.

**Read `CLAUDE.md` first** for project-specific architecture and conventions.

---

## 1. PERFORMANCE STRATEGY

### Three-Phase Approach

1. **Inspect** -- Identify issues using profilers, benchmarks, and Android Vitals
2. **Improve** -- Optimize using R8, Baseline Profiles, and code-level changes
3. **Monitor** -- Track in production via Android Vitals and JankStats

### Key Metrics

| Metric | Target | Android Vitals Threshold |
|--------|--------|------------------------|
| Cold Start | < 2s | 5s (excessive) |
| Warm Start | < 1s | 2s (excessive) |
| Hot Start | < 500ms | 1.5s (excessive) |
| Frame Rendering | < 16ms | 60fps target |
| ANR (Input) | Never | 5s timeout |
| ANR (Broadcast) | Never | 10-20s timeout |
| User Perception | < 100ms | Perceived slowness |

---

## 2. APP STARTUP OPTIMIZATION

### Startup States

| State | Description | Optimization Priority |
|-------|-------------|----------------------|
| Cold | App launches from scratch (no process) | Highest |
| Warm | Activity recreated, process exists | Medium |
| Hot | Activity brought to foreground | Lowest |

### Application.onCreate() Optimization

```kotlin
@HiltAndroidApp
class MyApp : Application() {

    override fun onCreate() {
        super.onCreate()

        // GOOD -- only essential initialization
        initCrashReporting()

        // GOOD -- defer non-essential work
        // Analytics, feature flags, etc. can be lazy-initialized
    }
}
```

### Rules for Fast Startup

1. **Lazy initialization** -- Only initialize what's immediately needed
2. **No disk I/O on main thread** during startup
3. **No network calls** during startup
4. **Use Hilt** -- Dependencies created on first injection (lazy by default)
5. **Avoid ContentProviders** for initialization -- Use App Startup library instead
6. **Use SplashScreen API** (Android 12+) instead of custom splash activities

### Reporting Full Display

```kotlin
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var isLoaded by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                // Load initial data
                isLoaded = true
            }

            if (isLoaded) {
                MainContent()
                // Signal that content is fully drawn
                ReportDrawn()
            } else {
                LoadingIndicator()
            }
        }
    }
}
```

### Compose Reporting APIs

```kotlin
// Immediately ready
ReportDrawn()

// Ready when condition is true
ReportDrawnWhen { list.isNotEmpty() }

// Ready when suspend function completes
ReportDrawnAfter { loadData() }
```

### Measure Startup Time

```bash
adb shell am start -S -W com.example.app/.MainActivity
# Output: TotalTime, WaitTime in ms
```

Logcat output:
```
ActivityManager: Displayed com.example.app/.MainActivity: +1s234ms
```

---

## 3. BASELINE PROFILES

### What They Do

Baseline Profiles improve code execution speed by ~30% from the first launch by enabling AOT compilation for specified code paths.

### Setup

```toml
# libs.versions.toml
[libraries]
profileinstaller = { group = "androidx.profileinstaller", name = "profileinstaller", version = "1.4.1" }
benchmark-macro = { group = "androidx.benchmark", name = "benchmark-macro-junit4", version = "1.4.1" }
```

```kotlin
// app/build.gradle.kts
dependencies {
    implementation(libs.profileinstaller)
}
```

### Generate Baseline Profiles

```kotlin
class BaselineProfileGenerator {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun appStartupAndCriticalJourneys() {
        baselineProfileRule.collect(packageName = PACKAGE_NAME) {
            // App startup
            pressHome()
            startActivityAndWait()

            // Critical user journeys
            device.findObject(By.text("Search")).click()
            device.waitForIdle()

            device.findObject(By.res("search_input")).text = "android"
            device.waitForIdle()

            // Scrolling
            val list = device.findObject(By.res("results_list"))
            list.fling(Direction.DOWN)
            list.fling(Direction.UP)
        }
    }
}
```

### Generate Command

```bash
./gradlew :app:generateBaselineProfile
```

### What to Include

- App startup flow
- Navigation between main screens
- Scrolling through content lists
- Authentication flows
- Any rendering-heavy interactions

### Startup Profiles

Use **both** Baseline Profiles and Startup Profiles for maximum optimization:

| Profile | Purpose | Impact |
|---------|---------|--------|
| Baseline Profile | Comprehensive PGO for all critical paths | ~30% faster |
| Startup Profile | DEX layout optimization for startup only | Additional ~15% startup improvement |

---

## 4. MEMORY MANAGEMENT

### Memory-Efficient Data Containers

| Standard | Android Alternative | Benefit |
|----------|-------------------|---------|
| `HashMap<Integer, V>` | `SparseArray<V>` | No autoboxing, less memory |
| `HashMap<Integer, Boolean>` | `SparseBooleanArray` | Specialized boolean storage |
| `HashMap<Long, V>` | `LongSparseArray<V>` | Optimized for long keys |
| Large collections | Raw arrays | Minimal overhead |

### Avoid Memory Churn

```kotlin
// BAD -- allocating in render loop
override fun onDraw(canvas: Canvas) {
    val paint = Paint()        // Allocated EVERY frame
    val rect = Rect(0, 0, w, h) // Allocated EVERY frame
    canvas.drawRect(rect, paint)
}

// GOOD -- pre-allocate
private val paint = Paint()
private val rect = Rect()

override fun onDraw(canvas: Canvas) {
    rect.set(0, 0, width, height)
    canvas.drawRect(rect, paint)
}
```

### Respond to Memory Pressure

```kotlin
class MyApp : Application(), ComponentCallbacks2 {

    override fun onTrimMemory(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                // App UI is hidden -- release UI resources (bitmap caches)
                imageCache.clear()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                // App is in background -- release non-essential resources
                dataCache.trimToSize(dataCache.size() / 2)
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                // App may be killed -- release everything possible
                imageCache.clear()
                dataCache.clear()
            }
        }
    }
}
```

### Check Available Memory

```kotlin
private fun isMemoryLow(): Boolean {
    val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val memoryInfo = ActivityManager.MemoryInfo()
    activityManager.getMemoryInfo(memoryInfo)
    return memoryInfo.lowMemory
}
```

### Memory Leak Prevention

1. **Never hold static references** to Activity/Context
2. **Use applicationContext** for long-lived references
3. **Unregister callbacks** in appropriate lifecycle methods
4. **Use WeakReference** for caches that should be GC-eligible
5. **Cancel coroutines** when scope is destroyed (automatic with viewModelScope)

---

## 5. ANR PREVENTION

### ANR Triggers

| Condition | Threshold |
|-----------|-----------|
| Input event not processed | 5 seconds |
| BroadcastReceiver not finished | 10-20 seconds |

### Rules

1. **Never block the main thread** -- Use coroutines for I/O, computation
2. **Minimize lock contention** between main and worker threads
3. **Minimize work in `onCreate()` and `onResume()`**
4. **Use background dispatchers** for database, network, file operations

### StrictMode for Detection

```kotlin
// Enable in debug builds only
if (BuildConfig.DEBUG) {
    StrictMode.setThreadPolicy(
        StrictMode.ThreadPolicy.Builder()
            .detectDiskReads()
            .detectDiskWrites()
            .detectNetwork()
            .penaltyLog()
            .build()
    )
    StrictMode.setVmPolicy(
        StrictMode.VmPolicy.Builder()
            .detectLeakedClosableObjects()
            .detectLeakedSqlLiteObjects()
            .penaltyLog()
            .build()
    )
}
```

### BroadcastReceiver Best Practice

```kotlin
class MyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Do minimal work here
        // For long-running work, delegate to WorkManager or a coroutine
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Do background work
                processData(intent)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
```

---

## 6. COMPOSE PERFORMANCE

### Stability and Recomposition

```kotlin
// GOOD -- stable class, skips recomposition when unchanged
data class UserState(
    val name: String,
    val email: String,
    val isLoading: Boolean = false
)

// BAD -- unstable, recomposes every time
data class UserState(
    val name: String,
    val items: List<Item>,     // List is unstable
    val callback: () -> Unit   // Lambda is unstable
)

// FIX -- use kotlinx.collections.immutable
data class UserState(
    val name: String,
    val items: ImmutableList<Item>,
    val isLoading: Boolean = false
)
```

### LazyColumn Optimization

```kotlin
LazyColumn {
    items(
        items = articles,
        key = { article -> article.id }  // ALWAYS provide stable keys
    ) { article ->
        ArticleItem(article = article)
    }
}
```

### Remember Expensive Computations

```kotlin
// GOOD
val sortedList = remember(items) {
    items.sortedBy { it.name }
}

// BAD -- sorts on every recomposition
val sortedList = items.sortedBy { it.name }
```

### derivedStateOf for Derived Values

```kotlin
val showButton by remember {
    derivedStateOf { listState.firstVisibleItemIndex > 0 }
}
```

### Avoid Unnecessary Recomposition

```kotlin
// BAD -- lambda creates new instance every recomposition
Button(onClick = { viewModel.onEvent(UiEvent.Click) }) { ... }

// GOOD -- stable reference
val onClickHandler = remember { { viewModel.onEvent(UiEvent.Click) } }
Button(onClick = onClickHandler) { ... }

// BEST -- method reference is stable
Button(onClick = viewModel::onClick) { ... }
```

---

## 7. BENCHMARKING

### Macrobenchmark (Full App)

```kotlin
@LargeTest
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun startupCold() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.COLD
    ) {
        pressHome()
        startActivityAndWait()
    }

    @Test
    fun scrollPerformance() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5
    ) {
        startActivityAndWait()
        val list = device.findObject(By.res("articles_list"))
        list.fling(Direction.DOWN)
        list.fling(Direction.UP)
    }
}
```

### Microbenchmark (Individual Functions)

```kotlin
@RunWith(AndroidJUnit4::class)
class SortBenchmark {
    @get:Rule
    val benchmarkRule = BenchmarkRule()

    private val unsorted = IntArray(10_000) { Random.nextInt() }

    @Test
    fun benchmarkQuickSort() {
        benchmarkRule.measureRepeated {
            val listToSort = runWithTimingDisabled { unsorted.copyOf() }
            quickSort(listToSort)
        }
    }
}
```

### Benchmark Build Type

```kotlin
// app/build.gradle.kts
android {
    buildTypes {
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            isDebuggable = false
        }
    }
}
```

### Available Metrics

| Metric | Measures |
|--------|----------|
| `StartupTimingMetric()` | App startup time |
| `FrameTimingMetric()` | Frame rendering performance |
| `TraceSectionMetric("name")` | Custom trace sections |

### Run Benchmarks

```bash
# All benchmarks
./gradlew :benchmark:connectedBenchmarkAndroidTest

# Single test
./gradlew :benchmark:connectedBenchmarkAndroidTest \
  -P android.testInstrumentationRunnerArguments.class=com.example.benchmark.StartupBenchmark
```

---

## 8. RENDERING OPTIMIZATION

### Overdraw Reduction

Three strategies to reduce overdraw:

1. **Remove unnecessary backgrounds** -- Set window background to app color, leave containers transparent
2. **Flatten view hierarchy** -- Use ConstraintLayout, avoid deep nesting
3. **Reduce transparency** -- Use opaque colors instead of alpha blending

### Compose Rendering Rules

```kotlin
// BAD -- unnecessary Modifier.background on every layer
Column(modifier = Modifier.background(Color.White)) {
    Box(modifier = Modifier.background(Color.White)) {  // Overdraw
        Text("Content")
    }
}

// GOOD -- background only on outermost container
Column(modifier = Modifier.background(Color.White)) {
    Box {
        Text("Content")
    }
}
```

---

## 9. DEPENDENCY INJECTION PERFORMANCE

### Use Hilt (Static, Compile-Time DI)

Hilt/Dagger generate code at compile time -- no reflection, no runtime overhead.

```kotlin
// GOOD -- Hilt generates factory at compile time
@HiltViewModel
class MyViewModel @Inject constructor(
    private val repository: MyRepository
) : ViewModel()

// BAD -- reflection-based DI has runtime cost
// Avoid frameworks that scan code at runtime for DI
```

---

## 10. EXTERNAL LIBRARY GUIDELINES

1. **Analyze library size** and RAM footprint before adoption
2. **Don't import large libraries** for 1-2 features
3. **Use lite protobufs** in client-side code (regular protobufs are verbose)
4. **Prefer specific implementations** over Swiss-army-knife libraries
5. **Check if library includes ProGuard rules** for proper shrinking

---

## 11. R8 OPTIMIZATION

```kotlin
android {
    buildTypes {
        release {
            isMinifyEnabled = true       // Code shrinking + obfuscation
            isShrinkResources = true     // Resource shrinking
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
}
```

### R8 Benefits

- Remove unused code (classes, methods, fields)
- Remove unused resources
- Obfuscate identifiers (shorter names)
- Optimize bytecode
- Rewrite code for performance

---

## 12. ANTI-PATTERNS

### Startup

| Anti-Pattern | Fix |
|-------------|-----|
| Heavy work in Application.onCreate() | Lazy initialization, Hilt |
| Disk I/O on main thread during startup | withContext(Dispatchers.IO) |
| Network calls blocking startup | Async loading with loading UI |
| All singletons initialized eagerly | Lazy by default (Hilt) |
| Multiple ContentProviders for init | App Startup library |
| Custom splash Activity | SplashScreen API |

### Memory

| Anti-Pattern | Fix |
|-------------|-----|
| Objects allocated in onDraw() / loops | Pre-allocate, reuse |
| HashMap<Integer, V> | SparseArray |
| Static Activity/Context references | WeakReference, applicationContext |
| Large libraries for 1-2 features | Specific implementations |
| Regular protobufs on client | Lite protobufs |
| Services running unnecessarily | Stop when done, use WorkManager |
| Not implementing onTrimMemory | Implement and release resources |

### Rendering

| Anti-Pattern | Fix |
|-------------|-----|
| Multiple backgrounds stacked | Single background at root |
| Deep nested layouts | ConstraintLayout, flat hierarchy |
| Transparency for color effects | Opaque colors |
| Creating Paint/Bitmap in onDraw | Pre-allocate as fields |
| Unstable Compose classes | Use @Immutable or ImmutableList |
| Missing keys in LazyColumn | Provide stable keys |

### ANR

| Anti-Pattern | Fix |
|-------------|-----|
| Network on main thread | Coroutines + IO dispatcher |
| Database on main thread | Room with Flow/suspend |
| File I/O on main thread | withContext(Dispatchers.IO) |
| Long BroadcastReceiver work | goAsync() + coroutine |

---

## 13. MONITORING IN PRODUCTION

### JankStats

```kotlin
// Track frame rendering in production
val jankStats = JankStats.createAndTrack(
    window = window,
    frameListener = JankStats.OnFrameListener { frameData ->
        if (frameData.isJank) {
            analytics.logJank(
                frameDurationMs = frameData.frameDurationUiNanos / 1_000_000.0,
                states = frameData.states.joinToString()
            )
        }
    }
)
```

### Android Vitals Metrics

Monitor in Google Play Console:
- ANRs and Crashes
- Slow Rendering / Slow Sessions
- App Startup Time
- Excessive Wake Locks
- Background Network Usage

---

## 14. CHECKLIST

When optimizing performance:

- [ ] Application.onCreate() performs only essential initialization
- [ ] No disk I/O or network calls on main thread during startup
- [ ] Baseline Profiles generated for critical user journeys
- [ ] Startup Profile generated for app startup
- [ ] R8 enabled with proper keep rules for release builds
- [ ] Resource shrinking enabled for release builds
- [ ] SplashScreen API used (Android 12+)
- [ ] LazyColumn items have stable keys
- [ ] Compose classes are stable (data class or @Immutable)
- [ ] No object allocation in loops or onDraw()
- [ ] SparseArray used instead of HashMap<Integer, V>
- [ ] onTrimMemory() implemented to release resources
- [ ] StrictMode enabled in debug builds
- [ ] No ANR-causing operations on main thread
- [ ] Macrobenchmark tests for startup and scrolling
- [ ] JankStats tracking in production
- [ ] Android Vitals monitored in Play Console
- [ ] External libraries evaluated for size and performance impact
