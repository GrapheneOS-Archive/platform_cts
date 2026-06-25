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

package android.os.cts;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.os.VibrationEffect;
import android.os.vibrator.Flags;
import android.os.vibrator.cts.R;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.view.VibrationEffectInflater;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.compatibility.common.util.ApiTest;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;

@SmallTest
@RunWith(AndroidJUnit4.class)
@ApiTest(apis = {
        "android.os.VibrationEffect#parseFromXml",
        "android.view.VibrationEffectInflater#from",
        "android.view.VibrationEffectInflater#inflate"
})
public class VibrationEffectXmlSerializationV2Test {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VIBRATION_XML_APIS_V2)
    public void testParseFromXml_validXml_isSuccessful() throws Exception {
        String xml = "<hapticPattern version=\"2.0\">"
                + "<hapticEffect>"
                + "<event startTimeMillis=\"0\">"
                + "<preset presetEnum=\"click\" scale=\"0.8\" />"
                + "</event>"
                + "</hapticEffect>"
                + "</hapticPattern>";
        ByteArrayInputStream inputStream = new ByteArrayInputStream(
                xml.getBytes(StandardCharsets.UTF_8));
        VibrationEffect effect = VibrationEffect.parseFromXml(inputStream);

        VibrationEffect expectedEffect = new VibrationEffect.Builder()
                .addPreset(0, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_CLICK, 0.8f))
                .build();

        assertThat(effect).isEqualTo(expectedEffect);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VIBRATION_XML_APIS_V2)
    public void testParseFromXml_nullStream_throwsNullPointerException() {
        assertThrows(NullPointerException.class, () -> VibrationEffect.parseFromXml(null));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VIBRATION_XML_APIS_V2)
    public void testParseFromXml_invalidXml_throwsIOException() {
        String xml = "<hapticPattern version=\"2.0\"><invalidTag/></hapticPattern>";
        ByteArrayInputStream inputStream = new ByteArrayInputStream(
                xml.getBytes(StandardCharsets.UTF_8));
        assertThrows(IOException.class, () -> VibrationEffect.parseFromXml(inputStream));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VIBRATION_XML_APIS_V2)
    public void testInflate_validXml_isSuccessful() throws Exception {
        String xml = "<hapticPattern version=\"2.0\">"
                + "<hapticEffect>"
                + "<event startTimeMillis=\"0\">"
                + "<preset presetEnum=\"click\" scale=\"0.8\" />"
                + "</event>"
                + "</hapticEffect>"
                + "</hapticPattern>";
        org.xmlpull.v1.XmlPullParser pullParser = android.util.Xml.newPullParser();
        pullParser.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        pullParser.setInput(new StringReader(xml));

        XmlResourceParser mockParser = mock(XmlResourceParser.class,
                org.mockito.Mockito.withSettings().defaultAnswer(invocation ->
                        invocation.getMethod().invoke(pullParser, invocation.getArguments())));

        Resources mockResources = mock(Resources.class);
        when(mockResources.getXml(123)).thenReturn(mockParser);
        Context mockContext = mock(Context.class);
        when(mockContext.getResources()).thenReturn(mockResources);

        VibrationEffect effect = VibrationEffectInflater.from(mockContext).inflate(123);

        VibrationEffect expectedEffect = new VibrationEffect.Builder()
                .addPreset(0, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_CLICK, 0.8f))
                .build();

        assertThat(effect).isEqualTo(expectedEffect);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VIBRATION_XML_APIS_V2)
    public void testInflate_realResource_isSuccessful() throws Exception {
        Context context = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        VibrationEffect effect = VibrationEffectInflater.from(context).inflate(
                R.xml.valid_haptic_pattern);

        VibrationEffect expectedEffect = new VibrationEffect.Builder()
                .addPreset(0, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_CLICK, 0.8f))
                .addEnvelope(50, VibrationEffect.Envelope.create(
                        new VibrationEffect.BasicEnvelopeBuilder()
                                .setInitialSharpness(0.5f)
                                .addControlPoint(0.8f, 0.6f, 120)
                                .addControlPoint(0.0f, 0.6f, 30)))
                .addEnvelope(200, VibrationEffect.Envelope.create(
                        new VibrationEffect.WaveformEnvelopeBuilder()
                                .setInitialFrequencyHz(150.0f)
                                .addControlPoint(0.5f, 200.0f, 150)))
                .build();

        assertThat(effect).isEqualTo(expectedEffect);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_VIBRATION_XML_APIS_V2)
    public void testFrom_nullContext_throwsNullPointerException() {
        assertThrows(NullPointerException.class, () -> VibrationEffectInflater.from(null));
    }
}
