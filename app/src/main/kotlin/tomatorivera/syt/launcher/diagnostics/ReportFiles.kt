package tomatorivera.syt.launcher.diagnostics

import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.format.DateTimeFormatter

/** The `.txt` files of the reports shared from Settings, kept in the cache folder [directory]. */
class ReportFiles(private val directory: File, private val clock: Clock) {

    /**
     * Writes [text] as `syt-reporte-AAAA-MM-DD-HHMM.txt`, after removing the reports written before:
     * a report can hold the whole log, so it must not pile up.
     * @throws IOException if the file can't be written.
     */
    fun write(text: String): File {
        deleteAll()
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Could not create $directory")
        val name = "syt-reporte-${FILE_TIME.format(clock.instant().atZone(clock.zone))}.txt"
        return File(directory, name).also { it.writeText(text) }
    }

    /** Deletes every report file. */
    fun deleteAll() {
        directory.listFiles().orEmpty().forEach { it.delete() }
    }

    companion object {
        /** Folder name inside the app's cache; `res/xml/file_paths.xml` exposes it through the `FileProvider`. */
        const val DIRECTORY_NAME = "reports"

        private val FILE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")
    }
}
