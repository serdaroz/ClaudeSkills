---
name: security-expert
description: Android security expert for encrypted storage, keystore, network security, biometric auth, and API key management
user-invocable: true
---

# Security Expert Skill

You are an Android Security expert. Follow these rules strictly when implementing data storage, network security, cryptography, biometric authentication, and secure communication patterns.

**Read `CLAUDE.md` first** for project-specific architecture and conventions.

---

## 1. DATA STORAGE SECURITY

### Storage Decision Table

| Data Type | Storage | Protection |
|-----------|---------|------------|
| User credentials / tokens | EncryptedSharedPreferences | AES-256 encryption |
| Sensitive user data | EncryptedFile or encrypted Room DB | AES-256 encryption |
| Non-sensitive preferences | SharedPreferences (MODE_PRIVATE) | App sandbox |
| Cache / temp files | Internal cache dir | App sandbox, auto-cleanup |
| Large files | Internal files dir | App sandbox |
| Shared media | MediaStore API | Scoped storage |

### Rule: Never Use External Storage for Sensitive Data

External storage has no built-in security protection. Any app with `READ_EXTERNAL_STORAGE` permission can access it.

### SharedPreferences -- Always MODE_PRIVATE

```kotlin
// GOOD
context.getSharedPreferences("prefs", Context.MODE_PRIVATE)

// BAD -- allows other apps to read
context.getSharedPreferences("prefs", Context.MODE_WORLD_READABLE)
context.getSharedPreferences("prefs", Context.MODE_WORLD_WRITEABLE)
```

### EncryptedSharedPreferences

```kotlin
// Dependencies
// implementation("androidx.security:security-crypto:1.1.0-alpha06")

class SecurePreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val encryptedPrefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "secure_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun saveToken(token: String) {
        encryptedPrefs.edit().putString("auth_token", token).apply()
    }

    fun getToken(): String? {
        return encryptedPrefs.getString("auth_token", null)
    }

    fun clearAll() {
        encryptedPrefs.edit().clear().apply()
    }
}
```

### Encryption Schemes

| Component | Scheme | Algorithm |
|-----------|--------|-----------|
| Key encryption | `AES256_SIV` | Deterministic AEAD, encrypts preference key names |
| Value encryption | `AES256_GCM` | Authenticated AEAD, encrypts preference values |
| Master key | `AES256_GCM` | Stored in Android Keystore |

### Internal Storage (Private Files)

```kotlin
// Write private file
val file = File(context.filesDir, "sensitive_data.txt")
file.bufferedWriter().use { writer ->
    writer.write(sensitiveContent)
}

// Read private file
val contents = File(context.filesDir, "sensitive_data.txt")
    .bufferedReader()
    .useLines { lines -> lines.joinToString("\n") }
```

---

## 2. ANDROID KEYSTORE

### Key Features

- Key material never enters the application process
- Cryptographic operations occur outside the app's process
- Can be bound to hardware security (TEE/StrongBox)
- Supports key use authorization (biometric, device credential)

### Generate EC Key Pair

```kotlin
class KeyStoreManager @Inject constructor() {

    fun generateKeyPair(alias: String) {
        val keyPairGenerator = KeyPairGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_EC,
            "AndroidKeyStore"
        )

        val parameterSpec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
        ).apply {
            setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
            // Optional: Require StrongBox hardware backing
            // setIsStrongBoxBacked(true)
        }.build()

        keyPairGenerator.initialize(parameterSpec)
        keyPairGenerator.generateKeyPair()
    }
}
```

### Generate AES Key for Encryption

```kotlin
fun generateAesKey(alias: String) {
    val keyGenerator = KeyGenerator.getInstance(
        KeyProperties.KEY_ALGORITHM_AES,
        "AndroidKeyStore"
    )

    keyGenerator.init(
        KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).apply {
            setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            setKeySize(256)
        }.build()
    )

    keyGenerator.generateKey()
}
```

### Sign and Verify Data

```kotlin
fun signData(alias: String, data: ByteArray): ByteArray {
    val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val entry = keyStore.getEntry(alias, null) as KeyStore.PrivateKeyEntry

    return Signature.getInstance("SHA256withECDSA").run {
        initSign(entry.privateKey)
        update(data)
        sign()
    }
}

fun verifyData(alias: String, data: ByteArray, signature: ByteArray): Boolean {
    val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val entry = keyStore.getEntry(alias, null) as KeyStore.PrivateKeyEntry

    return Signature.getInstance("SHA256withECDSA").run {
        initVerify(entry.certificate)
        update(data)
        verify(signature)
    }
}
```

### StrongBox (Android 9+)

```kotlin
fun generateStrongBoxKey(alias: String) {
    val hasStrongBox = context.packageManager
        .hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)

    val specBuilder = KeyGenParameterSpec.Builder(
        alias,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    ).apply {
        setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        if (hasStrongBox) {
            setIsStrongBoxBacked(true)
        }
    }

    try {
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        )
        keyGenerator.init(specBuilder.build())
        keyGenerator.generateKey()
    } catch (e: StrongBoxUnavailableException) {
        // Fallback: generate without StrongBox
        specBuilder.setIsStrongBoxBacked(false)
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        )
        keyGenerator.init(specBuilder.build())
        keyGenerator.generateKey()
    }
}
```

### KeyChain vs Keystore

| Feature | KeyChain | Android Keystore |
|---------|----------|-----------------|
| Scope | System-wide | App-specific |
| Access | Multiple apps (user consent) | Single app only |
| UI | System credential dialog | No UI needed |
| Use case | Shared certificates | App-private keys |

---

## 3. NETWORK SECURITY CONFIGURATION

### Setup

```xml
<!-- AndroidManifest.xml -->
<application
    android:networkSecurityConfig="@xml/network_security_config"
    ... >
</application>
```

### Production Configuration

```xml
<!-- res/xml/network_security_config.xml -->
<?xml version="1.0" encoding="utf-8"?>
<network-security-config>
    <!-- Disable cleartext traffic globally -->
    <base-config cleartextTrafficPermitted="false">
        <trust-anchors>
            <certificates src="system" />
        </trust-anchors>
    </base-config>
</network-security-config>
```

### Certificate Pinning

```xml
<?xml version="1.0" encoding="utf-8"?>
<network-security-config>
    <domain-config>
        <domain includeSubdomains="true">api.example.com</domain>
        <pin-set expiration="2026-01-01">
            <!-- Primary pin -->
            <pin digest="SHA-256">7HIpactkIAq2Y49orFOOQKurWxmmSFZhBCoQYcRhJ3Y=</pin>
            <!-- Backup pin (ALWAYS include a backup) -->
            <pin digest="SHA-256">fwza0LRMXouZHRC8Ei+4PyuldPDcf3UKgO/04cDM1oE=</pin>
        </pin-set>
    </domain-config>
</network-security-config>
```

### Certificate Pinning Rules

1. **Always include a backup pin** to prevent connectivity issues on key rotation
2. **Set an expiration date** to prevent issues in apps that don't get updated
3. **Pin the intermediate CA** rather than the leaf certificate when possible

### Debug-Only Overrides

```xml
<?xml version="1.0" encoding="utf-8"?>
<network-security-config>
    <base-config cleartextTrafficPermitted="false">
        <trust-anchors>
            <certificates src="system" />
        </trust-anchors>
    </base-config>

    <!-- Only active when android:debuggable="true" -->
    <debug-overrides>
        <trust-anchors>
            <certificates src="user" />
        </trust-anchors>
    </debug-overrides>
</network-security-config>
```

### OkHttp Certificate Pinning (Additional Layer)

```kotlin
val certificatePinner = CertificatePinner.Builder()
    .add("api.example.com", "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
    .add("api.example.com", "sha256/BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=")
    .build()

val client = OkHttpClient.Builder()
    .certificatePinner(certificatePinner)
    .build()
```

---

## 4. BIOMETRIC AUTHENTICATION

### Dependencies

```toml
# libs.versions.toml
[libraries]
biometric = { group = "androidx.biometric", name = "biometric", version = "1.1.0" }
```

### Check Biometric Availability

```kotlin
class BiometricHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun canAuthenticate(): Boolean {
        val biometricManager = BiometricManager.from(context)
        return when (biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG
        )) {
            BiometricManager.BIOMETRIC_SUCCESS -> true
            else -> false
        }
    }

    fun getBiometricStatus(): BiometricStatus {
        val biometricManager = BiometricManager.from(context)
        return when (biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricStatus.Available
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricStatus.NoHardware
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricStatus.Unavailable
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricStatus.NotEnrolled
            else -> BiometricStatus.Unknown
        }
    }
}

sealed class BiometricStatus {
    data object Available : BiometricStatus()
    data object NoHardware : BiometricStatus()
    data object Unavailable : BiometricStatus()
    data object NotEnrolled : BiometricStatus()
    data object Unknown : BiometricStatus()
}
```

### Show Biometric Prompt

```kotlin
fun showBiometricPrompt(
    activity: FragmentActivity,
    onSuccess: (BiometricPrompt.AuthenticationResult) -> Unit,
    onError: (Int, CharSequence) -> Unit,
    onFailed: () -> Unit
) {
    val executor = ContextCompat.getMainExecutor(activity)

    val biometricPrompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess(result)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onError(errorCode, errString)
            }

            override fun onAuthenticationFailed() {
                onFailed()
            }
        }
    )

    val promptInfo = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Biometric Authentication")
        .setSubtitle("Verify your identity")
        .setNegativeButtonText("Use password")
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        .build()

    biometricPrompt.authenticate(promptInfo)
}
```

### Biometric + CryptoObject (High-Security Operations)

```kotlin
class BiometricCryptoManager @Inject constructor() {

    companion object {
        private const val KEY_ALIAS = "biometric_key"
    }

    fun generateBiometricKey() {
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )

        keyGenerator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).apply {
                setBlockModes(KeyProperties.BLOCK_MODE_CBC)
                setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_PKCS7)
                setUserAuthenticationRequired(true)
                setInvalidatedByBiometricEnrollment(true)
            }.build()
        )

        keyGenerator.generateKey()
    }

    fun getCipher(): Cipher {
        val cipher = Cipher.getInstance(
            "${KeyProperties.KEY_ALGORITHM_AES}/${KeyProperties.BLOCK_MODE_CBC}/${KeyProperties.ENCRYPTION_PADDING_PKCS7}"
        )

        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val secretKey = keyStore.getKey(KEY_ALIAS, null) as SecretKey
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)

        return cipher
    }

    fun authenticateWithCrypto(
        activity: FragmentActivity,
        cipher: Cipher,
        onSuccess: (Cipher) -> Unit
    ) {
        val biometricPrompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    result.cryptoObject?.cipher?.let { authenticatedCipher ->
                        onSuccess(authenticatedCipher)
                    }
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Authenticate")
            .setSubtitle("Use biometric to encrypt data")
            .setNegativeButtonText("Cancel")
            .build()

        biometricPrompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    }
}
```

---

## 5. API KEY MANAGEMENT

### Rule: Never Hardcode API Keys

```kotlin
// BAD -- exposed in source code and APK
const val API_KEY = "sk-1234567890abcdef"

// BAD -- still in APK after decompilation
val apiKey = BuildConfig.API_KEY
```

### Use secrets-gradle-plugin

```kotlin
// build.gradle.kts (project level)
plugins {
    id("com.google.android.libraries.mapsplatform.secrets-gradle-plugin") version "2.0.1" apply false
}

// build.gradle.kts (app level)
plugins {
    id("com.google.android.libraries.mapsplatform.secrets-gradle-plugin")
}

secrets {
    propertiesFileName = "secrets.properties"
    defaultPropertiesFileName = "secrets.defaults.properties"
}
```

```properties
# secrets.properties (in .gitignore)
API_KEY=your_actual_key_here

# secrets.defaults.properties (committed, placeholder)
API_KEY=placeholder_key
```

```kotlin
// Access in code
val apiKey = BuildConfig.API_KEY
```

### API Key Best Practices

1. **Rotate keys regularly** (recommended 90 days to 6 months)
2. **Separate keys** for development, staging, and production
3. **Never commit keys** to source repository
4. **Add secrets.properties** to `.gitignore`
5. **Use server-side proxy** for highly sensitive API keys

---

## 6. SECURE NETWORK COMMUNICATION

### Always Use HTTPS

```kotlin
// Retrofit setup -- always use HTTPS base URL
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(AuthInterceptor())
            // Add certificate pinner for additional security
            .certificatePinner(
                CertificatePinner.Builder()
                    .add("api.example.com", "sha256/...")
                    .build()
            )
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(client: OkHttpClient): Retrofit {
        return Retrofit.Builder()
            .baseUrl("https://api.example.com/")  // Always HTTPS
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
    }
}
```

### Auth Token Interceptor

```kotlin
class AuthInterceptor @Inject constructor(
    private val securePreferences: SecurePreferences
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val token = securePreferences.getToken()

        val authenticatedRequest = if (token != null) {
            request.newBuilder()
                .header("Authorization", "Bearer $token")
                .build()
        } else {
            request
        }

        return chain.proceed(authenticatedRequest)
    }
}
```

### Token Refresh Authenticator

```kotlin
class TokenAuthenticator @Inject constructor(
    private val securePreferences: SecurePreferences,
    private val authApi: Lazy<AuthApi>
) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {
        // Prevent infinite loops
        if (response.request.header("X-Retry") != null) return null

        synchronized(this) {
            val newToken = runBlocking {
                try {
                    val refreshToken = securePreferences.getRefreshToken() ?: return@runBlocking null
                    val tokenResponse = authApi.get().refreshToken(refreshToken)
                    securePreferences.saveToken(tokenResponse.accessToken)
                    securePreferences.saveRefreshToken(tokenResponse.refreshToken)
                    tokenResponse.accessToken
                } catch (e: Exception) {
                    securePreferences.clearAll()
                    null
                }
            }

            return if (newToken != null) {
                response.request.newBuilder()
                    .header("Authorization", "Bearer $newToken")
                    .header("X-Retry", "true")
                    .build()
            } else {
                null
            }
        }
    }
}
```

---

## 7. INTENT SECURITY

### Explicit Intents for Internal Components

```kotlin
// GOOD -- explicit intent, targets specific component
val intent = Intent(context, MyService::class.java)
context.startService(intent)

// BAD -- implicit intent, any app can intercept
val intent = Intent("com.example.ACTION_START")
context.startService(intent)
```

### Exported Components

```xml
<!-- Explicitly declare export status (required Android 12+) -->
<activity
    android:name=".MainActivity"
    android:exported="true">
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
    </intent-filter>
</activity>

<!-- Internal components should not be exported -->
<service
    android:name=".SyncService"
    android:exported="false" />

<receiver
    android:name=".MyReceiver"
    android:exported="false" />
```

### Content Provider Security

```xml
<provider
    android:name="androidx.core.content.FileProvider"
    android:authorities="${applicationId}.fileprovider"
    android:exported="false"
    android:grantUriPermissions="true">
    <meta-data
        android:name="android.support.FILE_PROVIDER_PATHS"
        android:resource="@xml/file_paths" />
</provider>
```

### Signature-Based Permissions

```xml
<!-- Define custom permission -->
<permission
    android:name="${applicationId}.CUSTOM_PERMISSION"
    android:protectionLevel="signature" />

<!-- Require it on sensitive components -->
<service
    android:name=".SensitiveService"
    android:permission="${applicationId}.CUSTOM_PERMISSION"
    android:exported="true" />
```

---

## 8. INPUT VALIDATION

### SQL Injection Prevention

```kotlin
// BAD -- string concatenation
@Query("SELECT * FROM users WHERE name = " + name)
fun getUser(name: String): User

// GOOD -- parameterized query
@Query("SELECT * FROM users WHERE name = :name")
fun getUser(name: String): User
```

### WebView Security

```kotlin
// Disable JavaScript unless absolutely required
webView.settings.javaScriptEnabled = false

// NEVER use addJavascriptInterface with untrusted content
// Only use with content from your own APK
webView.addJavascriptInterface(jsInterface, "Android")  // Only trusted content

// Use WebMessagePort for secure communication (Android 6.0+)
val channel = webView.createWebMessageChannel()
```

### Data Integrity Verification

```kotlin
suspend fun verifyDataIntegrity(
    inputStream: InputStream,
    expectedHash: String
): Boolean = withContext(Dispatchers.IO) {
    val digest = MessageDigest.getInstance("SHA-512")
    val digestStream = DigestInputStream(inputStream, digest)
    val buffer = ByteArray(8192)
    while (digestStream.read(buffer) != -1) { /* DigestInputStream computes hash */ }
    val hash = digest.digest().joinToString(":") { "%02x".format(it) }
    hash == expectedHash
}
```

---

## 9. PROGUARD / R8 SECURITY RULES

```proguard
# Keep serialization models
-keep class com.example.app.**.dto.** { *; }
-keep class com.example.app.**.model.** { *; }

# Keep Moshi adapters
-keep @com.squareup.moshi.JsonQualifier interface *
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}

# Remove logging in release
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
    public static int i(...);
}
```

---

## 10. LOGGING SECURITY

### Rule: Never Log Sensitive Data

```kotlin
// BAD
Log.d("Auth", "Token: $token")
Log.d("User", "Password: $password")
Log.d("Payment", "Card: $cardNumber")

// GOOD
Log.d("Auth", "Token refresh successful")
Log.d("User", "Login attempt for user: ${userId.hashCode()}")
```

### Debug-Only Logging

```kotlin
object AppLogger {
    fun d(tag: String, message: String) {
        if (BuildConfig.DEBUG) {
            Log.d(tag, message)
        }
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (BuildConfig.DEBUG) {
            Log.e(tag, message, throwable)
        }
        // Always report errors to crash reporting
        CrashReporter.log(tag, message, throwable)
    }
}
```

---

## 11. CREDENTIAL MANAGEMENT

### Token-Based Authentication Flow

```
1. User enters credentials
2. Send to server over HTTPS
3. Receive access token + refresh token
4. Store tokens in EncryptedSharedPreferences
5. Use access token for API calls (Authorization header)
6. Refresh token when access token expires
7. Clear tokens on logout
```

### Secure Logout

```kotlin
class LogoutUseCase @Inject constructor(
    private val securePreferences: SecurePreferences,
    private val authApi: AuthApi,
    private val database: AppDatabase
) {
    suspend operator fun invoke() {
        try {
            // Notify server to invalidate tokens
            authApi.logout()
        } catch (e: Exception) {
            // Continue with local cleanup even if server call fails
        } finally {
            // Clear all local sensitive data
            securePreferences.clearAll()
            database.clearAllTables()
        }
    }
}
```

---

## 12. ANTI-PATTERNS

| Anti-Pattern | Correct Approach |
|-------------|-----------------|
| `MODE_WORLD_READABLE/WRITEABLE` | Content Providers with permissions |
| Sensitive data on external storage | Internal storage / EncryptedSharedPreferences |
| HTTP for API calls | HTTPS (always) |
| Hardcoded API keys | secrets-gradle-plugin + environment vars |
| String concatenation in SQL | Parameterized queries |
| `Log.d` with sensitive data | Debug-only logging, never log PII |
| Implicit intents for services | Explicit intents |
| No certificate pinning | Pin with backup key + expiration |
| `android:exported` unset | Explicit `true` or `false` |
| Catching CancellationException in auth | Catch specific exception types |
| Storing passwords on device | Token-based auth + EncryptedSharedPreferences |
| Custom crypto algorithms | Standard implementations (AES, RSA) |
| `Random()` for security | `SecureRandom` |
| JavaScript enabled unnecessarily | Disable by default in WebView |

---

## 13. CHECKLIST

When implementing security features:

- [ ] EncryptedSharedPreferences used for tokens/credentials
- [ ] Network security config created with cleartext disabled
- [ ] HTTPS used for all API endpoints
- [ ] Certificate pinning configured with backup pin
- [ ] API keys stored in secrets.properties (not in source code)
- [ ] secrets.properties added to .gitignore
- [ ] Auth token interceptor implemented
- [ ] Token refresh authenticator implemented
- [ ] All components have explicit `android:exported` value
- [ ] SQL queries use parameterized parameters
- [ ] No sensitive data in logs
- [ ] ProGuard/R8 rules remove debug logging in release
- [ ] Biometric authentication implemented for sensitive operations
- [ ] WebView JavaScript disabled unless required
- [ ] Internal storage used for sensitive files
- [ ] Data integrity verified for external data (SHA-512)
- [ ] Secure logout clears all local sensitive data
