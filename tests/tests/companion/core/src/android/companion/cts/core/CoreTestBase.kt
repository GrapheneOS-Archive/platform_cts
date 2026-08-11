package android.companion.cts.core

import android.Manifest
import android.annotation.CallSuper
import android.annotation.UserIdInt
import android.companion.AssociationInfo
import android.companion.CompanionDeviceManager
import android.companion.cts.common.AppHelper
import android.companion.cts.common.TestBase
import android.companion.cts.common.waitFor
import android.net.MacAddress
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

open class CoreTestBase : TestBase() {
    var nearbyPerms = arrayOf(
        Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.NEARBY_WIFI_DEVICES
    )

    protected val testApp = AppHelper(
        instrumentation,
        userId,
        TEST_APP_PACKAGE_NAME,
        TEST_APP_APK_PATH
    )

    protected val testAppDifferentKey = AppHelper(
        instrumentation,
        userId,
        TEST_APP_PACKAGE_NAME,
        TEST_APP_DIFFERENT_KEY_APK_PATH
    )

    @CallSuper
    override fun setUp() {
        super.setUp()

        // Make sure test app is installed.
        with(testApp) {
            if (!isInstalled()) install()
            assertTrue("Test app $packageName is not installed") { isInstalled() }
        }
    }

    protected val NO_OP_LISTENER: CompanionDeviceManager.OnAssociationsChangedListener =
        CompanionDeviceManager.OnAssociationsChangedListener { }

    protected val NO_OP_CALLBACK: CompanionDeviceManager.Callback =
        object : CompanionDeviceManager.Callback() {
            override fun onFailure(error: CharSequence?) = Unit
        }

    protected fun CompanionDeviceManager.getAssociationForPackage(
            @UserIdInt userId: Int,
            packageName: String
    ): List<AssociationInfo> = getAllAssociations(userId).filter {
        it.belongsToPackage(userId, packageName)
    }

    protected fun assertAssociationsAddedFor(app: AppHelper, macAddress: MacAddress) = waitFor {
        withShellPermissionIdentity {
            cdm.getAssociationForPackage(app.userId, app.packageName).stream().anyMatch {
                it.deviceMacAddress == macAddress
            }
        }
    }.let { matched ->
        if (!matched) {
            throw AssertionError("Device $macAddress was not associated with ${app.packageName}.")
        }
    }

    protected fun assertAssociationsRemovedFor(app: AppHelper) = waitFor {
        withShellPermissionIdentity {
            cdm.getAssociationForPackage(app.userId, app.packageName).isEmpty()
        }
    }.let { removed ->
        if (!removed) {
            throw AssertionError("Associations for ${app.packageName} were not removed.")
        }
    }

    protected fun assertRoleGrantedToApp(app: AppHelper, role: String) =
            assertTrue(
                "Role $role should be granted to package ${app.userId}\\${app.packageName}"
            ) {
                waitFor(timeout = 1.seconds, interval = 100.milliseconds) {
                    app.isRoleHolder(role)
                }
            }

    protected fun assertRoleRevokedFromApp(app: AppHelper, role: String) =
            assertTrue(
                "Role $role should be revoked from package ${app.userId}\\${app.packageName}"
            ) {
                waitFor(timeout = 1.seconds, interval = 100.milliseconds) {
                    !app.isRoleHolder(role)
                }
            }
}
