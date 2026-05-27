/*
 * Copyright (C) 2009 The Android Open Source Project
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
package android.media.audio.cts;

import static android.media.Utils.SYNCHRONIZED_VIBRATION;
import static android.media.Utils.VIBRATION_URI_PARAM;
import static android.media.cts.Utils.getTestVibrationFile;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Instrumentation;
import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.media.VolumeShaper;
import android.media.audio.Flags;
import android.media.cts.Utils;
import android.net.Uri;
import android.os.ConditionVariable;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Settings;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.ShellIdentityUtils;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@AppModeFull(reason = "TODO: evaluate and port to instant")
@RunWith(AndroidJUnit4.class)
public class RingtoneManagerTest {

    private static final String PKG = "android.media.audio.cts";
    private static final String TAG = "RingtoneManagerTest";
    private static final String EMERGENCY_PHONE_ACCOUNT_HANDLE_ID = "E";
    private static final int RAMPING_RINGER_VIBRATION_DURATION = 5000;
    private static final int RAMPING_RINGER_DURATION = 10000;
    private static final float EPSILON = 1e-6f;

    private RingtonePickerActivity mActivity;
    private ActivityScenario<RingtonePickerActivity> mActivityScenario;
    private Instrumentation mInstrumentation;
    private Context mContext;
    private RingtoneManager mRingtoneManager;
    private AudioManager mAudioManager;
    private int mOriginalRingerMode;
    private int mOriginalVolume;
    private Uri mDefaultUri;
    private Uri mDefaultUriForPhoneAccountHandle1;
    private Uri mDefaultUriForPhoneAccountHandle2;
    private PhoneAccountHandle mPhoneAccountHandle1;
    private PhoneAccountHandle mPhoneAccountHandle2;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Before
    public void setUp() throws Exception {
        mActivityScenario = ActivityScenario.launch(RingtonePickerActivity.class);
        ConditionVariable activityReferenceObtained = new ConditionVariable();
        mActivityScenario.onActivity(activity -> {
            mActivity = activity;
            activityReferenceObtained.open();
        });
        activityReferenceObtained.block(10000);
        assertNotNull("Failed to acquire activity reference.", mActivity);

        mInstrumentation = InstrumentationRegistry.getInstrumentation();
        mContext = mInstrumentation.getTargetContext();
        mInstrumentation.waitForIdleSync();

        Utils.enableAppOps(mContext.getPackageName(), "android:write_settings", mInstrumentation);
        mRingtoneManager = new RingtoneManager(mActivity);
        mAudioManager = (AudioManager) mContext.getSystemService(Context.AUDIO_SERVICE);
        // backup ringer settings
        mDefaultUri = ContentProvider.maybeAddUserId(
                RingtoneManager.getActualDefaultRingtoneUri(
                        mContext, RingtoneManager.TYPE_RINGTONE), mContext.getUserId());
        initPhoneAccountHandle();
        mDefaultUriForPhoneAccountHandle1 = ContentProvider.maybeAddUserId(
                RingtoneManager.getRingtoneUriForPhoneAccountHandle(mContext,
                        mPhoneAccountHandle1),
                mContext.getUserId());
        mDefaultUriForPhoneAccountHandle2 = ContentProvider.maybeAddUserId(
                RingtoneManager.getRingtoneUriForPhoneAccountHandle(mContext,
                        mPhoneAccountHandle2),
                mContext.getUserId());

        mOriginalRingerMode = mAudioManager.getRingerMode();
        mOriginalVolume = mAudioManager.getStreamVolume(AudioManager.STREAM_RING);

        if (mAudioManager.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) {
            try {
                Utils.toggleNotificationPolicyAccess(
                        mContext.getPackageName(), mInstrumentation, true);
                if (mOriginalVolume == 0) {
                    // set ringer to a non-zero volume
                    mAudioManager.setStreamVolume(
                            AudioManager.STREAM_RING, 1, AudioManager.FLAG_ALLOW_RINGER_MODES);
                }
                mAudioManager.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
            } finally {
                Utils.toggleNotificationPolicyAccess(
                        mContext.getPackageName(), mInstrumentation, false);
            }

        }

    }

    private void initPhoneAccountHandle() {
        List<PhoneAccountHandle> accountHandles = getPhoneAccountHandles();
        if (accountHandles == null || accountHandles.size() == 0) {
            return;
        }
        mPhoneAccountHandle1 = accountHandles.get(0);
        if (accountHandles.size() > 1) {
            mPhoneAccountHandle2 = accountHandles.get(1);
        }
    }

    private List<PhoneAccountHandle> getPhoneAccountHandles() {
        TelecomManager telecomManager = (TelecomManager) mContext
                .getSystemService(Context.TELECOM_SERVICE);
        List<PhoneAccountHandle> subscriptionAccountHandles = new ArrayList<>();
        List<PhoneAccountHandle> accountHandles = ShellIdentityUtils
                .invokeMethodWithShellPermissions(telecomManager,
                        (tm) -> tm.getCallCapablePhoneAccounts(true));
        for (PhoneAccountHandle accountHandle : accountHandles) {
            PhoneAccount phoneAccount = ShellIdentityUtils.invokeMethodWithShellPermissions(
                    telecomManager, (tm) ->tm.getPhoneAccount(accountHandle));
            // Emergency phone account also has CAPABILITY_SIM_SUBSCRIPTION, so should exclude it.
            if (phoneAccount.hasCapabilities(PhoneAccount.CAPABILITY_SIM_SUBSCRIPTION)
                    && !EMERGENCY_PHONE_ACCOUNT_HANDLE_ID.equals(accountHandle.getId())) {
                subscriptionAccountHandles.add(accountHandle);
            }
        }
        return subscriptionAccountHandles;
    }

    @After
    public void tearDown() throws Exception {
        try {
            Utils.toggleNotificationPolicyAccess(
                    mContext.getPackageName(), mInstrumentation, true);
            // restore original ringer settings
            if (mAudioManager != null) {
                mAudioManager.setRingerMode(mOriginalRingerMode);
                if (mOriginalVolume == 0) {
                    mAudioManager.setStreamVolume(
                            AudioManager.STREAM_RING,
                            mOriginalVolume,
                            AudioManager.FLAG_ALLOW_RINGER_MODES);
                }
            }
        } finally {
            Utils.toggleNotificationPolicyAccess(
                    mContext.getPackageName(), mInstrumentation, false);
        }
        RingtoneManager.setActualDefaultRingtoneUri(mContext, RingtoneManager.TYPE_RINGTONE,
                mDefaultUri);
        RingtoneManager.setRingtoneUri(
                mContext, mDefaultUriForPhoneAccountHandle1, mPhoneAccountHandle1);
        RingtoneManager.setRingtoneUri(
                mContext, mDefaultUriForPhoneAccountHandle2, mPhoneAccountHandle2);
        Utils.disableAppOps(mContext.getPackageName(), "android:write_settings", mInstrumentation);
    }

    private boolean isSupportedDevice() {
        final PackageManager pm = mContext.getPackageManager();
        return pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_OUTPUT)
                && !pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK_ONLY);
    }

    @Test
    public void testConstructors() {
        if (!isSupportedDevice()) return;

        new RingtoneManager(mActivity);
        new RingtoneManager(mContext);
    }

    @Test
    public void testAccessMethods() {
        if (!isSupportedDevice()) return;

        Cursor c = mRingtoneManager.getCursor();
        assertTrue("Must have at least one ring tone available", c.getCount() > 0);

        assertNotNull(mRingtoneManager.getRingtone(0));
        assertNotNull(RingtoneManager.getRingtone(mContext, Settings.System.DEFAULT_RINGTONE_URI));
        int expectedPosition = 0;
        Uri uri = mRingtoneManager.getRingtoneUri(expectedPosition);
        assertEquals(expectedPosition, mRingtoneManager.getRingtonePosition(uri));
        assertNotNull(RingtoneManager.getValidRingtoneUri(mContext));
        uri = ContentProvider.maybeAddUserId(uri, mContext.getUserId());

        RingtoneManager.setActualDefaultRingtoneUri(mContext, RingtoneManager.TYPE_RINGTONE, uri);

        Uri actualDefaultRingtoneUri = ContentProvider.maybeAddUserId(
                RingtoneManager.getActualDefaultRingtoneUri(mContext,
                        RingtoneManager.TYPE_RINGTONE),
                mContext.getUserId());
        assertEquals(uri, actualDefaultRingtoneUri);

        RingtoneManager.setRingtoneUri(mContext, uri, mPhoneAccountHandle1);
        Uri phoneAccountHandle1Uri = ContentProvider.maybeAddUserId(
                RingtoneManager.getRingtoneUriForPhoneAccountHandle(
                        mContext, mPhoneAccountHandle1),
                mContext.getUserId());
        assertEquals(uri, phoneAccountHandle1Uri);

        RingtoneManager.setRingtoneUri(mContext, uri, mPhoneAccountHandle2);
        Uri phoneAccountHandle2Uri = ContentProvider.maybeAddUserId(
                RingtoneManager.getRingtoneUriForPhoneAccountHandle(
                        mContext, mPhoneAccountHandle2),
                mContext.getUserId());
        assertEquals(uri, phoneAccountHandle2Uri);

        try (AssetFileDescriptor afd = RingtoneManager.openDefaultRingtoneUri(
                mActivity, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))) {
            assertNotNull(afd);
        } catch (IOException e) {
            fail(e.getMessage());
        }

        Uri bogus = Uri.parse("content://a_bogus_uri");
        RingtoneManager.setActualDefaultRingtoneUri(mContext, RingtoneManager.TYPE_RINGTONE, bogus);
        // not testing the matching getter after setting a bogus URI as ringtone
        //assertNotEquals(bogus, RingtoneManager.getActualDefaultRingtoneUri(mContext,
        //        RingtoneManager.TYPE_RINGTONE));

        assertEquals(Settings.System.DEFAULT_RINGTONE_URI,
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE));
        assertEquals(Settings.System.DEFAULT_NOTIFICATION_URI,
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION));
        assertEquals(RingtoneManager.TYPE_RINGTONE,
                RingtoneManager.getDefaultType(Settings.System.DEFAULT_RINGTONE_URI));
        assertEquals(RingtoneManager.TYPE_NOTIFICATION,
                RingtoneManager.getDefaultType(Settings.System.DEFAULT_NOTIFICATION_URI));
        assertTrue(RingtoneManager.isDefault(Settings.System.DEFAULT_RINGTONE_URI));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_RINGTONE_HAPTICS_CUSTOMIZATION)
    public void testAccessWithVibrationMethods() {
        if (!isSupportedDevice()) return;

        assertEquals(-1, RingtoneManager.getDefaultType(null));

        Uri defaultWithVibrationUri = Settings.System.DEFAULT_NOTIFICATION_URI
                .buildUpon()
                .appendQueryParameter(
                        android.media.Utils.VIBRATION_URI_PARAM,
                        "file://vibration_file")
                .build();

        assertEquals(RingtoneManager.TYPE_NOTIFICATION,
                RingtoneManager.getDefaultType(defaultWithVibrationUri));

        defaultWithVibrationUri = Settings.System.DEFAULT_RINGTONE_URI
                .buildUpon()
                .appendQueryParameter(
                        android.media.Utils.VIBRATION_URI_PARAM,
                        "file://vibration_file")
                .build();

        assertEquals(RingtoneManager.TYPE_RINGTONE,
                RingtoneManager.getDefaultType(defaultWithVibrationUri));

        defaultWithVibrationUri = Settings.System.DEFAULT_ALARM_ALERT_URI
                .buildUpon()
                .appendQueryParameter(
                        android.media.Utils.VIBRATION_URI_PARAM,
                        "file://vibration_file")
                .build();

        assertEquals(RingtoneManager.TYPE_ALARM,
                RingtoneManager.getDefaultType(defaultWithVibrationUri));
    }

    @Test
    public void testSetType() {
        if (!isSupportedDevice()) return;

        mRingtoneManager.setType(RingtoneManager.TYPE_ALARM);
        assertEquals(AudioManager.STREAM_ALARM, mRingtoneManager.inferStreamType());
        Cursor c = mRingtoneManager.getCursor();
        assertTrue("Must have at least one alarm tone available", c.getCount() > 0);
        Ringtone r = mRingtoneManager.getRingtone(0);
        assertEquals(RingtoneManager.TYPE_ALARM, r.getStreamType());
    }

    @Test
    public void testStopPreviousRingtone() {
        if (!isSupportedDevice()) return;

        Cursor c = mRingtoneManager.getCursor();
        assertTrue("Must have at least one ring tone available", c.getCount() > 0);

        mRingtoneManager.setStopPreviousRingtone(true);
        assertTrue(mRingtoneManager.getStopPreviousRingtone());
        Uri uri = Uri.parse("android.resource://" + PKG + "/" + R.raw.john_cage);
        Ringtone ringtone = RingtoneManager.getRingtone(mContext, uri);
        ringtone.play();
        assertTrue(ringtone.isPlaying());
        ringtone.stop();
        assertFalse(ringtone.isPlaying());
        Ringtone newRingtone = mRingtoneManager.getRingtone(0);
        assertFalse(ringtone.isPlaying());
        newRingtone.play();
        assertTrue(newRingtone.isPlaying());
        mRingtoneManager.stopPreviousRingtone();
        assertFalse(newRingtone.isPlaying());
    }

    @Test
    public void testQuery() {
        if (!isSupportedDevice()) return;

        final Cursor c = mRingtoneManager.getCursor();
        assertTrue(c.moveToFirst());
        assertTrue(c.getInt(RingtoneManager.ID_COLUMN_INDEX) >= 0);
        assertTrue(c.getString(RingtoneManager.TITLE_COLUMN_INDEX) != null);
        assertTrue(c.getString(RingtoneManager.URI_COLUMN_INDEX),
                c.getString(RingtoneManager.URI_COLUMN_INDEX).startsWith("content://"));
    }

    @Test
    public void testHasHapticChannels() {
        if (!isSupportedDevice()) return;

        Cursor c = mRingtoneManager.getCursor();
        assertTrue("Must have at lease one ringtone available", c.getCount() > 0);
        mRingtoneManager.hasHapticChannels(0);

        final String uriPrefix = ContentResolver.SCHEME_ANDROID_RESOURCE + "://" +
                mContext.getPackageName() + "/raw/";
        assertTrue(RingtoneManager.hasHapticChannels(Uri.parse(uriPrefix + "a_4_haptic")));
        assertFalse(RingtoneManager.hasHapticChannels(Uri.parse(uriPrefix + "a_4")));

        assertTrue(RingtoneManager.hasHapticChannels(
                mContext, Uri.parse(uriPrefix + "a_4_haptic")));
        assertFalse(RingtoneManager.hasHapticChannels(mContext, Uri.parse(uriPrefix + "a_4")));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_RINGTONE_HAPTICS_CUSTOMIZATION)
    public void testRingtoneHapticChannelMutedIfVibration() throws IOException {
        if (!isSupportedDevice()) return;

        if (!Utils.isRingtoneVibrationSupported(mContext)) {
            return;
        }

        final String uriPrefix = ContentResolver.SCHEME_ANDROID_RESOURCE + "://"
                + mContext.getPackageName() + "/raw/";
        Uri audioCoupledRingtoneUri = Uri.parse(uriPrefix + "a_4_haptic");

        // Make sure we have vibration uri
        final Uri ringtoneUri = audioCoupledRingtoneUri.buildUpon().appendQueryParameter(
                VIBRATION_URI_PARAM, getTestVibrationFile().toURI().toString()).build();
        AudioAttributes attr = getDefaultRingtoneAudioAttributes(/* hapticChannelsMuted= */ false);

        assertFalse(attr.areHapticChannelsMuted());

        Ringtone ringtone = RingtoneManager.getRingtone(mContext, ringtoneUri, null, attr);

        assertThat(ringtone).isNotNull();
        assertTrue(ringtone.getAudioAttributes().areHapticChannelsMuted());

        // Test for synchronized vibration
        final Uri ringtoneUriWithSynchronized = audioCoupledRingtoneUri.buildUpon()
                .appendQueryParameter(VIBRATION_URI_PARAM, SYNCHRONIZED_VIBRATION).build();
        ringtone = RingtoneManager.getRingtone(mContext, ringtoneUriWithSynchronized, null, attr);

        assertThat(ringtone).isNotNull();
        assertFalse(ringtone.getAudioAttributes().areHapticChannelsMuted());

    }

    private AudioAttributes getDefaultRingtoneAudioAttributes(boolean hapticChannelsMuted) {
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setHapticChannelsMuted(hapticChannelsMuted)
                .build();
    }

    @Test
    @RequiresFlagsEnabled(com.android.media.flags.Flags.FLAG_RELEASE_RINGTONE_AS_API)
    @ApiTest(apis = {"android.media.RingtoneManager#getRingtone"})
    public void testGetRingtone() {
        AudioAttributes audioAttributes =
                new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .setHapticChannelsMuted(false)
                        .build();
        float silencePoint =
                (float) (RAMPING_RINGER_VIBRATION_DURATION)
                        / (float) (RAMPING_RINGER_VIBRATION_DURATION + RAMPING_RINGER_DURATION);
        VolumeShaper.Configuration volumeShaperConfig =
                new VolumeShaper.Configuration.Builder()
                        .setDuration(RAMPING_RINGER_VIBRATION_DURATION + RAMPING_RINGER_DURATION)
                        .setCurve(
                                new float[] {
                                    0.f, silencePoint + EPSILON /*keep monotonicity*/, 1.f
                                },
                                new float[] {0.f, 0.f, 1.f})
                        .setInterpolatorType(VolumeShaper.Configuration.INTERPOLATOR_TYPE_LINEAR)
                        .build();

        Ringtone ringtone =
                RingtoneManager.getRingtone(
                        mContext,
                        Settings.System.DEFAULT_RINGTONE_URI,
                        volumeShaperConfig,
                        audioAttributes);
        assertNotNull(ringtone);
        assertEquals(audioAttributes, ringtone.getAudioAttributes());
    }
}
