package com.transvibe.app

import com.transvibe.app.models.MoonshineEnglishAssets
import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MoonshineEnglishAssetsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun exactFiveAssetsAndOriginalArchiveAreRequired() {
        val root = tmp.newFolder()
        assertTrue(MoonshineEnglishAssets.resolve(root).isFailure)
        val archive = File(root, MoonshineEnglishAssets.ARCHIVE_NAME)
        RandomAccessFile(archive, "rw").use { it.setLength(MoonshineEnglishAssets.ARCHIVE_SIZE_BYTES) }
        val assets = File(root, MoonshineEnglishAssets.DIRECTORY_NAME).apply { mkdir() }
        for (name in MoonshineEnglishAssets.REQUIRED) File(assets, name).writeText("synthetic fixture")
        assertEquals(assets, MoonshineEnglishAssets.resolve(root).getOrThrow())
        for (name in MoonshineEnglishAssets.REQUIRED) {
            val file = File(assets, name)
            file.delete()
            assertTrue(MoonshineEnglishAssets.resolve(root).isFailure)
            file.writeText("synthetic fixture")
        }
        RandomAccessFile(archive, "rw").use { it.setLength(1) }
        assertTrue(MoonshineEnglishAssets.resolve(root).isFailure)
    }
}
