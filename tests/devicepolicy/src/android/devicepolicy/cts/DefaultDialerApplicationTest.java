/*
 * Copyright (C) 2023 The Android Open Source Project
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

package android.devicepolicy.cts;

import static android.content.pm.PackageManager.FEATURE_TELEPHONY;

import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpc;
import static com.android.bedstead.testapps.TestAppsDeviceStateExtensionsKt.testApps;
import static com.android.queryable.queries.ActivityQuery.activity;
import static com.android.queryable.queries.IntentFilterQuery.intentFilter;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeTrue;

import android.app.admin.RemoteDevicePolicyManager;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.telecom.TelecomManager;
import android.telephony.TelephonyManager;

import com.android.bedstead.enterprise.annotations.CanSetPolicyTest;
import com.android.bedstead.enterprise.annotations.PolicyDoesNotApplyTest;
import com.android.bedstead.enterprise.policies.DefaultDialerApplication;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.harrier.annotations.RequireFeature;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.nene.exceptions.NeneException;
import com.android.bedstead.nene.utils.Poll;
import com.android.bedstead.remotedpc.RemotePolicyManager;
import com.android.bedstead.testapp.TestApp;
import com.android.bedstead.testapp.TestAppInstance;

import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.runner.RunWith;

import java.time.Duration;

@RunWith(BedsteadJUnit4.class)
public final class DefaultDialerApplicationTest {
    @ClassRule @Rule public static DeviceState sDeviceState = new DeviceState();

    private static final Context sContext = TestApis.context().instrumentedContext();
    private static final TestApp sDialerApp =
            testApps(sDeviceState)
                    .query()
                    .whereActivities()
                    .contains(
                            activity()
                                    .where()
                                    .intentFilters()
                                    .contains(
                                            intentFilter()
                                                    .where()
                                                    .actions()
                                                    .contains(Intent.ACTION_DIAL)))
                    .get();
    private static final String FAKE_DIALER_APP_NAME = "FakeDialerAppName";
    private ComponentName mAdmin;
    private RemoteDevicePolicyManager mDpm;
    private TelephonyManager mTelephonyManager;
    private RoleManager mRoleManager;

    @Before
    public void setUp() {
        RemotePolicyManager dpc = dpc(sDeviceState);
        mAdmin = dpc.componentName();
        mDpm = dpc.devicePolicyManager();
        mTelephonyManager = sContext.getSystemService(TelephonyManager.class);
        mRoleManager = sContext.getSystemService(RoleManager.class);
    }

    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = DefaultDialerApplication.class)
    @RequireFeature(FEATURE_TELEPHONY)
    public void setDefaultDialerApplication_works() {
        assumeTrue(
                mTelephonyManager.isVoiceCapable()
                        || (mRoleManager != null
                                && mRoleManager.isRoleAvailable(RoleManager.ROLE_DIALER)));
        String previousDialerAppName = getDefaultDialerPackage();
        try (TestAppInstance dialerApp = sDialerApp.install()) {
            setDefaultDialerApplication(mDpm, dialerApp.packageName());

            assertThat(getDefaultDialerPackage()).isEqualTo(dialerApp.packageName());
        } finally {
            resetDefaultDialerApplication(mDpm, previousDialerAppName);
        }
    }

    @Postsubmit(reason = "new test")
    @PolicyDoesNotApplyTest(policy = DefaultDialerApplication.class)
    public void setDefaultDialerApplication_unchanged() {
        assumeTrue(
                mTelephonyManager.isVoiceCapable()
                        || (mRoleManager != null
                                && mRoleManager.isRoleAvailable(RoleManager.ROLE_DIALER)));
        String previousDialerAppInTest = getDefaultDialerPackage();
        String previousDialerAppInDpc =
                dpc(sDeviceState).telecomManager().getDefaultDialerPackage();
        try (TestAppInstance dialerApp = sDialerApp.install(dpc(sDeviceState).user())) {
            setDefaultDialerApplication(mDpm, dialerApp.packageName());
            // Make sure the default dialer in the test user is unchanged.
            assertThat(getDefaultDialerPackage()).isEqualTo(previousDialerAppInTest);
        } finally {
            resetDefaultDialerApplication(mDpm, previousDialerAppInDpc);
        }
    }

    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = DefaultDialerApplication.class)
    @Ignore("Low quality test not passing CTS bar") // TODO(b/366142977)
    public void setDefaultDialerApplication_dialerPackageDoesNotExist_unchanged() {
        assumeTrue(
                mTelephonyManager.isVoiceCapable()
                        || (mRoleManager != null
                                && mRoleManager.isRoleAvailable(RoleManager.ROLE_DIALER)));
        String previousDialerAppName = getDefaultDialerPackage();

        try {
            NeneException e =
                    assertThrows(
                            NeneException.class,
                            () -> setDefaultDialerApplication(mDpm, FAKE_DIALER_APP_NAME));
            assertThat(e).hasCauseThat().isInstanceOf(IllegalArgumentException.class);
            assertThat(getDefaultDialerPackage()).isEqualTo(previousDialerAppName);
        } finally {
            resetDefaultDialerApplication(mDpm, previousDialerAppName);
        }
    }

    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = DefaultDialerApplication.class)
    @RequireFeature(PackageManager.FEATURE_TELEPHONY_CALLING)
    public void setDefaultDialerApplication_notVoiceCapable_unchanged() {
        assumeTrue(
                !mTelephonyManager.isVoiceCapable()
                        && (mRoleManager == null
                                || !mRoleManager.isRoleAvailable(RoleManager.ROLE_DIALER)));
        String previousDialerAppName = getDefaultDialerPackage();
        try (TestAppInstance dialerApp = sDialerApp.install()) {
            setDefaultDialerApplication(mDpm, dialerApp.packageName());

            assertThat(getDefaultDialerPackage()).isEqualTo(previousDialerAppName);
        } finally {
            resetDefaultDialerApplication(mDpm, previousDialerAppName);
        }
    }

    private String getDefaultDialerPackage() {
        return sContext.getSystemService(TelecomManager.class).getDefaultDialerPackage();
    }

    private void resetDefaultDialerApplication(RemoteDevicePolicyManager dpm, String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return;
        }
        setDefaultDialerApplication(dpm, packageName);
    }

    private void setDefaultDialerApplication(RemoteDevicePolicyManager dpm, String packageName) {
        Poll.forValue(
                        "Default dialer application",
                        () -> {
                            TestApis.logcat().clear();
                            dpm.setDefaultDialerApplication(packageName);
                            return TestApis.logcat()
                                    .dump(l -> l.contains("Error calling onAddRoleHolder()"))
                                    .isEmpty();
                        })
                .toBeEqualTo(true)
                .timeout(Duration.ofSeconds(30))
                .errorOnFail("Error setting default dialer application")
                .await();
    }
}
