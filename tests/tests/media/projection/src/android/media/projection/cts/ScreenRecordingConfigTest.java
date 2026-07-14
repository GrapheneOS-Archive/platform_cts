/*
 * Copyright (C) 2026 The Android Open Source Project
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

package android.media.projection.cts;

import static com.google.common.truth.Truth.assertThat;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.projection.ScreenRecordingConfig;
import android.net.Uri;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.FrameworkSpecificTest;
import com.android.media.projection.flags.Flags;

import org.junit.Rule;
import org.junit.Test;

/**
 * Test {@link ScreenRecordingConfig}.
 *
 * <p>Run with: atest CtsMediaProjectionTestCases:ScreenRecordingConfigTest
 */
@FrameworkSpecificTest
public class ScreenRecordingConfigTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    @ApiTest(apis = "android.media.projection.ScreenRecordingConfig.Builder#build")
    @RequiresFlagsEnabled(Flags.FLAG_SCREEN_RECORDING_AS_A_SERVICE)
    public void builder_defaultsAreValid() {
        ScreenRecordingConfig config = new ScreenRecordingConfig.Builder().build();
        assertThat(config.getCustomSaveLocationUri()).isNull();
        assertThat(config.getCompletionIntent()).isNull();
    }

    @Test
    @ApiTest(
            apis = {
                "android.media.projection.ScreenRecordingConfig.Builder#setCustomSaveLocationUri",
                "android.media.projection.ScreenRecordingConfig.Builder#setCompletionIntent"
            })
    @RequiresFlagsEnabled(Flags.FLAG_SCREEN_RECORDING_AS_A_SERVICE)
    public void builder_setCustomValues() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Uri customUri = Uri.parse("content://media/external/video/media/100");
        Intent intent = new Intent("com.android.test.COMPLETION").setPackage(context.getPackageName());
        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                context, 0, intent, PendingIntent.FLAG_MUTABLE);

        ScreenRecordingConfig config =
                new ScreenRecordingConfig.Builder()
                        .setCustomSaveLocationUri(customUri)
                        .setCompletionIntent(pendingIntent)
                        .build();

        assertThat(config.getCustomSaveLocationUri()).isEqualTo(customUri);
        assertThat(config.getCompletionIntent()).isEqualTo(pendingIntent);
    }

    @Test
    @ApiTest(apis = "android.media.projection.ScreenRecordingConfig#writeToParcel")
    @RequiresFlagsEnabled(Flags.FLAG_SCREEN_RECORDING_AS_A_SERVICE)
    public void testParcelable() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Uri customUri = Uri.parse("content://media/external/video/media/200");
        Intent intent = new Intent("com.android.test.COMPLETION").setPackage(context.getPackageName());
        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                context, 0, intent, PendingIntent.FLAG_MUTABLE);

        ScreenRecordingConfig originalConfig =
                new ScreenRecordingConfig.Builder()
                        .setCustomSaveLocationUri(customUri)
                        .setCompletionIntent(pendingIntent)
                        .build();

        Parcel parcel = Parcel.obtain();
        originalConfig.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);

        ScreenRecordingConfig unparceledConfig =
                ScreenRecordingConfig.CREATOR.createFromParcel(parcel);
        assertThat(unparceledConfig).isEqualTo(originalConfig);
        assertThat(unparceledConfig.getCustomSaveLocationUri()).isEqualTo(customUri);
        assertThat(unparceledConfig.getCompletionIntent()).isEqualTo(pendingIntent);

        parcel.recycle();
    }

    @Test
    @ApiTest(apis = "android.media.projection.ScreenRecordingConfig#equals")
    @RequiresFlagsEnabled(Flags.FLAG_SCREEN_RECORDING_AS_A_SERVICE)
    public void testEqualsAndHashCode() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Uri customUri = Uri.parse("content://media/external/video/media/300");
        Intent intent = new Intent("com.android.test.COMPLETION").setPackage(context.getPackageName());
        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                context, 0, intent, PendingIntent.FLAG_MUTABLE);

        ScreenRecordingConfig config1 =
                new ScreenRecordingConfig.Builder()
                        .setCustomSaveLocationUri(customUri)
                        .setCompletionIntent(pendingIntent)
                        .build();

        ScreenRecordingConfig config2 =
                new ScreenRecordingConfig.Builder()
                        .setCustomSaveLocationUri(customUri)
                        .setCompletionIntent(pendingIntent)
                        .build();

        ScreenRecordingConfig config3 = new ScreenRecordingConfig.Builder().build();

        assertThat(config1).isEqualTo(config2);
        assertThat(config1.hashCode()).isEqualTo(config2.hashCode());

        assertThat(config1).isNotEqualTo(config3);
    }
}
