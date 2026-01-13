package ru.alekseev.mcp.devops

import kotlinx.serialization.json.*
import ru.alekseev.mcp.devops.models.Tool
import java.io.File

/**
 * MCP Tool Provider for DevOps operations:
 * - Docker container management
 * - Android app building
 * - Emulator deployment
 * - Git operations (status, diff, branch, log)
 */
class DevOpsToolProvider(
    private val projectRoot: String = System.getProperty("user.dir")
) : MCPToolProvider {

    private val logTag = "[DevOpsToolProvider]"

    override fun getTools(): List<Tool> = listOf(
        Tool(
            name = "docker_ps",
            description = "List all running Docker containers with their status, names, and ports",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") { }
                putJsonArray("required") { }
            }
        ),
        Tool(
            name = "build_android_app",
            description = "Build the Android application using Gradle assembleDebug task. Returns the path to the generated APK file.",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("clean") {
                        put("type", "boolean")
                        put("description", "Whether to run clean before build (default: false)")
                    }
                }
                putJsonArray("required") { }
            }
        ),
        Tool(
            name = "start_emulator",
            description = "Start an Android emulator. If no AVD name is specified, starts the first available AVD. Waits for the emulator to fully boot.",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("avd_name") {
                        put("type", "string")
                        put("description", "Name of the AVD to start (optional, uses first available if not specified)")
                    }
                    putJsonObject("headless") {
                        put("type", "boolean")
                        put("description", "Run emulator in headless mode without window (default: false)")
                    }
                }
                putJsonArray("required") { }
            }
        ),
        Tool(
            name = "deploy_to_emulator",
            description = "Install and launch the Android app on an emulator. Automatically starts an emulator if none is running.",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("apk_path") {
                        put("type", "string")
                        put("description", "Path to the APK file to install")
                    }
                    putJsonObject("package_name") {
                        put("type", "string")
                        put("description", "Package name to launch (default: ru.alekseev.myapplication)")
                    }
                    putJsonObject("auto_start_emulator") {
                        put("type", "boolean")
                        put("description", "Automatically start emulator if not running (default: true)")
                    }
                }
                putJsonArray("required") {
                    add("apk_path")
                }
            }
        ),
        // Git tools
        Tool(
            name = "git_status",
            description = "Show git working tree status - modified, added, deleted, and untracked files",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") { }
                putJsonArray("required") { }
            }
        ),
        Tool(
            name = "git_diff",
            description = "Show git diff for a specific file or the entire working tree. Returns unified diff format showing line-by-line changes.",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("file_path") {
                        put("type", "string")
                        put("description", "Path to file (optional, shows working tree diff if not specified)")
                    }
                    putJsonObject("cached") {
                        put("type", "boolean")
                        put("description", "Show staged changes instead of working tree (default: false)")
                    }
                }
                putJsonArray("required") { }
            }
        ),
        Tool(
            name = "git_branch",
            description = "Show current git branch name",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") { }
                putJsonArray("required") { }
            }
        ),
        Tool(
            name = "git_log",
            description = "Show recent git commit history for the current branch",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("count") {
                        put("type", "number")
                        put("description", "Number of commits to show (default: 5)")
                    }
                }
                putJsonArray("required") { }
            }
        )
    )

    override fun handleToolCall(toolName: String, arguments: JsonObject?): String {
        return when (toolName) {
            "docker_ps" -> handleDockerPs()
            "build_android_app" -> handleBuildAndroidApp(arguments)
            "start_emulator" -> handleStartEmulator(arguments)
            "deploy_to_emulator" -> handleDeployToEmulator(arguments)
            "git_status" -> handleGitStatus()
            "git_diff" -> handleGitDiff(arguments)
            "git_branch" -> handleGitBranch()
            "git_log" -> handleGitLog(arguments)
            else -> throw IllegalArgumentException("Unknown tool: $toolName")
        }
    }

    private fun handleDockerPs(): String {
        val result = executeCommand(
            listOf("docker", "ps", "--format", "table {{.ID}}\\t{{.Names}}\\t{{.Status}}\\t{{.Ports}}"),
            workingDir = File(projectRoot)
        )

        return if (result.exitCode == 0) {
            "Docker Containers:\n${result.output}"
        } else {
            throw Exception("Failed to list Docker containers: ${result.error}")
        }
    }

    private fun handleBuildAndroidApp(arguments: JsonObject?): String {
        val clean = arguments?.get("clean")?.jsonPrimitive?.content?.toBoolean() ?: false

        val tasks = mutableListOf<String>()
        if (clean) {
            tasks.add("clean")
        }
        tasks.add(":composeApp:assembleDebug")

        val command = mutableListOf("./gradlew")
        command.addAll(tasks)

        System.err.println("$logTag Running: ${command.joinToString(" ")}")

        val result = executeCommand(
            command,
            workingDir = File(projectRoot),
            timeout = 300_000 // 5 minutes for build
        )

        if (result.exitCode != 0) {
            throw Exception("Build failed with exit code ${result.exitCode}:\n${result.error}")
        }

        // Find the generated APK
        val apkPath = File(projectRoot, "composeApp/build/outputs/apk/debug").let { dir ->
            dir.listFiles()?.firstOrNull { it.extension == "apk" }?.absolutePath
        }

        return if (apkPath != null) {
            "Build successful!\nAPK location: $apkPath\n\nBuild output:\n${result.output.takeLast(500)}"
        } else {
            "Build completed but APK not found at expected location.\n\nBuild output:\n${result.output.takeLast(500)}"
        }
    }

    private fun handleStartEmulator(arguments: JsonObject?): String {
        val avdName = arguments?.get("avd_name")?.jsonPrimitive?.content
        val headless = arguments?.get("headless")?.jsonPrimitive?.content?.toBoolean() ?: false

        // Check if emulator is already running
        if (isEmulatorRunning()) {
            return "An emulator is already running. No need to start another one."
        }

        // Get list of available AVDs
        val avdListResult = executeCommand(
            listOf("emulator", "-list-avds"),
            workingDir = File(projectRoot),
            timeout = 10_000
        )

        if (avdListResult.exitCode != 0) {
            throw Exception("Failed to list available AVDs. Make sure Android SDK is properly configured.\n\nError: ${avdListResult.error}")
        }

        val availableAvds = avdListResult.output.lines().filter { it.isNotBlank() }
        if (availableAvds.isEmpty()) {
            throw Exception("No Android Virtual Devices (AVDs) found. Please create an AVD using Android Studio first.")
        }

        // Determine which AVD to use
        val targetAvd = avdName ?: availableAvds.first()

        if (!availableAvds.contains(targetAvd)) {
            throw Exception("AVD '$targetAvd' not found. Available AVDs:\n${availableAvds.joinToString("\n")}")
        }

        System.err.println("$logTag Starting emulator: $targetAvd (headless: $headless)")

        // Start emulator in background
        val emulatorCommand = mutableListOf("emulator", "-avd", targetAvd)
        if (headless) {
            emulatorCommand.addAll(listOf("-no-window", "-no-audio", "-no-boot-anim"))
        }

        val processBuilder = ProcessBuilder(emulatorCommand)
            .directory(File(projectRoot))
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)

        processBuilder.start()

        System.err.println("$logTag Waiting for emulator to boot...")

        // Wait for device to be ready (up to 2 minutes)
        val waitResult = executeCommand(
            listOf("adb", "wait-for-device"),
            workingDir = File(projectRoot),
            timeout = 120_000 // 2 minutes
        )

        if (waitResult.exitCode != 0) {
            throw Exception("Emulator started but failed to connect via ADB: ${waitResult.error}")
        }

        // Additional wait for boot completion
        Thread.sleep(5000) // Wait 5 seconds for system to stabilize

        return "Emulator '$targetAvd' started successfully!\n${if (headless) "(Running in headless mode)" else ""}\n\nYou can now deploy apps to it."
    }

    private fun isEmulatorRunning(): Boolean {
        val devicesResult = executeCommand(listOf("adb", "devices"), File(projectRoot))
        if (devicesResult.exitCode != 0) {
            return false
        }

        val runningDevices = devicesResult.output.lines()
            .drop(1) // Skip "List of devices attached"
            .filter { it.contains("device") && !it.contains("offline") }

        return runningDevices.isNotEmpty()
    }

    private fun handleDeployToEmulator(arguments: JsonObject?): String {
        val apkPath = arguments?.get("apk_path")?.jsonPrimitive?.content
            ?: throw IllegalArgumentException("apk_path is required")

        val packageName = arguments["package_name"]?.jsonPrimitive?.content
            ?: "ru.alekseev.myapplication"

        val autoStartEmulator = arguments?.get("auto_start_emulator")?.jsonPrimitive?.content?.toBoolean() ?: true

        val apkFile = File(apkPath)
        if (!apkFile.exists()) {
            throw IllegalArgumentException("APK file not found: $apkPath")
        }

        // Check if emulator is running, start if needed
        if (!isEmulatorRunning()) {
            if (!autoStartEmulator) {
                throw Exception("No running emulator found. Set auto_start_emulator=true to automatically start one.")
            }

            System.err.println("$logTag No emulator running, starting one automatically...")
            val startResult = handleStartEmulator(buildJsonObject {
                put("headless", false)
            })
            System.err.println("$logTag $startResult")
        }

        System.err.println("$logTag Emulator is ready, deploying APK...")

        // Install APK
        val installResult = executeCommand(
            listOf("adb", "install", "-r", apkFile.absolutePath),
            workingDir = File(projectRoot),
            timeout = 60_000 // 1 minute for install
        )

        if (installResult.exitCode != 0) {
            throw Exception("Failed to install APK: ${installResult.error}")
        }

        // Launch the app
        val launchResult = executeCommand(
            listOf("adb", "shell", "am", "start", "-n", "$packageName/.MainActivity"),
            workingDir = File(projectRoot)
        )

        if (launchResult.exitCode != 0) {
            return "APK installed successfully, but failed to launch app: ${launchResult.error}\n\nYou may need to manually launch the app or adjust the package/activity name."
        }

        return "Successfully deployed to emulator!\n\nInstall output:\n${installResult.output}\n\nLaunch output:\n${launchResult.output}"
    }

    private fun handleGitStatus(): String {
        val result = executeCommand(
            listOf("git", "status", "--short"),
            workingDir = File(projectRoot)
        )

        return if (result.exitCode == 0) {
            if (result.output.isBlank()) {
                "Working tree clean. No changes."
            } else {
                "Git Status:\n${result.output}"
            }
        } else {
            throw Exception("Failed to get git status: ${result.error}")
        }
    }

    private fun handleGitDiff(arguments: JsonObject?): String {
        val filePath = arguments?.get("file_path")?.jsonPrimitive?.content
        val cached = arguments?.get("cached")?.jsonPrimitive?.content?.toBoolean() ?: false

        val command = mutableListOf("git", "diff")
        if (cached) {
            command.add("--cached")
        }
        if (filePath != null) {
            command.add("--")
            command.add(filePath)
        }

        val result = executeCommand(command, workingDir = File(projectRoot))

        return if (result.exitCode == 0) {
            if (result.output.isBlank()) {
                "No changes to show."
            } else {
                "Git Diff:\n${result.output}"
            }
        } else {
            throw Exception("Failed to get git diff: ${result.error}")
        }
    }

    private fun handleGitBranch(): String {
        val result = executeCommand(
            listOf("git", "branch", "--show-current"),
            workingDir = File(projectRoot)
        )

        return if (result.exitCode == 0) {
            "Current branch: ${result.output.trim()}"
        } else {
            throw Exception("Failed to get git branch: ${result.error}")
        }
    }

    private fun handleGitLog(arguments: JsonObject?): String {
        val count = arguments?.get("count")?.jsonPrimitive?.content?.toIntOrNull() ?: 5

        val result = executeCommand(
            listOf("git", "log", "-$count", "--oneline", "--decorate"),
            workingDir = File(projectRoot)
        )

        return if (result.exitCode == 0) {
            if (result.output.isBlank()) {
                "No commit history found."
            } else {
                "Recent commits (last $count):\n${result.output}"
            }
        } else {
            throw Exception("Failed to get git log: ${result.error}")
        }
    }

    /**
     * Execute a shell command and return the result
     */
    private fun executeCommand(
        command: List<String>,
        workingDir: File,
        timeout: Long = 30_000
    ): CommandResult {
        val processBuilder = ProcessBuilder(command)
            .directory(workingDir)
            .redirectErrorStream(false)

        val process = processBuilder.start()

        val output = process.inputStream.bufferedReader().readText()
        val error = process.errorStream.bufferedReader().readText()

        val completed = process.waitFor(timeout, java.util.concurrent.TimeUnit.MILLISECONDS)

        if (!completed) {
            process.destroyForcibly()
            throw Exception("Command timed out after ${timeout}ms: ${command.joinToString(" ")}")
        }

        return CommandResult(
            exitCode = process.exitValue(),
            output = output,
            error = error
        )
    }

    private data class CommandResult(
        val exitCode: Int,
        val output: String,
        val error: String
    )
}
