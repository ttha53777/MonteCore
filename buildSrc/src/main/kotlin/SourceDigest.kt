import java.security.MessageDigest
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** Writes a SHA-256 digest of source files, which is the same wherever they are built. */
@CacheableTask
abstract class SourceDigest : DefaultTask() {

    /** Directories to include. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun write() {
        val digest = MessageDigest.getInstance("SHA-256")
        for (directory in sources.files) {
            directory.walkTopDown()
                .filter { it.isFile && it.name != ".DS_Store" }
                .map { it.relativeTo(directory).invariantSeparatorsPath to it }
                .sortedBy { it.first }
                .forEach { (path, file) ->
                    val content = file.readBytes()
                    digest.update("$path\n${content.size}\n".toByteArray())
                    digest.update(content)
                }
        }
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        outputDirectory.file("io/github/ttha53777/montecore/protocol/source-digest.txt").get().asFile.apply {
            parentFile.mkdirs()
            writeText(hex)
        }
    }
}
