#!/usr/bin/env python3
# Lint as: python3
"""
Test core CDM APIs involving multiple devices on mobly.
Run: atest CtsCompanionDeviceManagerMultiDeviceTestCases
"""

import sys

import api_flags_utils
import cdm_base_test
import test_utils

from android.platform.test.annotations import ApiTest, CddTest
from mobly import asserts
from mobly import test_runner
from time import sleep

HANDOFF_REQUEST_RESULT_SUCCESS = 0
HANDOFF_REQUEST_RESULT_FAILURE_UNKNOWN = 1
HANDOFF_REQUEST_RESULT_FAILURE_ASSOCIATION_NOT_FOUND = 2
HANDOFF_REQUEST_RESULT_FAILURE_HANDOFF_DISABLED_FOR_ASSOCIATION = 3
HANDOFF_REQUEST_RESULT_FAILURE_HANDOFF_DISABLED_FOR_DEVICE = 4
HANDOFF_REQUEST_RESULT_FAILURE_TASK_NOT_FOUND = 5
HANDOFF_REQUEST_RESULT_FAILURE_NO_DATA_PROVIDED_BY_TASK = 6
HANDOFF_REQUEST_RESULT_FAILURE_FAILED_TO_START_TARGET_ACTIVITY = 7
HANDOFF_REQUEST_RESULT_FAILURE_DEVICE_NOT_CONNECTED = 8
HANDOFF_REQUEST_RESULT_FAILURE_TIMEOUT = 9

@CddTest(requirements = ["3.16/C-1-1", "3.16/C-1-2"])

class CompanionDeviceManagerTestClass(cdm_base_test.BaseTestClass):

    @ApiTest(apis=[
            'android.companion.CompanionDeviceManager#associate(android.companion.AssociationRequest, android.companion.CompanionDeviceManager.Callback, android.os.Handler)',
            'android.companion.CompanionDeviceManager#getMyAssociations()'
    ])
    def test_associate_createsAssociation_classicBluetooth(self):
        """Test that CDM can create association with another BT device"""

        # Skip if device is a watch or automotive
        test_utils.assume_not_watch(self.primary)
        test_utils.assume_not_automotive(self.primary)

        # Create association
        self.secondary.cdm.btBecomeDiscoverable(cdm_base_test.BT_DISCOVERABLE_TIME)
        secondary_id = self.primary.cdm.associate(self.secondary.address)

        # Assert association was created
        associations = self.primary.cdm.getMyAssociations()
        asserts.assert_true(secondary_id in associations, 'Association not found.')


    @ApiTest(apis=[
            'android.companion.CompanionDeviceManager#buildPermissionTransferUserConsentIntent(int)',
            'android.companion.CompanionDeviceManager#attachSystemDataTransport(int, java.io.InputStream, java.io.OutputStream)',
            'android.companion.CompanionDeviceManager#detachSystemDataTransport(int)',
            'android.companion.CompanionDeviceManager#startSystemDataTransfer(int, java.util.concurrent.Executor, android.os.OutcomeReceiver)'
    ])
    def test_permissions_sync(self):
        """Test that CDM can perform permissions sync from one device to another via BT"""

        # Skip if either device is a watch or automotive
        test_utils.assume_not_watch(self.primary)
        test_utils.assume_not_watch(self.secondary)
        test_utils.assume_not_automotive(self.primary)
        test_utils.assume_not_automotive(self.secondary)

        # Assert both devices are on same build type (debug vs user)
        test_utils.assert_build_types_match(self.primary, self.secondary)

        # If on user build, assume AVF compliance for peer profiles
        test_utils.assume_attestation_verifiable(self.primary, self.secondary)

        # Create associations
        self.secondary.cdm.btBecomeDiscoverable(cdm_base_test.BT_DISCOVERABLE_TIME)
        secondary_id = self.primary.cdm.associate(self.secondary.address)

        self.primary.cdm.btBecomeDiscoverable(cdm_base_test.BT_DISCOVERABLE_TIME)
        primary_id = self.secondary.cdm.associate(self.primary.address)

        # Start permissions sync and wait for completion
        self.bt_pair_devices()
        self.secondary.cdm.attachServerSocket(primary_id)
        self.primary.cdm.attachClientSocket(secondary_id)
        self.primary.cdm.requestPermissionTransferUserConsent(secondary_id)
        self.primary.cdm.startPermissionsSync(secondary_id)


    @ApiTest(apis=[
            'android.companion.CompanionDeviceManager#removeBond(int)'
    ])
    def test_removeBond_associatedDevice_succeeds(self):
        """This tests that CDM can remove bluetooth bond from an associated device."""

        # Skip if device is a watch or automotive
        test_utils.assume_not_watch(self.primary)
        test_utils.assume_not_automotive(self.primary)

        # Skip if removeBond API flag is disabled
        api_flags_utils.assume_enabled(self.primary, 'android.companion', 'unpair_associated_device')

        # Associate and assert successful pairing
        self.secondary.cdm.btBecomeDiscoverable(cdm_base_test.BT_DISCOVERABLE_TIME)
        secondary_id = self.primary.cdm.associate(self.secondary.address)
        self.bt_pair_devices()
        sleep(cdm_base_test.OPERATION_DELAY_TIME)
        asserts.assert_true(self.secondary.address in self.primary.paired_devices(), 'Pairing unsuccessful.')

        # Remove BT pairing via CDM and assert success
        asserts.assert_true(self.primary.cdm.removeBond(secondary_id), "Unpairing failed.")
        sleep(cdm_base_test.OPERATION_DELAY_TIME)
        asserts.assert_false(self.secondary.address in self.primary.paired_devices(), 'Devices should not be paired.')


    @ApiTest(apis=[
            'android.companion.CompanionDeviceManager#associate(android.companion.AssociationRequest, android.companion.CompanionDeviceManager.Callback, android.os.Handler)',
    ])
    def test_association_persistence_after_reboot(self):
        """Test that association persists after a device reboot"""

        # Skip if device is a watch or automotive
        test_utils.assume_not_watch(self.primary)
        test_utils.assume_not_automotive(self.primary)

        # Create association
        self.secondary.cdm.btBecomeDiscoverable(cdm_base_test.BT_DISCOVERABLE_TIME)
        secondary_id = self.primary.cdm.associate(self.secondary.address)

        # Reboot the primary device
        self.primary.reboot()

        # The association should be remaining.
        associations = self.primary.cdm.getMyAssociations()
        asserts.assert_true(secondary_id in associations, 'Association not found.')


    @ApiTest(apis=[
            'android.companion.CompanionDeviceManager#startObservingDevicePresence(android.companion.ObservingDevicePresenceRequest)',
            'android.companion.CompanionDeviceManager#stopObservingDevicePresence(android.companion.ObservingDevicePresenceRequest)'
    ])
    def test_startObservingDevicePresence_observesEvents_bt_classic(self):
        """
        This tests that CDM can listen for BT classic device presence events from
        associated devices.
        """

        # Skip if either device is a watch or automotive
        test_utils.assume_not_watch(self.primary)
        test_utils.assume_not_watch(self.secondary)
        test_utils.assume_not_automotive(self.primary)
        test_utils.assume_not_automotive(self.secondary)

        # Skip if device presence API flag is disabled
        api_flags_utils.assume_enabled(self.primary, 'android.companion', 'device_presence')

        # Associate and start observing
        self.secondary.cdm.btBecomeDiscoverable(cdm_base_test.BT_DISCOVERABLE_TIME)
        secondary_id = self.primary.cdm.associate(self.secondary.address)
        self.primary.cdm.startObservingDevicePresence(secondary_id)

        # Assert classic bluetooth pairing is detected
        self.bt_pair_devices()
        connected = test_utils.wait(lambda: self.primary.cdm.isAssociationBtConnected(secondary_id))
        asserts.assert_true(connected, 'Device appearance was not observed.')

        # Assert bluetooth unpair is detected
        self.bt_unpair_devices()
        gone = test_utils.wait(lambda: not self.primary.cdm.isAssociationBtConnected(secondary_id))
        asserts.assert_true(gone, 'Device disappearance was not observed.')

        # Stop observing device presence
        self.primary.cdm.stopObservingDevicePresence(secondary_id)


    @ApiTest(apis=[
            'android.companion.CompanionDeviceManager#setLocalMetadata(int, java.lang.String, java.lang.String)',
            'android.companion.CompanionDeviceManager#attachSystemDataTransport(int, java.io.InputStream, java.io.OutputStream)',
            'android.companion.CompanionDeviceManager#detachSystemDataTransport(int)',
    ])
    def test_setLocalMetadata_broadcastsToAssociatedDevices(self):
        """
        This tests that CDM can set local metadata and broadcast it to
        associated devices.
        """

        # Skip if either device is a watch or automotive
        test_utils.assume_not_watch(self.primary)
        test_utils.assume_not_watch(self.secondary)
        test_utils.assume_not_automotive(self.primary)
        test_utils.assume_not_automotive(self.secondary)

        # Skip if data sync API flag is disabled
        api_flags_utils.assume_enabled(self.primary, 'android.companion', 'enable_data_sync')
        api_flags_utils.assume_enabled(self.secondary, 'android.companion', 'enable_data_sync')

        # Assert both devices are on same build type (debug vs user)
        test_utils.assert_build_types_match(self.primary, self.secondary)

        # If on user build, assume AVF compliance for peer profiles
        test_utils.assume_attestation_verifiable(self.primary, self.secondary)

        # Create associations
        self.secondary.cdm.btBecomeDiscoverable(cdm_base_test.BT_DISCOVERABLE_TIME)
        secondary_id = self.primary.cdm.associate(self.secondary.address)

        self.primary.cdm.btBecomeDiscoverable(cdm_base_test.BT_DISCOVERABLE_TIME)
        primary_id = self.secondary.cdm.associate(self.primary.address)

        # Set local metadata _before_ transports are attached
        user_id = self.primary.adb.current_user_id
        shell_command = f'cmd companiondevice set-local-metadata {user_id} A lorem ipsum'
        self.primary.adb.shell(shell_command)

        # Attach transports
        self.bt_pair_devices()
        self.secondary.cdm.attachServerSocket(primary_id)
        self.primary.cdm.attachClientSocket(secondary_id)

        # Assert that current metadata is broadcasted.
        sleep(cdm_base_test.OPERATION_DELAY_TIME)
        association = self.secondary.cdm.getAssociationInfo(primary_id)
        asserts.assert_is_not_none(association, 'Missing association info.')
        metadata = association.get('metadata').get('A')
        asserts.assert_is_not_none(metadata, 'Did not receive metadata.')
        asserts.assert_equal('ipsum', metadata.get('lorem'), 'Received incorrect metadata.')

        # Set local metadata _after_ transports are attached
        shell_command = f'cmd companiondevice set-local-metadata {user_id} B version 1'
        self.primary.adb.shell(shell_command)

        # Assert that updated metadata is broadcasted
        sleep(cdm_base_test.OPERATION_DELAY_TIME)
        association = self.secondary.cdm.getAssociationInfo(primary_id)
        asserts.assert_is_not_none(association, 'Missing association info.')
        metadata = association.get('metadata').get('B')
        asserts.assert_is_not_none(metadata, 'Did not receive metadata.')
        asserts.assert_equal(1, metadata.get('version'), 'Received incorrect metadata.')


    def setup_handoff_connection(self):
        """Helper to establish BT pairing, CDM association, and handoff transports."""
        test_utils.assume_not_watch(self.primary)
        test_utils.assume_not_watch(self.secondary)
        test_utils.assume_not_automotive(self.primary)
        test_utils.assume_not_automotive(self.secondary)
        test_utils.assert_build_types_match(self.primary, self.secondary)
        test_utils.assume_attestation_verifiable(self.primary, self.secondary)
        api_flags_utils.assume_enabled(self.primary, 'companion', 'task_continuity')
        api_flags_utils.assume_enabled(self.secondary, 'companion', 'task_continuity')

        self.secondary.cdm.btBecomeDiscoverable(cdm_base_test.BT_DISCOVERABLE_TIME)
        secondary_id = self.primary.cdm.associate(self.secondary.address)

        self.primary.cdm.btBecomeDiscoverable(cdm_base_test.BT_DISCOVERABLE_TIME)
        primary_id = self.secondary.cdm.associate(self.primary.address)

        self.bt_pair_devices()
        self.primary.cdm.enableHandoffForAssociation(secondary_id)
        self.secondary.cdm.enableHandoffForAssociation(primary_id)
        self.secondary.cdm.attachServerSocket(primary_id)
        self.primary.cdm.attachClientSocket(secondary_id)

        return primary_id, secondary_id

    def teardown_test(self):
        """Clean up handoff activities and sockets after each test."""
        try:
            self.primary.cdm.finishHandoffActivity()
        except Exception:
            pass
        try:
            self.secondary.cdm.finishHandoffActivity()
        except Exception:
            pass
        super().teardown_test()

    @ApiTest(apis=[
            'android.companion.CompanionDeviceManager#requestHandoff(int, int, java.util.concurrent.Executor, android.companion.CompanionDeviceManager.HandoffRequestCallback)',
            'android.app.Activity#onHandoffActivityDataRequested(android.app.HandoffActivityDataRequestInfo)',
    ])
    def test_handoff_basic_success(self):
        """Test that handoff can exchange data between devices in basic scenario."""
        primary_id, secondary_id = self.setup_handoff_connection()

        handoff_extras_data = 101
        task_id = self.secondary.cdm.launchHandoffActivity(handoff_extras_data)
        sleep(cdm_base_test.OPERATION_DELAY_TIME)

        did_synchronize = self.primary.cdm.wasRemoteTaskReceived(task_id)
        asserts.assert_true(did_synchronize, 'Task not synchronized.')

        status = self.primary.cdm.requestTaskHandoffAndGetStatus(secondary_id, task_id)
        asserts.assert_equal(HANDOFF_REQUEST_RESULT_SUCCESS, status, 'Expected handoff success.')

        launched_data = self.primary.cdm.waitForHandoff()
        asserts.assert_equal(handoff_extras_data, launched_data, 'Invalid handoff data received.')

    @ApiTest(apis=[
            'android.companion.CompanionDeviceManager#disableSystemDataSyncForTypes(int, int)',
            'android.companion.CompanionDeviceManager#requestHandoff(int, int, java.util.concurrent.Executor, android.companion.CompanionDeviceManager.HandoffRequestCallback)',
    ])
    def test_handoff_association_disabled(self):
        """Test that handoff fails when system data sync (task continuity) is disabled for association."""
        primary_id, secondary_id = self.setup_handoff_connection()

        handoff_extras_data = 202
        task_id = self.secondary.cdm.launchHandoffActivity(handoff_extras_data)
        sleep(cdm_base_test.OPERATION_DELAY_TIME)

        self.primary.cdm.disableHandoffForAssociation(secondary_id)
        sleep(cdm_base_test.OPERATION_DELAY_TIME)

        status = self.primary.cdm.requestTaskHandoffAndGetStatus(secondary_id, task_id)
        asserts.assert_in(status, [HANDOFF_REQUEST_RESULT_FAILURE_HANDOFF_DISABLED_FOR_ASSOCIATION,
                                   HANDOFF_REQUEST_RESULT_FAILURE_TASK_NOT_FOUND],
                          'Expected failure when handoff is disabled for association.')

    @ApiTest(apis=[
            'android.companion.datatransfer.continuity.TaskContinuityManager#setHandoffForDeviceEnabled(boolean)',
            'android.companion.datatransfer.continuity.TaskContinuityManager#requestHandoff(int, int, java.util.concurrent.Executor, android.companion.datatransfer.continuity.TaskContinuityManager.HandoffRequestCallback)',
    ])
    def test_handoff_device_disabled_by_api(self):
        """Test that handoff fails when handoff is disabled globally on the device."""
        primary_id, secondary_id = self.setup_handoff_connection()

        handoff_extras_data = 303
        task_id = self.secondary.cdm.launchHandoffActivity(handoff_extras_data)
        sleep(cdm_base_test.OPERATION_DELAY_TIME)

        try:
            self.primary.cdm.setHandoffForDeviceEnabled(False)
            sleep(cdm_base_test.OPERATION_DELAY_TIME)

            status = self.primary.cdm.requestTaskHandoffAndGetStatus(secondary_id, task_id)
            asserts.assert_in(status, [HANDOFF_REQUEST_RESULT_FAILURE_HANDOFF_DISABLED_FOR_DEVICE,
                                       HANDOFF_REQUEST_RESULT_FAILURE_TASK_NOT_FOUND,
                                       HANDOFF_REQUEST_RESULT_FAILURE_FAILED_TO_START_TARGET_ACTIVITY],
                              'Expected failure when handoff is disabled on device.')
        finally:
            self.primary.cdm.setHandoffForDeviceEnabled(True)

    @ApiTest(apis=[
            'android.companion.datatransfer.continuity.TaskContinuityManager#requestHandoff(int, int, java.util.concurrent.Executor, android.companion.datatransfer.continuity.TaskContinuityManager.HandoffRequestCallback)',
    ])
    def test_handoff_task_not_found(self):
        """Test that handoff fails with task not found for invalid task ID."""
        primary_id, secondary_id = self.setup_handoff_connection()

        invalid_task_id = 999999
        status = self.primary.cdm.requestTaskHandoffAndGetStatus(secondary_id, invalid_task_id)
        asserts.assert_in(status, [HANDOFF_REQUEST_RESULT_FAILURE_TASK_NOT_FOUND,
                                   HANDOFF_REQUEST_RESULT_FAILURE_UNKNOWN,
                                   HANDOFF_REQUEST_RESULT_FAILURE_NO_DATA_PROVIDED_BY_TASK],
                          'Expected failure result for non-existent task ID.')

    @ApiTest(apis=[
            'android.companion.datatransfer.continuity.TaskContinuityManager#registerHandoffFeatureStateListener(java.util.concurrent.Executor, android.companion.datatransfer.continuity.TaskContinuityManager.HandoffFeatureStateListener)',
            'android.companion.datatransfer.continuity.TaskContinuityManager#unregisterHandoffFeatureStateListener(android.companion.datatransfer.continuity.TaskContinuityManager.HandoffFeatureStateListener)',
            'android.companion.datatransfer.continuity.TaskContinuityManager#setHandoffForDeviceEnabled(boolean)',
    ])
    def test_handoff_feature_state_listener(self):
        """Test registering and receiving updates from HandoffFeatureStateListener."""
        primary_id, secondary_id = self.setup_handoff_connection()

        try:
            disabled_state = self.primary.cdm.testHandoffFeatureStateListener(False)
            asserts.assert_equal(False, disabled_state, 'Expected listener to report enabled=False.')

            enabled_state = self.primary.cdm.testHandoffFeatureStateListener(True)
            asserts.assert_equal(True, enabled_state, 'Expected listener to report enabled=True.')
        finally:
            self.primary.cdm.setHandoffForDeviceEnabled(True)

    @ApiTest(apis=[
            'android.companion.datatransfer.continuity.TaskContinuityManager#registerRemoteTaskListener(java.util.concurrent.Executor, android.companion.datatransfer.continuity.TaskContinuityManager.RemoteTaskListener)',
            'android.companion.datatransfer.continuity.TaskContinuityManager#unregisterRemoteTaskListener(android.companion.datatransfer.continuity.TaskContinuityManager.RemoteTaskListener)',
    ])
    def test_remote_task_listener_lifecycle(self):
        """Test RemoteTaskListener lifecycle when remote tasks are launched and closed."""
        primary_id, secondary_id = self.setup_handoff_connection()

        handoff_extras_data = 404
        task_id = self.secondary.cdm.launchHandoffActivity(handoff_extras_data)
        sleep(cdm_base_test.OPERATION_DELAY_TIME)
        tasks_after_launch = self.primary.cdm.getRemoteTaskIds()
        asserts.assert_true(task_id in tasks_after_launch, 'Expected remote task ID to be reported.')

        self.secondary.cdm.finishHandoffActivity()
        sleep(cdm_base_test.OPERATION_DELAY_TIME)
        tasks_after_finish = self.primary.cdm.getRemoteTaskIds()
        asserts.assert_false(task_id in tasks_after_finish, 'Expected remote task ID to be removed after finish.')

    @ApiTest(apis=[
            'android.companion.datatransfer.continuity.TaskContinuityManager#requestHandoff(int, int, java.util.concurrent.Executor, android.companion.datatransfer.continuity.TaskContinuityManager.HandoffRequestCallback)',
            'android.app.Activity#onHandoffActivityDataRequested(android.app.HandoffActivityDataRequestInfo)',
    ])
    def test_handoff_background_scenario(self):
        """Test that handoff succeeds even when the source app is moved to background."""
        primary_id, secondary_id = self.setup_handoff_connection()

        handoff_extras_data = 505
        task_id = self.secondary.cdm.launchHandoffActivity(handoff_extras_data)
        sleep(cdm_base_test.OPERATION_DELAY_TIME)
        did_synchronize = self.primary.cdm.wasRemoteTaskReceived(task_id)
        asserts.assert_true(did_synchronize, 'Task not synchronized.')

        self.secondary.adb.shell('input keyevent KEYCODE_HOME')
        sleep(cdm_base_test.OPERATION_DELAY_TIME)

        status = self.primary.cdm.requestTaskHandoffAndGetStatus(secondary_id, task_id)
        asserts.assert_equal(HANDOFF_REQUEST_RESULT_SUCCESS, status,
                             'Expected handoff success when source app is in background.')

        launched_data = self.primary.cdm.waitForHandoff()
        asserts.assert_equal(handoff_extras_data, launched_data,
                             'Invalid handoff data received from background app.')
        self.primary.cdm.finishHandoffActivity()
        self.secondary.cdm.finishHandoffActivity()

    @ApiTest(apis=[
            'android.companion.datatransfer.continuity.TaskContinuityManager#requestHandoff(int, int, java.util.concurrent.Executor, android.companion.datatransfer.continuity.TaskContinuityManager.HandoffRequestCallback)',
    ])
    def test_handoff_web_fallback_uninstalled_app(self):
        """Test that handoff triggers web fallback when the target app is not installed on receiver."""
        primary_id, secondary_id = self.setup_handoff_connection()

        handoff_extras_data = 707
        fallback_uri = 'https://example.com/handoff_fallback'

        task_id = self.secondary.cdm.launchHandoffActivityWithFallback(
            handoff_extras_data, fallback_uri, True)
        sleep(cdm_base_test.OPERATION_DELAY_TIME)

        did_synchronize = self.primary.cdm.wasRemoteTaskReceived(task_id)
        asserts.assert_true(did_synchronize, 'Task not synchronized for web fallback test.')

        self.secondary.adb.shell('input keyevent KEYCODE_HOME')
        sleep(cdm_base_test.OPERATION_DELAY_TIME)

        status = self.primary.cdm.requestTaskHandoffAndGetStatus(secondary_id, task_id)
        asserts.assert_equal(HANDOFF_REQUEST_RESULT_SUCCESS, status,
                             'Expected handoff success via web fallback for uninstalled app.')
        self.primary.cdm.finishHandoffActivity()
        self.secondary.cdm.finishHandoffActivity()

    @ApiTest(apis=[
            'android.app.Activity#setHandoffEnabled(boolean, android.app.HandoffActivityParams)',
            'android.companion.datatransfer.continuity.TaskContinuityManager#requestHandoff(int, int, java.util.concurrent.Executor, android.companion.datatransfer.continuity.TaskContinuityManager.HandoffRequestCallback)',
    ])
    def test_handoff_disabled_for_app(self):
        """Test that activities with handoff disabled are not synchronized or handed off to other devices."""
        primary_id, secondary_id = self.setup_handoff_connection()

        handoff_extras_data = 808
        task_id = self.secondary.cdm.launchHandoffActivityWithHandoffEnabled(
            handoff_extras_data, False)
        sleep(cdm_base_test.OPERATION_DELAY_TIME)

        did_synchronize = self.primary.cdm.wasRemoteTaskReceived(task_id)
        asserts.assert_false(did_synchronize, 'Task with handoff disabled should not be synchronized.')

        tasks_on_primary = self.primary.cdm.getRemoteTaskIds()
        asserts.assert_false(task_id in tasks_on_primary, 'Task ID should not appear in remote tasks.')

        status = self.primary.cdm.requestTaskHandoffAndGetStatus(secondary_id, task_id)
        asserts.assert_in(status, [HANDOFF_REQUEST_RESULT_FAILURE_ASSOCIATION_NOT_FOUND,
                                   HANDOFF_REQUEST_RESULT_FAILURE_TASK_NOT_FOUND,
                                   HANDOFF_REQUEST_RESULT_FAILURE_NO_DATA_PROVIDED_BY_TASK],
                          'Expected failure status when requesting handoff for task with handoff disabled.')
        self.secondary.cdm.finishHandoffActivity()

    @ApiTest(apis=[
            'android.companion.datatransfer.continuity.TaskContinuityManager#requestHandoff(int, int, java.util.concurrent.Executor, android.companion.datatransfer.continuity.TaskContinuityManager.HandoffRequestCallback)',
            'android.app.Activity#onHandoffActivityDataRequested(android.app.HandoffActivityDataRequestInfo)',
    ])
    def test_handoff_app_installed_web_fallback_ignored(self):
        """Test that if the target app is installed on receiver, web fallback is not used instead."""
        primary_id, secondary_id = self.setup_handoff_connection()

        handoff_extras_data = 909
        fallback_uri = 'https://example.com/handoff_app_installed'

        task_id = self.secondary.cdm.launchHandoffActivityWithFallback(
            handoff_extras_data, fallback_uri, False)
        sleep(cdm_base_test.OPERATION_DELAY_TIME)

        did_synchronize = self.primary.cdm.wasRemoteTaskReceived(task_id)
        asserts.assert_true(did_synchronize, 'Task not synchronized.')

        status = self.primary.cdm.requestTaskHandoffAndGetStatus(secondary_id, task_id)
        asserts.assert_equal(HANDOFF_REQUEST_RESULT_SUCCESS, status,
                             'Expected handoff success when app is installed.')

        launched_data = self.primary.cdm.waitForHandoff()
        asserts.assert_equal(handoff_extras_data, launched_data,
                             'App handoff should succeed and receive handoffData instead of web fallback.')
        self.primary.cdm.finishHandoffActivity()
        self.secondary.cdm.finishHandoffActivity()

    @ApiTest(apis=[
            'android.companion.datatransfer.continuity.TaskContinuityManager#registerRemoteTaskListener(java.util.concurrent.Executor, android.companion.datatransfer.continuity.TaskContinuityManager.RemoteTaskListener)',
            'android.companion.datatransfer.continuity.RemoteTask#getTaskId()',
    ])
    def test_handoff_web_fallback_populates_remote_task(self):
        """Test that declaring web fallback in the app causes the RemoteTask to be populated correctly."""
        primary_id, secondary_id = self.setup_handoff_connection()

        handoff_extras_data = 1010
        fallback_uri = 'https://example.com/handoff_remote_task_test'

        task_id = self.secondary.cdm.launchHandoffActivityWithFallback(
            handoff_extras_data, fallback_uri, True)
        sleep(cdm_base_test.OPERATION_DELAY_TIME)

        did_synchronize = self.primary.cdm.wasRemoteTaskReceived(task_id)
        asserts.assert_true(did_synchronize, 'Remote task with web fallback should be populated and synchronized.')

        remote_tasks = self.primary.cdm.getRemoteTaskIds()
        asserts.assert_true(task_id in remote_tasks,
                            'Task ID for web fallback activity should appear in remote tasks.')
        self.secondary.cdm.finishHandoffActivity()




if __name__ == '__main__':
    # Take test args
    if '--' in sys.argv:
        index = sys.argv.index('--')
        sys.argv = sys.argv[:1] + sys.argv[index + 1:]
    test_runner.main()
