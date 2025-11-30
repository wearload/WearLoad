package com.serhio.wearload.filemanager

import android.app.Application
import android.content.Context
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.serhio.wearload.FileProcessor // Added import
import com.serhio.wearload.FormatDetector // Added import
import com.serhio.wearload.LogViewModel
import com.serhio.wearload.WatchFaceFormat // Added import
import com.serhio.wearload.filemanager.database.FileManagerDatabase
import com.serhio.wearload.filemanager.database.ManagedFileInfoDao
import com.serhio.wearload.filemanager.database.ManagedFileInfoEntity
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.runner.RunWith
import java.io.File

@ExperimentalCoroutinesApi
@RunWith(AndroidJUnit4::class)
class FileManagerViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule() // For LiveData/StateFlow

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var application: Application
    private lateinit var logViewModel: LogViewModel
    private lateinit var managedFileInfoDao: ManagedFileInfoDao
    private lateinit var fileScanner: FileScanner
    private lateinit var fileManagerViewModel: FileManagerViewModel
    private lateinit var db: FileManagerDatabase

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher) // Set Main dispatcher for testing coroutines

        application = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(
            application,
            FileManagerDatabase::class.java
        ).allowMainThreadQueries().build()
        managedFileInfoDao = db.managedFileInfoDao()

        // Mock FirebaseCrashlytics to prevent actual logging during tests
        mockkObject(FirebaseCrashlytics.getInstance())
        every { FirebaseCrashlytics.getInstance().log(any()) } just Runs
        every { FirebaseCrashlytics.getInstance().setCustomKey(any(), any<String>()) } just Runs
        every { FirebaseCrashlytics.getInstance().setCustomKey(any(), any<Int>()) } just Runs
        every { FirebaseCrashlytics.getInstance().recordException(any()) } just Runs


        logViewModel = mockk(relaxed = true) // Mock LogViewModel
        fileScanner = mockk(relaxed = true) // Mock FileScanner

        fileManagerViewModel = FileManagerViewModel(application, logViewModel, managedFileInfoDao)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain() // Reset Main dispatcher
        unmockkAll() // Unmock all mocked objects
        db.close()
    }

    @Test
    fun initialFiles_isEmpty() = testScope.runTest {
        // Given no files in the database initially
        val files = fileManagerViewModel.files.first()
        Assert.assertTrue(files.isEmpty())
    }

    @Test
    fun startScan_populatesFilesFromScanner() = testScope.runTest {
        // Given FileScanner returns some files
        val mockFile = mockk<File>(relaxed = true) {
            every { absolutePath } returns "/mock/path/app.apk"
            every { name } returns "app.apk"
            every { length() } returns 12345L
            every { extension } returns "apk"
        }
        val mockFiles = listOf(mockFile)

        coEvery { fileScanner.scanForInstallableFiles() } returns mockFiles

        // Mock the constructor for FileProcessor when it's created inside FileManagerViewModel
        mockkConstructor(FileProcessor::class)
        every { anyConstructed<FileProcessor>().getPackageInfoWithFallback(any()) } returns mockk {
            every { packageName } returns "com.mock.app"
            every { targetSdk } returns 30
            every { minSdk } returns 21
            every { isFallback } returns false
        }

        mockkObject(FormatDetector)
        every { FormatDetector.detectFormat(any()) } returns WatchFaceFormat.UNKNOWN

        mockkObject(com.serhio.wearload.util.UniversalWatchFacePreviewExtractor)
        coEvery { com.serhio.wearload.util.UniversalWatchFacePreviewExtractor.extractPreview(any(), any()) } returns null


        // When startScan is called
        fileManagerViewModel.startScan()

        // Then files should be populated from the scanner
        val files = fileManagerViewModel.files.first()
        Assert.assertFalse(files.isEmpty())
        Assert.assertEquals(1, files.size)
        Assert.assertEquals("app.apk", files.first().appName) // Assuming appName defaults to file name for mock
        Assert.assertEquals("/mock/path/app.apk", files.first().filePath)

        coVerify { fileScanner.scanForInstallableFiles() }
        // Verify that it attempts to process and save
        coVerify { managedFileInfoDao.insertFile(any()) }
    }

    @Test
    fun startScan_handlesDeletedFiles() = testScope.runTest {
        // Given a file exists in the database but not on disk
        val deletedFilePath = "/mock/path/deleted.apk"
        val existingEntity = ManagedFileInfoEntity(
            filePath = deletedFilePath,
            appName = "Deleted App",
            packageName = "com.deleted.app",
            versionName = "1.0",
            targetSdk = 30,
            format = "APK",
            fileSize = 12345L,
            previewPath = null,
            isArchive = false
        )
        managedFileInfoDao.insertFile(existingEntity)

        // Given FileScanner returns an empty list (simulating deletion)
        coEvery { fileScanner.scanForInstallableFiles() } returns emptyList()

        // When startScan is called
        fileManagerViewModel.startScan()

        // Then the file should be removed from the database
        val files = fileManagerViewModel.files.first()
        Assert.assertTrue(files.isEmpty())

        coVerify { managedFileInfoDao.deleteFilesByPath(listOf(deletedFilePath)) }
    }

    // Add more tests for updated files, error handling, etc. as needed
}
