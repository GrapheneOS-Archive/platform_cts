/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package android.media.cts;


/** Holds constants shared between host and device side tests. */
public final class MediaRouterTestConstants {
    public static final String MEDIA_ROUTER_PROVIDER_1_PACKAGE =
            "android.media.router.cts.provider1";
    public static final String MEDIA_ROUTER_PROVIDER_1_APK =
            "CtsMediaRouterHostSideTestProviderApp1.apk";
    public static final String MEDIA_ROUTER_PROVIDER_2_PACKAGE =
            "android.media.router.cts.provider2";
    public static final String MEDIA_ROUTER_PROVIDER_2_APK =
            "CtsMediaRouterHostSideTestProviderApp2.apk";
    public static final String MEDIA_ROUTER_PROVIDER_3_PACKAGE =
            "android.media.router.cts.provider3";
    public static final String MEDIA_ROUTER_PROVIDER_3_APK =
            "CtsMediaRouterHostSideTestProviderApp3.apk";

    public static final String PER_APP_DISCOVERY_PROVIDER_PACKAGE =
            "android.media.router.cts.provider.per_app";
    public static final String PER_APP_DISCOVERY_PROVIDER_APK =
            "CtsMediaRouterHostSideTestProviderPerApp.apk";
    public static final String PER_APP_DISCOVERY_PROVIDER_TEST_CLASS =
            "android.media.router.cts.provider.PerAppDiscoveryDeviceTest";

    public static final String PER_APP_DISCOVERY_CONSUMER_APP1_PACKAGE =
            "android.media.router.cts.consumer.app1";
    public static final String PER_APP_DISCOVERY_CONSUMER_APP1_ACTIVITY =
            "android.media.router.cts.consumer.App1Scanner";
    public static final String PER_APP_DISCOVERY_CONSUMER_APP1_APK =
            "CtsMediaRouterHostSideTestPerAppDiscoveryPrefsConsumer1.apk";

    public static final String PER_APP_DISCOVERY_CONSUMER_APP2_PACKAGE =
            "android.media.router.cts.consumer.app2";
    public static final String PER_APP_DISCOVERY_CONSUMER_APP2_ACTIVITY =
            "android.media.router.cts.consumer.App2Scanner";
    public static final String PER_APP_DISCOVERY_CONSUMER_APP2_APK =
            "CtsMediaRouterHostSideTestPerAppDiscoveryPrefsConsumer2.apk";

    public static final String MEDIA_ROUTER_PROVIDER_WITH_PACKAGE_MANAGER_SPAM_PACKAGE =
            "android.media.router.cts.providerwithpackagemanagerspam";
    public static final String MEDIA_ROUTER_PROVIDER_WITH_PACKAGE_MANAGER_SPAM_APK =
            "CtsMediaRouterHostSideTestProviderWithPackageManagerSpam.apk";
    public static final String MEDIA_ROUTER_PROVIDER_SELF_SCAN_ONLY_PACKAGE =
            "android.media.router.cts.provider_self_scan_only";
    public static final String MEDIA_ROUTER_PROVIDER_SELF_SCAN_ONLY_APK =
            "CtsMediaRouterHostSideTestProviderSelfScanOnlyApp.apk";
    public static final String MEDIA_ROUTER_PROVIDER_REQUIRES_PERMISSIONS_PACKAGE =
            "android.media.router.cts.provider_requires_permissions";
    public static final String MEDIA_ROUTER_PROVIDER_REQUIRES_PERMISSIONS_APK =
            "CtsMediaRouterHostSideTestProviderRequiresPermissionsApp.apk";

    public static final String MEDIA_ROUTER_TEST_PACKAGE =
            "android.media.router.cts.bluetoothpermissionsapp";

    public static final String DEVICE_SIDE_TEST_CLASS =
            "android.media.router.cts.bluetoothpermissionsapp.MediaRouter2DeviceTest";

    public static final String MEDIA_ROUTER_TEST_APK =
            "CtsMediaRouterHostSideTestBluetoothPermissionsApp.apk";

    public static final String MEDIA_ROUTER_TEST_WITH_MODIFY_AUDIO_ROUTING_PACKAGE =
            "android.media.router.cts.modifyaudioroutingapp";
    public static final String MEDIA_ROUTER_TEST_WITH_MODIFY_AUDIO_ROUTING_APK =
            "CtsMediaRouterHostSideTestModifyAudioRoutingApp.apk";
    public static final String DEVICE_SIDE_TEST_CLASS_WITH_MODIFY_AUDIO_ROUTING =
            "android.media.router.cts.modifyaudioroutingapp"
                    + ".MediaRouter2DeviceTestWithModifyAudioRouting";

    public static final String DEVICE_SIDE_TEST_REQUIRED_PERMISSIONS_PACKAGE =
            "android.media.router.cts.required_permissions_app";
    public static final String DEVICE_SIDE_TEST_REQUIRED_PERMISSIONS_APK =
            "CtsMediaRouterHostSideTestRequiredPermissionsApp.apk";
    public static final String DEVICE_SIDE_TEST_REQUIRED_PERMISSIONS_CLASS =
            DEVICE_SIDE_TEST_REQUIRED_PERMISSIONS_PACKAGE
                    + ".MediaRouter2DeviceTestRequiredPermissions";

    public static final String PRIVILEGED_ROUTING_PROVIDER_PACKAGE =
            "android.media.router.cts.privileged_routing_provider";
    public static final String PRIVILEGED_ROUTING_PROVIDER_APK =
            "CtsMediaRouterHostSideTestPrivilegedRoutingApp.apk";

    public static final String NON_PRIVILEGED_ROUTING_PROVIDER_PACKAGE =
            "android.media.router.cts.non_privileged_routing_provider";
    public static final String NON_PRIVILEGED_ROUTING_PROVIDER_APK =
            "CtsMediaRouterHostSideTestNonPrivilegedRoutingApp.apk";

    public static final String PRIVILEGED_ROUTING_DEVICE_SIDE_TEST_CLASS =
            "android.media.router.cts.PrivilegedMediaRoutingDeviceTest";
    public static final String PRIVILEGED_ROUTING_PERMISSION_DEVICE_SIDE_TEST_CLASS =
            "android.media.router.cts.PrivilegedMediaRoutingPermissionDeviceTest";

    public static final String PROXY_MEDIA_ROUTER_WITH_MEDIA_ROUTING_CONTROL_APP_PACKAGE =
            "android.media.router.cts.proxyroutingapp";

    public static final String PROXY_MEDIA_ROUTER_WITH_MEDIA_ROUTING_CONTROL_APP_APK =
            "CtsMediaRouterHostSideTestMediaRoutingControlApp.apk";

    public static final String PROXY_MEDIA_ROUTER_WITH_MEDIA_ROUTING_CONTROL_APP_TEST_CLASS =
            "android.media.router.cts.proxyroutingapp.MediaRouter2DeviceTest";

    public static final String MEDIA_ROUTER_SECONDARY_USER_HELPER_APK =
            "CtsProxyMediaRouterSecondaryUserTestHelperApp.apk";

    public static final String MEDIA_ROUTER_SECONDARY_USER_HELPER_PACKAGE =
            "android.media.router.cts.secondaryusertesthelper";

    public static final String PROXY_MEDIA_ROUTER_WITH_MEDIA_CONTENT_CONTROL_HELPER_APK =
            "CtsProxyMediaRouterTestHelperApp.apk";
    public static final String PROXY_MEDIA_ROUTER_WITH_MEDIA_CONTENT_CONTROL_HELPER_PACKAGE =
            "android.media.router.cts.proxymediacontentcontrolapp";
    public static final String PROXY_MEDIA_ROUTER_WITH_MEDIA_CONTENT_CONTROL_HELPER_TEST_CLASS =
            "android.media.router.cts.proxymediacontentcontrolapp.MediaRouter2DeviceTest";

    public static final String PROXY_MEDIA_ROUTER_SCANNING_TEST_APP_APK =
            "CtsMediaRouterHostSideTestProxyScanningTestApp.apk";
    public static final String PROXY_MEDIA_ROUTER_SCANNING_TEST_APP_PACKAGE =
            "android.media.router.cts.proxy_media_router_scanning_test_app";
    public static final String PROXY_MEDIA_ROUTER_SCANNING_TEST_APP_TEST_CLASS =
            "android.media.router.cts.ScanningActivity";

    public static final String MEDIA_ROUTER2_OSW_PACKAGE_VISIBILITY_ALLOWED_TEST_CLASS =
            "android.media.router.cts.bluetoothpermissionsapp.OutputSwitcherPackageVisibilityTest";
    public static final String MEDIA_ROUTER2_OSW_DEDUPLICATION_IDS_TEST_CLASS =
            "android.media.router.cts.bluetoothpermissionsapp.OutputSwitcherDeduplicationIDsTest";

    public static final String ROUTE_ID_APP_1_ROUTE_1 = "route_1-1";
    public static final String ROUTE_ID_APP_1_ROUTE_2 = "route_1-2";
    public static final String ROUTE_ID_APP_1_ROUTE_3 = "route_1-3";
    public static final String ROUTE_ID_APP_1_ROUTE_4 = "route_1-4";
    public static final String ROUTE_ID_APP_1_ROUTE_5 = "route_1-5";

    public static final String ROUTE_ID_APP_2_ROUTE_1 = "route_2-1";
    public static final String ROUTE_ID_APP_2_ROUTE_2 = "route_2-2";
    public static final String ROUTE_ID_APP_2_ROUTE_3 = "route_2-3";
    public static final String ROUTE_ID_APP_2_ROUTE_4 = "route_2-4";

    public static final String ROUTE_ID_APP_3_ROUTE_1 = "route_3-1";
    public static final String ROUTE_ID_APP_3_ROUTE_2 = "route_3-2";
    public static final String ROUTE_ID_APP_3_ROUTE_3 = "route_3-3";
    public static final String ROUTE_ID_APP_3_ROUTE_4 = "route_3-4";
    public static final String ROUTE_ID_APP_3_ROUTE_5 = "route_3-5";

    public static final String ROUTE_ID_SELF_SCAN_ONLY = "route_self_scan_only";
    public static final String ROUTE_ID_REQUIRES_ONE_PERMISSION = "route_requires_one_permission";
    public static final String ROUTE_ID_REQUIRES_ANY_PERMISSION_SET =
            "route_requires_any_permission_set";

    public static final String ROUTE_ID_VISIBILITY_RESTRICTED = "route_visibility_restricted";
    public static final String ROUTE_ID_RESTRICTED_ALLOW_PRIVILEGED = "route_allow_privileged";
    public static final String ROUTE_ID_RESTRICTED_OTHER_PACKAGE = "route_other_package_restricted";

    public static final String ROUTE_ID_OSW_PACKAGE_RESTRICTED_TO_BT_APP =
            "osw_pkg_restricted_to_bt_app";
    public static final String ROUTE_ID_OSW_DEDUPLICATION_PROVIDER_2 =
            "route_id_osw_deduplication_provider_2";
    public static final String ROUTE_ID_OSW_DEDUPLICATION_PROVIDER_3 =
            "route_id_osw_deduplication_provider_3";
    public static final String ROUTE_ID_OSW_DEDUPLICATION_SAME_PROVIDER_SYSTEM =
            "route_id_osw_deduplication_same_provider_system";
    public static final String ROUTE_ID_OSW_DEDUPLICATION_SAME_PROVIDER_NON_SYSTEM =
            "route_id_osw_deduplication_same_provider_non_system";
    public static final String ROUTE_ID_OSW_DIFFERENT_DEDUPLICATION_ID_SAME_NAME_1 =
            "route_id_osw_different_deduplication_id_same_name_1";
    public static final String ROUTE_ID_OSW_DIFFERENT_DEDUPLICATION_ID_SAME_NAME_2 =
            "route_id_osw_different_deduplication_id_same_name_2";

    public static final String ROUTE_NAME_1 = "route 1";
    public static final String ROUTE_NAME_2 = "route 2";
    public static final String ROUTE_NAME_3 = "route 3";
    public static final String ROUTE_NAME_4 = "route 4";
    public static final String ROUTE_NAME_5 = "route 5";
    public static final String ROUTE_NAME_SELF_SCAN_ONLY = "self_scan_only_route";
    public static final String ROUTE_NAME_REQUIRES_ONE_PERMISSION = "requires_one_permission_route";
    public static final String ROUTE_NAME_REQUIRES_ANY_PERMISSION_SET =
            "requires_any_permission_set_route";

    public static final String ROUTE_NAME_VISIBILITY_RESTRICTED = "visibility_restricted_route";
    public static final String ROUTE_NAME_RESTRICTED_ALLOW_PRIVILEGED = "allow_privileged_route";
    public static final String ROUTE_NAME_RESTRICTED_OTHER_PACKAGE =
            "other_package_restricted_route";
    public static final String ROUTE_NAME_OSW_PACKAGE_RESTRICTED_TO_BT_APP =
            "osw_restricted_to_bt_app_route";
    public static final String ROUTE_NAME_OSW_DEDUPLICATION_PROVIDER_2 = "deduplication_provider_2";
    public static final String ROUTE_NAME_OSW_DEDUPLICATION_PROVIDER_3 = "deduplication_provider_3";
    public static final String ROUTE_NAME_OSW_DEDUPLICATION_SAME_PROVIDER_SYSTEM =
            "route_name_osw_deduplication_same_provider_system";
    public static final String ROUTE_NAME_OSW_DEDUPLICATION_SAME_PROVIDER_NON_SYSTEM =
            "route_name_osw_deduplication_same_provider_non_system";
    public static final String ROUTE_NAME_OSW_DIFFERENT_DEDUPLICATION_ID_SAME_NAME =
            "route_name_osw_different_deduplication_id_same_name";

    public static final String NON_EXISTENT_PACKAGE = "android.media.router.cts.nonexistentpackage";

    public static final String ROUTE_DEDUPLICATION_ID_1 = "dedup_id_1";
    public static final String ROUTE_DEDUPLICATION_ID_2 = "dedup_id_2";
    public static final String ROUTE_DEDUPLICATION_ID_3 = "dedup_id_3";

    public static final String FEATURE_SAMPLE = "android.media.cts.FEATURE_SAMPLE";
    public static final String FEATURE_ACTIVE_SCAN_ONLY = "android.media.cts.ACTIVE_SCAN_ONLY";

    public static final String TARGET_USER_ID_KEY = "TARGET_USER_ID_KEY";

    // These all need to be runtime grantable/revocable.
    public static final String REQUIRED_PERMISSIONS_SET_1_1 =
            "android.permission.ACCESS_BACKGROUND_LOCATION";
    public static final String REQUIRED_PERMISSIONS_SET_2_1 =
            "android.permission.ACCESS_FINE_LOCATION";
    public static final String REQUIRED_PERMISSIONS_SET_2_2 =
            "android.permission.ACCESS_MEDIA_LOCATION";
    public static final String REQUIRED_PERMISSIONS_SET_3_1 = "android.permission.READ_MEDIA_AUDIO";
    public static final String REQUIRED_PERMISSIONS_SET_3_2 = "android.permission.READ_MEDIA_VIDEO";
    public static final String REQUIRED_PERMISSIONS_SET_3_3 =
            "android.permission.READ_MEDIA_IMAGES";
    public static final String REQUIRED_PERMISSION_LOCAL_NETWORK =
            "android.permission.ACCESS_LOCAL_NETWORK";

    public static final String OSW_COMMON_DEDUPLICATION_ID_ACROSS_PROVIDER =
            "osw_common_deduplication_id_across_provider";
    public static final String OSW_COMMON_DEDUPLICATION_ID_SAME_PROVIDER =
            "osw_common_deduplication_id_same_provider";
    public static final String OSW_DIFFERENT_DEDUPLICATION_ID_SAME_NAME_1 =
            "osw_different_deduplication_id_same_name_1";
    public static final String OSW_DIFFERENT_DEDUPLICATION_ID_SAME_NAME_2 =
            "osw_different_deduplication_id_same_name_2";

    public static final String SYSTEM_UI_PACKAGE = "com.android.systemui";

    private MediaRouterTestConstants() {
        // Private to prevent instantiation.
    }
}
