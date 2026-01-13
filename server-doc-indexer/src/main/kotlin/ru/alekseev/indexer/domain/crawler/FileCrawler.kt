package ru.alekseev.indexer.domain.crawler

import ru.alekseev.indexer.domain.models.FileItem
import java.nio.file.Files
import java.nio.file.Paths

/**
 * Crawls the project directory structure using direct file system access
 * to find all files matching the specified criteria.
 */
class FileCrawler {
    companion object {
        // Supported file extensions
        private val SUPPORTED_EXTENSIONS = setOf(
            "kt", "kts", "gradle", "md", "txt", "java", "xml",
            "json", "yml", "yaml", "properties", "sq"
        )

        // Directories to exclude
        private val EXCLUDED_DIRS = setOf(
            "build", ".gradle", ".git", ".idea", "node_modules"
        )

        // Max file size (1 MB)
        private const val MAX_FILE_SIZE = 1 * 1024 * 1024L
    }

    /**
     * Crawl the entire project starting from the root
     */
    fun crawl(rootPath: String = "."): List<FileItem> {
        val files = mutableListOf<FileItem>()
        val root = Paths.get(rootPath).toAbsolutePath()

        try {
            Files.walk(root)
                .filter { path ->
                    val fileName = path.fileName.toString()
                    val isExcludedDir = EXCLUDED_DIRS.any { excluded ->
                        path.startsWith(root.resolve(excluded))
                    }
                    val isHidden = fileName.startsWith(".")
                    val isRegularFile = Files.isRegularFile(path)

                    !isExcludedDir && !isHidden && isRegularFile
                }
                .forEach { path ->
                    val extension = path.fileName.toString().substringAfterLast('.', "")
                    if (extension in SUPPORTED_EXTENSIONS) {
                        val relativePath = root.relativize(path).toString()
                        val sizeBytes = Files.size(path)

                        files.add(
                            FileItem(
                                path = relativePath,
                                name = path.fileName.toString(),
                                sizeBytes = sizeBytes,
                                extension = extension
                            )
                        )
                    }
                }
        } catch (e: Exception) {
            System.err.println("Warning: Failed to crawl directory $rootPath: ${e.message}")
            e.printStackTrace()
        }

        return files
    }

    /**
     * Read and validate a file
     */
    fun readFile(fileItem: FileItem): String? {
        return try {
            val path = Paths.get(fileItem.path).toAbsolutePath()

            // Check size before reading
            if (fileItem.sizeBytes > MAX_FILE_SIZE) {
                System.err.println("Skipping large file: ${fileItem.path} (${fileItem.sizeBytes} bytes)")
                return null
            }

            String(Files.readAllBytes(path))
        } catch (e: Exception) {
            System.err.println("Warning: Failed to read file ${fileItem.path}: ${e.message}")
            null
        }
    }
}
