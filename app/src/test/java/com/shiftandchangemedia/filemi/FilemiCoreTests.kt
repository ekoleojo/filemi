package com.shiftandchangemedia.filemi

import com.shiftandchangemedia.filemi.data.gdrive.GoogleDriveApiClient
import com.shiftandchangemedia.filemi.data.share.WifiShareServer
import com.shiftandchangemedia.filemi.data.tools.ArchiveManager
import com.shiftandchangemedia.filemi.data.tools.BatchRenamer
import com.shiftandchangemedia.filemi.data.tools.DuplicateFinder
import com.shiftandchangemedia.filemi.data.tools.StorageAnalyzer
import com.shiftandchangemedia.filemi.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FilemiCoreTests {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun archiveManager_zipAndTarGzRoundTrip_andBlocksZipSlip() = runBlocking {
        val srcDir = tempFolder.newFolder("src")
        File(srcDir, "hello.txt").writeText("Hello Filemi!")
        File(srcDir, "nested").apply { mkdirs() }
        File(srcDir, "nested/data.json").writeText("""{"ok":true}""")

        val manager = ArchiveManager()
        val zipOut = File(tempFolder.root, "bundle.zip")
        manager.compressToZip(listOf(srcDir.absolutePath), zipOut.absolutePath).getOrThrow()
        assertTrue(zipOut.exists())

        val listed = manager.listEntries(zipOut.absolutePath).getOrThrow()
        assertTrue(listed.any { it.fullPath.endsWith("hello.txt") })
        assertTrue(listed.any { it.fullPath.endsWith("nested/data.json") })

        val extractDir = tempFolder.newFolder("extracted_zip")
        manager.extractArchive(zipOut.absolutePath, extractDir.absolutePath).getOrThrow()
        assertEquals("Hello Filemi!", File(extractDir, "src/hello.txt").readText())

        // TAR.GZ round-trip
        val tarOut = File(tempFolder.root, "bundle.tar.gz")
        manager.compressToTarGz(listOf(srcDir.absolutePath), tarOut.absolutePath).getOrThrow()
        val extractTar = tempFolder.newFolder("extracted_tar")
        manager.extractArchive(tarOut.absolutePath, extractTar.absolutePath).getOrThrow()
        assertEquals("""{"ok":true}""", File(extractTar, "src/nested/data.json").readText())

        // Zip-Slip protection test
        val evilZip = File(tempFolder.root, "evil.zip")
        ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../escaped.txt"))
            zos.write("malicious".toByteArray())
            zos.closeEntry()
        }
        val safeDest = tempFolder.newFolder("safe_dest")
        val evilResult = manager.extractArchive(evilZip.absolutePath, safeDest.absolutePath)
        assertTrue("Expected Zip-Slip extraction to fail", evilResult.isFailure)
    }

    @Test
    fun batchRenamer_previewAndApply_worksWithRegexAndNumbering() = runBlocking {
        val dir = tempFolder.newFolder("rename_test")
        val f1 = File(dir, "IMG_001.jpg").apply { writeText("a") }
        val f2 = File(dir, "IMG_002.jpg").apply { writeText("b") }

        val items = listOf(f1, f2).map { f ->
            FileItem(
                id = f.absolutePath,
                name = f.name,
                path = f.absolutePath,
                isDirectory = false,
                sizeBytes = f.length(),
                lastModifiedMs = f.lastModified(),
                mimeType = "image/jpeg",
                source = FileSource.LOCAL
            )
        }

        val renamer = BatchRenamer()
        val rule = BatchRenameRule(
            prefix = "Trip_",
            findText = "IMG_\\d+",
            replaceText = "Photo",
            useRegex = true,
            addNumbering = true,
            startNumber = 1,
            numberPadding = 2
        )
        val previews = renamer.preview(items, rule)
        assertEquals("Trip_Photo_01.jpg", previews[0].newName)
        assertEquals("Trip_Photo_02.jpg", previews[1].newName)
        assertFalse(previews[0].hasConflict)

        val renamed = renamer.apply(previews).getOrThrow()
        assertEquals(2, renamed)
        assertTrue(File(dir, "Trip_Photo_01.jpg").exists())
        assertTrue(File(dir, "Trip_Photo_02.jpg").exists())
    }

    @Test
    fun duplicateFinder_detectsExactDuplicatesOnly() = runBlocking {
        val dir = tempFolder.newFolder("dup_test")
        val payload = "A".repeat(2048)
        File(dir, "orig.txt").writeText(payload)
        File(dir, "copy1.txt").writeText(payload)
        File(dir, "different_same_len.txt").writeText("B".repeat(2048))

        val groups = DuplicateFinder().findDuplicates(dir.absolutePath, minSizeBytes = 100L)
        assertEquals(1, groups.size)
        assertEquals(2, groups.first().files.size)
        assertEquals(2048L, groups.first().reclaimableBytes)
    }

    @Test
    fun storageAnalyzer_categorizesAndFindsEmptyFolders() = runBlocking {
        val dir = tempFolder.newFolder("analyze_test")
        File(dir, "photo.jpg").writeBytes(ByteArray(1500))
        File(dir, "doc.pdf").writeBytes(ByteArray(3000))
        File(dir, "empty_sub").mkdirs()

        val result = StorageAnalyzer().analyze(dir.absolutePath)
        assertEquals(2, result.totalFileCount)
        assertEquals(4500L, result.totalScannedBytes)
        assertEquals(1, result.emptyFolders.size)
        assertEquals("doc.pdf", result.largestFiles.first().name)
    }

    @Test
    fun driveFolderIdExtraction_handlesAllShareFormats() {
        assertEquals(
            "1AbCdEfGhIjKlMnOpQr",
            GoogleDriveApiClient.extractDriveFolderId("https://drive.google.com/drive/folders/1AbCdEfGhIjKlMnOpQr?usp=sharing")
        )
        assertEquals(
            "1XyZ9876543210",
            GoogleDriveApiClient.extractDriveFolderId("https://drive.google.com/open?id=1XyZ9876543210")
        )
        assertEquals(
            "1DirectFolderId12345",
            GoogleDriveApiClient.extractDriveFolderId("1DirectFolderId12345")
        )

        val sampleEmbeddedHtml = """
            <div class="flip-entry" id="entry-1FolderSub123">
              <a href="https://drive.google.com/drive/folders/1FolderSub123?usp=drive_web">
                <div class="flip-entry-title">Holiday Photos</div>
              </a>
            </div>
            <div class="flip-entry" id="entry-1FileDoc456">
              <a href="https://drive.google.com/file/d/1FileDoc456/view?usp=drive_web">
                <div class="flip-entry-title">Itinerary &amp; Notes.pdf</div>
              </a>
            </div>
        """.trimIndent()
        val parsed = GoogleDriveApiClient.parseEmbeddedPublicFolderHtml(sampleEmbeddedHtml, "rootFolder")
        assertEquals(2, parsed.size)
        assertTrue(parsed[0].isDirectory)
        assertEquals("Holiday Photos", parsed[0].name)
        assertFalse(parsed[1].isDirectory)
        assertEquals("Itinerary & Notes.pdf", parsed[1].name)
    }

    @Test
    fun wifiShareServer_servesHtmlRangeAndZipSafely() {
        val sharedDir = tempFolder.newFolder("wifi_share")
        File(sharedDir, "sample.txt").writeText("0123456789ABCDEF")
        val port = 18945
        val server = WifiShareServer()
        try {
            val started = server.start(
                WifiShareConfig(
                    folderPath = sharedDir.absolutePath,
                    folderName = "SharedDocs",
                    port = port,
                    readOnly = true,
                    allowZipDownload = true
                )
            ).getOrThrow()
            assertTrue(started.isRunning)

            // 1. Directory HTML listing
            val html = URL("http://127.0.0.1:$port/").readText()
            assertTrue(html.contains("SharedDocs"))
            assertTrue(html.contains("sample.txt"))

            // 2. HTTP Range request (206 Partial Content)
            val conn = (URL("http://127.0.0.1:$port/sample.txt").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Range", "bytes=4-9")
            }
            assertEquals(206, conn.responseCode)
            assertEquals("456789", conn.inputStream.bufferedReader().readText())
            conn.disconnect()

            // 3. On-the-fly Folder ZIP download
            val zipConn = URL("http://127.0.0.1:$port/?zip=1").openConnection() as HttpURLConnection
            assertEquals(200, zipConn.responseCode)
            assertEquals("application/zip", zipConn.contentType)
            assertTrue(zipConn.inputStream.readBytes().isNotEmpty())
            zipConn.disconnect()
        } finally {
            server.stop()
        }
    }
}
