package `in`.hridayan.ashell.core.shizuku.data

import `in`.hridayan.ashell.core.shizuku.domain.ShizukuClientToken
import `in`.hridayan.ashell.core.shizuku.domain.ShizukuServiceError
import `in`.hridayan.ashell.core.shizuku.domain.ShizukuUninstallOutcome
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuUninstallPackageTest {

    @Test
    fun `uninstallPackage returns parsed outcome and forwards exact arguments to helper`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val gateway = FakeShizukuGateway()
        var captured: Array<Any>? = null
        val helper = FakeShellUserService().apply {
            onUninstallPackage = { pkg, userId, keepData, versionCode ->
                captured = arrayOf(pkg, userId, keepData, versionCode)
                "0:Success"
            }
        }
        val connector = ShizukuUserServiceConnector(gateway, FakeHelperPolicy(), TestDispatchers(dispatcher))
        val runner = createRunner(connector, dispatcher)

        val deferred = async { runner.uninstallPackage("com.google.android.calendar", 0, true, 42L) }
        testScheduler.runCurrent()
        gateway.connect(helper)
        val result = deferred.await()

        assertEquals(Result.success(ShizukuUninstallOutcome(true, "Success")), result)
        assertEquals(listOf("com.google.android.calendar", 0, true, 42L), captured?.toList())
    }

    @Test
    fun `uninstallPackage decodes failure prefix accurately`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val gateway = FakeShizukuGateway()
        val helper = FakeShellUserService().apply {
            onUninstallPackage = { _, _, _, _ -> "1:Failure [DELETE_FAILED_OWNER_BLOCKED]" }
        }
        val connector = ShizukuUserServiceConnector(gateway, FakeHelperPolicy(), TestDispatchers(dispatcher))
        val runner = createRunner(connector, dispatcher)

        val deferred = async { runner.uninstallPackage("com.example.locked", 0, false, -1L) }
        testScheduler.runCurrent()
        gateway.connect(helper)
        val result = deferred.await()

        assertEquals(
            Result.success(ShizukuUninstallOutcome(false, "Failure [DELETE_FAILED_OWNER_BLOCKED]")),
            result
        )
    }

    @Test
    fun `uninstallPackage fails cleanly when Shizuku permission is missing`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val gateway = FakeShizukuGateway(permissionGranted = false)
        val connector = ShizukuUserServiceConnector(gateway, FakeHelperPolicy(), TestDispatchers(dispatcher))
        val runner = createRunner(connector, dispatcher)

        val result = runner.uninstallPackage("com.example.app", 0, false, -1L)
        assertTrue(result.exceptionOrNull() is ShizukuServiceError.PermissionDenied)
    }

    private fun createRunner(
        connector: ShizukuUserServiceConnector,
        dispatcher: TestDispatcher
    ) = ShizukuCommandRunnerImpl(
        connector = connector,
        processFactory = RemoteProcessFactory { error("not expected") },
        legacyStarter = LegacyProcessStarter { _, _, _ -> error("not expected") },
        clientToken = ShizukuClientToken(FakeBinder()),
        dispatchers = TestDispatchers(dispatcher)
    )
}
