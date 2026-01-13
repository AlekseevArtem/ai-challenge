# Code Style Guide

## Project Overview

This is a **Kotlin Multiplatform** project targeting:
- Android
- iOS
- Web (JS/Wasm)
- Desktop (JVM)
- Server (JVM)

## Architecture Principles

### Clean Architecture

The project follows **Clean Architecture** with clear separation of concerns:

```
domain/    - Business entities, use cases, gateway interfaces (no dependencies)
data/      - Data sources, DTOs, repository implementations
presentation/ - UI components (Compose), state management (Stores/Components)
di/        - Dependency injection modules (Koin)
```

### Layer Structure

**Feature Modules** (e.g., `feature-main`, `feature-settings`):
```
feature-{name}/
  src/commonMain/kotlin/ru/alekseev/myapplication/feature/{name}/
    domain/
      entity/      - Domain entities
      usecase/     - Use cases (business logic)
    data/
      datasource/  - Data sources (API, DB, WebSocket)
      repository/  - Repository implementations
      mapper/      - Data mappers
    presentation/
      {Name}Component.kt           - Interface
      Default{Name}Component.kt    - Implementation
      Preview{Name}Component.kt    - Preview (optional)
    di/
      Feature{Name}Module.kt       - Koin module
```

**Server Module**:
```
server/
  src/main/kotlin/ru/alekseev/myapplication/
    domain/
      entity/       - Domain entities (Message, Summary, etc.)
      model/        - Domain models (ValueObjects, etc.)
      gateway/      - Gateway interfaces (ClaudeGateway, DocumentRetriever)
      context/      - Context sources for message history
    usecase/        - Use cases (ProcessUserMessageUseCase, etc.)
    service/        - Service implementations (ClaudeApiService, etc.)
    repository/     - Repository interfaces and implementations
    routing/        - Ktor routing
    di/             - Koin modules
```

## Naming Conventions

### Files and Classes

| Type | Convention | Example |
|------|------------|---------|
| Entity | `Noun.kt` | `ChatMessage.kt`, `AlertEntity.kt` |
| Use Case | `VerbNounUseCase.kt` | `ProcessUserMessageUseCase.kt`, `DispatchAlertUseCase.kt` |
| Component (interface) | `{Name}Component.kt` | `MainComponent.kt`, `SettingsComponent.kt` |
| Component (impl) | `Default{Name}Component.kt` | `DefaultMainComponent.kt` |
| Preview | `Preview{Name}Component.kt` | `PreviewMainComponent.kt` |
| Repository (interface) | `{Noun}Repository.kt` | `ChatRepository.kt`, `SettingsRepository.kt` |
| Repository (impl) | `{Noun}RepositoryImpl.kt` | `ChatRepositoryImpl.kt` |
| Gateway (interface) | `{Noun}Gateway.kt` | `ClaudeGateway.kt`, `DocumentRetriever.kt` |
| Service (impl) | `{Noun}Service.kt` | `ClaudeApiService.kt`, `DocumentRAGService.kt` |
| DTO | `{Noun}Dto.kt` | `ClaudeApiDto.kt`, `AlertDto.kt` |
| Mapper | `{Type}Mapper.kt` | `DomainMapper.kt`, `DtoMapper.kt` |
| Value Object | `{Noun}.kt` | `UserId.kt`, `MessageId.kt`, `Timestamp.kt` |
| Data Source | `{Noun}DataSource.kt` | `ChatWebSocketDataSource.kt` |
| Store | `{Noun}Store.kt` | `SettingsStore.kt` |

### Packages

```
ru.alekseev.myapplication.feature.{feature_name}.domain.entity
ru.alekseev.myapplication.feature.{feature_name}.domain.usecase
ru.alekseev.myapplication.feature.{feature_name}.data.datasource
ru.alekseev.myapplication.feature.{feature_name}.data.repository
ru.alekseev.myapplication.feature.{feature_name}.presentation
ru.alekseev.myapplication.feature.{feature_name}.di
```

### Functions and Variables

- **camelCase** for functions and variables
- Use descriptive names that explain intent
- Boolean variables: `is`/`has` prefix (`isCompressed`, `hasUncommittedChanges`)

```kotlin
// Good
val messageCount = messages.size
fun getCurrentBranch(): String { ... }
val isActive = true

// Bad
val cnt = messages.size
fun branch(): String { ... }
val active = true
```

### Constants

- **UPPER_SNAKE_CASE** for constants
- Place in `Constants.kt` or companion objects

```kotlin
const val MAX_RETRIES = 3
const val DEFAULT_TIMEOUT_MS = 30_000
```

## Compose UI Guidelines

### Component Structure

```kotlin
interface FeatureComponent {
    val store: FeatureStore
}

class DefaultFeatureComponent(
    componentContext: ComponentContext,
    private val getSettingsUseCase: GetSettingsUseCase,
    // ... dependencies
) : FeatureComponent, ComponentContext by componentContext {

    override val store = instanceStore(InstanceKeeper.Instance {
        FeatureStore(
            getSettingsUseCase = getSettingsUseCase,
            // ...
        )
    })

    init {
        // Initialization logic
    }

    // Public API for navigation, etc.
    fun onNavigateBack() {
        // ...
    }
}
```

### UI Content (`FeatureContent.kt`)

```kotlin
@Composable
fun FeatureContent(
    state: FeatureStore.State,
    onEvent: (FeatureStore.Intent) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxSize()
    ) {
        // UI content here
    }
}
```

### Screen/View Pattern (Decompose)

- **Component** holds navigation logic and dependencies
- **Store** holds state and business logic
- **Content** is a pure Compose function

## Dependency Injection (Koin)

### Module Organization

```kotlin
val featureModule = module {
    // Domain
    factory { GetSettingsUseCase(get()) }

    // Data
    single<SettingsRepository> { SettingsRepositoryImpl(get()) }

    // Presentation
    factory { params ->
        DefaultFeatureComponent(
            componentContext = params[0],
            getSettingsUseCase = get()
        )
    }
}
```

### Best Practices

- `factory` for components and use cases (new instance each time)
- `single` for repositories and services (shared instance)
- Use `get()` for constructor injection
- Use `params[0]` for passing runtime parameters (e.g., ComponentContext)

## Coroutines & Asynchronous Code

- Use `suspend` functions for async operations
- Prefer `withContext(Dispatchers.IO)` for I/O operations
- Don't use `GlobalScope` - use coroutine scopes tied to lifecycle

```kotlin
suspend fun fetchData(): Data = withContext(Dispatchers.IO) {
    // I/O operation
}
```

## Error Handling

- Use sealed classes for domain exceptions
- Return `Result` types or throw domain exceptions
- Handle errors at use case or presentation layer

```kotlin
sealed class DomainException(message: String) : Exception(message)
class NetworkException(message: String) : DomainException(message)
class ValidationException(message: String) : DomainException(message)
```

## Value Objects

Use value objects for domain concepts instead of primitives:

```kotlin
@JvmInline
value class UserId(val value: String)

@JvmInline
value class MessageId(val value: String)

@JvmInline
value class Timestamp(val value: Long)

@JvmInline
value class ResponseTimeMs(val value: Long)
```

## API/Routing Patterns

### Ktor Routing (Server)

```kotlin
fun Route.chatRouting() {
    webSocket("/chat") {
        // WebSocket handling
    }

    post("/chat/send") {
        // HTTP POST handling
    }
}
```

### DTO Naming

- Request DTOs: `{Operation}Request`
- Response DTOs: `{Operation}Response`
- Use `@Serializable` for kotlinx.serialization

```kotlin
@Serializable
data class SendMessageRequest(
    val message: String,
    val userId: String
)

@Serializable
data class SendMessageResponse(
    val messageId: String,
    val timestamp: Long
)
```

## Git Commit Conventions

Use clear, descriptive commit messages:

```
feat: add /help command for project assistance
fix: resolve git status timeout issue
refactor: extract git operations to GitToolProvider
docs: update README with MCP setup instructions
style: format code with ktlint
test: add unit tests for ClearHistoryUseCase
chore: upgrade dependencies
```

## Code Formatting

- Use **2 spaces** for indentation (no tabs)
- Max line length: **120 characters**
- Use trailing commas in multi-line lists/parameters
- Place modifier annotations (`@Composable`, `Serializable`) on separate line above declaration

```kotlin
@Composable
fun MyComposable(
    text: String,
    modifier: Modifier = Modifier,
) {
    // ...
}
```

## Documentation

- Public APIs should have KDoc comments
- Explain **why**, not **what** (code shows what)
- Document parameters and return values

```kotlin
/**
 * Processes a user message through the Claude API.
 *
 * @param userMessageText The message text from the user
 * @param userId The user identifier
 * @param ragMode The RAG mode to use
 * @return ProcessMessageResult containing the response and metadata
 */
suspend operator fun invoke(
    userMessageText: String,
    userId: UserId = UserId.DEFAULT,
    ragMode: RagMode = RagMode.Disabled
): ProcessMessageResult
```

## Testing

- Unit tests: `{ClassName}Test.kt`
- Place in `src/commonTest/kotlin/` or `src/test/kotlin/`
- Test public behavior, not implementation details

```kotlin
class ProcessUserMessageUseCaseTest {
    @Test
    fun `should process message and return response`() = runTest {
        // Given
        // When
        // Then
    }
}
```

## Platform-Specific Code

### Expect/Actual Pattern

```kotlin
// commonMain
expect fun platformName(): String

// androidMain
actual fun platformName() = "Android"

// iosMain
actual fun platformName() = "iOS"
```

### File Naming

- Common: `Platform.kt`
- Platform impl: `Platform.{platform}.kt` (e.g., `Platform.android.kt`)

## MCP Tools

When adding new MCP tools:

1. Add tool definition to appropriate `MCPToolProvider`
2. Implement `handleToolCall()` method
3. Register tool in `AppModule` if needed
4. Test tool independently

```kotlin
Tool(
    name = "tool_name",
    description = "Clear description of what the tool does",
    inputSchema = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("param_name") {
                put("type", "string")
                put("description", "Parameter description")
            }
        }
        putJsonArray("required") {
            add("param_name")
        }
    }
)
```

## Logging

- Use `logTag` for consistent log tags
- Log errors to `System.err`
- Use meaningful log messages

```kotlin
private val logTag = "DevOpsMCP"
System.err.println("$logTag Starting MCP server on port $port")
```

## Security

- Never commit secrets/tokens
- Use environment variables for sensitive data
- Validate input at system boundaries
- Sanitize file paths to prevent traversal

---

**Note**: This guide evolves with the project. Follow existing patterns when in doubt.
